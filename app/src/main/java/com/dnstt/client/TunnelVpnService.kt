package com.dnstt.client

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import hev.htproxy.TProxyService
import java.io.File
import kotlin.concurrent.thread

class TunnelVpnService : VpnService() {

    companion object {
        @Volatile var running = false     // sedang menyambung / tersambung
        @Volatile var connected = false   // VPN sudah aktif
        val logBuf = StringBuilder()
        @Volatile var listener: (() -> Unit)? = null

        fun log(s: String) {
            synchronized(logBuf) {
                logBuf.append(s).append('\n')
                if (logBuf.length > 20000) logBuf.delete(0, 5000)
            }
            listener?.invoke()
        }

        const val DNSTT_PORT = 7000
        const val SSH_SOCKS_PORT = 1080
        const val XRAY_SOCKS_PORT = 10808
    }

    private var pfd: ParcelFileDescriptor? = null
    private val procs = mutableListOf<Process>()
    private var ssh: Session? = null
    private var socks: SshSocks? = null
    private var tunStarted = false
    private var isSsh = true

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") { stopAll(); return START_NOT_STICKY }
        if (running || intent == null) return START_NOT_STICKY
        running = true
        synchronized(logBuf) { logBuf.setLength(0) }
        thread(name = "tunnel-start") {
            try {
                start(intent)
            } catch (e: Throwable) {
                log("ERROR: ${e.message ?: e.javaClass.simpleName}")
                stopAll()
            }
        }
        return START_NOT_STICKY
    }

    private fun nativeBin(name: String) = applicationInfo.nativeLibraryDir + "/" + name

    private fun startProc(args: List<String>, name: String): Process {
        val pb = ProcessBuilder(args).redirectErrorStream(true).directory(filesDir)
        pb.environment()["SSL_CERT_DIR"] = "/system/etc/security/cacerts"
        pb.environment()["XRAY_LOCATION_ASSET"] = filesDir.absolutePath
        val p = pb.start()
        synchronized(procs) { procs += p }
        thread(name = "log-$name") {
            try { p.inputStream.bufferedReader().forEachLine { log("[$name] $it") } } catch (_: Exception) {}
            if (running) { log("$name berhenti"); stopAll() }
        }
        return p
    }

    private fun start(i: Intent) {
        val mode = i.getStringExtra("mode") ?: "ssh"
        isSsh = mode == "ssh"
        val socksPort: Int

        if (isSsh) {
            val user = i.getStringExtra("user").orEmpty()
            val pass = i.getStringExtra("pass").orEmpty()
            val ns = i.getStringExtra("ns").orEmpty().trim()
            val key = i.getStringExtra("key").orEmpty().trim()
            val resolver = i.getStringExtra("resolver").orEmpty().trim()
            val dnsIdx = i.getIntExtra("dnsIdx", 0)
            require(ns.isNotEmpty() && key.isNotEmpty() && resolver.isNotEmpty()) {
                "Domain, public key, dan resolver wajib diisi"
            }

            // CLI resmi: dnstt-client [-udp ADDR|-dot ADDR|-doh URL] -pubkey HEX DOMAIN LOCALADDR
            val flag = when (dnsIdx) { 1 -> "dot"; 2 -> "doh"; else -> "udp" }
            val dnsLabel = when (dnsIdx) { 1 -> "DoT"; 2 -> "DoH"; else -> "UDP" }
            val args = mutableListOf(
                nativeBin("libdnstt.so"),
                "-$flag", resolver,
                "-pubkey", key,
                ns, "127.0.0.1:$DNSTT_PORT"
            )
            log("Jalankan dnstt-client ($dnsLabel $resolver) -> $ns, lokal 127.0.0.1:$DNSTT_PORT")
            startProc(args, "dnstt")
            Thread.sleep(1500)

            log("Login SSH lewat terowongan DNS (bisa lama)...")
            val s = JSch().getSession(user, "127.0.0.1", DNSTT_PORT)
            s.setPassword(pass)
            s.setConfig("StrictHostKeyChecking", "no")
            s.setConfig("PreferredAuthentications", "password,keyboard-interactive")
            s.setConfig("server_host_key", (s.getConfig("server_host_key") ?: "") + ",ssh-rsa")
            s.setConfig("PubkeyAcceptedAlgorithms", "ssh-rsa")
            s.setServerAliveInterval(15000)
            s.connect(90000)
            ssh = s
            log("SSH tersambung")
            socks = SshSocks(s, SSH_SOCKS_PORT).also { it.start() }
            socksPort = SSH_SOCKS_PORT
        } else {
            val link = i.getStringExtra("vless").orEmpty()
            require(link.startsWith("vless://")) { "Link harus diawali vless://" }
            val cfg = File(filesDir, "xray.json")
            cfg.writeText(Vless.toXrayConfig(link, XRAY_SOCKS_PORT))
            log("Jalankan xray-core")
            val p = startProc(listOf(nativeBin("libxray.so"), "run", "-c", cfg.absolutePath), "xray")
            Thread.sleep(1500)
            check(p.isAlive) { "xray gagal start" }
            socksPort = XRAY_SOCKS_PORT
        }

        val b = Builder()
            .setSession("DNSTT Client Pro")
            .setMtu(1500)
            .addAddress("198.18.0.1", 30)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("198.18.0.2")
        try { b.addDisallowedApplication(packageName) } catch (_: Exception) {}
        val fd = b.establish() ?: error("Izin VPN ditolak")
        pfd = fd

        val yml = File(filesDir, "tproxy.yml")
        yml.writeText(
            """
            tunnel:
              mtu: 1500
              ipv4: 198.18.0.1
            socks5:
              port: $socksPort
              address: 127.0.0.1
              ${if (isSsh) "" else "udp: 'udp'"}
            mapdns:
              address: 198.18.0.2
              port: 53
              network: 100.64.0.0
              netmask: 255.192.0.0
              cache-size: 10000
            misc:
              log-level: warn
            """.trimIndent()
        )
        TProxyService.TProxyStartService(yml.absolutePath, fd.fd)
        tunStarted = true
        connected = true
        log("VPN aktif")

        // pantau koneksi SSH
        while (running) {
            Thread.sleep(3000)
            if (isSsh && ssh?.isConnected != true) { log("SSH terputus"); stopAll() }
        }
    }

    @Synchronized
    private fun stopAll() {
        if (!running) return
        running = false
        connected = false
        try { if (tunStarted) TProxyService.TProxyStopService() } catch (_: Throwable) {}
        tunStarted = false
        try { pfd?.close() } catch (_: Exception) {}
        pfd = null
        socks?.stop(); socks = null
        try { ssh?.disconnect() } catch (_: Exception) {}
        ssh = null
        synchronized(procs) { procs.forEach { try { it.destroy() } catch (_: Exception) {} }; procs.clear() }
        log("Terputus")
        stopSelf()
    }

    override fun onRevoke() { stopAll() }
    override fun onDestroy() { stopAll(); super.onDestroy() }
}

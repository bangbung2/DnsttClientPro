package com.dnstt.client

import com.jcraft.jsch.ChannelDirectTCPIP
import com.jcraft.jsch.Session
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

/** Server SOCKS5 lokal yang meneruskan tiap koneksi lewat SSH (direct-tcpip), seperti `ssh -D`. */
class SshSocks(private val session: Session, private val port: Int) {
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()

    fun start() {
        val s = ServerSocket(port, 64, InetAddress.getByName("127.0.0.1"))
        server = s
        pool.execute {
            try {
                while (true) {
                    val c = s.accept()
                    pool.execute { handle(c) }
                }
            } catch (_: Exception) {
            }
        }
    }

    fun stop() {
        try { server?.close() } catch (_: Exception) {}
        pool.shutdownNow()
    }

    private fun readFully(i: InputStream, b: ByteArray) {
        var off = 0
        while (off < b.size) {
            val n = i.read(b, off, b.size - off)
            if (n < 0) throw java.io.EOFException()
            off += n
        }
    }

    private fun pipe(i: InputStream, o: OutputStream) {
        val buf = ByteArray(16384)
        while (true) {
            val n = i.read(buf)
            if (n < 0) break
            o.write(buf, 0, n)
            o.flush()
        }
    }

    private fun handle(c: Socket) {
        var ch: ChannelDirectTCPIP? = null
        try {
            c.tcpNoDelay = true
            val inp = c.getInputStream()
            val out = c.getOutputStream()
            if (inp.read() != 5) return
            readFully(inp, ByteArray(inp.read()))
            out.write(byteArrayOf(5, 0)); out.flush()

            val h = ByteArray(4)
            readFully(inp, h)
            if (h[1].toInt() != 1) { // hanya CONNECT
                out.write(byteArrayOf(5, 7, 0, 1, 0, 0, 0, 0, 0, 0)); return
            }
            val host = when (h[3].toInt()) {
                1 -> { val a = ByteArray(4); readFully(inp, a); InetAddress.getByAddress(a).hostAddress }
                3 -> { val a = ByteArray(inp.read()); readFully(inp, a); String(a) }
                4 -> { val a = ByteArray(16); readFully(inp, a); InetAddress.getByAddress(a).hostAddress }
                else -> return
            }
            val p = (inp.read() shl 8) or inp.read()

            try {
                ch = session.openChannel("direct-tcpip") as ChannelDirectTCPIP
                ch.setHost(host)
                ch.setPort(p)
                val rin = ch.inputStream
                val rout = ch.outputStream
                ch.connect(20000)
                out.write(byteArrayOf(5, 0, 0, 1, 0, 0, 0, 0, 0, 0)); out.flush()

                val chan = ch
                pool.execute {
                    try { pipe(inp, rout) } catch (_: Exception) {}
                    try { chan.disconnect() } catch (_: Exception) {}
                }
                try { pipe(rin, out) } catch (_: Exception) {}
            } catch (e: Exception) {
                try { out.write(byteArrayOf(5, 5, 0, 1, 0, 0, 0, 0, 0, 0)) } catch (_: Exception) {}
            }
        } catch (_: Exception) {
        } finally {
            try { ch?.disconnect() } catch (_: Exception) {}
            try { c.close() } catch (_: Exception) {}
        }
    }
}

package com.dnstt.client

import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.net.URI
import java.net.URLDecoder

/** Ubah link vless:// jadi config Xray (inbound SOCKS lokal). */
object Vless {
    fun toXrayConfig(link: String, socksPort: Int): String {
        val u = URI(link.trim())
        val uuid = u.userInfo ?: error("UUID tidak ada di link")
        val host = u.host ?: error("Host tidak ada di link")
        val port = if (u.port > 0) u.port else 443
        val q = (u.rawQuery ?: "").split("&")
            .filter { it.contains("=") }
            .associate {
                val (k, v) = it.split("=", limit = 2)
                k to URLDecoder.decode(v, "UTF-8")
            }
        val net = q["type"] ?: "tcp"
        val sec = q["security"] ?: "none"
        val hostHeader = q["host"].takeUnless { it.isNullOrEmpty() } ?: host

        // resolve di sini (Go di Android tidak punya resolver sistem)
        val ip = InetAddress.getByName(host).hostAddress

        val stream = JSONObject().put("network", net).put("security", sec)
        if (net == "ws") {
            stream.put(
                "wsSettings", JSONObject()
                    .put("path", q["path"] ?: "/")
                    .put("host", hostHeader)
            )
        }
        if (sec == "tls") {
            // Xray >= 26 tidak lagi mendukung allowInsecure; verifikasi sertifikat via SNI.
            stream.put(
                "tlsSettings", JSONObject()
                    .put("serverName", q["sni"].takeUnless { it.isNullOrEmpty() } ?: hostHeader)
                    .put("fingerprint", q["fp"].takeUnless { it.isNullOrEmpty() } ?: "chrome")
            )
        }

        val user = JSONObject().put("id", uuid).put("encryption", "none")
        q["flow"]?.takeIf { it.isNotEmpty() }?.let { user.put("flow", it) }

        val outbound = JSONObject()
            .put("protocol", "vless")
            .put("settings", JSONObject().put("vnext", JSONArray().put(
                JSONObject().put("address", ip).put("port", port).put("users", JSONArray().put(user))
            )))
            .put("streamSettings", stream)

        val inbound = JSONObject()
            .put("listen", "127.0.0.1").put("port", socksPort).put("protocol", "socks")
            .put("settings", JSONObject().put("udp", true).put("auth", "noauth"))

        return JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("inbounds", JSONArray().put(inbound))
            .put("outbounds", JSONArray().put(outbound))
            .toString(2)
    }
}

package hev.htproxy

/** Binding JNI ke hev-socks5-tunnel (nama paket/kelas harus hev.htproxy.TProxyService). */
class TProxyService {
    companion object {
        @JvmStatic external fun TProxyStartService(configPath: String, fd: Int)
        @JvmStatic external fun TProxyStopService()

        init { System.loadLibrary("hev-socks5-tunnel") }
    }
}

# DNSTT Client Pro (Android)

Klien Android untuk terowongan DNS [dnstt](https://www.bamsoftware.com/software/dnstt/). Dua mode:

1. **SSH lewat DNSTT** — binary `dnstt-client` resmi (statis, arm64) berjalan di perangkat, listener lokal `127.0.0.1:7000`; JSch membuka SSH lewat terowongan, SOCKS5 lokal di port `1080`, lalu `hev-socks5-tunnel` meneruskan tun VPN ke SOCKS tersebut.
2. **VLESS (Xray)** — core Xray statis dengan inbound SOCKS lokal `10808`, diteruskan ke tun yang sama.

## Persyaratan sisi server

**Mode SSH / DNSTT**

- Server menjalankan `dnstt-server` yang meneruskan ke layanan tujuan (umumnya SSH di `127.0.0.1:22`).
- Disediakan: domain zona tunnel (mis. `ns.example.com`) dan public key server berupa **64 karakter hex** (dari `dnstt-server -gen-key`).
- Kredensial SSH dimasukkan di aplikasi.

**Mode VLESS**

- Satu link `vless://...` yang valid (TCP/WS, TLS/none didukung parser dasar di `Vless.kt`).

## Field aplikasi

- **Mode**: SSH lewat DNSTT atau VLESS (Xray).
- **Transport DNS**: UDP `:53`, DoT `:853`, atau DoH `https://host/dns-query`.
- **Resolver**: alamat resolver UDP/DoT, atau URL DoH. Bisa pilih cepat Google/Cloudflare/Quad9.
- **Domain zona tunnel** dan **Public Key (hex 64)** untuk mode DNSTT.
- **Username / Password SSH**.
- **Link VLESS** untuk mode Xray.

Profil hanya disimpan lokal di SharedPreferences perangkat; tidak ada kredensial yang ditanam di repo.

## Build (GitHub Actions)

Push ke `main` atau jalankan workflow **Build APK** manual dari tab Actions.

Workflow:

1. Build `dnstt-client` (CC0, upstream bamsoftware) untuk `linux/arm64` statis.
2. Build `xray-core` untuk `linux/arm64` statis.
3. Build `hev-socks5-tunnel` (tun2socks) dengan NDK.
4. `gradle assembleDebug`, unggah APK sebagai artifact `DnsttClientPro-APK`.

APK debug ditandai suffix `.debug` pada applicationId (`com.dnstt.clientpro.debug`) sehingga bisa berdampingan dengan aplikasi lain.

## Catatan

- Mendukung perangkat arm64-v8a (mayoritas HP modern).
- Izin VPN diperlukan agar tun2socks dapat merutekan lalu lintas melalui SOCKS.
- Jangan pernah mengunggah file yang berisi token, password, atau private key ke repo.

## Kredit & lisensi

- [dnstt](https://www.bamsoftware.com/git/dnstt.git) — Bamsoftware, CC0 1.0.
- [Xray-core](https://github.com/XTLS/Xray-core) — MPL-2.0.
- [hev-socks5-tunnel](https://github.com/heiher/hev-socks5-tunnel) — GPL-3.0.
- [mwiede/jsch](https://github.com/mwiede/jsch) — BSD-style license.

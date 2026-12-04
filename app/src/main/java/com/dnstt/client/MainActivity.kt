package com.dnstt.client

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView

class MainActivity : Activity() {

    private val dnsTypes = listOf("UDP :53", "DoT :853", "DoH HTTPS")
    private val quickNames = listOf("Kustom", "Google 8.8.8.8", "Cloudflare 1.1.1.1", "Quad9 9.9.9.9", "Google 8.8.4.4", "Cloudflare DoH")
    private val quickValues = listOf("", "8.8.8.8:53", "1.1.1.1:53", "9.9.9.9:53", "8.8.4.4:53", "https://1.1.1.1/dns-query")

    private lateinit var spMode: Spinner
    private lateinit var spDnsType: Spinner
    private lateinit var spQuick: Spinner
    private lateinit var etUser: EditText
    private lateinit var etPass: EditText
    private lateinit var etNs: EditText
    private lateinit var etKey: EditText
    private lateinit var etVless: EditText
    private lateinit var etResolver: EditText
    private lateinit var btn: Button
    private lateinit var tvStatus: TextView
    private lateinit var tvLog: TextView

    private val prefs by lazy { getSharedPreferences("cfg", MODE_PRIVATE) }

    private fun adapter(items: List<String>) =
        ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        spMode = findViewById(R.id.spMode)
        spDnsType = findViewById(R.id.spDnsType)
        spQuick = findViewById(R.id.spQuick)
        etUser = findViewById(R.id.etUser)
        etPass = findViewById(R.id.etPass)
        etNs = findViewById(R.id.etNs)
        etKey = findViewById(R.id.etKey)
        etVless = findViewById(R.id.etVless)
        etResolver = findViewById(R.id.etResolver)
        btn = findViewById(R.id.btnConnect)
        tvStatus = findViewById(R.id.tvStatus)
        tvLog = findViewById(R.id.tvLog)

        spMode.adapter = adapter(listOf("SSH lewat DNSTT", "VLESS (Xray)"))
        spDnsType.adapter = adapter(dnsTypes)
        spQuick.adapter = adapter(quickNames)

        etUser.setText(prefs.getString("user", ""))
        etPass.setText(prefs.getString("pass", ""))
        etNs.setText(prefs.getString("ns", ""))
        etKey.setText(prefs.getString("key", ""))
        etVless.setText(prefs.getString("vless", ""))
        etResolver.setText(prefs.getString("resolver", "8.8.8.8:53"))

        spMode.setSelection(prefs.getInt("mode", 0))
        spDnsType.setSelection(prefs.getInt("dnsType", 0))

        spQuick.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (pos > 0) etResolver.setText(quickValues[pos])
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        spMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = updateVisibility()
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        updateVisibility()

        btn.setOnClickListener {
            if (TunnelVpnService.running) {
                startService(Intent(this, TunnelVpnService::class.java).setAction("STOP"))
            } else {
                save()
                val prep = VpnService.prepare(this)
                if (prep != null) startActivityForResult(prep, 1) else startVpn()
            }
        }
    }

    private fun updateVisibility() {
        val ssh = spMode.selectedItemPosition == 0
        findViewById<View>(R.id.llSsh).visibility = if (ssh) View.VISIBLE else View.GONE
        findViewById<View>(R.id.llDns).visibility = if (ssh) View.VISIBLE else View.GONE
        findViewById<View>(R.id.llV2).visibility = if (ssh) View.GONE else View.VISIBLE
    }

    private fun save() {
        prefs.edit()
            .putInt("mode", spMode.selectedItemPosition)
            .putInt("dnsType", spDnsType.selectedItemPosition)
            .putString("user", etUser.text.toString())
            .putString("pass", etPass.text.toString())
            .putString("ns", etNs.text.toString())
            .putString("key", etKey.text.toString())
            .putString("vless", etVless.text.toString())
            .putString("resolver", etResolver.text.toString())
            .apply()
    }

    private fun startVpn() {
        val i = Intent(this, TunnelVpnService::class.java)
            .putExtra("mode", if (spMode.selectedItemPosition == 0) "ssh" else "v2ray")
            .putExtra("user", etUser.text.toString())
            .putExtra("pass", etPass.text.toString())
            .putExtra("ns", etNs.text.toString())
            .putExtra("key", etKey.text.toString())
            .putExtra("vless", etVless.text.toString())
            .putExtra("dnsIdx", spDnsType.selectedItemPosition)
            .putExtra("resolver", etResolver.text.toString())
        startService(i)
        refresh()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1 && resultCode == RESULT_OK) startVpn()
    }

    private fun refresh() {
        runOnUiThread {
            btn.text = if (TunnelVpnService.running) "Putuskan" else "Sambungkan"
            tvStatus.text = when {
                TunnelVpnService.connected -> "Terhubung"
                TunnelVpnService.running -> "Menyambung..."
                else -> "Tidak terhubung"
            }
            tvLog.text = synchronized(TunnelVpnService.logBuf) { TunnelVpnService.logBuf.toString() }
        }
    }

    override fun onResume() {
        super.onResume()
        TunnelVpnService.listener = { refresh() }
        refresh()
    }

    override fun onPause() {
        TunnelVpnService.listener = null
        super.onPause()
    }
}

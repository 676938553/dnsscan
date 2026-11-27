package com.netpulse.app.data

import android.content.Context
import com.netpulse.app.model.DnsProbeProtocol
import com.netpulse.app.model.DnsServerConfig
import com.netpulse.app.model.GeoPoint
import org.json.JSONArray
import org.json.JSONObject

class PreferencesRepository(context: Context) {

    private val prefs = context.getSharedPreferences("netpulse_prefs", Context.MODE_PRIVATE)

    fun getProbeIntervalSeconds(): Int = prefs.getInt(KEY_INTERVAL_SEC, 5).coerceIn(3, 60)

    fun setProbeIntervalSeconds(seconds: Int) {
        prefs.edit().putInt(KEY_INTERVAL_SEC, seconds.coerceIn(3, 60)).apply()
    }

    fun getProbeProtocol(): DnsProbeProtocol {
        val name = prefs.getString(KEY_PROTOCOL, DnsProbeProtocol.AUTO.name)
        return runCatching { DnsProbeProtocol.valueOf(name ?: DnsProbeProtocol.AUTO.name) }
            .getOrDefault(DnsProbeProtocol.AUTO)
    }

    fun setProbeProtocol(protocol: DnsProbeProtocol) {
        prefs.edit().putString(KEY_PROTOCOL, protocol.name).apply()
    }

    fun getCustomDnsServers(): List<DnsServerConfig> {
        val raw = prefs.getString(KEY_CUSTOM_DNS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        DnsServerConfig(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            provider = obj.optString("provider", "自定义"),
                            primaryIp = obj.getString("primaryIp"),
                            secondaryIp = obj.optString("secondaryIp", ""),
                            dohUrl = obj.optString("dohUrl", ""),
                            dotHost = obj.optString("dotHost", ""),
                            city = obj.optString("city", "自定义节点"),
                            provinceId = obj.optString("provinceId", "SH"),
                            location = GeoPoint(
                                obj.optDouble("lon", 121.47),
                                obj.optDouble("lat", 31.23)
                            ),
                            tags = listOf("自定义 DNS"),
                            isCustom = true
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomDnsServers(servers: List<DnsServerConfig>) {
        val arr = JSONArray()
        servers.filter { it.isCustom }.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("provider", s.provider)
                    put("primaryIp", s.primaryIp)
                    put("secondaryIp", s.secondaryIp)
                    put("dohUrl", s.dohUrl)
                    put("dotHost", s.dotHost)
                    put("city", s.city)
                    put("provinceId", s.provinceId)
                    put("lon", s.location.lon)
                    put("lat", s.location.lat)
                }
            )
        }
        prefs.edit().putString(KEY_CUSTOM_DNS, arr.toString()).apply()
    }

    companion object {
        private const val KEY_INTERVAL_SEC = "probe_interval_sec"
        private const val KEY_PROTOCOL = "probe_protocol"
        private const val KEY_CUSTOM_DNS = "custom_dns_json"
    }
}

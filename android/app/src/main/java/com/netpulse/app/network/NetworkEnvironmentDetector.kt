package com.netpulse.app.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.netpulse.app.data.ChinaCityCatalog
import com.netpulse.app.model.GeoPoint
import com.netpulse.app.model.NetworkEnvironment
import com.netpulse.app.model.NetworkTransportType
import com.netpulse.app.model.VpnTunnelState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.Inet4Address
import java.net.Inet6Address
import java.util.concurrent.TimeUnit

data class GeoLookupInfo(
    val ip: String,
    val country: String,
    val province: String,
    val city: String,
    val isp: String,
    val location: GeoPoint?,
    val provinceId: String?
)

class NetworkEnvironmentDetector(private val context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cachedGeo: GeoLookupInfo? = null

    @Volatile
    private var lastGeoFetchMs: Long = 0L

    fun observeNetworkChanges(): Flow<Long> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(System.currentTimeMillis())
            }

            override fun onLost(network: Network) {
                trySend(System.currentTimeMillis())
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                trySend(System.currentTimeMillis())
            }
        }
        val request = NetworkRequest.Builder().build()
        runCatching { connectivityManager.registerNetworkCallback(request, callback) }
        awaitClose {
            runCatching { connectivityManager.unregisterNetworkCallback(callback) }
        }
    }

    suspend fun detectEnvironment(
        vpnState: VpnTunnelState,
        forceGeoRefresh: Boolean = false
    ): NetworkEnvironment = withContext(Dispatchers.IO) {
        val activeNetwork = connectivityManager.activeNetwork
        val caps = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        val linkProps = activeNetwork?.let { connectivityManager.getLinkProperties(it) }

        val isConnected = caps != null &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)

        val transportType = when {
            caps == null -> NetworkTransportType.UNKNOWN
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransportType.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransportType.CELLULAR
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkTransportType.ETHERNET
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> NetworkTransportType.VPN
            else -> NetworkTransportType.UNKNOWN
        }

        val ipv4 = linkProps?.linkAddresses
            ?.map { it.address }
            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress ?: "--"

        val ipv6 = linkProps?.linkAddresses
            ?.map { it.address }
            ?.firstOrNull { it is Inet6Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
            ?.hostAddress ?: ""

        val systemDns = linkProps?.dnsServers
            ?.mapNotNull { it.hostAddress }
            ?.filter { it.isNotBlank() && it != "10.215.173.2" }
            ?.distinct()
            ?: emptyList()

        val isPrivateDns = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            linkProps?.isPrivateDnsActive == true
        } else false

        val privateDnsHost = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            linkProps?.privateDnsServerName.orEmpty()
        } else ""

        // Extract Wi-Fi radio info
        var ssid = ""
        var rssi: Int? = null
        var linkSpeed: Int? = null
        val wifiInfo = extractWifiInfo(caps)
        if (wifiInfo != null) {
            val rawSsid = wifiInfo.ssid.orEmpty().trim('"')
            if (rawSsid.isNotEmpty() && rawSsid != "<unknown ssid>") {
                ssid = rawSsid
            }
            if (wifiInfo.rssi in -120..-10) {
                rssi = wifiInfo.rssi
            }
            if (wifiInfo.linkSpeed > 0) {
                linkSpeed = wifiInfo.linkSpeed
            }
        }

        // Public IP & Geolocation (cached for 60s unless forced)
        val now = System.currentTimeMillis()
        val geo = if (isConnected && (forceGeoRefresh || cachedGeo == null || now - lastGeoFetchMs > 60_000L)) {
            fetchPublicGeoInfo()?.also {
                cachedGeo = it
                lastGeoFetchMs = now
            } ?: cachedGeo
        } else {
            cachedGeo
        }

        val resolvedCityNode = geo?.let {
            ChinaCityCatalog.resolveCity(it.city, it.province)
                ?: it.location?.let { pt -> ChinaCityCatalog.nearestCity(pt) }
        } ?: ChinaCityCatalog.cities.first { it.name == "上海" }

        val userCity = resolvedCityNode.name
        val userProvince = geo?.province?.ifBlank { resolvedCityNode.provinceName } ?: resolvedCityNode.provinceName
        val userProvinceId = resolvedCityNode.provinceId
        val userLocation = resolvedCityNode.location

        // Determine Active DNS node on map
        var activeDnsIp = systemDns.firstOrNull().orEmpty()
        var activeDnsName = "系统默认 DNS"
        var activeDnsCity = userCity
        var activeDnsProvId = userProvinceId
        var activeDnsLoc = userLocation

        if (vpnState.isActive && vpnState.activeUpstreamIp.isNotBlank()) {
            activeDnsIp = vpnState.activeUpstreamIp
            activeDnsName = vpnState.activeServerName.ifBlank { vpnState.activeUpstreamIp }
            val known = ChinaCityCatalog.matchKnownDnsByIp(vpnState.activeUpstreamIp)
            if (known != null) {
                activeDnsCity = known.city
                activeDnsProvId = known.provinceId
                activeDnsLoc = known.location
            }
        } else if (isPrivateDns && privateDnsHost.isNotBlank()) {
            activeDnsIp = privateDnsHost
            val matchedByDot = ChinaCityCatalog.defaultDnsServers.firstOrNull {
                it.dotHost.equals(privateDnsHost, ignoreCase = true)
            }
            if (matchedByDot != null) {
                activeDnsName = "${matchedByDot.name} (DoT)"
                activeDnsCity = matchedByDot.city
                activeDnsProvId = matchedByDot.provinceId
                activeDnsLoc = matchedByDot.location
            } else {
                activeDnsName = "私人 DNS ($privateDnsHost)"
            }
        } else if (activeDnsIp.isNotBlank()) {
            val matched = ChinaCityCatalog.matchKnownDnsByIp(activeDnsIp)
            if (matched != null) {
                activeDnsName = matched.name
                activeDnsCity = matched.city
                activeDnsProvId = matched.provinceId
                activeDnsLoc = matched.location
            } else if (ChinaCityCatalog.isPrivateIpv4(activeDnsIp)) {
                activeDnsName = "本地路由器网关 DNS"
                activeDnsCity = "$userCity (局域网)"
                activeDnsProvId = userProvinceId
                activeDnsLoc = userLocation
            } else if (DnsWireProtocol.isFakeIp(activeDnsIp)) {
                activeDnsName = "代理 Fake-IP DNS"
                activeDnsCity = "$userCity (代理接管)"
            } else {
                activeDnsName = "运营商 DNS ($activeDnsIp)"
                activeDnsCity = userCity
            }
        }

        NetworkEnvironment(
            isConnected = isConnected,
            transportType = transportType,
            interfaceName = linkProps?.interfaceName.orEmpty(),
            localIpv4 = ipv4,
            localIpv6 = ipv6,
            publicIp = geo?.ip ?: if (isConnected) "获取失败" else "未联网",
            isp = geo?.isp?.ifBlank { "宽带/移动运营商" } ?: if (isConnected) "未知运营商" else "--",
            country = geo?.country ?: "中国",
            province = userProvince,
            provinceId = userProvinceId,
            city = userCity,
            location = userLocation,
            systemDnsServers = systemDns,
            activeDnsIp = activeDnsIp,
            activeDnsName = activeDnsName,
            activeDnsCity = activeDnsCity,
            activeDnsProvinceId = activeDnsProvId,
            activeDnsLocation = activeDnsLoc,
            isPrivateDnsActive = isPrivateDns,
            privateDnsHost = privateDnsHost,
            wifiSsid = ssid,
            wifiRssiDbm = rssi,
            linkSpeedMbps = linkSpeed,
            lastUpdatedMs = now,
            isGeoResolved = geo != null
        )
    }

    @Suppress("DEPRECATION")
    fun extractWifiInfo(caps: NetworkCapabilities?): WifiInfo? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val ti = caps?.transportInfo
            if (ti is WifiInfo) return ti
        }
        return runCatching { wifiManager.connectionInfo }.getOrNull()
    }

    /** Domestic-first public IP lookup (gives accurate China province/city & ISP) */
    fun fetchDomesticGeoInfo(): GeoLookupInfo? {
        // Provider 1: PConline whois (fast & accurate in Mainland China)
        runCatching {
            val req = Request.Builder()
                .url("https://whois.pconline.com.cn/ipJson.jsp?json=true")
                .header("User-Agent", "NetPulse/1.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string()?.trim().orEmpty()
                    val json = JSONObject(body)
                    val ip = json.optString("ip")
                    if (ip.isNotBlank()) {
                        val prov = json.optString("pro").removeSuffix("省").removeSuffix("市")
                        val city = json.optString("city").removeSuffix("市")
                        val addr = json.optString("addr")
                        val isp = addr.substringAfter(" ", "").ifBlank { "中国运营商" }
                        val node = ChinaCityCatalog.resolveCity(city, prov)
                        return GeoLookupInfo(
                            ip = ip,
                            country = "中国",
                            province = prov.ifBlank { node?.provinceName ?: "上海" },
                            city = city.ifBlank { node?.name ?: "上海" },
                            isp = isp,
                            location = node?.location,
                            provinceId = node?.provinceId
                        )
                    }
                }
            }
        }
        // Provider 2: myip.ipip.net/json
        runCatching {
            val req = Request.Builder()
                .url("https://myip.ipip.net/json")
                .header("User-Agent", "NetPulse/1.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val root = JSONObject(resp.body?.string().orEmpty())
                    val data = root.optJSONObject("data")
                    val ip = data?.optString("ip").orEmpty()
                    val loc = data?.optJSONArray("location")
                    if (ip.isNotBlank() && loc != null) {
                        val country = loc.optString(0, "中国")
                        val prov = loc.optString(1, "")
                        val city = loc.optString(2, "")
                        val isp = loc.optString(4, "").ifBlank { loc.optString(3, "") }
                        val node = ChinaCityCatalog.resolveCity(city, prov)
                        return GeoLookupInfo(
                            ip = ip,
                            country = country,
                            province = prov,
                            city = city.ifBlank { node?.name ?: "" },
                            isp = isp,
                            location = node?.location,
                            provinceId = node?.provinceId
                        )
                    }
                }
            }
        }
        return null
    }

    /** International / global IP lookup (used as fallback & for split-routing proxy detection!) */
    fun fetchOverseasGeoInfo(): GeoLookupInfo? {
        runCatching {
            val req = Request.Builder()
                .url("https://api.ip.sb/geoip")
                .header("User-Agent", "NetPulse/1.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val ip = json.optString("ip")
                    if (ip.isNotBlank()) {
                        val country = json.optString("country", "")
                        val region = json.optString("region", "")
                        val city = json.optString("city", "")
                        val isp = json.optString("organization", json.optString("isp", ""))
                        val lat = json.optDouble("latitude", Double.NaN)
                        val lon = json.optDouble("longitude", Double.NaN)
                        val pt = if (!lat.isNaN() && !lon.isNaN()) GeoPoint(lon, lat) else null
                        val node = ChinaCityCatalog.resolveCity(city, region)
                        return GeoLookupInfo(
                            ip = ip,
                            country = country,
                            province = region,
                            city = node?.name ?: city,
                            isp = isp,
                            location = node?.location ?: pt,
                            provinceId = node?.provinceId
                        )
                    }
                }
            }
        }
        runCatching {
            val req = Request.Builder()
                .url("https://ipwho.is/")
                .header("User-Agent", "NetPulse/1.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val json = JSONObject(resp.body?.string().orEmpty())
                    if (json.optBoolean("success", false)) {
                        val ip = json.optString("ip")
                        val country = json.optString("country", "")
                        val region = json.optString("region", "")
                        val city = json.optString("city", "")
                        val conn = json.optJSONObject("connection")
                        val isp = conn?.optString("isp").orEmpty()
                        val lat = json.optDouble("latitude", Double.NaN)
                        val lon = json.optDouble("longitude", Double.NaN)
                        val pt = if (!lat.isNaN() && !lon.isNaN()) GeoPoint(lon, lat) else null
                        val node = ChinaCityCatalog.resolveCity(city, region)
                        return GeoLookupInfo(
                            ip = ip,
                            country = country,
                            province = region,
                            city = node?.name ?: city,
                            isp = isp,
                            location = node?.location ?: pt,
                            provinceId = node?.provinceId
                        )
                    }
                }
            }
        }
        return null
    }

    private fun fetchPublicGeoInfo(): GeoLookupInfo? {
        return fetchDomesticGeoInfo() ?: fetchOverseasGeoInfo()
    }

    fun getDefaultGatewayIpv4(): String? {
        val activeNetwork = connectivityManager.activeNetwork ?: return null
        val linkProps = connectivityManager.getLinkProperties(activeNetwork) ?: return null
        for (route in linkProps.routes) {
            if (route.isDefaultRoute && route.gateway is Inet4Address) {
                val gw = route.gateway?.hostAddress
                if (!gw.isNullOrBlank() && gw != "0.0.0.0") return gw
            }
        }
        @Suppress("DEPRECATION")
        val dhcpGw = wifiManager.dhcpInfo?.gateway ?: 0
        if (dhcpGw != 0) {
            return "${dhcpGw and 0xFF}.${(dhcpGw shr 8) and 0xFF}.${(dhcpGw shr 16) and 0xFF}.${(dhcpGw shr 24) and 0xFF}"
        }
        return null
    }

    fun getLocalIpv4ForWifi(): String? {
        val activeNetwork = connectivityManager.activeNetwork ?: return null
        val linkProps = connectivityManager.getLinkProperties(activeNetwork) ?: return null
        return linkProps.linkAddresses
            .map { it.address }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    }

    fun lookupIpGeoQuick(ip: String): GeoLookupInfo? {
        if (ip.isBlank() || ChinaCityCatalog.isPrivateIpv4(ip) || DnsWireProtocol.isFakeIp(ip)) return null
        return runCatching {
            val req = Request.Builder()
                .url("https://whois.pconline.com.cn/ipJson.jsp?ip=$ip&json=true")
                .header("User-Agent", "NetPulse/1.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val json = JSONObject(resp.body?.string()?.trim().orEmpty())
                val prov = json.optString("pro").removeSuffix("省").removeSuffix("市")
                val city = json.optString("city").removeSuffix("市")
                val addr = json.optString("addr")
                val node = ChinaCityCatalog.resolveCity(city, prov)
                GeoLookupInfo(
                    ip = ip,
                    country = "中国",
                    province = prov,
                    city = node?.name ?: city,
                    isp = addr.substringAfter(" ", ""),
                    location = node?.location,
                    provinceId = node?.provinceId
                )
            }
        }.getOrNull()
    }
}

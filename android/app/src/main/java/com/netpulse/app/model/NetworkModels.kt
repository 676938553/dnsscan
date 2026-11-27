package com.netpulse.app.model

enum class ProbeQuality(val label: String, val scoreFloor: Int) {
    EXCELLENT("极速", 85),
    GOOD("流畅", 65),
    FAIR("偏慢", 40),
    POOR("拥堵", 1),
    OFFLINE("超时", 0);

    companion object {
        fun fromLatency(latencyMs: Int?, lossPercent: Float = 0f): ProbeQuality {
            if (latencyMs == null || latencyMs < 0 || lossPercent >= 100f) return OFFLINE
            return when {
                latencyMs <= 30 && lossPercent <= 5f -> EXCELLENT
                latencyMs <= 65 && lossPercent <= 15f -> GOOD
                latencyMs <= 140 && lossPercent <= 35f -> FAIR
                else -> POOR
            }
        }
    }
}

enum class DnsProbeProtocol(val displayName: String) {
    AUTO("智能 (UDP+DoH)"),
    UDP("UDP :53"),
    DOH("DoH HTTPS")
}

enum class NetworkTransportType(val displayName: String) {
    WIFI("Wi-Fi"),
    CELLULAR("移动网络"),
    ETHERNET("有线网络"),
    VPN("VPN 通道"),
    UNKNOWN("未知网络")
}

data class NetworkEnvironment(
    val isConnected: Boolean = false,
    val transportType: NetworkTransportType = NetworkTransportType.UNKNOWN,
    val interfaceName: String = "",
    val localIpv4: String = "--",
    val localIpv6: String = "",
    val publicIp: String = "检测中...",
    val isp: String = "识别运营商...",
    val country: String = "中国",
    val province: String = "上海",
    val provinceId: String = "SH",
    val city: String = "上海",
    val location: GeoPoint = GeoPoint(121.47, 31.23),
    val systemDnsServers: List<String> = emptyList(),
    val activeDnsIp: String = "",
    val activeDnsName: String = "系统默认 DNS",
    val activeDnsCity: String = "本地网关",
    val activeDnsProvinceId: String = "SH",
    val activeDnsLocation: GeoPoint = GeoPoint(121.47, 31.23),
    val isPrivateDnsActive: Boolean = false,
    val privateDnsHost: String = "",
    val wifiSsid: String = "",
    val wifiRssiDbm: Int? = null,
    val linkSpeedMbps: Int? = null,
    val lastUpdatedMs: Long = 0L,
    val isGeoResolved: Boolean = false
)

data class DnsServerConfig(
    val id: String,
    val name: String,
    val provider: String,
    val primaryIp: String,
    val secondaryIp: String = "",
    val dohUrl: String = "",
    val dotHost: String = "",
    val city: String,
    val provinceId: String,
    val location: GeoPoint,
    val tags: List<String> = emptyList(),
    val isCustom: Boolean = false,
    val isSystemDetected: Boolean = false
)

data class DnsProbeMetrics(
    val serverId: String,
    val latestLatencyMs: Int? = null,
    val avgLatencyMs: Int? = null,
    val minLatencyMs: Int? = null,
    val jitterMs: Int = 0,
    val packetLossPercent: Float = 0f,
    val totalProbes: Int = 0,
    val failedProbes: Int = 0,
    val resolvedIpSample: String = "",
    val protocolUsed: String = "UDP",
    val historyMs: List<Int> = emptyList(), // -1 indicates timeout
    val score: Int = 0,
    val quality: ProbeQuality = ProbeQuality.OFFLINE,
    val lastProbeTimeMs: Long = 0L
)

data class ServiceTarget(
    val id: String,
    val name: String,
    val shortName: String,
    val category: String,
    val host: String,
    val probePath: String = "/",
    val useHttps: Boolean = true,
    val defaultCity: String,
    val defaultProvinceId: String,
    val defaultLocation: GeoPoint,
    val accentHex: Long
)

data class ServiceProbeMetrics(
    val serviceId: String,
    val dnsResolveMs: Int? = null,
    val tcpConnectMs: Int? = null,
    val httpTtfbMs: Int? = null,
    val totalLatencyMs: Int? = null,
    val httpStatusCode: Int? = null,
    val resolvedIp: String = "",
    val edgeCity: String = "",
    val edgeProvinceId: String = "",
    val edgeLocation: GeoPoint? = null,
    val historyMs: List<Int> = emptyList(),
    val quality: ProbeQuality = ProbeQuality.OFFLINE,
    val errorReason: String? = null,
    val lastProbeTimeMs: Long = 0L
)

data class MapRouteArc(
    val id: String,
    val label: String,
    val fromCity: String,
    val fromPoint: GeoPoint,
    val toCity: String,
    val toPoint: GeoPoint,
    val toProvinceId: String,
    val latencyMs: Int?,
    val quality: ProbeQuality,
    val isPrimary: Boolean = false,
    val isHighlighted: Boolean = false,
    val routeKind: RouteKind = RouteKind.DNS
)

enum class RouteKind {
    ACTIVE_DNS,
    DNS,
    SERVICE
}

data class OptimizationResult(
    val recommendedServer: DnsServerConfig,
    val recommendedScore: Int,
    val recommendedLatencyMs: Int?,
    val previousDnsName: String,
    val previousLatencyMs: Int?,
    val estimatedGainPercent: Int,
    val summary: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class VpnTunnelState(
    val isActive: Boolean = false,
    val activeServerId: String? = null,
    val activeServerName: String = "",
    val activeUpstreamIp: String = "",
    val activeDohUrl: String = "",
    val useDohForwarding: Boolean = false,
    val queriesHandled: Long = 0L,
    val lastForwardLatencyMs: Int? = null,
    val startedAtMs: Long = 0L,
    val errorMessage: String? = null
)

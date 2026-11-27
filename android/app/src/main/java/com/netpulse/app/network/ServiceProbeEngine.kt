package com.netpulse.app.network

import com.netpulse.app.model.ProbeQuality
import com.netpulse.app.model.ServiceProbeMetrics
import com.netpulse.app.model.ServiceTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

class ServiceProbeEngine(
    private val envDetector: NetworkEnvironmentDetector,
    private val dnsProbeEngine: DnsProbeEngine
) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(3500, TimeUnit.MILLISECONDS)
        .readTimeout(3500, TimeUnit.MILLISECONDS)
        .callTimeout(5000, TimeUnit.MILLISECONDS)
        .followRedirects(false)
        .build()

    // Cache resolved edge IP -> GeoLookupInfo to avoid spamming geo APIs
    private val edgeGeoCache = ConcurrentHashMap<String, GeoLookupInfo>()

    suspend fun probeService(
        target: ServiceTarget,
        activeDnsIp: String?,
        previous: ServiceProbeMetrics?
    ): ServiceProbeMetrics = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        var dnsMs: Int? = null
        var tcpMs: Int? = null
        var httpTtfbMs: Int? = null
        var statusCode: Int? = null
        var resolvedIp = ""
        var errorReason: String? = null

        try {
            // 1. DNS Resolution stage
            if (!activeDnsIp.isNullOrBlank() && activeDnsIp.count { it == '.' } == 3) {
                val direct = dnsProbeEngine.probeUdp(activeDnsIp, target.host, 2000)
                if (direct.success && direct.resolvedIp.isNotBlank()) {
                    dnsMs = direct.latencyMs
                    resolvedIp = direct.resolvedIp
                }
            }
            if (resolvedIp.isBlank()) {
                val dnsStart = System.nanoTime()
                val addresses = InetAddress.getAllByName(target.host)
                dnsMs = ((System.nanoTime() - dnsStart) / 1_000_000.0).roundToInt().coerceAtLeast(1)
                resolvedIp = addresses.firstOrNull { it is Inet4Address }?.hostAddress
                    ?: addresses.firstOrNull()?.hostAddress.orEmpty()
            }

            // 2. TCP Connect RTT stage (port 443 or 80)
            val port = if (target.useHttps) 443 else 80
            if (resolvedIp.isNotBlank()) {
                val sock = Socket()
                try {
                    val tcpStart = System.nanoTime()
                    sock.connect(InetSocketAddress(resolvedIp, port), 3000)
                    tcpMs = ((System.nanoTime() - tcpStart) / 1_000_000.0).roundToInt().coerceAtLeast(1)
                } finally {
                    runCatching { sock.close() }
                }
            }

            // 3. HTTPS HEAD / First-byte timing
            val scheme = if (target.useHttps) "https" else "http"
            val req = Request.Builder()
                .url("$scheme://${target.host}${target.probePath}")
                .head()
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) NetPulse/1.0")
                .header("Cache-Control", "no-cache")
                .build()

            val httpStart = System.nanoTime()
            httpClient.newCall(req).execute().use { resp ->
                httpTtfbMs = ((System.nanoTime() - httpStart) / 1_000_000.0).roundToInt().coerceAtLeast(1)
                statusCode = resp.code
            }
        } catch (e: Exception) {
            errorReason = e.javaClass.simpleName
        }

        // Resolve edge CDN node location (cached)
        var edgeCity = target.defaultCity
        var edgeProvinceId = target.defaultProvinceId
        var edgeLocation = target.defaultLocation

        if (resolvedIp.isNotBlank() && !DnsWireProtocol.isFakeIp(resolvedIp)) {
            val geo = edgeGeoCache[resolvedIp] ?: envDetector.lookupIpGeoQuick(resolvedIp)?.also {
                edgeGeoCache[resolvedIp] = it
            }
            if (geo != null && geo.city.isNotBlank() && geo.location != null && geo.provinceId != null) {
                edgeCity = geo.city
                edgeProvinceId = geo.provinceId
                edgeLocation = geo.location
            }
        } else if (DnsWireProtocol.isFakeIp(resolvedIp)) {
            edgeCity = "${target.defaultCity} (代理)"
        }

        val totalMs = when {
            httpTtfbMs != null -> httpTtfbMs
            tcpMs != null && dnsMs != null -> dnsMs + tcpMs
            tcpMs != null -> tcpMs
            else -> null
        }

        val prevHist = previous?.historyMs ?: emptyList()
        val newHist = (prevHist + (totalMs ?: -1)).takeLast(16)
        val quality = when {
            totalMs == null -> ProbeQuality.OFFLINE
            totalMs <= 90 -> ProbeQuality.EXCELLENT
            totalMs <= 180 -> ProbeQuality.GOOD
            totalMs <= 350 -> ProbeQuality.FAIR
            else -> ProbeQuality.POOR
        }

        ServiceProbeMetrics(
            serviceId = target.id,
            dnsResolveMs = dnsMs,
            tcpConnectMs = tcpMs,
            httpTtfbMs = httpTtfbMs,
            totalLatencyMs = totalMs,
            httpStatusCode = statusCode,
            resolvedIp = resolvedIp,
            edgeCity = edgeCity,
            edgeProvinceId = edgeProvinceId,
            edgeLocation = edgeLocation,
            historyMs = newHist,
            quality = quality,
            errorReason = errorReason,
            lastProbeTimeMs = now
        )
    }
}

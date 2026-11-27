package com.netpulse.app.diagnostics

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.netpulse.app.data.ChinaCityCatalog
import com.netpulse.app.model.VpnTunnelState
import com.netpulse.app.network.DnsProbeEngine
import com.netpulse.app.network.DnsWireProtocol
import com.netpulse.app.network.NetworkEnvironmentDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.roundToInt

data class DiagnosticProgressUpdate(
    val stage: DiagnosticStage,
    val detail: String,
    val fraction: Float
)

class HomeNetworkDiagnosticEngine(
    private val context: Context,
    private val envDetector: NetworkEnvironmentDetector,
    private val dnsProbeEngine: DnsProbeEngine
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private val speedClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()

    /**
     * Strictly sequential 4-stage pipeline:
     * Stage 0 -> Stage 1 (Wi-Fi RF) -> Stage 2 (Idle Ping & 5-hop Traceroute)
     * -> Stage 3 (Uncached DNS) -> Stage 4 (Throughput & Bufferbloat).
     * NEVER runs idle ping concurrently with throughput saturation!
     */
    suspend fun runFullDiagnostic(
        vpnState: VpnTunnelState,
        lockedPublicIp: String? = null,
        observedRoamingEvents: Int = 0,
        onProgress: (DiagnosticProgressUpdate) -> Unit
    ): FullDiagnosticReport = withContext(Dispatchers.IO) {
        // ==================== STAGE 0: Proxy & Environment ====================
        onProgress(DiagnosticProgressUpdate(DiagnosticStage.STAGE_0_PROXY, "检测本地 TUN 虚拟网卡、Fake-IP 与国内外出口分流...", 0.08f))
        val proxyReport = detectProxyEnvironment(vpnState)

        // ==================== STAGE 1: Wi-Fi PHY & RF Scan ====================
        onProgress(DiagnosticProgressUpdate(DiagnosticStage.STAGE_1_WIFI_RF, "读取 Wi-Fi 物理层参数并扫描周边信道拥堵...", 0.22f))
        val wifiRfReport = inspectWifiAndRf()

        // ==================== STAGE 2: Idle Ping & 5-Hop Trace ====================
        onProgress(DiagnosticProgressUpdate(DiagnosticStage.STAGE_2_IDLE_PING, "空闲状态下采样后台流量，准备 30 包网关与纯 IP Ping...", 0.36f))
        val idleReport = runIdleStabilityAndTrace(
            proxyReport = proxyReport,
            lockedPublicIp = lockedPublicIp,
            observedRoamingEvents = observedRoamingEvents,
            onSubStep = { msg, frac ->
                onProgress(DiagnosticProgressUpdate(DiagnosticStage.STAGE_2_IDLE_PING, msg, frac))
            }
        )

        // ==================== STAGE 3: Uncached DNS Benchmark ====================
        onProgress(DiagnosticProgressUpdate(DiagnosticStage.STAGE_3_DNS_BENCH, "对比当前 DNS、网关 DNS 与公共 DNS 未缓存解析延迟...", 0.66f))
        val dnsReport = runUncachedDnsBenchmark(proxyReport, vpnState)

        // ==================== STAGE 4: Throughput & Bufferbloat ====================
        onProgress(DiagnosticProgressUpdate(DiagnosticStage.STAGE_4_LOAD_BLOAT, "单向饱和下行/上行吞吐并同步采样满载延迟 (Bufferbloat)...", 0.78f))
        val throughputReport = runThroughputAndBufferbloat(
            proxyReport = proxyReport,
            wifiRfReport = wifiRfReport,
            idleReport = idleReport,
            onSubStep = { msg, frac ->
                onProgress(DiagnosticProgressUpdate(DiagnosticStage.STAGE_4_LOAD_BLOAT, msg, frac))
            }
        )

        onProgress(DiagnosticProgressUpdate(DiagnosticStage.COMPLETED, "正在生成物理层/代理层分离诊断报告...", 0.98f))
        val bottlenecks = DiagnosticAnalyzer.rankBottlenecks(
            proxyReport, wifiRfReport, idleReport, dnsReport, throughputReport
        )
        val plan = DiagnosticAnalyzer.buildStratifiedPlan(
            proxyReport, wifiRfReport, idleReport, dnsReport, throughputReport
        )

        FullDiagnosticReport(
            reportId = UUID.randomUUID().toString().take(8),
            timestampMs = System.currentTimeMillis(),
            proxyReport = proxyReport,
            wifiRfReport = wifiRfReport,
            idleStabilityReport = idleReport,
            dnsBenchmarkReport = dnsReport,
            throughputReport = throughputReport,
            bottlenecks = bottlenecks,
            stratifiedPlan = plan
        )
    }

    private suspend fun detectProxyEnvironment(vpnState: VpnTunnelState): ProxyEnvironmentReport = coroutineScope {
        val osInfo = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}"
        val activeNetwork = connectivityManager.activeNetwork
        val caps = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        val linkProps = activeNetwork?.let { connectivityManager.getLinkProperties(it) }

        val transportHasVpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val tunInterfaces = mutableListOf<String>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces != null && ifaces.hasMoreElements()) {
                val ni = ifaces.nextElement()
                if (ni.isUp && !ni.isLoopback) {
                    val n = ni.name.lowercase()
                    if (n.startsWith("tun") || n.startsWith("utun") || n.startsWith("tap") ||
                        n.startsWith("wg") || n.startsWith("ppp") || n.contains("clash") || n.contains("meta")
                    ) {
                        tunInterfaces.add(ni.name)
                    }
                }
            }
        }

        // Distinguish NetPulse's own local DNS tunnel vs third-party VPN/Clash TUN
        val hasExternalLocalVpn = (transportHasVpn || tunInterfaces.isNotEmpty()) && !vpnState.isActive

        val defaultProxy = connectivityManager.defaultProxy
        val httpProxyStr = if (defaultProxy != null && !defaultProxy.host.isNullOrBlank() && defaultProxy.port > 0) {
            "${defaultProxy.host}:${defaultProxy.port}"
        } else {
            val sysHost = System.getProperty("http.proxyHost")
            val sysPort = System.getProperty("http.proxyPort")
            if (!sysHost.isNullOrBlank()) "$sysHost:${sysPort ?: ""}" else null
        }

        val hasIpv6 = linkProps?.linkAddresses?.any {
            it.address is java.net.Inet6Address && !it.address.isLinkLocalAddress && !it.address.isLoopbackAddress
        } == true

        val gatewayIp = envDetector.getDefaultGatewayIpv4()

        // Check Fake-IP (198.18.0.0/15) across overseas + domestic domains
        val fakeIpTestDomains = listOf("www.google.com", "github.com", "www.youtube.com", "www.baidu.com")
        var fakeIpFound = false
        var fakeIpDomain: String? = null
        var fakeIpAddr: String? = null

        for (d in fakeIpTestDomains) {
            val resolved = runCatching {
                InetAddress.getAllByName(d).firstOrNull { it is Inet4Address }?.hostAddress
            }.getOrNull()
            if (DnsWireProtocol.isFakeIp(resolved)) {
                fakeIpFound = true
                fakeIpDomain = d
                fakeIpAddr = resolved
                break
            }
        }

        // Also query gateway DNS directly for google.com to detect upstream soft-router Fake-IP even if local TUN is active!
        var upstreamGatewayReturnsFakeIp = false
        if (!gatewayIp.isNullOrBlank() && ChinaCityCatalog.isPrivateIpv4(gatewayIp)) {
            val gwProbe = dnsProbeEngine.probeUdp(gatewayIp, "www.google.com", 1500)
            if (gwProbe.isFakeIp) {
                upstreamGatewayReturnsFakeIp = true
                if (!fakeIpFound) {
                    fakeIpFound = true
                    fakeIpDomain = "www.google.com (网关DNS)"
                    fakeIpAddr = gwProbe.resolvedIp
                }
            }
        }

        // Parallel Domestic vs Overseas Exit IP lookup for region & split-routing check
        val domDeferred = async(Dispatchers.IO) { envDetector.fetchDomesticGeoInfo() }
        val ovsDeferred = async(Dispatchers.IO) { envDetector.fetchOverseasGeoInfo() }
        val domGeo = domDeferred.await()
        val ovsGeo = ovsDeferred.await()

        val isMainlandChina = domGeo != null &&
            (domGeo.country.contains("中国") || domGeo.country.equals("China", ignoreCase = true) || domGeo.provinceId != null)
        val regionLabel = if (isMainlandChina) {
            "中国大陆 · ${domGeo?.province.orEmpty()} ${domGeo?.city.orEmpty()}".trim()
        } else {
            ovsGeo?.let { "${it.country} · ${it.city}".trim() } ?: "海外 / 未知区域"
        }

        val splitRoutingDetected = domGeo != null && ovsGeo != null &&
            domGeo.ip.isNotBlank() && ovsGeo.ip.isNotBlank() &&
            domGeo.ip != ovsGeo.ip &&
            !ovsGeo.country.contains("China", ignoreCase = true) &&
            !ovsGeo.country.contains("中国")

        val softRouterSuspected = upstreamGatewayReturnsFakeIp ||
            (!hasExternalLocalVpn && (fakeIpFound || splitRoutingDetected))

        val proxyMode = when {
            hasExternalLocalVpn && (upstreamGatewayReturnsFakeIp || (softRouterSuspected && splitRoutingDetected)) ->
                ProxyMode.DOUBLE_PROXY
            hasExternalLocalVpn || httpProxyStr != null ->
                ProxyMode.LOCAL_TUN
            softRouterSuspected ->
                ProxyMode.SOFT_ROUTER_TRANSPARENT
            else ->
                ProxyMode.NO_PROXY
        }

        val evidence = mutableListOf<String>()
        if (tunInterfaces.isNotEmpty()) {
            evidence.add("检测到活跃虚拟网卡: ${tunInterfaces.joinToString(", ")}" + if (vpnState.isActive) " (含 NetPulse DNS 隧道)" else "")
        }
        if (httpProxyStr != null) {
            evidence.add("系统 HTTP 代理已配置: $httpProxyStr")
        }
        if (fakeIpFound) {
            evidence.add("Fake-IP 命中 ($fakeIpDomain -> $fakeIpAddr ∈ 198.18.0.0/15)")
        }
        if (upstreamGatewayReturnsFakeIp) {
            evidence.add("局域网网关 ($gatewayIp) 的 DNS 直接返回 198.18.x.x，确认上游软路由/旁路由运行透明代理")
        }
        if (splitRoutingDetected) {
            evidence.add("国内外出口 IP 分流: 国内 ${domGeo?.ip} (${domGeo?.city}) / 海外 ${ovsGeo?.ip} (${ovsGeo?.country})")
        }
        if (evidence.isEmpty()) {
            evidence.add("未检测到本地 TUN 虚拟网卡、Fake-IP 或透明代理分流特征，当前为物理直连环境")
        }

        val warningBanner = when (proxyMode) {
            ProxyMode.DOUBLE_PROXY ->
                "🔴 双重代理（套娃）预警：检测到本机已开启第三方 VPN/TUN，同时上游软路由/网关也已开启透明代理！双层加解密与路由转发会严重拖慢网速并成倍拉高延迟，建议立即关闭本机 TUN 或改由软路由统一接管，并在直连复测。"
            ProxyMode.LOCAL_TUN ->
                if (fakeIpFound) "检测到本机 TUN + Fake-IP 环境：已自动使用纯 IP 地址进行 Ping/路由测试以避免 0ms 假延迟；如需测试宽带物理极限，建议临时关闭代理复测。"
                else "检测到本机虚拟网卡代理运行中：报告已自动将物理 Wi-Fi 问题与代理链路问题分离评估。"
            ProxyMode.SOFT_ROUTER_TRANSPARENT ->
                "检测到软路由/旁路由透明代理（直连代理 Wi-Fi）：已优先使用国内纯 IP 测试本地宽带真实延迟，并独立评估软路由转发与 DNS 链路。"
            ProxyMode.NO_PROXY -> null
        }

        ProxyEnvironmentReport(
            osInfo = osInfo,
            isMainlandChina = isMainlandChina,
            regionLabel = regionLabel,
            proxyMode = proxyMode,
            hasExternalLocalVpn = hasExternalLocalVpn,
            isNetPulseDnsTunnelActive = vpnState.isActive,
            detectedTunInterfaces = tunInterfaces,
            systemHttpProxy = httpProxyStr,
            fakeIpDetected = fakeIpFound,
            fakeIpSampleDomain = fakeIpDomain,
            fakeIpSampleAddress = fakeIpAddr,
            domesticExitIp = domGeo?.ip,
            domesticExitLocation = domGeo?.let { "${it.province} ${it.city} ${it.isp}".trim() },
            overseasExitIp = ovsGeo?.ip,
            overseasExitLocation = ovsGeo?.let { "${it.country} ${it.city}".trim() },
            splitRoutingDetected = splitRoutingDetected,
            softRouterSuspected = softRouterSuspected,
            gatewayIp = gatewayIp,
            hasIpv6 = hasIpv6,
            warningBanner = warningBanner,
            evidenceNotes = evidence
        )
    }

    @Suppress("DEPRECATION")
    private fun inspectWifiAndRf(): WifiRfReport {
        val activeNetwork = connectivityManager.activeNetwork
        val caps = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        val linkProps = activeNetwork?.let { connectivityManager.getLinkProperties(it) }
        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val wifiInfo = envDetector.extractWifiInfo(caps)

        val ssid = wifiInfo?.ssid?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" } ?: if (isWifi) "已连接 Wi-Fi (需位置权限读取SSID)" else "未连接 Wi-Fi"
        val bssid = wifiInfo?.bssid?.takeIf { it != "02:00:00:00:00:00" } ?: "--"
        val freq = wifiInfo?.frequency ?: 0
        val currentChannel = frequencyToChannel(freq)
        val bandLabel = when {
            freq in 2400..2500 -> "2.4 GHz"
            freq in 5000..5900 -> "5 GHz"
            freq in 5925..7125 -> "6 GHz"
            else -> "--"
        }

        val wifiStandardLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifiInfo != null) {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    wifiInfo.wifiStandard == ScanResult.WIFI_STANDARD_11BE -> "Wi-Fi 7 (802.11be)"
                wifiInfo.wifiStandard == ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6 (802.11ax)"
                wifiInfo.wifiStandard == ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5 (802.11ac)"
                wifiInfo.wifiStandard == ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4 (802.11n)"
                wifiInfo.wifiStandard == ScanResult.WIFI_STANDARD_LEGACY -> "Legacy (802.11a/b/g)"
                else -> "未知标准"
            }
        } else {
            if (freq >= 5000) "Wi-Fi 5/6 (5 GHz)" else if (freq > 0) "Wi-Fi 4/6 (2.4 GHz)" else "--"
        }

        val rssi = wifiInfo?.rssi?.takeIf { it in -120..-10 } ?: -99
        // Standard ambient noise floor approximation on mobile devices (~ -92 dBm on 5GHz, -90 dBm on 2.4GHz)
        val noiseFloor = if (freq >= 5000) -92 else -90
        val estimatedSnr = if (rssi > -99) (rssi - noiseFloor).coerceAtLeast(0) else 0

        val txSpeed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && wifiInfo != null && wifiInfo.txLinkSpeedMbps > 0) {
            wifiInfo.txLinkSpeedMbps
        } else {
            wifiInfo?.linkSpeed?.coerceAtLeast(0) ?: 0
        }
        val rxSpeed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && wifiInfo != null && wifiInfo.rxLinkSpeedMbps > 0) {
            wifiInfo.rxLinkSpeedMbps
        } else {
            txSpeed
        }

        // Interface error & drop counters from /proc/net/dev
        val iface = linkProps?.interfaceName?.ifBlank { "wlan0" } ?: "wlan0"
        val (rxErr, rxDrop, txErr, txDrop) = readInterfaceCounters(iface)

        // Scan nearby Wi-Fi APs if location permission granted
        val hasScanPerm = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        var channelWidthMhz = if (freq >= 5000) 80 else 20
        val scanResults: List<ScanResult> = if (hasScanPerm) {
            runCatching {
                wifiManager.startScan()
                wifiManager.scanResults ?: emptyList()
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        // Match connected BSSID in scanResults to obtain exact channel bandwidth (20/40/80/160 MHz)
        val connectedScan = scanResults.firstOrNull {
            (bssid != "--" && it.BSSID.equals(bssid, ignoreCase = true)) ||
                (ssid.isNotBlank() && it.SSID == ssid && it.frequency == freq)
        }
        if (connectedScan != null) {
            channelWidthMhz = when (connectedScan.channelWidth) {
                ScanResult.CHANNEL_WIDTH_20MHZ -> 20
                ScanResult.CHANNEL_WIDTH_40MHZ -> 40
                ScanResult.CHANNEL_WIDTH_80MHZ -> 80
                ScanResult.CHANNEL_WIDTH_160MHZ -> 160
                ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
                else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    connectedScan.channelWidth == ScanResult.CHANNEL_WIDTH_320MHZ
                ) 320 else channelWidthMhz
            }
        }

        // Aggregate competing AP counts by channel for 2.4 GHz (1..13) and 5 GHz standard channels
        val ch24Map = mutableMapOf<Int, MutableList<Int>>()
        val ch5Map = mutableMapOf<Int, MutableList<Int>>()
        for (sr in scanResults) {
            val ch = frequencyToChannel(sr.frequency)
            if (sr.frequency in 2400..2500 && ch in 1..13) {
                ch24Map.getOrPut(ch) { mutableListOf() }.add(sr.level)
            } else if (sr.frequency in 5000..5900 && ch > 0) {
                ch5Map.getOrPut(ch) { mutableListOf() }.add(sr.level)
            }
        }

        val standard24 = listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13)
        val congestion24 = standard24.map { ch ->
            val rssis = ch24Map[ch].orEmpty()
            ChannelCongestionInfo(
                channel = ch,
                bandMhz = 2400,
                apCount = rssis.size,
                strongestRssiDbm = rssis.maxOrNull() ?: -100,
                isDfs = false,
                isCurrent = (freq in 2400..2500 && currentChannel == ch)
            )
        }

        // Recommended 2.4 GHz strictly from non-overlapping 1 / 6 / 11 considering adjacent-channel spillover!
        val recommended24 = listOf(1, 6, 11).minBy { candidate ->
            var interferenceScore = 0.0
            for ((ch, rssis) in ch24Map) {
                val dist = abs(ch - candidate)
                if (dist <= 3) {
                    val weight = when (dist) {
                        0 -> 1.0
                        1 -> 0.75
                        2 -> 0.45
                        else -> 0.2
                    }
                    interferenceScore += rssis.sumOf { r -> weight * (r + 105).coerceAtLeast(1) }
                }
            }
            interferenceScore
        }

        val china5GChannels = listOf(36, 40, 44, 48, 52, 56, 60, 64, 149, 153, 157, 161, 165)
        val dfsChannels = setOf(52, 56, 60, 64, 100, 104, 108, 112, 116, 120, 124, 128, 132, 136, 140, 144)
        val congestion5 = china5GChannels.map { ch ->
            val rssis = ch5Map[ch].orEmpty()
            ChannelCongestionInfo(
                channel = ch,
                bandMhz = 5000,
                apCount = rssis.size,
                strongestRssiDbm = rssis.maxOrNull() ?: -100,
                isDfs = ch in dfsChannels,
                isCurrent = (freq in 5000..5900 && currentChannel == ch)
            )
        }

        // Recommend cleanest 5 GHz non-DFS channel (36, 40, 44, 48, 149, 153, 157, 161)
        val nonDfs5G = listOf(36, 40, 44, 48, 149, 153, 157, 161)
        val recommended5 = nonDfs5G.minBy { candidate ->
            val rssis = ch5Map[candidate].orEmpty()
            rssis.size * 100 + rssis.sumOf { (it + 100).coerceAtLeast(0) }
        }

        return WifiRfReport(
            isWifiConnected = isWifi,
            ssid = ssid,
            bssid = bssid,
            wifiStandardLabel = wifiStandardLabel,
            bandLabel = bandLabel,
            frequencyMhz = freq,
            channel = currentChannel,
            channelWidthMhz = channelWidthMhz,
            isCurrentChannelDfs = currentChannel in dfsChannels,
            rssiDbm = rssi,
            estimatedSnrDb = estimatedSnr,
            txLinkSpeedMbps = txSpeed,
            rxLinkSpeedMbps = rxSpeed,
            interfaceName = iface,
            rxErrors = rxErr,
            rxDrops = rxDrop,
            txErrors = txErr,
            txDrops = txDrop,
            scanPermissionGranted = hasScanPerm,
            totalNearbyAps = scanResults.size,
            channelCongestion24G = congestion24,
            channelCongestion5G = congestion5,
            recommended24GChannel = recommended24,
            recommended5GChannel = recommended5
        )
    }

    private suspend fun runIdleStabilityAndTrace(
        proxyReport: ProxyEnvironmentReport,
        lockedPublicIp: String?,
        observedRoamingEvents: Int,
        onSubStep: (String, Float) -> Unit
    ): IdleStabilityReport {
        // 1. Measure idle background interface bandwidth (1.2s)
        val rx0 = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
        val tx0 = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
        val t0 = System.nanoTime()
        delay(1200)
        val elapsedSec = ((System.nanoTime() - t0) / 1_000_000_000.0).coerceAtLeast(0.5)
        val rxDelta = (TrafficStats.getTotalRxBytes() - rx0).coerceAtLeast(0L)
        val txDelta = (TrafficStats.getTotalTxBytes() - tx0).coerceAtLeast(0L)
        val idleKbps = ((rxDelta + txDelta) / 1024.0 / elapsedSec).toFloat()

        // 2. Gateway 30-packet Ping (strictly sequential!)
        val gwIp = proxyReport.gatewayIp
        val gwPing = if (!gwIp.isNullOrBlank()) {
            onSubStep("空闲 Ping 默认网关 $gwIp (30 包)...", 0.40f)
            runIcmpOrTcpPing("默认网关", gwIp, count = 30, isIpv6 = false)
        } else null

        // 3. Regional Pure Public IP 30-packet Ping (China: 223.5.5.5 & 119.29.29.29; Overseas: 1.1.1.1 & 8.8.8.8)
        val primaryIp = lockedPublicIp ?: if (proxyReport.isMainlandChina) "223.5.5.5" else "1.1.1.1"
        val primaryLabel = if (primaryIp == "223.5.5.5") "阿里直连公网 (223.5.5.5)"
            else if (primaryIp == "1.1.1.1") "Cloudflare 公网 (1.1.1.1)"
            else "锁定基准公网 ($primaryIp)"

        onSubStep("空闲 Ping 公网节点 $primaryIp (30 包纯 IP)...", 0.48f)
        val primaryPing = runIcmpOrTcpPing(primaryLabel, primaryIp, count = 30, isIpv6 = false)

        val secondaryIp = if (proxyReport.isMainlandChina) "119.29.29.29" else "8.8.8.8"
        val secondaryLabel = if (proxyReport.isMainlandChina) "腾讯直连公网 (119.29.29.29)" else "Google 公网 (8.8.8.8)"
        onSubStep("交叉验证公网节点 $secondaryIp (15 包)...", 0.54f)
        val secondaryPing = runIcmpOrTcpPing(secondaryLabel, secondaryIp, count = 15, isIpv6 = false)

        // 4. Optional IPv6 Ping if IPv6 enabled
        val ipv6Ping = if (proxyReport.hasIpv6) {
            val v6Target = if (proxyReport.isMainlandChina) "2400:3200::1" else "2606:4700:4700::1111"
            onSubStep("检测 IPv6 链路延迟 ($v6Target)...", 0.58f)
            runIcmpOrTcpPing("IPv6 公网节点", v6Target, count = 12, isIpv6 = true)
        } else null

        // 5. First 5-Hop Traceroute via TTL-limited ping
        onSubStep("执行前 5 跳路由追踪 (识别光猫双重 NAT / 软路由转发)...", 0.61f)
        val hops = runFirst5HopTraceroute(primaryIp)

        val privateHops = hops.filter { it.isPrivateLan }
        val doubleNatDetected = privateHops.size >= 2
        val softRouterHopDetected = hops.size >= 2 &&
            hops[0].isPrivateLan &&
            (hops[1].isPrivateLan && hops[0].ip != hops[1].ip)

        return IdleStabilityReport(
            gatewayPing = gwPing,
            primaryPublicPing = primaryPing,
            secondaryPublicPing = secondaryPing,
            ipv6PublicPing = ipv6Ping,
            tracerouteHops = hops,
            doubleNatDetected = doubleNatDetected,
            softRouterHopDetected = softRouterHopDetected,
            idleBackgroundKbps = idleKbps,
            backgroundTrafficWarning = idleKbps > 200f,
            wifiRoamingEventsCount = observedRoamingEvents,
            usedPureIpDueToFakeIp = proxyReport.fakeIpDetected
        )
    }

    private suspend fun runUncachedDnsBenchmark(
        proxyReport: ProxyEnvironmentReport,
        vpnState: VpnTunnelState
    ): DnsBenchmarkReport {
        val activeNetwork = connectivityManager.activeNetwork
        val linkProps = activeNetwork?.let { connectivityManager.getLinkProperties(it) }
        val sysDns = linkProps?.dnsServers
            ?.mapNotNull { it.hostAddress }
            ?.firstOrNull { it != "10.215.173.2" }
            ?: proxyReport.gatewayIp
            ?: "223.5.5.5"

        val activeIp = if (vpnState.isActive && vpnState.activeUpstreamIp.isNotBlank()) {
            vpnState.activeUpstreamIp
        } else {
            sysDns
        }

        val modeDesc = when {
            proxyReport.fakeIpDetected && proxyReport.proxyMode == ProxyMode.DOUBLE_PROXY ->
                "双重代理 Fake-IP 拦截链 (极易产生 DNS 延迟叠加与解析冲突)"
            proxyReport.fakeIpDetected && proxyReport.proxyMode == ProxyMode.LOCAL_TUN ->
                "本机代理 Fake-IP (198.18.0.0/15) 虚拟接管模式"
            proxyReport.fakeIpDetected && proxyReport.proxyMode == ProxyMode.SOFT_ROUTER_TRANSPARENT ->
                "软路由透明代理 Fake-IP / DNS 分流链 (如 OpenClash / MosDNS)"
            vpnState.isActive ->
                "NetPulse 优化 DNS 隧道 -> ${vpnState.activeServerName} ($activeIp)"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && linkProps?.isPrivateDnsActive == true ->
                "系统私人 DNS (DoT: ${linkProps.privateDnsServerName})"
            ChinaCityCatalog.isPrivateIpv4(activeIp) ->
                "路由器/光猫本地网关 DNS 转发 ($activeIp)"
            else ->
                "直连上游 DNS ($activeIp)"
        }

        val targets = linkedMapOf<String, Pair<String, Boolean>>() // ip -> (label, isActive)
        targets[activeIp] = Pair("当前生效 DNS", true)
        proxyReport.gatewayIp?.let { gw ->
            if (gw !in targets) targets[gw] = Pair("路由器默认网关 DNS", false)
        }
        if (proxyReport.isMainlandChina) {
            if ("223.5.5.5" !in targets) targets["223.5.5.5"] = Pair("阿里公共 DNS", false)
            if ("119.29.29.29" !in targets) targets["119.29.29.29"] = Pair("腾讯 DNSPod", false)
            if ("114.114.114.114" !in targets) targets["114.114.114.114"] = Pair("114 公共 DNS", false)
        } else {
            if ("1.1.1.1" !in targets) targets["1.1.1.1"] = Pair("Cloudflare DNS", false)
            if ("8.8.8.8" !in targets) targets["8.8.8.8"] = Pair("Google DNS", false)
        }

        val baseDomain = if (proxyReport.isMainlandChina) "taobao.com" else "cloudflare.com"
        val entries = mutableListOf<UncachedDnsEntry>()
        for ((ip, meta) in targets) {
            // Run 2 uncached queries and average to avoid single-packet noise
            val r1 = dnsProbeEngine.probeUncachedUdp(ip, baseDomain, 2200)
            val r2 = dnsProbeEngine.probeUncachedUdp(ip, baseDomain, 2200)
            val validLatencies = listOfNotNull(r1.latencyMs, r2.latencyMs)
            val avg = if (validLatencies.isNotEmpty()) validLatencies.average().roundToInt() else null
            entries.add(
                UncachedDnsEntry(
                    label = meta.first,
                    serverIp = ip,
                    uncachedLatencyMs = avg,
                    resolvedSample = r1.resolvedIp.ifBlank { r2.resolvedIp },
                    isFakeIp = r1.isFakeIp || r2.isFakeIp,
                    isCurrentActive = meta.second
                )
            )
        }

        val publicEntries = entries.filter { !ChinaCityCatalog.isPrivateIpv4(it.serverIp) && it.uncachedLatencyMs != null }
        val fastest = publicEntries.minByOrNull { it.uncachedLatencyMs ?: Int.MAX_VALUE }
        val activeEntry = entries.firstOrNull { it.isCurrentActive }
        val chainBloat = (activeEntry?.uncachedLatencyMs ?: 0) > 75 &&
            fastest?.uncachedLatencyMs != null &&
            (activeEntry?.uncachedLatencyMs ?: 0) > (fastest.uncachedLatencyMs * 2.2)

        return DnsBenchmarkReport(
            activeDnsModeDescription = modeDesc,
            activeDnsIp = activeIp,
            hasChainBloatSuspected = chainBloat,
            entries = entries,
            fastestPublicIp = fastest?.serverIp,
            fastestPublicLabel = fastest?.label,
            fastestPublicMs = fastest?.uncachedLatencyMs
        )
    }

    private suspend fun runThroughputAndBufferbloat(
        proxyReport: ProxyEnvironmentReport,
        wifiRfReport: WifiRfReport,
        idleReport: IdleStabilityReport,
        onSubStep: (String, Float) -> Unit
    ): ThroughputBufferbloatReport = coroutineScope {
        val pingTargetIp = idleReport.primaryPublicPing?.targetIp
            ?: if (proxyReport.isMainlandChina) "223.5.5.5" else "1.1.1.1"
        val idleRtt = idleReport.primaryPublicPing?.avgMs

        // Select high-speed download endpoints (China CDN vs Cloudflare global)
        val dlUrls = if (proxyReport.isMainlandChina) {
            listOf(
                "https://speed.cloudflare.com/__down?bytes=25000000",
                "https://dldir1.qq.com/weixin/Windows/WeChatSetup.exe"
            )
        } else {
            listOf(
                "https://speed.cloudflare.com/__down?bytes=25000000"
            )
        }

        val endpointLabel = if (proxyReport.isMainlandChina) "CDN 多线程测速 + 纯 IP 满载探测" else "Cloudflare Speed Edge"

        // --- Download Saturation + Simultaneous Loaded Ping ---
        onSubStep("下行吞吐测速中 (同步采样满载延迟)...", 0.80f)
        val dlLoadedSamples = mutableListOf<Float>()
        val dlRunning = AtomicBoolean(true)
        val dlPingJob = async(Dispatchers.IO) {
            while (dlRunning.get() && isActive) {
                val rtt = singleIcmpOrTcpSample(pingTargetIp)
                if (rtt != null) {
                    synchronized(dlLoadedSamples) { dlLoadedSamples.add(rtt) }
                }
                delay(220)
            }
        }
        val downloadMbps = measureDownloadMbps(dlUrls, durationMs = 4500L)
        dlRunning.set(false)
        dlPingJob.await()

        // Cool-down briefly before upload phase
        delay(400)

        // --- Upload Saturation + Simultaneous Loaded Ping ---
        onSubStep("上行吞吐测速中 (同步采样满载缓冲膨胀)...", 0.90f)
        val ulLoadedSamples = mutableListOf<Float>()
        val ulRunning = AtomicBoolean(true)
        val ulPingJob = async(Dispatchers.IO) {
            while (ulRunning.get() && isActive) {
                val rtt = singleIcmpOrTcpSample(pingTargetIp)
                if (rtt != null) {
                    synchronized(ulLoadedSamples) { ulLoadedSamples.add(rtt) }
                }
                delay(220)
            }
        }
        val uploadMbps = measureUploadMbps(durationMs = 3800L)
        ulRunning.set(false)
        ulPingJob.await()

        val loadedDlRtt = if (dlLoadedSamples.isNotEmpty()) dlLoadedSamples.average().toFloat() else null
        val loadedUlRtt = if (ulLoadedSamples.isNotEmpty()) ulLoadedSamples.average().toFloat() else null

        val dlDelta = if (idleRtt != null && loadedDlRtt != null) (loadedDlRtt - idleRtt).coerceAtLeast(0f) else null
        val ulDelta = if (idleRtt != null && loadedUlRtt != null) (loadedUlRtt - idleRtt).coerceAtLeast(0f) else null
        val worstDelta = listOfNotNull(dlDelta, ulDelta).maxOrNull()

        val grade = DiagnosticAnalyzer.gradeBufferbloat(worstDelta)
        val worstLoadedRtt = listOfNotNull(loadedDlRtt, loadedUlRtt).maxOrNull()
        val rpm = if (worstLoadedRtt != null && worstLoadedRtt > 0f) {
            (60_000f / worstLoadedRtt).roundToInt()
        } else null

        val attribution = when {
            proxyReport.proxyMode == ProxyMode.DOUBLE_PROXY ->
                "双重代理套娃导致吞吐明显折损，请优先消除套娃后再评估物理带宽"
            wifiRfReport.isWifiConnected && wifiRfReport.txLinkSpeedMbps in 1..150 && downloadMbps < wifiRfReport.txLinkSpeedMbps * 0.7f ->
                "瓶颈位于本地 Wi-Fi 无线协商速率 (${wifiRfReport.txLinkSpeedMbps} Mbps / ${wifiRfReport.bandLabel})，远低于宽带上限"
            proxyReport.proxyMode == ProxyMode.SOFT_ROUTER_TRANSPARENT && (worstDelta ?: 0f) > 80f ->
                "满载时延迟陡增，若宽带带宽充足，需重点排查软路由 CPU 软中断/加解密满载瓶颈或队列缓冲膨胀"
            proxyReport.proxyMode == ProxyMode.LOCAL_TUN && downloadMbps > 0f ->
                "当前处于本机 TUN 模式，吞吐受限于代理节点带宽与本地加解密性能"
            (worstDelta ?: 0f) > 100f ->
                "上/下行满载引发明显缓冲膨胀 (Bufferbloat)，宽带队列积压导致互动体验卡顿"
            else ->
                "吞吐与满载响应表现均衡，未见明显带宽异常受限"
        }

        ThroughputBufferbloatReport(
            downloadMbps = downloadMbps,
            uploadMbps = uploadMbps,
            idleRttMs = idleRtt,
            loadedDownloadRttMs = loadedDlRtt,
            loadedUploadRttMs = loadedUlRtt,
            downloadBloatDeltaMs = dlDelta,
            uploadBloatDeltaMs = ulDelta,
            responsivenessRpm = rpm,
            grade = grade,
            testEndpointLabel = endpointLabel,
            bottleneckAttribution = attribution,
            ecnNote = "Android 移动端内核默认未开放用户态 ECN/L4S 探测，已通过满载 RTT 增量与 RPM 精确评估队列延迟"
        )
    }

    private suspend fun measureDownloadMbps(urls: List<String>, durationMs: Long): Float = coroutineScope {
        val totalBytes = java.util.concurrent.atomic.AtomicLong(0L)
        val startNs = System.nanoTime()
        val deadlineMs = System.currentTimeMillis() + durationMs

        // Try 2 parallel HTTP streams for accurate saturation
        val targetUrl = urls.firstOrNull { url ->
            runCatching {
                val headReq = Request.Builder().url(url).head().build()
                speedClient.newCall(headReq).execute().use { it.isSuccessful || it.code in 200..399 }
            }.getOrDefault(false)
        } ?: urls.first()

        val jobs = List(2) {
            async(Dispatchers.IO) {
                val buf = ByteArray(32 * 1024)
                while (System.currentTimeMillis() < deadlineMs && isActive) {
                    runCatching {
                        val req = Request.Builder()
                            .url(targetUrl)
                            .header("Cache-Control", "no-store")
                            .build()
                        speedClient.newCall(req).execute().use { resp ->
                            val stream = resp.body?.byteStream() ?: return@use
                            while (System.currentTimeMillis() < deadlineMs && isActive) {
                                val read = stream.read(buf)
                                if (read <= 0) break
                                totalBytes.addAndGet(read.toLong())
                            }
                        }
                    }
                }
            }
        }
        jobs.forEach { it.await() }
        val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.5)
        ((totalBytes.get() * 8.0) / (elapsedSec * 1_000_000.0)).toFloat().coerceAtLeast(0f)
    }

    private suspend fun measureUploadMbps(durationMs: Long): Float = coroutineScope {
        val totalBytes = java.util.concurrent.atomic.AtomicLong(0L)
        val startNs = System.nanoTime()
        val deadlineMs = System.currentTimeMillis() + durationMs
        val chunkPayload = ByteArray(512 * 1024) { 0x5A } // 512 KB upload chunk
        val octetsType = "application/octet-stream".toMediaType()
        val uploadUrl = "https://speed.cloudflare.com/__up"

        val jobs = List(2) {
            async(Dispatchers.IO) {
                while (System.currentTimeMillis() < deadlineMs && isActive) {
                    runCatching {
                        val req = Request.Builder()
                            .url(uploadUrl)
                            .post(chunkPayload.toRequestBody(octetsType))
                            .build()
                        speedClient.newCall(req).execute().use { resp ->
                            if (resp.isSuccessful || resp.code in 200..499) {
                                totalBytes.addAndGet(chunkPayload.size.toLong())
                            }
                        }
                    }.onFailure {
                        delay(250)
                    }
                }
            }
        }
        jobs.forEach { it.await() }
        val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.5)
        ((totalBytes.get() * 8.0) / (elapsedSec * 1_000_000.0)).toFloat().coerceAtLeast(0f)
    }

    private fun runIcmpOrTcpPing(
        label: String,
        targetIp: String,
        count: Int,
        isIpv6: Boolean
    ): PingStats {
        // Primary: native Android /system/bin/ping (or ping6)
        val icmp = executeSystemPing(label, targetIp, count, isIpv6)
        if (icmp != null && icmp.received > 0) return icmp

        // Fallback: TCP connect timing (for networks blocking ICMP echo)
        val samples = mutableListOf<Float>()
        val fallbackCount = count.coerceAtMost(15)
        val fallbackPort = if (ChinaCityCatalog.isPrivateIpv4(targetIp)) 80 else 53
        repeat(fallbackCount) {
            val s = measureTcpSample(targetIp, fallbackPort, 1000)
            if (s != null) samples.add(s)
        }
        val received = samples.size
        val loss = ((fallbackCount - received) * 100f / fallbackCount)
        return PingStats(
            targetLabel = label,
            targetIp = targetIp,
            sent = fallbackCount,
            received = received,
            lossPercent = loss,
            minMs = samples.minOrNull(),
            avgMs = if (samples.isNotEmpty()) samples.average().toFloat() else null,
            maxMs = samples.maxOrNull(),
            jitterMs = computeSampleJitter(samples),
            isIpv6 = isIpv6,
            methodUsed = "TCP-Fallback"
        )
    }

    private fun executeSystemPing(
        label: String,
        targetIp: String,
        count: Int,
        isIpv6: Boolean
    ): PingStats? {
        return runCatching {
            val bin = if (isIpv6) "/system/bin/ping6" else "/system/bin/ping"
            val cmd = listOf(bin, "-n", "-c", count.toString(), "-i", "0.2", "-W", "1", targetIp)
            val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
            val output = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }
            proc.waitFor(15, TimeUnit.SECONDS)

            val times = Regex("time=([0-9]+(?:\\.[0-9]+)?)\\s*ms")
                .findAll(output)
                .mapNotNull { it.groupValues[1].toFloatOrNull() }
                .toList()

            val summaryMatch = Regex("(\\d+)\\s+packets transmitted,\\s+(\\d+)\\s+(?:packets\\s+)?received")
                .find(output)
            val sent = summaryMatch?.groupValues?.get(1)?.toIntOrNull() ?: count
            val received = summaryMatch?.groupValues?.get(2)?.toIntOrNull() ?: times.size

            val rttMatch = Regex("min/avg/max/(?:mdev|stddev)\\s*=\\s*([0-9.]+)/([0-9.]+)/([0-9.]+)/([0-9.]+)")
                .find(output)
            val minMs = rttMatch?.groupValues?.get(1)?.toFloatOrNull() ?: times.minOrNull()
            val avgMs = rttMatch?.groupValues?.get(2)?.toFloatOrNull() ?: times.takeIf { it.isNotEmpty() }?.average()?.toFloat()
            val maxMs = rttMatch?.groupValues?.get(3)?.toFloatOrNull() ?: times.maxOrNull()
            val mdevMs = rttMatch?.groupValues?.get(4)?.toFloatOrNull() ?: computeSampleJitter(times)

            val loss = if (sent > 0) ((sent - received).coerceAtLeast(0) * 100f / sent) else 100f
            PingStats(
                targetLabel = label,
                targetIp = targetIp,
                sent = sent,
                received = received,
                lossPercent = loss,
                minMs = minMs,
                avgMs = avgMs,
                maxMs = maxMs,
                jitterMs = mdevMs,
                isIpv6 = isIpv6,
                methodUsed = "ICMP"
            )
        }.getOrNull()
    }

    private fun runFirst5HopTraceroute(targetIp: String): List<TracerouteHop> {
        val hops = mutableListOf<TracerouteHop>()
        for (ttl in 1..5) {
            val hop = probeSingleTtlHop(targetIp, ttl)
            hops.add(hop)
            if (hop.ip == targetIp) break
        }
        return hops
    }

    private fun probeSingleTtlHop(targetIp: String, ttl: Int): TracerouteHop {
        return runCatching {
            val startNs = System.nanoTime()
            val proc = ProcessBuilder("/system/bin/ping", "-n", "-c", "1", "-t", ttl.toString(), "-W", "1", targetIp)
                .redirectErrorStream(true)
                .start()
            val output = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }
            proc.waitFor(3, TimeUnit.SECONDS)
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0).toFloat()

            val fromRegex = Regex("[Ff]rom\\s+([0-9]{1,3}(?:\\.[0-9]{1,3}){3})")
            val foundIp = fromRegex.find(output)?.groupValues?.get(1)
            val rttFromPing = Regex("time=([0-9]+(?:\\.[0-9]+)?)\\s*ms").find(output)?.groupValues?.get(1)?.toFloatOrNull()

            if (foundIp.isNullOrBlank()) {
                TracerouteHop(ttl, "*", null, "节点禁 Ping / 超时", false)
            } else {
                val isPrivate = ChinaCityCatalog.isPrivateIpv4(foundIp)
                val isCgnat = isCgnatIp(foundIp)
                val cls = when {
                    foundIp == targetIp -> "目标公网节点"
                    ttl == 1 && isPrivate -> "本地路由器 / 软路由网关"
                    ttl == 2 && isPrivate -> "上游路由 / 光猫路由层 (疑似双重 NAT)"
                    isPrivate -> "局域网内网转发跳"
                    isCgnat -> "运营商城域网 CGNAT (100.64.x.x)"
                    else -> "运营商骨干 / 接入节点 (ISP)"
                }
                TracerouteHop(
                    ttl = ttl,
                    ip = foundIp,
                    rttMs = rttFromPing ?: elapsedMs.coerceAtMost(999f),
                    classification = cls,
                    isPrivateLan = isPrivate
                )
            }
        }.getOrElse {
            TracerouteHop(ttl, "*", null, "追踪受限", false)
        }
    }

    private fun singleIcmpOrTcpSample(targetIp: String): Float? {
        val icmp = runCatching {
            val proc = ProcessBuilder("/system/bin/ping", "-n", "-c", "1", "-W", "1", targetIp)
                .redirectErrorStream(true)
                .start()
            val out = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }
            proc.waitFor(2, TimeUnit.SECONDS)
            Regex("time=([0-9]+(?:\\.[0-9]+)?)\\s*ms").find(out)?.groupValues?.get(1)?.toFloatOrNull()
        }.getOrNull()
        return icmp ?: measureTcpSample(targetIp, 53, 1200)
    }

    private fun measureTcpSample(ip: String, port: Int, timeoutMs: Int): Float? {
        val sock = Socket()
        return try {
            val start = System.nanoTime()
            sock.connect(InetSocketAddress(ip, port), timeoutMs)
            ((System.nanoTime() - start) / 1_000_000.0).toFloat()
        } catch (_: Exception) {
            null
        } finally {
            runCatching { sock.close() }
        }
    }

    private fun computeSampleJitter(samples: List<Float>): Float? {
        if (samples.size < 2) return 0f
        var diffSum = 0f
        for (i in 1 until samples.size) {
            diffSum += abs(samples[i] - samples[i - 1])
        }
        return diffSum / (samples.size - 1)
    }

    private data class InterfaceCounters(val rxErr: Long, val rxDrop: Long, val txErr: Long, val txDrop: Long)

    private fun readInterfaceCounters(ifaceName: String): InterfaceCounters {
        return runCatching {
            val lines = File("/proc/net/dev").readLines()
            val line = lines.firstOrNull { it.trim().startsWith("$ifaceName:") } ?: return InterfaceCounters(0, 0, 0, 0)
            val cols = line.substringAfter(":").trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }
            if (cols.size >= 12) {
                // Format: rx_bytes(0), rx_pkts(1), rx_errs(2), rx_drop(3), ..., tx_bytes(8), tx_pkts(9), tx_errs(10), tx_drop(11)
                InterfaceCounters(cols[2], cols[3], cols[10], cols[11])
            } else {
                InterfaceCounters(0, 0, 0, 0)
            }
        }.getOrDefault(InterfaceCounters(0, 0, 0, 0))
    }

    companion object {
        fun frequencyToChannel(freqMhz: Int): Int {
            return when {
                freqMhz == 2484 -> 14
                freqMhz in 2412..2472 -> (freqMhz - 2407) / 5
                freqMhz in 5170..5885 -> (freqMhz - 5000) / 5
                freqMhz in 5955..7115 -> (freqMhz - 5950) / 5
                else -> 0
            }
        }

        fun isCgnatIp(ip: String): Boolean {
            val parts = ip.split(".")
            if (parts.size != 4) return false
            val o1 = parts[0].toIntOrNull() ?: return false
            val o2 = parts[1].toIntOrNull() ?: return false
            return o1 == 100 && o2 in 64..127
        }
    }
}

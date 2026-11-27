package com.netpulse.app.diagnostics

enum class ProxyMode(val title: String, val shortLabel: String, val isAlert: Boolean = false) {
    NO_PROXY("无代理（物理直连）", "直连", false),
    LOCAL_TUN("本机虚拟网卡（TUN / VPN）", "本机 TUN", false),
    SOFT_ROUTER_TRANSPARENT("软路由 / 旁路由透明代理", "透明代理", false),
    DOUBLE_PROXY("双重代理冲突（套娃预警）", "双重代理 ⚠", true)
}

enum class DiagnosticStage(val stepIndex: Int, val title: String, val subtitle: String) {
    IDLE(0, "准备就绪", "按严格顺序执行 4 阶段深度诊断"),
    STAGE_0_PROXY(1, "前置 · 代理与环境识别", "检测虚拟网卡、Fake-IP、软路由透明代理与套娃风险"),
    STAGE_1_WIFI_RF(2, "阶段 1 · Wi-Fi 链路与射频扫描", "物理层协商速率、频宽、SNR 与周边信道拥堵分析"),
    STAGE_2_IDLE_PING(3, "阶段 2 · 空闲逐跳延迟与路由追踪", "30 包网关/公网纯 IP Ping、前 5 跳追踪与后台流量检查"),
    STAGE_3_DNS_BENCH(4, "阶段 3 · 未缓存 DNS 解析对比", "识别 DNS 分流链路，对比网关/当前/公共 DNS 未缓存延迟"),
    STAGE_4_LOAD_BLOAT(5, "阶段 4 · 满载吞吐量与缓冲膨胀", "上下行吞吐测速 + 满载延迟 (Bufferbloat / RPM)"),
    COMPLETED(6, "诊断完成", "已生成物理层与代理层分离报告及优化方案")
}

enum class BufferbloatGrade(val grade: String, val summary: String) {
    A_PLUS("A+", "几乎无缓冲膨胀，游戏/语音极稳"),
    A("A", "低缓冲膨胀，满载响应流畅"),
    B("B", "轻度缓冲膨胀，下载时延迟略有上升"),
    C("C", "中度缓冲膨胀，建议路由器开启 QoS/SQM"),
    D("D", "明显缓冲膨胀，满载易卡顿跳 Ping"),
    F("F", "严重缓冲膨胀，急需开启 SQM (CAKE/fq_codel)"),
    UNKNOWN("--", "测速未完成")
}

enum class BottleneckDomain(val label: String) {
    PROXY_LAYER("代理 / 软路由层"),
    WIFI_RF("物理 Wi-Fi / 射频"),
    DNS_LAYER("DNS 解析链路"),
    BROADBAND_ACCESS("宽带接入 / 光猫 / 缓冲膨胀"),
    LOCAL_DEVICE("本地后台干扰")
}

enum class SeverityLevel(val label: String, val weight: Int) {
    CRITICAL("严重瓶颈", 3),
    MODERATE("中度影响", 2),
    MINOR("轻度优化项", 1)
}

enum class NetworkTopologyOption(val label: String, val description: String) {
    SINGLE_ROUTER("单路由器", "光猫 -> 主路由器 (Wi-Fi)"),
    SOFT_ROUTER_AP("软路由 + AP", "光猫桥接 -> OpenWrt/爱快软路由 -> 无线 AP"),
    SIDE_ROUTER("旁路由 + 主路由", "主路由负责拨号/Wi-Fi，旁路由负责代理/DNS"),
    MESH_SYSTEM("Mesh 多节点", "主路由 + 多个无线/有线回程 Mesh 子节点")
}

enum class RouterBrandOption(val label: String) {
    OPENWRT("OpenWrt / iStoreOS"),
    ASUS_MERLIN("华硕 / 梅林固件"),
    XIAOMI("小米 / 红米路由"),
    TPLINK("TP-Link"),
    HUAWEI("华为路由"),
    IKUAI_OPENWRT("爱快 + OpenWrt"),
    OTHER("通用路由器")
}

data class ProxyEnvironmentReport(
    val osInfo: String,
    val isMainlandChina: Boolean,
    val regionLabel: String,
    val proxyMode: ProxyMode,
    val hasExternalLocalVpn: Boolean,
    val isNetPulseDnsTunnelActive: Boolean,
    val detectedTunInterfaces: List<String>,
    val systemHttpProxy: String?,
    val fakeIpDetected: Boolean,
    val fakeIpSampleDomain: String?,
    val fakeIpSampleAddress: String?,
    val domesticExitIp: String?,
    val domesticExitLocation: String?,
    val overseasExitIp: String?,
    val overseasExitLocation: String?,
    val splitRoutingDetected: Boolean,
    val softRouterSuspected: Boolean,
    val gatewayIp: String?,
    val hasIpv6: Boolean,
    val warningBanner: String?,
    val evidenceNotes: List<String>
)

data class ChannelCongestionInfo(
    val channel: Int,
    val bandMhz: Int, // 2400 or 5000
    val apCount: Int,
    val strongestRssiDbm: Int,
    val isDfs: Boolean = false,
    val isCurrent: Boolean = false
)

data class WifiRfReport(
    val isWifiConnected: Boolean,
    val ssid: String,
    val bssid: String,
    val wifiStandardLabel: String, // Wi-Fi 4/5/6/7
    val bandLabel: String,         // 2.4 GHz / 5 GHz / 6 GHz
    val frequencyMhz: Int,
    val channel: Int,
    val channelWidthMhz: Int,
    val isCurrentChannelDfs: Boolean,
    val rssiDbm: Int,
    val estimatedSnrDb: Int,
    val txLinkSpeedMbps: Int,
    val rxLinkSpeedMbps: Int,
    val interfaceName: String,
    val rxErrors: Long,
    val rxDrops: Long,
    val txErrors: Long,
    val txDrops: Long,
    val scanPermissionGranted: Boolean,
    val totalNearbyAps: Int,
    val channelCongestion24G: List<ChannelCongestionInfo>,
    val channelCongestion5G: List<ChannelCongestionInfo>,
    val recommended24GChannel: Int,
    val recommended5GChannel: Int,
    val china6GHzNote: String = "注：中国大陆默认未开放 6 GHz Wi-Fi 频段，优先优化 5 GHz 非 DFS 信道"
)

data class PingStats(
    val targetLabel: String,
    val targetIp: String,
    val sent: Int,
    val received: Int,
    val lossPercent: Float,
    val minMs: Float?,
    val avgMs: Float?,
    val maxMs: Float?,
    val jitterMs: Float?,
    val isIpv6: Boolean = false,
    val methodUsed: String = "ICMP"
)

data class TracerouteHop(
    val ttl: Int,
    val ip: String,
    val rttMs: Float?,
    val classification: String, // 本地网关 / 软路由或光猫(双重NAT) / 运营商CGNAT / 运营商骨干 / 超时
    val isPrivateLan: Boolean = false
)

data class IdleStabilityReport(
    val gatewayPing: PingStats?,
    val primaryPublicPing: PingStats?,
    val secondaryPublicPing: PingStats?,
    val ipv6PublicPing: PingStats?,
    val tracerouteHops: List<TracerouteHop>,
    val doubleNatDetected: Boolean,
    val softRouterHopDetected: Boolean,
    val idleBackgroundKbps: Float,
    val backgroundTrafficWarning: Boolean,
    val wifiRoamingEventsCount: Int,
    val usedPureIpDueToFakeIp: Boolean
)

data class UncachedDnsEntry(
    val label: String,
    val serverIp: String,
    val uncachedLatencyMs: Int?,
    val resolvedSample: String,
    val isFakeIp: Boolean,
    val isCurrentActive: Boolean = false
)

data class DnsBenchmarkReport(
    val activeDnsModeDescription: String,
    val activeDnsIp: String,
    val hasChainBloatSuspected: Boolean,
    val entries: List<UncachedDnsEntry>,
    val fastestPublicIp: String?,
    val fastestPublicLabel: String?,
    val fastestPublicMs: Int?
)

data class ThroughputBufferbloatReport(
    val downloadMbps: Float,
    val uploadMbps: Float,
    val idleRttMs: Float?,
    val loadedDownloadRttMs: Float?,
    val loadedUploadRttMs: Float?,
    val downloadBloatDeltaMs: Float?,
    val uploadBloatDeltaMs: Float?,
    val responsivenessRpm: Int?,
    val grade: BufferbloatGrade,
    val testEndpointLabel: String,
    val bottleneckAttribution: String,
    val ecnNote: String
)

data class RankedBottleneck(
    val rank: Int,
    val title: String,
    val domain: BottleneckDomain,
    val severity: SeverityLevel,
    val impactSummary: String,
    val measuredEvidence: String
)

data class OptimizationActionSection(
    val categoryTitle: String,
    val subtitle: String,
    val domain: BottleneckDomain,
    val actions: List<String>,
    val highlightAlert: Boolean = false
)

data class FullDiagnosticReport(
    val reportId: String,
    val timestampMs: Long,
    val proxyReport: ProxyEnvironmentReport,
    val wifiRfReport: WifiRfReport,
    val idleStabilityReport: IdleStabilityReport,
    val dnsBenchmarkReport: DnsBenchmarkReport,
    val throughputReport: ThroughputBufferbloatReport,
    val bottlenecks: List<RankedBottleneck>,
    val stratifiedPlan: List<OptimizationActionSection>
)

data class BaselineSnapshot(
    val timestampMs: Long,
    val proxyMode: ProxyMode,
    val primaryTargetIp: String,
    val wifiStandard: String,
    val wifiChannel: Int,
    val wifiWidthMhz: Int,
    val rssiDbm: Int,
    val txLinkSpeedMbps: Int,
    val gatewayAvgMs: Float?,
    val gatewayLossPercent: Float,
    val publicAvgMs: Float?,
    val publicJitterMs: Float?,
    val publicLossPercent: Float,
    val activeDnsUncachedMs: Int?,
    val downloadMbps: Float,
    val uploadMbps: Float,
    val loadedRttMs: Float?,
    val bufferbloatGrade: BufferbloatGrade,
    val responsivenessRpm: Int?
)

data class ComparisonMetricRow(
    val metricName: String,
    val beforeValue: String,
    val afterValue: String,
    val deltaLabel: String,
    val improved: Boolean? // true = better, false = worse, null = neutral
)

data class BaselineComparisonResult(
    val before: BaselineSnapshot,
    val after: BaselineSnapshot,
    val proxyModeMatched: Boolean,
    val targetIpMatched: Boolean,
    val warningNote: String?,
    val rows: List<ComparisonMetricRow>
)

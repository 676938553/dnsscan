import Foundation

enum ProxyMode: String, Codable {
    case noProxy
    case localTun
    case softRouterTransparent
    case doubleProxy

    var title: String {
        switch self {
        case .noProxy: return "无代理（物理直连）"
        case .localTun: return "本机虚拟网卡（TUN / VPN）"
        case .softRouterTransparent: return "软路由 / 旁路由透明代理"
        case .doubleProxy: return "双重代理冲突（套娃预警）"
        }
    }

    var shortLabel: String {
        switch self {
        case .noProxy: return "直连"
        case .localTun: return "本机 TUN"
        case .softRouterTransparent: return "透明代理"
        case .doubleProxy: return "双重代理 ⚠"
        }
    }

    var isAlert: Bool { self == .doubleProxy }
}

enum DiagnosticStage: Int, Sendable {
    case idle = 0
    case stage0Proxy = 1
    case stage1LinkRf = 2
    case stage2IdlePing = 3
    case stage3DnsBench = 4
    case stage4LoadBloat = 5
    case completed = 6

    var title: String {
        switch self {
        case .idle: return "准备就绪"
        case .stage0Proxy: return "前置 · 代理与套娃识别"
        case .stage1LinkRf: return "阶段 1 · 无线链路与接口检查"
        case .stage2IdlePing: return "阶段 2 · 空闲逐跳延迟与路由追踪"
        case .stage3DnsBench: return "阶段 3 · 未缓存 DNS 解析对比"
        case .stage4LoadBloat: return "阶段 4 · 满载吞吐量与缓冲膨胀"
        case .completed: return "诊断完成"
        }
    }
}

enum BufferbloatGrade: String, Codable {
    case aPlus = "A+"
    case a = "A"
    case b = "B"
    case c = "C"
    case d = "D"
    case f = "F"
    case unknown = "--"

    var rankOrder: Int {
        switch self {
        case .aPlus: return 0
        case .a: return 1
        case .b: return 2
        case .c: return 3
        case .d: return 4
        case .f: return 5
        case .unknown: return 9
        }
    }
}

enum BottleneckDomain: String {
    case proxyLayer = "代理 / 软路由层"
    case wifiRf = "物理 Wi-Fi / 射频"
    case dnsLayer = "DNS 解析链路"
    case broadbandAccess = "宽带接入 / 光猫 / 缓冲膨胀"
    case localDevice = "本地后台干扰"
}

enum SeverityLevel: String {
    case critical = "严重瓶颈"
    case moderate = "中度影响"
    case minor = "轻度优化项"

    var weight: Int {
        switch self {
        case .critical: return 3
        case .moderate: return 2
        case .minor: return 1
        }
    }
}

enum NetworkTopologyOption: String, CaseIterable, Identifiable {
    case singleRouter = "单路由器"
    case softRouterAp = "软路由 + AP"
    case sideRouter = "旁路由 + 主路由"
    case meshSystem = "Mesh 多节点"
    var id: String { rawValue }
}

enum RouterBrandOption: String, CaseIterable, Identifiable {
    case openwrt = "OpenWrt / iStoreOS"
    case asusMerlin = "华硕 / 梅林固件"
    case xiaomi = "小米 / 红米路由"
    case tplink = "TP-Link"
    case huawei = "华为路由"
    case ikuaiOpenwrt = "爱快 + OpenWrt"
    case other = "通用路由器"
    var id: String { rawValue }
}

struct DiagnosticProgressUpdate: Sendable {
    let stage: DiagnosticStage
    let detail: String
    let fraction: Double
}

struct ProxyEnvironmentReport {
    let osInfo: String
    let isMainlandChina: Bool
    let regionLabel: String
    let proxyMode: ProxyMode
    let detectedTunInterfaces: [String]
    let systemHttpProxy: String?
    let fakeIpDetected: Bool
    let fakeIpSampleDomain: String?
    let fakeIpSampleAddress: String?
    let domesticExitIp: String?
    let domesticExitLocation: String?
    let overseasExitIp: String?
    let overseasExitLocation: String?
    let splitRoutingDetected: Bool
    let softRouterSuspected: Bool
    let gatewayIp: String?
    let hasIpv6: Bool
    let warningBanner: String?
    let evidenceNotes: [String]
}

struct WifiLinkReport {
    let isWifiConnected: Bool
    let transportLabel: String
    let interfaceName: String
    let localIpv4: String
    let localIpv6: String
    let isExpensive: Bool
    let isConstrained: Bool
    let iosSandboxNote: String
    let china6GHzNote: String
}

struct PingStats {
    let targetLabel: String
    let targetIp: String
    let sent: Int
    let received: Int
    let lossPercent: Double
    let minMs: Double?
    let avgMs: Double?
    let maxMs: Double?
    let jitterMs: Double?
    let methodUsed: String
}

struct TracerouteHop: Identifiable {
    var id: Int { ttl }
    let ttl: Int
    let ip: String
    let rttMs: Double?
    let classification: String
    let isPrivateLan: Bool
}

struct IdleStabilityReport {
    let gatewayPing: PingStats?
    let primaryPublicPing: PingStats?
    let secondaryPublicPing: PingStats?
    let tracerouteHops: [TracerouteHop]
    let doubleNatDetected: Bool
    let softRouterHopDetected: Bool
    let idleBackgroundKbps: Double
    let backgroundTrafficWarning: Bool
    let usedPureIpDueToFakeIp: Bool
}

struct UncachedDnsEntry: Identifiable {
    var id: String { "\(label)_\(serverIp)" }
    let label: String
    let serverIp: String
    let uncachedLatencyMs: Int?
    let resolvedSample: String
    let isFakeIp: Bool
    let isCurrentActive: Bool
}

struct DnsBenchmarkReport {
    let activeDnsModeDescription: String
    let activeDnsIp: String
    let hasChainBloatSuspected: Bool
    let entries: [UncachedDnsEntry]
    let fastestPublicIp: String?
    let fastestPublicLabel: String?
    let fastestPublicMs: Int?
}

struct ThroughputBufferbloatReport {
    let downloadMbps: Double
    let uploadMbps: Double
    let idleRttMs: Double?
    let loadedDownloadRttMs: Double?
    let loadedUploadRttMs: Double?
    let downloadBloatDeltaMs: Double?
    let uploadBloatDeltaMs: Double?
    let responsivenessRpm: Int?
    let grade: BufferbloatGrade
    let bottleneckAttribution: String
}

struct RankedBottleneck: Identifiable {
    var id: Int { rank }
    let rank: Int
    let title: String
    let domain: BottleneckDomain
    let severity: SeverityLevel
    let impactSummary: String
    let measuredEvidence: String
}

struct OptimizationActionSection: Identifiable {
    var id: String { categoryTitle }
    let categoryTitle: String
    let subtitle: String
    let domain: BottleneckDomain
    let actions: [String]
    let highlightAlert: Bool
}

struct FullDiagnosticReport: Identifiable {
    let id: String
    let timestamp: Date
    let proxyReport: ProxyEnvironmentReport
    let wifiLinkReport: WifiLinkReport
    let idleStabilityReport: IdleStabilityReport
    let dnsBenchmarkReport: DnsBenchmarkReport
    let throughputReport: ThroughputBufferbloatReport
    let bottlenecks: [RankedBottleneck]
    let stratifiedPlan: [OptimizationActionSection]
}

struct BaselineSnapshot: Codable {
    let timestamp: Date
    let proxyMode: ProxyMode
    let primaryTargetIp: String
    let gatewayAvgMs: Double?
    let gatewayLossPercent: Double
    let publicAvgMs: Double?
    let publicJitterMs: Double?
    let publicLossPercent: Double
    let activeDnsUncachedMs: Int?
    let downloadMbps: Double
    let uploadMbps: Double
    let loadedRttMs: Double?
    let bufferbloatGrade: BufferbloatGrade
    let responsivenessRpm: Int?
}

struct ComparisonMetricRow: Identifiable {
    var id: String { metricName }
    let metricName: String
    let beforeValue: String
    let afterValue: String
    let deltaLabel: String
    let improved: Bool?
}

struct BaselineComparisonResult {
    let before: BaselineSnapshot
    let after: BaselineSnapshot
    let proxyModeMatched: Bool
    let targetIpMatched: Bool
    let warningNote: String?
    let rows: [ComparisonMetricRow]
}

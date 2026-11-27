import Foundation

struct GeoPoint: Codable, Equatable, Hashable {
    let lon: Double
    let lat: Double
}

struct GeoBounds: Codable, Equatable {
    let minLon: Double
    let maxLon: Double
    let minLat: Double
    let maxLat: Double
}

struct ProvinceGeometry: Identifiable, Equatable {
    let id: String
    let name: String
    let shortName: String
    let center: GeoPoint
    let polygons: [[GeoPoint]]
}

struct CityNode: Identifiable, Equatable {
    var id: String { "\(provinceId)_\(name)" }
    let name: String
    let provinceId: String
    let provinceName: String
    let location: GeoPoint
    let tier: Int
    let aliases: [String]
}

struct ChinaMapData: Equatable {
    let bounds: GeoBounds
    let provinces: [ProvinceGeometry]
    let nineDashLine: [(GeoPoint, GeoPoint)]

    static func == (lhs: ChinaMapData, rhs: ChinaMapData) -> Bool {
        lhs.bounds == rhs.bounds && lhs.provinces.count == rhs.provinces.count
    }
}

enum ProbeQuality: String, Codable {
    case excellent = "极速"
    case good = "流畅"
    case fair = "偏慢"
    case poor = "拥堵"
    case offline = "超时"

    static func fromLatency(_ latencyMs: Int?, lossPercent: Double = 0) -> ProbeQuality {
        guard let ms = latencyMs, ms >= 0, lossPercent < 100 else { return .offline }
        if ms <= 30 && lossPercent <= 5 { return .excellent }
        if ms <= 65 && lossPercent <= 15 { return .good }
        if ms <= 140 && lossPercent <= 35 { return .fair }
        return .poor
    }
}

enum DnsProbeProtocol: String, CaseIterable, Identifiable, Codable {
    case auto = "AUTO"
    case udp = "UDP"
    case doh = "DOH"

    var id: String { rawValue }
    var displayName: String {
        switch self {
        case .auto: return "智能 (UDP+DoH)"
        case .udp: return "UDP :53"
        case .doh: return "DoH HTTPS"
        }
    }
}

enum NetworkTransportType: String, Codable {
    case wifi = "Wi-Fi"
    case cellular = "移动网络"
    case wired = "有线网络"
    case vpn = "VPN 通道"
    case unknown = "未知网络"
}

struct NetworkEnvironment: Equatable {
    var isConnected: Bool = false
    var transportType: NetworkTransportType = .unknown
    var interfaceName: String = ""
    var localIpv4: String = "--"
    var localIpv6: String = ""
    var gatewayIp: String = ""
    var publicIp: String = "检测中..."
    var isp: String = "识别运营商..."
    var country: String = "中国"
    var province: String = "上海"
    var provinceId: String = "SH"
    var city: String = "上海"
    var location: GeoPoint = GeoPoint(lon: 121.47, lat: 31.23)
    var systemDnsServers: [String] = []
    var activeDnsIp: String = ""
    var activeDnsName: String = "系统默认 DNS"
    var activeDnsCity: String = "本地网关"
    var activeDnsProvinceId: String = "SH"
    var activeDnsLocation: GeoPoint = GeoPoint(lon: 121.47, lat: 31.23)
    var detectedTunInterfaces: [String] = []
    var systemHttpProxy: String? = nil
    var lastUpdated: Date = Date()
    var isGeoResolved: Bool = false
}

struct DnsServerConfig: Identifiable, Codable, Equatable {
    let id: String
    let name: String
    let provider: String
    let primaryIp: String
    let secondaryIp: String
    let dohUrl: String
    let dotHost: String
    let city: String
    let provinceId: String
    let location: GeoPoint
    let tags: [String]
    let isCustom: Bool
    let isSystemDetected: Bool

    init(
        id: String,
        name: String,
        provider: String,
        primaryIp: String,
        secondaryIp: String = "",
        dohUrl: String = "",
        dotHost: String = "",
        city: String,
        provinceId: String,
        location: GeoPoint,
        tags: [String] = [],
        isCustom: Bool = false,
        isSystemDetected: Bool = false
    ) {
        self.id = id
        self.name = name
        self.provider = provider
        self.primaryIp = primaryIp
        self.secondaryIp = secondaryIp
        self.dohUrl = dohUrl
        self.dotHost = dotHost
        self.city = city
        self.provinceId = provinceId
        self.location = location
        self.tags = tags
        self.isCustom = isCustom
        self.isSystemDetected = isSystemDetected
    }
}

struct DnsProbeMetrics: Equatable {
    let serverId: String
    var latestLatencyMs: Int? = nil
    var avgLatencyMs: Int? = nil
    var minLatencyMs: Int? = nil
    var jitterMs: Int = 0
    var packetLossPercent: Double = 0
    var totalProbes: Int = 0
    var failedProbes: Int = 0
    var resolvedIpSample: String = ""
    var protocolUsed: String = "UDP"
    var historyMs: [Int] = []
    var score: Int = 0
    var quality: ProbeQuality = .offline
    var lastProbeTime: Date = Date()
}

struct ServiceTarget: Identifiable, Equatable {
    let id: String
    let name: String
    let shortName: String
    let category: String
    let host: String
    let probePath: String
    let useHttps: Bool
    let defaultCity: String
    let defaultProvinceId: String
    let defaultLocation: GeoPoint
    let accentHex: UInt32
}

struct ServiceProbeMetrics: Equatable {
    let serviceId: String
    var dnsResolveMs: Int? = nil
    var tcpConnectMs: Int? = nil
    var httpTtfbMs: Int? = nil
    var totalLatencyMs: Int? = nil
    var httpStatusCode: Int? = nil
    var resolvedIp: String = ""
    var edgeCity: String = ""
    var edgeProvinceId: String = ""
    var edgeLocation: GeoPoint? = nil
    var historyMs: [Int] = []
    var quality: ProbeQuality = .offline
    var errorReason: String? = nil
    var lastProbeTime: Date = Date()
}

enum RouteKind: Equatable {
    case activeDns
    case dns
    case service
}

struct MapRouteArc: Identifiable, Equatable {
    let id: String
    let label: String
    let fromCity: String
    let fromPoint: GeoPoint
    let toCity: String
    let toPoint: GeoPoint
    let toProvinceId: String
    let latencyMs: Int?
    let quality: ProbeQuality
    let isPrimary: Bool
    let isHighlighted: Bool
    let routeKind: RouteKind
}

struct OptimizationResult: Equatable {
    let recommendedServer: DnsServerConfig
    let recommendedScore: Int
    let recommendedLatencyMs: Int?
    let previousDnsName: String
    let previousLatencyMs: Int?
    let estimatedGainPercent: Int
    let summary: String
    let timestamp: Date = Date()
}

struct ActiveDnsProfileState: Equatable {
    var selectedServerId: String? = nil
    var selectedServerName: String = ""
    var selectedUpstreamIp: String = ""
    var selectedProtocolLabel: String = ""
    var isProfileGenerated: Bool = false
}

import Foundation
import Combine
import UIKit

enum DeckTab: String, CaseIterable, Identifiable {
    case overview = "总览路径"
    case dnsMatrix = "DNS 矩阵"
    case services = "应用探测"
    case diagnostics = "深度诊断"
    var id: String { rawValue }
}

enum MapCameraMode {
    case routeFocus
    case nationalView
}

@MainActor
final class NetPulseViewModel: ObservableObject {

    @Published var mapData: ChinaMapData?
    @Published var environment = NetworkEnvironment()
    @Published var activeProfile = ActiveDnsProfileState()
    @Published var dnsServers: [DnsServerConfig] = ChinaCityCatalog.defaultDnsServers
    @Published var dnsMetrics: [String: DnsProbeMetrics] = [:]
    @Published var serviceTargets: [ServiceTarget] = ChinaCityCatalog.defaultServiceTargets
    @Published var serviceMetrics: [String: ServiceProbeMetrics] = [:]

    @Published var activeTab: DeckTab = .overview
    @Published var highlightedArcId: String? = nil
    @Published var showDnsArcsOnMap: Bool = true
    @Published var showServiceArcsOnMap: Bool = true
    @Published var mapCameraMode: MapCameraMode = .routeFocus
    @Published var isMonitoringActive: Bool = true
    @Published var probeIntervalSeconds: Int = 5
    @Published var probeProtocol: DnsProbeProtocol = .auto

    @Published var isOptimizing: Bool = false
    @Published var lastOptimization: OptimizationResult? = nil
    @Published var pendingInstallServer: DnsServerConfig? = nil
    @Published var statusBannerMessage: String? = nil

    // Deep Wi-Fi & Home Network Diagnostics
    @Published var isDiagnosticRunning: Bool = false
    @Published var diagnosticProgress = DiagnosticProgressUpdate(
        stage: .idle,
        detail: "严格顺序：代理套娃识别 -> 无线链路 -> 空闲逐跳 -> DNS -> 满载缓冲膨胀",
        fraction: 0
    )
    @Published var latestDiagnosticReport: FullDiagnosticReport? = nil
    @Published var savedBaseline: BaselineSnapshot? = nil
    @Published var baselineComparison: BaselineComparisonResult? = nil
    @Published var selectedTopology: NetworkTopologyOption = .singleRouter
    @Published var selectedRouterBrand: RouterBrandOption = .xiaomi

    private let envDetector = NetworkEnvironmentDetector()
    private let dnsEngine = DnsProbeEngine()
    private lazy var serviceEngine = ServiceProbeEngine(envDetector: envDetector, dnsEngine: dnsEngine)
    private lazy var optimizer = NetworkOptimizer(dnsEngine: dnsEngine)
    private lazy var diagnosticEngine = HomeNetworkDiagnosticEngine(envDetector: envDetector, dnsEngine: dnsEngine)
    private let profileServer = DnsProfileServer()

    private var monitorTask: Task<Void, Never>?
    private var diagnosticTask: Task<Void, Never>?

    private let customDnsKey = "netpulse_ios_custom_dns_v1"

    init() {
        self.mapData = ChinaMapRepository.shared.loadMapData()
        self.dnsServers = ChinaCityCatalog.defaultDnsServers + loadCustomDns()
        self.savedBaseline = DiagnosticAnalyzer.loadBaseline()

        envDetector.onPathChanged = { [weak self] in
            Task { @MainActor [weak self] in
                await self?.refreshEnvironment(forceGeo: true)
            }
        }

        Task {
            await refreshEnvironment(forceGeo: true)
            startContinuousMonitoring()
        }
    }

    func buildMapArcs() -> [MapRouteArc] {
        var arcs: [MapRouteArc] = []
        let originPt = environment.location
        let originCity = environment.city

        let activeDnsSrv = dnsServers.first {
            (activeProfile.isProfileGenerated && $0.id == activeProfile.selectedServerId) ||
            (!activeProfile.isProfileGenerated && $0.primaryIp == environment.activeDnsIp)
        }
        let activeMetrics = activeDnsSrv.flatMap { dnsMetrics[$0.id] }
        let targetLoc = activeDnsSrv?.location ?? environment.activeDnsLocation
        let targetCity = activeDnsSrv?.city ?? environment.activeDnsCity
        let targetProv = activeDnsSrv?.provinceId ?? environment.activeDnsProvinceId
        let activeLabel = activeDnsSrv?.name ?? environment.activeDnsName
        let activeMs = activeMetrics?.latestLatencyMs ?? activeMetrics?.avgLatencyMs

        arcs.append(MapRouteArc(
            id: "active_dns",
            label: activeLabel,
            fromCity: originCity,
            fromPoint: originPt,
            toCity: targetCity,
            toPoint: targetLoc,
            toProvinceId: targetProv,
            latencyMs: activeMs,
            quality: activeMetrics?.quality ?? (environment.isConnected ? .excellent : .offline),
            isPrimary: true,
            isHighlighted: highlightedArcId == nil || highlightedArcId == "active_dns",
            routeKind: .activeDns
        ))

        if showDnsArcsOnMap {
            for srv in dnsServers where srv.id != activeDnsSrv?.id {
                let m = dnsMetrics[srv.id]
                let arcId = "dns_\(srv.id)"
                arcs.append(MapRouteArc(
                    id: arcId, label: srv.name, fromCity: originCity, fromPoint: originPt,
                    toCity: srv.city, toPoint: srv.location, toProvinceId: srv.provinceId,
                    latencyMs: m?.latestLatencyMs ?? m?.avgLatencyMs,
                    quality: m?.quality ?? .good,
                    isPrimary: false,
                    isHighlighted: highlightedArcId == arcId,
                    routeKind: .dns
                ))
            }
        }

        if showServiceArcsOnMap {
            for svc in serviceTargets {
                let m = serviceMetrics[svc.id]
                let arcId = "svc_\(svc.id)"
                arcs.append(MapRouteArc(
                    id: arcId, label: svc.shortName, fromCity: originCity, fromPoint: originPt,
                    toCity: (m?.edgeCity.isEmpty == false) ? m!.edgeCity : svc.defaultCity,
                    toPoint: m?.edgeLocation ?? svc.defaultLocation,
                    toProvinceId: (m?.edgeProvinceId.isEmpty == false) ? m!.edgeProvinceId : svc.defaultProvinceId,
                    latencyMs: m?.totalLatencyMs,
                    quality: m?.quality ?? .good,
                    isPrimary: false,
                    isHighlighted: highlightedArcId == arcId,
                    routeKind: .service
                ))
            }
        }
        return arcs
    }

    func toggleCameraMode() {
        mapCameraMode = (mapCameraMode == .routeFocus) ? .nationalView : .routeFocus
    }

    func highlightArc(_ id: String?) {
        highlightedArcId = (highlightedArcId == id) ? nil : id
    }

    func toggleMonitoring() {
        isMonitoringActive.toggle()
        if isMonitoringActive { startContinuousMonitoring() } else { monitorTask?.cancel() }
    }

    func refreshEnvironment(forceGeo: Bool = true) async {
        let env = await envDetector.detectEnvironment(activeProfile: activeProfile, forceGeoRefresh: forceGeo)
        environment = env
        mergeDetectedSystemDns(env)
    }

    private func mergeDetectedSystemDns(_ env: NetworkEnvironment) {
        let base = dnsServers.filter { !$0.isSystemDetected }
        guard let sysIp = env.systemDnsServers.first(where: { $0.filter({ $0 == "." }).count == 3 }) else {
            dnsServers = base
            return
        }
        if base.contains(where: { $0.primaryIp == sysIp || $0.secondaryIp == sysIp }) {
            dnsServers = base
            return
        }
        let known = ChinaCityCatalog.matchKnownDnsByIp(sysIp) ?? DnsServerConfig(
            id: "sys_detected_dns",
            name: ChinaCityCatalog.isPrivateIpv4(sysIp) ? "当前路由器网关 DNS" : "运营商默认 DNS",
            provider: env.isp,
            primaryIp: sysIp,
            city: env.city,
            provinceId: env.provinceId,
            location: env.location,
            tags: ["系统当前"],
            isSystemDetected: true
        )
        dnsServers = [known] + base
    }

    private func startContinuousMonitoring() {
        monitorTask?.cancel()
        monitorTask = Task {
            var tick = 0
            while !Task.isCancelled && isMonitoringActive {
                if !isDiagnosticRunning {
                    await runDnsProbeRound()
                    if tick % 2 == 0 {
                        await runServiceProbeRound()
                    }
                    tick += 1
                }
                try? await Task.sleep(nanoseconds: UInt64(probeIntervalSeconds) * 1_000_000_000)
            }
        }
    }

    func triggerImmediateProbe() {
        guard !isDiagnosticRunning else {
            statusBannerMessage = "深度诊断运行中，请等待本轮测速完成后再手动刷新"
            return
        }
        Task {
            await refreshEnvironment(forceGeo: true)
            await runDnsProbeRound()
            await runServiceProbeRound()
        }
    }

    private func runDnsProbeRound() async {
        let servers = dnsServers
        let mode = probeProtocol
        let results = await withTaskGroup(of: (String, SingleDnsProbeResult).self) { group in
            for srv in servers {
                group.addTask {
                    let res = await self.dnsEngine.probeServer(srv, protocol: mode)
                    return (srv.id, res)
                }
            }
            var out: [(String, SingleDnsProbeResult)] = []
            for await r in group { out.append(r) }
            return out
        }
        for (id, res) in results {
            dnsMetrics[id] = DnsProbeEngine.updateMetrics(previous: dnsMetrics[id], serverId: id, result: res)
        }
    }

    private func runServiceProbeRound() async {
        let targets = serviceTargets
        let activeIp = environment.activeDnsIp.isEmpty ? nil : environment.activeDnsIp
        let currentMetrics = serviceMetrics
        let results = await withTaskGroup(of: (String, ServiceProbeMetrics).self) { group in
            for svc in targets {
                let prev = currentMetrics[svc.id]
                group.addTask {
                    let m = await self.serviceEngine.probeService(svc, activeDnsIp: activeIp, previous: prev)
                    return (svc.id, m)
                }
            }
            var out: [(String, ServiceProbeMetrics)] = []
            for await r in group { out.append(r) }
            return out
        }
        for (id, m) in results {
            serviceMetrics[id] = m
        }
    }

    /// One-click optimize across B站 / 小红书 / 抖音 then triggers native iOS .mobileconfig installer
    func runOneClickOptimize() {
        guard !isOptimizing else { return }
        isOptimizing = true
        statusBannerMessage = "正在对所有 DNS 执行多轮极速优选..."
        Task {
            let (result, updated) = await optimizer.findOptimalDns(
                servers: dnsServers,
                existingMetrics: dnsMetrics,
                env: environment,
                protocol: probeProtocol
            )
            dnsMetrics = updated
            lastOptimization = result
            isOptimizing = false

            if let r = result {
                statusBannerMessage = "已锁定最优节点：\(r.recommendedServer.name) (\(r.recommendedLatencyMs.map(String.init) ?? "--")ms)"
                prepareDnsSwitch(r.recommendedServer)
            } else {
                statusBannerMessage = "未检测到可用 DNS 服务器，请检查网络连接"
            }
        }
    }

    func prepareDnsSwitch(_ server: DnsServerConfig) {
        pendingInstallServer = server
        highlightedArcId = "active_dns"
    }

    /// Launches Safari to our localhost .mobileconfig server -> iOS prompts 1-tap encrypted DNS installation!
    func installMobileConfigInSafari(for server: DnsServerConfig) {
        Task {
            if let url = await profileServer.serveProfile(for: server) {
                activeProfile = ActiveDnsProfileState(
                    selectedServerId: server.id,
                    selectedServerName: server.name,
                    selectedUpstreamIp: server.primaryIp,
                    selectedProtocolLabel: !server.dohUrl.isEmpty ? "DoH" : "DoT",
                    isProfileGenerated: true
                )
                await refreshEnvironment(forceGeo: false)
                await UIApplication.shared.open(url)
                statusBannerMessage = "已弹出描述文件下载：点击「允许」后前往 设置 -> 通用 -> VPN与设备管理 安装即可生效"
            } else {
                statusBannerMessage = "本地描述文件服务启动失败，请使用「导出描述文件」或手动复制 IP"
            }
        }
    }

    func exportMobileConfigFile(for server: DnsServerConfig) -> URL? {
        profileServer.exportProfileTempFile(for: server)
    }

    func clearActiveProfileMarker() {
        activeProfile = ActiveDnsProfileState()
        Task { await refreshEnvironment(forceGeo: false) }
        statusBannerMessage = "已重置显示状态（如需卸载描述文件请前往 iOS 设置 -> 通用 -> VPN与设备管理）"
    }

    func addCustomDns(name: String, primaryIp: String, dohUrl: String, cityName: String) {
        let ip = primaryIp.trimmingCharacters(in: .whitespacesAndNewlines)
        guard ip.split(separator: ".").count == 4,
              ip.split(separator: ".").allSatisfy({ Int($0) != nil }) else {
            statusBannerMessage = "请输入有效的 IPv4 地址，例如 223.5.5.5"
            return
        }
        let node = ChinaCityCatalog.resolveCity(cityRaw: cityName) ?? ChinaCityCatalog.shanghai
        let srv = DnsServerConfig(
            id: "custom_\(UUID().uuidString.prefix(6))",
            name: name.trimmingCharacters(in: .whitespaces).isEmpty ? "自定义 DNS (\(ip))" : name.trimmingCharacters(in: .whitespaces),
            provider: "自定义",
            primaryIp: ip,
            dohUrl: dohUrl.trimmingCharacters(in: .whitespacesAndNewlines),
            city: node.name,
            provinceId: node.provinceId,
            location: node.location,
            tags: ["自定义"],
            isCustom: true
        )
        dnsServers.append(srv)
        saveCustomDns()
        statusBannerMessage = "已添加 \(srv.name)"
    }

    func removeCustomDns(_ id: String) {
        dnsServers.removeAll { $0.id == id && $0.isCustom }
        saveCustomDns()
    }

    private func loadCustomDns() -> [DnsServerConfig] {
        guard let data = UserDefaults.standard.data(forKey: customDnsKey) else { return [] }
        return (try? JSONDecoder().decode([DnsServerConfig].self, from: data)) ?? []
    }

    private func saveCustomDns() {
        let custom = dnsServers.filter { $0.isCustom }
        if let data = try? JSONEncoder().encode(custom) {
            UserDefaults.standard.set(data, forKey: customDnsKey)
        }
    }

    // ==================== Deep Home Network Diagnostics ====================

    func startDeepDiagnostic(isRetest: Bool = false) {
        guard !isDiagnosticRunning else { return }
        isDiagnosticRunning = true
        activeTab = .diagnostics
        let lockedIp = isRetest ? savedBaseline?.primaryTargetIp : nil

        diagnosticTask?.cancel()
        diagnosticTask = Task {
            diagnosticProgress = DiagnosticProgressUpdate(
                stage: .stage0Proxy,
                detail: "已暂停背景探针避免污染空闲延迟，启动严格顺序 4 阶段诊断...",
                fraction: 0.05
            )
            let report = await diagnosticEngine.runFullDiagnostic(
                activeProfile: activeProfile,
                lockedPublicIp: lockedIp
            ) { [weak self] update in
                Task { @MainActor [weak self] in
                    self?.diagnosticProgress = update
                }
            }

            let snap = DiagnosticAnalyzer.toSnapshot(report)
            if isRetest, let prev = savedBaseline {
                baselineComparison = DiagnosticAnalyzer.compareBaselines(before: prev, after: snap)
            } else {
                baselineComparison = nil
            }
            if savedBaseline == nil {
                DiagnosticAnalyzer.saveBaseline(snap)
                savedBaseline = snap
            }
            latestDiagnosticReport = report
            isDiagnosticRunning = false
            diagnosticProgress = DiagnosticProgressUpdate(
                stage: .completed,
                detail: "4 阶段诊断完成 · \(report.proxyReport.proxyMode.shortLabel) · 缓冲膨胀 \(report.throughputReport.grade.rawValue)",
                fraction: 1.0
            )
        }
    }

    func lockCurrentAsBaseline() {
        guard let report = latestDiagnosticReport else { return }
        let snap = DiagnosticAnalyzer.toSnapshot(report)
        DiagnosticAnalyzer.saveBaseline(snap)
        savedBaseline = snap
        baselineComparison = nil
        statusBannerMessage = "已锁定当前结果为「优化前基准」，优化后点击同参复测即可生成对比表"
    }

    func clearSavedBaseline() {
        DiagnosticAnalyzer.clearBaseline()
        savedBaseline = nil
        baselineComparison = nil
    }
}

import Foundation
import UIKit

final class HomeNetworkDiagnosticEngine {

    private let envDetector: NetworkEnvironmentDetector
    private let dnsEngine: DnsProbeEngine

    private let speedSession: URLSession = {
        let cfg = URLSessionConfiguration.ephemeral
        cfg.timeoutIntervalForRequest = 10.0
        cfg.timeoutIntervalForResource = 12.0
        return URLSession(configuration: cfg)
    }()

    init(envDetector: NetworkEnvironmentDetector, dnsEngine: DnsProbeEngine) {
        self.envDetector = envDetector
        self.dnsEngine = dnsEngine
    }

    /// Strictly sequential 4-stage pipeline: never runs idle ping concurrently with load throughput!
    func runFullDiagnostic(
        activeProfile: ActiveDnsProfileState,
        lockedPublicIp: String? = nil,
        onProgress: @escaping @Sendable (DiagnosticProgressUpdate) -> Void
    ) async -> FullDiagnosticReport {
        // STAGE 0: Proxy & Environment Detection
        onProgress(DiagnosticProgressUpdate(stage: .stage0Proxy, detail: "检测 utun 虚拟网卡、Fake-IP (198.18.0.0/15) 与国内外分流...", fraction: 0.08))
        let proxyReport = await detectProxyEnvironment()

        // STAGE 1: iOS Link & Wi-Fi Health
        onProgress(DiagnosticProgressUpdate(stage: .stage1LinkRf, detail: "检查本地无线网络接口、双栈 IP 与网关连通性...", fraction: 0.22))
        let wifiLink = inspectIosLink()

        // STAGE 2: Strictly Sequential Idle Ping & 5-Hop Traceroute
        onProgress(DiagnosticProgressUpdate(stage: .stage2IdlePing, detail: "采样空闲背景流量，准备 30 包网关与纯 IP Ping...", fraction: 0.34))
        let idleReport = await runIdleStabilityAndTrace(
            proxyReport: proxyReport,
            lockedPublicIp: lockedPublicIp,
            onSubStep: { msg, frac in
                onProgress(DiagnosticProgressUpdate(stage: .stage2IdlePing, detail: msg, fraction: frac))
            }
        )

        // STAGE 3: Uncached DNS Benchmark
        onProgress(DiagnosticProgressUpdate(stage: .stage3DnsBench, detail: "对比当前 DNS、网关 DNS 与公共 DNS 未缓存解析耗时...", fraction: 0.66))
        let dnsReport = runUncachedDnsBenchmark(proxyReport: proxyReport, activeProfile: activeProfile)

        // STAGE 4: Throughput & Bufferbloat (runs ONLY after idle ping completes)
        onProgress(DiagnosticProgressUpdate(stage: .stage4LoadBloat, detail: "多线程下行/上行饱和测速并同步采样满载延迟 (Bufferbloat)...", fraction: 0.78))
        let loadReport = await runThroughputAndBufferbloat(
            proxyReport: proxyReport,
            idleReport: idleReport,
            onSubStep: { msg, frac in
                onProgress(DiagnosticProgressUpdate(stage: .stage4LoadBloat, detail: msg, fraction: frac))
            }
        )

        onProgress(DiagnosticProgressUpdate(stage: .completed, detail: "正在汇总物理层/代理层分离报告与优化清单...", fraction: 0.98))
        let bottlenecks = DiagnosticAnalyzer.rankBottlenecks(
            proxy: proxyReport, wifi: wifiLink, idle: idleReport, dns: dnsReport, load: loadReport
        )
        let plan = DiagnosticAnalyzer.buildStratifiedPlan(
            proxy: proxyReport, wifi: wifiLink, idle: idleReport, dns: dnsReport, load: loadReport
        )

        return FullDiagnosticReport(
            id: String(UUID().uuidString.prefix(8)),
            timestamp: Date(),
            proxyReport: proxyReport,
            wifiLinkReport: wifiLink,
            idleStabilityReport: idleReport,
            dnsBenchmarkReport: dnsReport,
            throughputReport: loadReport,
            bottlenecks: bottlenecks,
            stratifiedPlan: plan
        )
    }

    private func detectProxyEnvironment() async -> ProxyEnvironmentReport {
        let osVersion = await MainActor.run { "\(UIDevice.current.systemName) \(UIDevice.current.systemVersion) · \(UIDevice.current.model)" }
        let iface = envDetector.inspectInterfaces()
        let httpProxy = envDetector.detectSystemHttpProxy()

        var gatewayIp: String? = iface.estimatedGateway.isEmpty ? nil : iface.estimatedGateway
        let hop1 = IcmpPingAndTrace.singleIcmpEcho(targetIp: "223.5.5.5", seq: 1, ttl: 1, timeoutMs: 500)
        if let realGw = hop1.responderIp, ChinaCityCatalog.isPrivateIpv4(realGw) {
            gatewayIp = realGw
        }

        // Check Fake-IP (198.18.0.0/15) via system resolver
        var fakeIpFound = false
        var fakeIpDomain: String? = nil
        var fakeIpAddr: String? = nil
        for d in ["www.google.com", "github.com", "www.youtube.com", "www.baidu.com"] {
            if let ip = ServiceProbeEngine.resolveIpv4Sync(host: d), DnsWireProtocol.isFakeIp(ip) {
                fakeIpFound = true
                fakeIpDomain = d
                fakeIpAddr = ip
                break
            }
        }

        // Query gateway DNS directly to detect upstream soft-router transparent proxy even if local TUN is active!
        var upstreamGatewayFakeIp = false
        if let gw = gatewayIp, ChinaCityCatalog.isPrivateIpv4(gw) {
            let gwProbe = dnsEngine.probeUdp(serverIp: gw, domain: "www.google.com", timeoutMs: 1400)
            if gwProbe.isFakeIp {
                upstreamGatewayFakeIp = true
                if !fakeIpFound {
                    fakeIpFound = true
                    fakeIpDomain = "www.google.com (网关DNS)"
                    fakeIpAddr = gwProbe.resolvedIp
                }
            }
        }

        async let domGeoTask = envDetector.fetchDomesticGeoInfo()
        async let ovsGeoTask = envDetector.fetchOverseasGeoInfo()
        let (domGeo, ovsGeo) = await (domGeoTask, ovsGeoTask)

        let isMainland = domGeo != nil &&
            (domGeo!.country.contains("中国") || domGeo!.country.caseInsensitiveCompare("China") == .orderedSame || domGeo!.provinceId != nil)
        let regionLabel = isMainland
            ? "中国大陆 · \(domGeo?.province ?? "") \(domGeo?.city ?? "")".trimmingCharacters(in: .whitespaces)
            : "\(ovsGeo?.country ?? "海外") · \(ovsGeo?.city ?? "")".trimmingCharacters(in: .whitespaces)

        let splitRouting = domGeo != nil && ovsGeo != nil &&
            !domGeo!.ip.isEmpty && !ovsGeo!.ip.isEmpty &&
            domGeo!.ip != ovsGeo!.ip &&
            !ovsGeo!.country.localizedCaseInsensitiveContains("China") &&
            !ovsGeo!.country.contains("中国")

        let hasLocalTun = !iface.tunInterfaces.isEmpty || httpProxy != nil
        let softRouterSuspected = upstreamGatewayFakeIp || (!hasLocalTun && (fakeIpFound || splitRouting))

        let proxyMode: ProxyMode
        if hasLocalTun && (upstreamGatewayFakeIp || (softRouterSuspected && splitRouting)) {
            proxyMode = .doubleProxy
        } else if hasLocalTun {
            proxyMode = .localTun
        } else if softRouterSuspected {
            proxyMode = .softRouterTransparent
        } else {
            proxyMode = .noProxy
        }

        var evidence: [String] = []
        if !iface.tunInterfaces.isEmpty {
            evidence.append("检测到活跃虚拟网卡: \(iface.tunInterfaces.joined(separator: ", "))")
        }
        if let p = httpProxy {
            evidence.append("系统代理已启用: \(p)")
        }
        if fakeIpFound {
            evidence.append("Fake-IP 命中 (\(fakeIpDomain ?? "") -> \(fakeIpAddr ?? "") ∈ 198.18.0.0/15)")
        }
        if upstreamGatewayFakeIp {
            evidence.append("局域网网关 (\(gatewayIp ?? "")) 的 DNS 直接返回 198.18.x.x，确认上游软路由/旁路由开启透明代理")
        }
        if splitRouting {
            evidence.append("国内外出口分流: 国内 \(domGeo?.ip ?? "") (\(domGeo?.city ?? "")) / 海外 \(ovsGeo?.ip ?? "") (\(ovsGeo?.country ?? ""))")
        }
        if evidence.isEmpty {
            evidence.append("未检测到 utun 代理网卡、Fake-IP 或透明代理分流，当前为物理直连")
        }

        let warning: String?
        switch proxyMode {
        case .doubleProxy:
            warning = "🔴 双重代理（套娃）预警：检测到 iPhone 本机已开启代理 TUN (如 Shadowrocket / Surge / Clash)，同时上游软路由也开启了透明代理！双层加解密会严重拉低网速并放大延迟，请关闭手机端代理或切回直连 Wi-Fi 后复测。"
        case .localTun:
            warning = fakeIpFound
                ? "检测到本机 TUN + Fake-IP：已强制使用纯 IP 地址进行 Ping 与追踪，避免虚拟网卡 0ms 假延迟；如需测宽带物理上限建议临时关闭代理复测。"
                : "检测到本机虚拟网卡代理运行中：报告已将物理网络问题与代理链路分离分析。"
        case .softRouterTransparent:
            warning = "检测到上游软路由/旁路由透明代理：已优先使用国内直连纯 IP 评估物理宽带延迟，并独立分析软路由转发与 DNS 链。"
        case .noProxy:
            warning = nil
        }

        return ProxyEnvironmentReport(
            osInfo: osVersion,
            isMainlandChina: isMainland,
            regionLabel: regionLabel,
            proxyMode: proxyMode,
            detectedTunInterfaces: iface.tunInterfaces,
            systemHttpProxy: httpProxy,
            fakeIpDetected: fakeIpFound,
            fakeIpSampleDomain: fakeIpDomain,
            fakeIpSampleAddress: fakeIpAddr,
            domesticExitIp: domGeo?.ip,
            domesticExitLocation: domGeo.map { "\($0.province) \($0.city) \($0.isp)".trimmingCharacters(in: .whitespaces) },
            overseasExitIp: ovsGeo?.ip,
            overseasExitLocation: ovsGeo.map { "\($0.country) \($0.city)".trimmingCharacters(in: .whitespaces) },
            splitRoutingDetected: splitRouting,
            softRouterSuspected: softRouterSuspected,
            gatewayIp: gatewayIp,
            hasIpv6: !iface.localIpv6.isEmpty,
            warningBanner: warning,
            evidenceNotes: evidence
        )
    }

    private func inspectIosLink() -> WifiLinkReport {
        let iface = envDetector.inspectInterfaces()
        let pathInfo = envDetector.currentPathInfo()
        return WifiLinkReport(
            isWifiConnected: pathInfo.transport == .wifi,
            transportLabel: pathInfo.transport.rawValue,
            interfaceName: iface.activeInterface.isEmpty ? "en0" : iface.activeInterface,
            localIpv4: iface.localIpv4,
            localIpv6: iface.localIpv6,
            isExpensive: pathInfo.isExpensive,
            isConstrained: pathInfo.isConstrained,
            iosSandboxNote: "注：iOS 沙盒禁止第三方自签 App 读取底层 Wi-Fi 周边 AP 信道列表与实时 RSSI/MCS；建议结合本机网关 30 包抖动数据与路由器后台确认 5 GHz 非 DFS 信道与 80/160 MHz 频宽。",
            china6GHzNote: "注：中国大陆默认未开放 6 GHz Wi-Fi 频段，2.4 GHz 仅选 1/6/11，5 GHz 优先选 36/40/44/48/149/153/157/161 避开 DFS 雷达信道。"
        )
    }

    private func runIdleStabilityAndTrace(
        proxyReport: ProxyEnvironmentReport,
        lockedPublicIp: String?,
        onSubStep: (String, Double) -> Void
    ) async -> IdleStabilityReport {
        // 1. Idle background traffic sampling (1.2s)
        let s0 = envDetector.inspectInterfaces()
        let t0 = DispatchTime.now().uptimeNanoseconds
        try? await Task.sleep(nanoseconds: 1_200_000_000)
        let s1 = envDetector.inspectInterfaces()
        let elapsed = max(0.5, Double(DispatchTime.now().uptimeNanoseconds - t0) / 1_000_000_000.0)
        let deltaIn = s1.totalBytesIn >= s0.totalBytesIn ? (s1.totalBytesIn - s0.totalBytesIn) : 0
        let deltaOut = s1.totalBytesOut >= s0.totalBytesOut ? (s1.totalBytesOut - s0.totalBytesOut) : 0
        let idleKbps = Double(deltaIn + deltaOut) / 1024.0 / elapsed

        // 2. Gateway 30-packet Ping
        var gwPing: PingStats? = nil
        if let gw = proxyReport.gatewayIp, !gw.isEmpty {
            onSubStep("空闲 Ping 默认网关 \(gw) (30 包)...", 0.40)
            gwPing = await IcmpPingAndTrace.pingBatch(label: "默认网关", targetIp: gw, count: 30)
        }

        // 3. Regional Pure Public IP 30-packet Ping
        let primaryIp = lockedPublicIp ?? (proxyReport.isMainlandChina ? "223.5.5.5" : "1.1.1.1")
        let primaryLabel = primaryIp == "223.5.5.5" ? "阿里直连公网 (223.5.5.5)" :
            primaryIp == "1.1.1.1" ? "Cloudflare 公网 (1.1.1.1)" : "锁定基准公网 (\(primaryIp))"
        onSubStep("空闲 Ping 公网纯 IP \(primaryIp) (30 包)...", 0.49)
        let primaryPing = await IcmpPingAndTrace.pingBatch(label: primaryLabel, targetIp: primaryIp, count: 30)

        let secIp = proxyReport.isMainlandChina ? "119.29.29.29" : "8.8.8.8"
        let secLabel = proxyReport.isMainlandChina ? "腾讯直连公网 (119.29.29.29)" : "Google 公网 (8.8.8.8)"
        onSubStep("交叉验证公网节点 \(secIp) (15 包)...", 0.56)
        let secondaryPing = await IcmpPingAndTrace.pingBatch(label: secLabel, targetIp: secIp, count: 15)

        // 4. First 5-Hop TTL Traceroute
        onSubStep("执行前 5 跳路由追踪（识别光猫双重 NAT / 软路由转发）...", 0.61)
        let hops = IcmpPingAndTrace.first5HopTraceroute(targetIp: primaryIp)
        let privateHops = hops.filter { $0.isPrivateLan }
        let doubleNat = privateHops.count >= 2
        let softHop = hops.count >= 2 && hops[0].isPrivateLan && hops[1].isPrivateLan && hops[0].ip != hops[1].ip

        return IdleStabilityReport(
            gatewayPing: gwPing,
            primaryPublicPing: primaryPing,
            secondaryPublicPing: secondaryPing,
            tracerouteHops: hops,
            doubleNatDetected: doubleNat,
            softRouterHopDetected: softHop,
            idleBackgroundKbps: idleKbps,
            backgroundTrafficWarning: idleKbps > 200.0,
            usedPureIpDueToFakeIp: proxyReport.fakeIpDetected
        )
    }

    private func runUncachedDnsBenchmark(
        proxyReport: ProxyEnvironmentReport,
        activeProfile: ActiveDnsProfileState
    ) -> DnsBenchmarkReport {
        let sysDns = NPSystemDnsReader.currentSystemDnsServers().first { $0.filter({ $0 == "." }).count == 3 }
        let activeIp = activeProfile.isProfileGenerated && !activeProfile.selectedUpstreamIp.isEmpty
            ? activeProfile.selectedUpstreamIp
            : (sysDns ?? proxyReport.gatewayIp ?? "223.5.5.5")

        let modeDesc: String
        if proxyReport.fakeIpDetected && proxyReport.proxyMode == .doubleProxy {
            modeDesc = "双重代理 Fake-IP 拦截链（极易产生多层解析叠加）"
        } else if proxyReport.fakeIpDetected && proxyReport.proxyMode == .localTun {
            modeDesc = "本机代理 Fake-IP (198.18.0.0/15) 虚拟接管模式"
        } else if proxyReport.fakeIpDetected && proxyReport.proxyMode == .softRouterTransparent {
            modeDesc = "软路由透明代理 Fake-IP / DNS 分流链 (OpenClash / MosDNS)"
        } else if activeProfile.isProfileGenerated {
            modeDesc = "iOS 原生加密 DNS 描述文件 -> \(activeProfile.selectedServerName) (\(activeIp))"
        } else if ChinaCityCatalog.isPrivateIpv4(activeIp) {
            modeDesc = "路由器/光猫本地网关 DNS 转发 (\(activeIp))"
        } else {
            modeDesc = "直连上游 DNS (\(activeIp))"
        }

        var targets: [(ip: String, label: String, isActive: Bool)] = [(activeIp, "当前生效 DNS", true)]
        if let gw = proxyReport.gatewayIp, !targets.contains(where: { $0.ip == gw }) {
            targets.append((gw, "路由器默认网关 DNS", false))
        }
        let pubList: [(String, String)] = proxyReport.isMainlandChina
            ? [("223.5.5.5", "阿里公共 DNS"), ("119.29.29.29", "腾讯 DNSPod"), ("114.114.114.114", "114 公共 DNS")]
            : [("1.1.1.1", "Cloudflare DNS"), ("8.8.8.8", "Google DNS")]
        for (ip, lbl) in pubList where !targets.contains(where: { $0.ip == ip }) {
            targets.append((ip, lbl, false))
        }

        let baseDomain = proxyReport.isMainlandChina ? "taobao.com" : "cloudflare.com"
        var entries: [UncachedDnsEntry] = []
        for t in targets {
            let r1 = dnsEngine.probeUncachedUdp(serverIp: t.ip, baseDomain: baseDomain)
            let r2 = dnsEngine.probeUncachedUdp(serverIp: t.ip, baseDomain: baseDomain)
            let vals = [r1.latencyMs, r2.latencyMs].compactMap { $0 }
            let avg = vals.isEmpty ? nil : Int((Double(vals.reduce(0, +)) / Double(vals.count)).rounded())
            entries.append(
                UncachedDnsEntry(
                    label: t.label,
                    serverIp: t.ip,
                    uncachedLatencyMs: avg,
                    resolvedSample: r1.resolvedIp.isEmpty ? r2.resolvedIp : r1.resolvedIp,
                    isFakeIp: r1.isFakeIp || r2.isFakeIp,
                    isCurrentActive: t.isActive
                )
            )
        }

        let pubEntries = entries.filter { !ChinaCityCatalog.isPrivateIpv4($0.serverIp) && $0.uncachedLatencyMs != nil }
        let fastest = pubEntries.min(by: { ($0.uncachedLatencyMs ?? 9999) < ($1.uncachedLatencyMs ?? 9999) })
        let activeMs = entries.first(where: { $0.isCurrentActive })?.uncachedLatencyMs ?? 0
        let chainBloat = activeMs > 75 && fastest?.uncachedLatencyMs != nil && Double(activeMs) > Double(fastest!.uncachedLatencyMs!) * 2.2

        return DnsBenchmarkReport(
            activeDnsModeDescription: modeDesc,
            activeDnsIp: activeIp,
            hasChainBloatSuspected: chainBloat,
            entries: entries,
            fastestPublicIp: fastest?.serverIp,
            fastestPublicLabel: fastest?.label,
            fastestPublicMs: fastest?.uncachedLatencyMs
        )
    }

    private func runThroughputAndBufferbloat(
        proxyReport: ProxyEnvironmentReport,
        idleReport: IdleStabilityReport,
        onSubStep: (String, Double) -> Void
    ) async -> ThroughputBufferbloatReport {
        let pingTargetIp = idleReport.primaryPublicPing?.targetIp ?? (proxyReport.isMainlandChina ? "223.5.5.5" : "1.1.1.1")
        let idleRtt = idleReport.primaryPublicPing?.avgMs

        let dlUrl = proxyReport.isMainlandChina
            ? "https://speed.cloudflare.com/__down?bytes=25000000"
            : "https://speed.cloudflare.com/__down?bytes=25000000"

        // Download saturation + simultaneous loaded ping
        onSubStep("下行吞吐饱和测速中（同步采样满载延迟）...", 0.80)
        let dlProbe = LoadedPingSampler(targetIp: pingTargetIp)
        dlProbe.start()
        let dlMbps = await measureDownloadMbps(urlString: dlUrl, durationSec: 4.5)
        let dlSamples = dlProbe.stopAndCollect()

        try? await Task.sleep(nanoseconds: 350_000_000)

        // Upload saturation + simultaneous loaded ping
        onSubStep("上行吞吐饱和测速中（同步采样缓冲膨胀）...", 0.90)
        let ulProbe = LoadedPingSampler(targetIp: pingTargetIp)
        ulProbe.start()
        let ulMbps = await measureUploadMbps(durationSec: 3.8)
        let ulSamples = ulProbe.stopAndCollect()

        let loadedDl = dlSamples.isEmpty ? nil : dlSamples.reduce(0, +) / Double(dlSamples.count)
        let loadedUl = ulSamples.isEmpty ? nil : ulSamples.reduce(0, +) / Double(ulSamples.count)
        let dlDelta = (idleRtt != nil && loadedDl != nil) ? max(0.0, loadedDl! - idleRtt!) : nil
        let ulDelta = (idleRtt != nil && loadedUl != nil) ? max(0.0, loadedUl! - idleRtt!) : nil
        let worstDelta = [dlDelta, ulDelta].compactMap { $0 }.max()
        let grade = DiagnosticAnalyzer.gradeBufferbloat(worstDelta)
        let worstLoaded = [loadedDl, loadedUl].compactMap { $0 }.max()
        let rpm = (worstLoaded != nil && worstLoaded! > 0) ? Int((60_000.0 / worstLoaded!).rounded()) : nil

        let attribution: String
        if proxyReport.proxyMode == .doubleProxy {
            attribution = "双重代理（套娃）导致吞吐严重折损，请优先消除套娃后再评估物理带宽"
        } else if proxyReport.proxyMode == .softRouterTransparent && (worstDelta ?? 0) > 80 {
            attribution = "满载延迟陡增，请重点排查软路由 CPU 软中断/加解密瓶颈或队列缓冲膨胀"
        } else if proxyReport.proxyMode == .localTun {
            attribution = "本机 TUN 代理运行中，吞吐同时受限于物理宽带与代理节点带宽/加解密开销"
        } else if (worstDelta ?? 0) > 100 {
            attribution = "上/下行满载引发明显缓冲膨胀 (Bufferbloat)，宽带队列积压导致互动卡顿"
        } else {
            attribution = "吞吐与满载响应均衡，未发现明显带宽瓶颈"
        }

        return ThroughputBufferbloatReport(
            downloadMbps: dlMbps,
            uploadMbps: ulMbps,
            idleRttMs: idleRtt,
            loadedDownloadRttMs: loadedDl,
            loadedUploadRttMs: loadedUl,
            downloadBloatDeltaMs: dlDelta,
            uploadBloatDeltaMs: ulDelta,
            responsivenessRpm: rpm,
            grade: grade,
            bottleneckAttribution: attribution
        )
    }

    private func measureDownloadMbps(urlString: String, durationSec: Double) async -> Double {
        guard let url = URL(string: urlString) else { return 0 }
        let start = Date()
        let deadline = start.addingTimeInterval(durationSec)
        let counter = ByteCounter()

        await withTaskGroup(of: Void.self) { group in
            for _ in 0..<2 {
                group.addTask {
                    while Date() < deadline {
                        var req = URLRequest(url: url)
                        req.cachePolicy = .reloadIgnoringLocalAndRemoteCacheData
                        do {
                            let (bytes, _) = try await self.speedSession.bytes(for: req)
                            var chunkCount = 0
                            for try await _ in bytes {
                                chunkCount += 1
                                if chunkCount >= 8192 {
                                    counter.add(chunkCount)
                                    chunkCount = 0
                                    if Date() >= deadline { break }
                                }
                            }
                            if chunkCount > 0 { counter.add(chunkCount) }
                        } catch {
                            break
                        }
                    }
                }
            }
        }
        let elapsed = max(0.5, Date().timeIntervalSince(start))
        return (Double(counter.total()) * 8.0) / (elapsed * 1_000_000.0)
    }

    private func measureUploadMbps(durationSec: Double) async -> Double {
        guard let url = URL(string: "https://speed.cloudflare.com/__up") else { return 0 }
        let start = Date()
        let deadline = start.addingTimeInterval(durationSec)
        let payload = Data(repeating: 0x5A, count: 512 * 1024)
        let counter = ByteCounter()

        await withTaskGroup(of: Void.self) { group in
            for _ in 0..<2 {
                group.addTask {
                    while Date() < deadline {
                        var req = URLRequest(url: url)
                        req.httpMethod = "POST"
                        req.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
                        do {
                            let (_, resp) = try await self.speedSession.upload(for: req, from: payload)
                            if let http = resp as? HTTPURLResponse, (200...499).contains(http.statusCode) {
                                counter.add(payload.count)
                            }
                        } catch {
                            try? await Task.sleep(nanoseconds: 200_000_000)
                        }
                    }
                }
            }
        }
        let elapsed = max(0.5, Date().timeIntervalSince(start))
        return (Double(counter.total()) * 8.0) / (elapsed * 1_000_000.0)
    }
}

private final class ByteCounter: @unchecked Sendable {
    private let lock = NSLock()
    private var bytes: Int64 = 0
    func add(_ n: Int) {
        lock.lock()
        bytes += Int64(n)
        lock.unlock()
    }
    func total() -> Int64 {
        lock.lock()
        defer { lock.unlock() }
        return bytes
    }
}

private final class LoadedPingSampler: @unchecked Sendable {
    private let targetIp: String
    private let lock = NSLock()
    private var running = false
    private var samples: [Double] = []
    private let queue = DispatchQueue(label: "com.netpulse.loadedping")

    init(targetIp: String) {
        self.targetIp = targetIp
    }

    func start() {
        lock.lock()
        running = true
        samples.removeAll()
        lock.unlock()

        queue.async { [weak self] in
            while let self = self {
                self.lock.lock()
                let keep = self.running
                self.lock.unlock()
                if !keep { break }
                if let ms = IcmpPingAndTrace.singleSampleMs(targetIp: self.targetIp) {
                    self.lock.lock()
                    self.samples.append(ms)
                    self.lock.unlock()
                }
                Thread.sleep(forTimeInterval: 0.22)
            }
        }
    }

    func stopAndCollect() -> [Double] {
        lock.lock()
        running = false
        let out = samples
        lock.unlock()
        return out
    }
}

import Foundation
import Darwin

struct SingleDnsProbeResult {
    let success: Bool
    let latencyMs: Int?
    let resolvedIp: String
    let protocolUsed: String
    let isFakeIp: Bool
}

final class DnsProbeEngine {

    private let probeDomains = [
        "www.bilibili.com",
        "www.xiaohongshu.com",
        "www.douyin.com",
        "www.baidu.com",
        "www.taobao.com"
    ]

    private let dohSession: URLSession = {
        let cfg = URLSessionConfiguration.ephemeral
        cfg.timeoutIntervalForRequest = 2.5
        cfg.timeoutIntervalForResource = 3.0
        return URLSession(configuration: cfg)
    }()

    func probeServer(
        _ server: DnsServerConfig,
        protocol mode: DnsProbeProtocol = .auto,
        domain: String? = nil,
        timeoutMs: Int = 2200
    ) async -> SingleDnsProbeResult {
        let targetDomain = domain ?? (probeDomains.randomElement() ?? "www.bilibili.com")
        switch mode {
        case .udp:
            return probeUdp(serverIp: server.primaryIp, domain: targetDomain, timeoutMs: timeoutMs)
        case .doh:
            if !server.dohUrl.isEmpty {
                return await probeDoh(dohUrl: server.dohUrl, domain: targetDomain)
            }
            return probeUdp(serverIp: server.primaryIp, domain: targetDomain, timeoutMs: timeoutMs)
        case .auto:
            let udp = probeUdp(serverIp: server.primaryIp, domain: targetDomain, timeoutMs: timeoutMs)
            if udp.success || server.dohUrl.isEmpty {
                return udp
            }
            return await probeDoh(dohUrl: server.dohUrl, domain: targetDomain)
        }
    }

    func probeUdp(serverIp: String, domain: String, timeoutMs: Int = 2200) -> SingleDnsProbeResult {
        let fd = Darwin.socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP)
        guard fd >= 0 else {
            return SingleDnsProbeResult(success: false, latencyMs: nil, resolvedIp: "", protocolUsed: "UDP", isFakeIp: false)
        }
        defer { Darwin.close(fd) }

        var tv = timeval(tv_sec: timeoutMs / 1000, tv_usec: Int32((timeoutMs % 1000) * 1000))
        setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))

        var dest = sockaddr_in()
        dest.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        dest.sin_family = sa_family_t(AF_INET)
        dest.sin_port = UInt16(53).bigEndian
        guard inet_pton(AF_INET, serverIp, &dest.sin_addr) == 1 else {
            return SingleDnsProbeResult(success: false, latencyMs: nil, resolvedIp: "", protocolUsed: "UDP", isFakeIp: false)
        }

        let txId = DnsWireProtocol.randomTxId()
        let query = DnsWireProtocol.buildQueryPacket(domain: domain, txId: txId)
        let queryBytes = [UInt8](query)

        let startNs = DispatchTime.now().uptimeNanoseconds
        let sent = withUnsafePointer(to: &dest) { ptr -> Int in
            ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { saPtr in
                Darwin.sendto(fd, queryBytes, queryBytes.count, 0, saPtr, socklen_t(MemoryLayout<sockaddr_in>.size))
            }
        }
        guard sent > 0 else {
            return SingleDnsProbeResult(success: false, latencyMs: nil, resolvedIp: "", protocolUsed: "UDP", isFakeIp: false)
        }

        var recvBuf = [UInt8](repeating: 0, count: 1024)
        let received = Darwin.recvfrom(fd, &recvBuf, recvBuf.count, 0, nil, nil)
        guard received >= 12 else {
            return SingleDnsProbeResult(success: false, latencyMs: nil, resolvedIp: "", protocolUsed: "UDP", isFakeIp: false)
        }

        let elapsedMs = max(1, Int((Double(DispatchTime.now().uptimeNanoseconds - startNs) / 1_000_000.0).rounded()))
        let parsed = DnsWireProtocol.parseResponse(Data(recvBuf.prefix(received)))
        let firstIp = parsed.ipv4Answers.first ?? ""
        let valid = parsed.isValidReply && parsed.transactionId == txId
        return SingleDnsProbeResult(
            success: valid,
            latencyMs: valid ? elapsedMs : nil,
            resolvedIp: firstIp,
            protocolUsed: "UDP",
            isFakeIp: DnsWireProtocol.isFakeIp(firstIp)
        )
    }

    func probeDoh(dohUrl: String, domain: String) async -> SingleDnsProbeResult {
        guard let url = URL(string: dohUrl) else {
            return SingleDnsProbeResult(success: false, latencyMs: nil, resolvedIp: "", protocolUsed: "DoH", isFakeIp: false)
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/dns-message", forHTTPHeaderField: "Content-Type")
        req.setValue("application/dns-message", forHTTPHeaderField: "Accept")
        req.httpBody = DnsWireProtocol.buildQueryPacket(domain: domain)

        let startNs = DispatchTime.now().uptimeNanoseconds
        guard let (data, resp) = try? await dohSession.data(for: req),
              (resp as? HTTPURLResponse)?.statusCode == 200 else {
            return SingleDnsProbeResult(success: false, latencyMs: nil, resolvedIp: "", protocolUsed: "DoH", isFakeIp: false)
        }
        let elapsedMs = max(1, Int((Double(DispatchTime.now().uptimeNanoseconds - startNs) / 1_000_000.0).rounded()))
        let parsed = DnsWireProtocol.parseResponse(data)
        let firstIp = parsed.ipv4Answers.first ?? ""
        return SingleDnsProbeResult(
            success: parsed.isValidReply,
            latencyMs: parsed.isValidReply ? elapsedMs : nil,
            resolvedIp: firstIp,
            protocolUsed: "DoH",
            isFakeIp: DnsWireProtocol.isFakeIp(firstIp)
        )
    }

    func probeUncachedUdp(serverIp: String, baseDomain: String = "taobao.com", timeoutMs: Int = 2400) -> SingleDnsProbeResult {
        let nonce = Int.random(in: 100000...999999)
        return probeUdp(serverIp: serverIp, domain: "np\(nonce).\(baseDomain)", timeoutMs: timeoutMs)
    }

    static func updateMetrics(previous: DnsProbeMetrics?, serverId: String, result: SingleDnsProbeResult) -> DnsProbeMetrics {
        let prevHist = previous?.historyMs ?? []
        let sample = (result.success && result.latencyMs != nil) ? result.latencyMs! : -1
        let newHist = Array((prevHist + [sample]).suffix(20))

        let total = (previous?.totalProbes ?? 0) + 1
        let failed = (previous?.failedProbes ?? 0) + (result.success ? 0 : 1)
        let valid = newHist.filter { $0 > 0 }
        let avg = valid.isEmpty ? nil : Int((Double(valid.reduce(0, +)) / Double(valid.count)).rounded())
        let minMs = valid.min()
        let latest = result.success ? result.latencyMs : nil

        var jitterSum = 0
        if valid.count >= 2 {
            for i in 1..<valid.count {
                jitterSum += abs(valid[i] - valid[i - 1])
            }
        }
        let jitter = valid.count >= 2 ? Int((Double(jitterSum) / Double(valid.count - 1)).rounded()) : 0
        let windowFailed = newHist.filter { $0 <= 0 }.count
        let lossPct = newHist.isEmpty ? 0.0 : Double(windowFailed) * 100.0 / Double(newHist.count)
        let score = calculateCompositeScore(avgLatencyMs: avg ?? latest, jitterMs: jitter, lossPercent: lossPct)

        return DnsProbeMetrics(
            serverId: serverId,
            latestLatencyMs: latest,
            avgLatencyMs: avg,
            minLatencyMs: minMs,
            jitterMs: jitter,
            packetLossPercent: lossPct,
            totalProbes: total,
            failedProbes: failed,
            resolvedIpSample: result.resolvedIp.isEmpty ? (previous?.resolvedIpSample ?? "") : result.resolvedIp,
            protocolUsed: result.protocolUsed,
            historyMs: newHist,
            score: score,
            quality: ProbeQuality.fromLatency(latest ?? avg, lossPercent: lossPct),
            lastProbeTime: Date()
        )
    }

    static func calculateCompositeScore(avgLatencyMs: Int?, jitterMs: Int, lossPercent: Double) -> Int {
        guard let avg = avgLatencyMs, lossPercent < 100 else { return 0 }
        let latScore = max(0.0, min(60.0, 60.0 * (1.0 - Double(max(0, avg - 8)) / 260.0)))
        let jitScore = max(0.0, min(20.0, 20.0 * (1.0 - Double(jitterMs) / 60.0)))
        let lossScore = max(0.0, min(20.0, 20.0 * (1.0 - lossPercent / 50.0)))
        return max(0, min(100, Int((latScore + jitScore + lossScore).rounded())))
    }
}

final class ServiceProbeEngine {

    private let envDetector: NetworkEnvironmentDetector
    private let dnsEngine: DnsProbeEngine
    private var edgeGeoCache: [String: GeoLookupInfo] = [:]
    private let cacheLock = NSLock()

    private let httpSession: URLSession = {
        let cfg = URLSessionConfiguration.ephemeral
        cfg.timeoutIntervalForRequest = 4.0
        cfg.timeoutIntervalForResource = 5.0
        return URLSession(configuration: cfg)
    }()

    init(envDetector: NetworkEnvironmentDetector, dnsEngine: DnsProbeEngine) {
        self.envDetector = envDetector
        self.dnsEngine = dnsEngine
    }

    func probeService(_ target: ServiceTarget, activeDnsIp: String?, previous: ServiceProbeMetrics?) async -> ServiceProbeMetrics {
        var dnsMs: Int? = nil
        var tcpMs: Int? = nil
        var httpMs: Int? = nil
        var statusCode: Int? = nil
        var resolvedIp = ""
        var errReason: String? = nil

        // 1. DNS stage
        if let ip = activeDnsIp, ip.filter({ $0 == "." }).count == 3 {
            let direct = dnsEngine.probeUdp(serverIp: ip, domain: target.host, timeoutMs: 1800)
            if direct.success && !direct.resolvedIp.isEmpty {
                dnsMs = direct.latencyMs
                resolvedIp = direct.resolvedIp
            }
        }
        if resolvedIp.isEmpty {
            let dnsStart = DispatchTime.now().uptimeNanoseconds
            if let sysIp = Self.resolveIpv4Sync(host: target.host) {
                dnsMs = max(1, Int((Double(DispatchTime.now().uptimeNanoseconds - dnsStart) / 1_000_000.0).rounded()))
                resolvedIp = sysIp
            }
        }

        // 2. TCP Connect stage
        let port: UInt16 = target.useHttps ? 443 : 80
        if !resolvedIp.isEmpty {
            if let ms = IcmpPingAndTrace.singleTcpConnectMs(ip: resolvedIp, port: port, timeoutMs: 2800) {
                tcpMs = max(1, Int(ms.rounded()))
            }
        }

        // 3. HTTPS HEAD TTFB stage
        let scheme = target.useHttps ? "https" : "http"
        if let url = URL(string: "\(scheme)://\(target.host)\(target.probePath)") {
            var req = URLRequest(url: url)
            req.httpMethod = "HEAD"
            req.cachePolicy = .reloadIgnoringLocalAndRemoteCacheData
            req.setValue("Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) NetPulse/1.0", forHTTPHeaderField: "User-Agent")
            let hStart = DispatchTime.now().uptimeNanoseconds
            do {
                let (_, resp) = try await httpSession.data(for: req)
                httpMs = max(1, Int((Double(DispatchTime.now().uptimeNanoseconds - hStart) / 1_000_000.0).rounded()))
                statusCode = (resp as? HTTPURLResponse)?.statusCode
            } catch {
                errReason = error.localizedDescription
            }
        }

        var edgeCity = target.defaultCity
        var edgeProv = target.defaultProvinceId
        var edgeLoc = target.defaultLocation

        if !resolvedIp.isEmpty && !DnsWireProtocol.isFakeIp(resolvedIp) {
            let cached = readCachedGeo(for: resolvedIp)
            let geo: GeoLookupInfo?
            if let cached {
                geo = cached
            } else {
                let fetched = await envDetector.lookupIpGeoQuick(resolvedIp)
                if let fetched {
                    writeCachedGeo(fetched, for: resolvedIp)
                }
                geo = fetched
            }
            if let g = geo, !g.city.isEmpty, let loc = g.location, let pid = g.provinceId {
                edgeCity = g.city
                edgeProv = pid
                edgeLoc = loc
            }
        } else if DnsWireProtocol.isFakeIp(resolvedIp) {
            edgeCity = "\(target.defaultCity) (代理)"
        }

        let totalMs: Int?
        if let h = httpMs { totalMs = h }
        else if let t = tcpMs, let d = dnsMs { totalMs = d + t }
        else { totalMs = tcpMs }

        let newHist = Array(((previous?.historyMs ?? []) + [totalMs ?? -1]).suffix(16))
        let quality: ProbeQuality
        if let ms = totalMs {
            if ms <= 90 { quality = .excellent }
            else if ms <= 180 { quality = .good }
            else if ms <= 350 { quality = .fair }
            else { quality = .poor }
        } else {
            quality = .offline
        }

        return ServiceProbeMetrics(
            serviceId: target.id,
            dnsResolveMs: dnsMs,
            tcpConnectMs: tcpMs,
            httpTtfbMs: httpMs,
            totalLatencyMs: totalMs,
            httpStatusCode: statusCode,
            resolvedIp: resolvedIp,
            edgeCity: edgeCity,
            edgeProvinceId: edgeProv,
            edgeLocation: edgeLoc,
            historyMs: newHist,
            quality: quality,
            errorReason: errReason,
            lastProbeTime: Date()
        )
    }

    private func readCachedGeo(for ip: String) -> GeoLookupInfo? {
        cacheLock.lock()
        defer { cacheLock.unlock() }
        return edgeGeoCache[ip]
    }

    private func writeCachedGeo(_ info: GeoLookupInfo, for ip: String) {
        cacheLock.lock()
        edgeGeoCache[ip] = info
        cacheLock.unlock()
    }

    static func resolveIpv4Sync(host: String) -> String? {
        var hints = addrinfo()
        hints.ai_family = AF_INET
        hints.ai_socktype = SOCK_STREAM
        var resPtr: UnsafeMutablePointer<addrinfo>?
        guard getaddrinfo(host, nil, &hints, &resPtr) == 0, let first = resPtr else { return nil }
        defer { freeaddrinfo(first) }
        if let addr = first.pointee.ai_addr {
            var sin = addr.withMemoryRebound(to: sockaddr_in.self, capacity: 1) { $0.pointee }
            var buf = [CChar](repeating: 0, count: Int(INET_ADDRSTRLEN))
            if inet_ntop(AF_INET, &sin.sin_addr, &buf, socklen_t(INET_ADDRSTRLEN)) != nil {
                return String(cString: buf)
            }
        }
        return nil
    }
}

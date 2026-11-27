import Foundation

final class NetworkOptimizer {

    private let dnsEngine: DnsProbeEngine
    private let keyAppDomains = ["api.bilibili.com", "www.xiaohongshu.com", "www.douyin.com"]

    init(dnsEngine: DnsProbeEngine) {
        self.dnsEngine = dnsEngine
    }

    func findOptimalDns(
        servers: [DnsServerConfig],
        existingMetrics: [String: DnsProbeMetrics],
        env: NetworkEnvironment,
        protocol mode: DnsProbeProtocol
    ) async -> (OptimizationResult?, [String: DnsProbeMetrics]) {
        let candidates = servers.filter { $0.primaryIp.filter({ $0 == "." }).count == 3 }
        guard !candidates.isEmpty else { return (nil, existingMetrics) }

        var updated = existingMetrics

        for domain in keyAppDomains {
            let round = await withTaskGroup(of: (String, SingleDnsProbeResult).self) { group in
                for srv in candidates {
                    group.addTask {
                        let res = await self.dnsEngine.probeServer(srv, protocol: mode, domain: domain, timeoutMs: 2000)
                        return (srv.id, res)
                    }
                }
                var out: [(String, SingleDnsProbeResult)] = []
                for await pair in group { out.append(pair) }
                return out
            }
            for (id, res) in round {
                updated[id] = DnsProbeEngine.updateMetrics(previous: updated[id], serverId: id, result: res)
            }
        }

        // Prefer servers that support encrypted DoH/DoT cleanly on iOS profile when scores are close
        let validCandidates = candidates.filter { (updated[$0.id]?.score ?? 0) > 0 }
        guard let best = validCandidates.max(by: { a, b in
            let sa = updated[a.id]?.score ?? 0
            let sb = updated[b.id]?.score ?? 0
            if sa != sb { return sa < sb }
            return (updated[a.id]?.avgLatencyMs ?? 9999) > (updated[b.id]?.avgLatencyMs ?? 9999)
        }) else {
            return (nil, updated)
        }

        let bestMetrics = updated[best.id]
        let bestLatency = bestMetrics?.avgLatencyMs ?? bestMetrics?.latestLatencyMs

        let prevLatency: Int?
        if let prevSrv = candidates.first(where: { $0.primaryIp == env.activeDnsIp }),
           let avg = updated[prevSrv.id]?.avgLatencyMs {
            prevLatency = avg
        } else if env.activeDnsIp.filter({ $0 == "." }).count == 3 {
            prevLatency = dnsEngine.probeUdp(serverIp: env.activeDnsIp, domain: "api.bilibili.com", timeoutMs: 1800).latencyMs
        } else {
            prevLatency = nil
        }

        let gainPct: Int
        if let p = prevLatency, let b = bestLatency, p > b, p > 0 {
            gainPct = min(95, max(0, Int((Double(p - b) / Double(p) * 100.0).rounded())))
        } else {
            gainPct = 0
        }

        let summary = gainPct > 5
            ? "综合 B站/小红书/抖音 解析质量最优，预计延迟降低 \(gainPct)%（\(prevLatency ?? 0)ms -> \(bestLatency ?? 0)ms）"
            : "综合延迟 (\(bestLatency.map(String.init) ?? "--")ms)、抖动 (\(bestMetrics?.jitterMs ?? 0)ms) 评分最高 (\(bestMetrics?.score ?? 0)分)"

        let result = OptimizationResult(
            recommendedServer: best,
            recommendedScore: bestMetrics?.score ?? 0,
            recommendedLatencyMs: bestLatency,
            previousDnsName: env.activeDnsName,
            previousLatencyMs: prevLatency,
            estimatedGainPercent: gainPct,
            summary: summary
        )
        return (result, updated)
    }
}

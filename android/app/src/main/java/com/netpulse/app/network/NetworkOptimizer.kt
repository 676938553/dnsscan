package com.netpulse.app.network

import com.netpulse.app.model.DnsProbeMetrics
import com.netpulse.app.model.DnsProbeProtocol
import com.netpulse.app.model.DnsServerConfig
import com.netpulse.app.model.NetworkEnvironment
import com.netpulse.app.model.OptimizationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class NetworkOptimizer(
    private val dnsProbeEngine: DnsProbeEngine
) {
    private val keyAppDomains = listOf(
        "api.bilibili.com",
        "www.xiaohongshu.com",
        "www.douyin.com"
    )

    /**
     * Multi-round burst evaluation across all DNS servers testing key Chinese apps
     * (Bilibili, Xiaohongshu, Douyin) to select the #1 lowest-latency & lowest-jitter DNS.
     */
    suspend fun findOptimalDns(
        servers: List<DnsServerConfig>,
        existingMetrics: Map<String, DnsProbeMetrics>,
        env: NetworkEnvironment,
        protocol: DnsProbeProtocol
    ): Pair<OptimizationResult?, Map<String, DnsProbeMetrics>> = withContext(Dispatchers.IO) {
        val candidates = servers.filter { it.primaryIp.count { ch -> ch == '.' } == 3 }
        if (candidates.isEmpty()) return@withContext (null to existingMetrics)

        val updatedMap = existingMetrics.toMutableMap()

        // Run 3 parallel probe rounds across all candidate DNS servers
        for (domain in keyAppDomains) {
            val roundResults = coroutineScope {
                candidates.map { server ->
                    async(Dispatchers.IO) {
                        val res = dnsProbeEngine.probeServer(server, protocol, domain, 2000)
                        server.id to res
                    }
                }.awaitAll()
            }
            val now = System.currentTimeMillis()
            for ((serverId, res) in roundResults) {
                updatedMap[serverId] = DnsProbeEngine.updateMetrics(updatedMap[serverId], serverId, res, now)
            }
        }

        // Rank by composite score (preferring non-system public/custom DNS if tied)
        val bestServer = candidates
            .filter { (updatedMap[it.id]?.score ?: 0) > 0 }
            .maxWithOrNull(
                compareBy<DnsServerConfig> { updatedMap[it.id]?.score ?: 0 }
                    .thenByDescending { -(updatedMap[it.id]?.avgLatencyMs ?: 9999) }
            ) ?: return@withContext (null to updatedMap)

        val bestMetrics = updatedMap[bestServer.id]
        val bestLatency = bestMetrics?.avgLatencyMs ?: bestMetrics?.latestLatencyMs

        // Estimate previous active DNS latency for clear gain display
        val prevEntry = candidates.firstOrNull { it.primaryIp == env.activeDnsIp }
        val prevLatency = prevEntry?.let { updatedMap[it.id]?.avgLatencyMs }
            ?: if (env.activeDnsIp.count { it == '.' } == 3) {
                dnsProbeEngine.probeUdp(env.activeDnsIp, "api.bilibili.com", 1800).latencyMs
            } else null

        val gainPercent = if (prevLatency != null && bestLatency != null && prevLatency > bestLatency && prevLatency > 0) {
            (((prevLatency - bestLatency).toFloat() / prevLatency) * 100f).roundToInt().coerceIn(0, 95)
        } else 0

        val summary = if (gainPercent > 5) {
            "综合 B站/小红书/抖音 解析质量最优，预计解析延迟降低 $gainPercent%（${prevLatency}ms -> ${bestLatency}ms）"
        } else {
            "综合延迟 (${bestLatency ?: "--"}ms)、抖动 (${bestMetrics?.jitterMs ?: 0}ms) 与零丢包率评分最高 (${bestMetrics?.score ?: 0}分)"
        }

        val result = OptimizationResult(
            recommendedServer = bestServer,
            recommendedScore = bestMetrics?.score ?: 0,
            recommendedLatencyMs = bestLatency,
            previousDnsName = env.activeDnsName,
            previousLatencyMs = prevLatency,
            estimatedGainPercent = gainPercent,
            summary = summary
        )
        result to updatedMap
    }
}

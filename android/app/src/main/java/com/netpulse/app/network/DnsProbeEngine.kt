package com.netpulse.app.network

import com.netpulse.app.model.DnsProbeMetrics
import com.netpulse.app.model.DnsProbeProtocol
import com.netpulse.app.model.DnsServerConfig
import com.netpulse.app.model.ProbeQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

data class SingleDnsProbeResult(
    val success: Boolean,
    val latencyMs: Int?,
    val resolvedIp: String = "",
    val protocolUsed: String = "UDP",
    val isFakeIp: Boolean = false
)

class DnsProbeEngine {

    private val dohClient = OkHttpClient.Builder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(2500, TimeUnit.MILLISECONDS)
        .callTimeout(3000, TimeUnit.MILLISECONDS)
        .build()

    private val dnsMessageMediaType = "application/dns-message".toMediaType()

    private val probeDomains = listOf(
        "www.bilibili.com",
        "www.xiaohongshu.com",
        "www.douyin.com",
        "www.baidu.com",
        "www.taobao.com"
    )

    suspend fun probeServer(
        server: DnsServerConfig,
        protocol: DnsProbeProtocol = DnsProbeProtocol.AUTO,
        probeDomain: String = probeDomains[Random.nextInt(probeDomains.size)],
        timeoutMs: Int = 2200
    ): SingleDnsProbeResult = withContext(Dispatchers.IO) {
        when (protocol) {
            DnsProbeProtocol.UDP -> probeUdp(server.primaryIp, probeDomain, timeoutMs)
            DnsProbeProtocol.DOH -> {
                if (server.dohUrl.isNotBlank()) {
                    probeDoh(server.dohUrl, probeDomain)
                } else {
                    probeUdp(server.primaryIp, probeDomain, timeoutMs)
                }
            }
            DnsProbeProtocol.AUTO -> {
                val udpRes = probeUdp(server.primaryIp, probeDomain, timeoutMs)
                if (udpRes.success || server.dohUrl.isBlank()) {
                    udpRes
                } else {
                    probeDoh(server.dohUrl, probeDomain)
                }
            }
        }
    }

    fun probeUdp(
        serverIp: String,
        domain: String,
        timeoutMs: Int = 2200
    ): SingleDnsProbeResult {
        var socket: DatagramSocket? = null
        return try {
            val txId = DnsWireProtocol.randomTxId()
            val query = DnsWireProtocol.buildQueryPacket(domain, txId)
            val address = InetAddress.getByName(serverIp)
            socket = DatagramSocket().apply {
                soTimeout = timeoutMs
            }
            val sendPacket = DatagramPacket(query, query.size, address, 53)
            val recvBuf = ByteArray(1024)
            val recvPacket = DatagramPacket(recvBuf, recvBuf.size)

            val startNs = System.nanoTime()
            socket.send(sendPacket)
            socket.receive(recvPacket)
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0).roundToInt().coerceAtLeast(1)

            val parsed = DnsWireProtocol.parseResponse(recvPacket.data, recvPacket.length)
            val firstIp = parsed.ipv4Answers.firstOrNull().orEmpty()
            // Accept NXDOMAIN (rcode 3) for cache-busting uncached probe domains too as valid server response!
            val validReply = parsed.isResponse && parsed.transactionId == txId &&
                (parsed.rcode == 0 || parsed.rcode == 3)
            SingleDnsProbeResult(
                success = validReply,
                latencyMs = if (validReply) elapsedMs else null,
                resolvedIp = firstIp,
                protocolUsed = "UDP",
                isFakeIp = DnsWireProtocol.isFakeIp(firstIp)
            )
        } catch (_: Exception) {
            SingleDnsProbeResult(success = false, latencyMs = null, protocolUsed = "UDP")
        } finally {
            runCatching { socket?.close() }
        }
    }

    fun probeDoh(
        dohUrl: String,
        domain: String
    ): SingleDnsProbeResult {
        return try {
            val txId = DnsWireProtocol.randomTxId()
            val query = DnsWireProtocol.buildQueryPacket(domain, txId)
            val req = Request.Builder()
                .url(dohUrl)
                .header("Accept", "application/dns-message")
                .post(query.toRequestBody(dnsMessageMediaType))
                .build()

            val startNs = System.nanoTime()
            dohClient.newCall(req).execute().use { resp ->
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0).roundToInt().coerceAtLeast(1)
                if (!resp.isSuccessful) {
                    return SingleDnsProbeResult(false, null, protocolUsed = "DoH")
                }
                val bytes = resp.body?.bytes() ?: return SingleDnsProbeResult(false, null, protocolUsed = "DoH")
                val parsed = DnsWireProtocol.parseResponse(bytes)
                val firstIp = parsed.ipv4Answers.firstOrNull().orEmpty()
                val valid = parsed.isResponse && (parsed.rcode == 0 || parsed.rcode == 3)
                SingleDnsProbeResult(
                    success = valid,
                    latencyMs = if (valid) elapsedMs else null,
                    resolvedIp = firstIp,
                    protocolUsed = "DoH",
                    isFakeIp = DnsWireProtocol.isFakeIp(firstIp)
                )
            }
        } catch (_: Exception) {
            SingleDnsProbeResult(false, null, protocolUsed = "DoH")
        }
    }

    /** Sends a cache-busting random subdomain query to measure genuine uncached resolution time */
    suspend fun probeUncachedUdp(
        serverIp: String,
        baseDomain: String = "baidu.com",
        timeoutMs: Int = 2500
    ): SingleDnsProbeResult = withContext(Dispatchers.IO) {
        val nonce = Random.nextInt(100000, 999999)
        probeUdp(serverIp, "np$nonce.$baseDomain", timeoutMs)
    }

    companion object {
        private const val MAX_HISTORY = 20

        fun updateMetrics(
            previous: DnsProbeMetrics?,
            serverId: String,
            result: SingleDnsProbeResult,
            nowMs: Long = System.currentTimeMillis()
        ): DnsProbeMetrics {
            val prevHistory = previous?.historyMs ?: emptyList()
            val sampleVal = if (result.success && result.latencyMs != null) result.latencyMs else -1
            val newHistory = (prevHistory + sampleVal).takeLast(MAX_HISTORY)

            val totalProbes = (previous?.totalProbes ?: 0) + 1
            val failedProbes = (previous?.failedProbes ?: 0) + if (result.success) 0 else 1

            val validSamples = newHistory.filter { it > 0 }
            val avgMs = if (validSamples.isNotEmpty()) validSamples.average().roundToInt() else null
            val minMs = validSamples.minOrNull()
            val latestMs = if (result.success) result.latencyMs else null

            // Jitter = average absolute difference between consecutive valid samples
            var jitterSum = 0
            var jitterCount = 0
            for (i in 1 until validSamples.size) {
                jitterSum += abs(validSamples[i] - validSamples[i - 1])
                jitterCount++
            }
            val jitterMs = if (jitterCount > 0) (jitterSum.toFloat() / jitterCount).roundToInt() else 0

            val windowFailed = newHistory.count { it <= 0 }
            val lossPercent = if (newHistory.isNotEmpty()) {
                (windowFailed * 100f / newHistory.size)
            } else 0f

            val score = calculateCompositeScore(avgMs ?: latestMs, jitterMs, lossPercent)
            val quality = ProbeQuality.fromLatency(latestMs ?: avgMs, lossPercent)

            return DnsProbeMetrics(
                serverId = serverId,
                latestLatencyMs = latestMs,
                avgLatencyMs = avgMs,
                minLatencyMs = minMs,
                jitterMs = jitterMs,
                packetLossPercent = lossPercent,
                totalProbes = totalProbes,
                failedProbes = failedProbes,
                resolvedIpSample = result.resolvedIp.ifBlank { previous?.resolvedIpSample.orEmpty() },
                protocolUsed = result.protocolUsed,
                historyMs = newHistory,
                score = score,
                quality = quality,
                lastProbeTimeMs = nowMs
            )
        }

        fun calculateCompositeScore(avgLatencyMs: Int?, jitterMs: Int, lossPercent: Float): Int {
            if (avgLatencyMs == null || lossPercent >= 100f) return 0
            // Latency component (0..60): 10ms -> 60, 50ms -> 48, 150ms -> 20, 300ms -> 0
            val latScore = (60.0 * (1.0 - ((avgLatencyMs - 8).coerceAtLeast(0) / 260.0))).coerceIn(0.0, 60.0)
            // Jitter component (0..20)
            val jitterScore = (20.0 * (1.0 - (jitterMs / 60.0))).coerceIn(0.0, 20.0)
            // Packet loss component (0..20)
            val lossScore = (20.0 * (1.0 - (lossPercent / 50.0))).coerceIn(0.0, 20.0)
            return (latScore + jitterScore + lossScore).roundToInt().coerceIn(0, 100)
        }
    }
}

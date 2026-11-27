package com.netpulse.app

import com.netpulse.app.data.ChinaCityCatalog
import com.netpulse.app.diagnostics.BaselineSnapshot
import com.netpulse.app.diagnostics.BufferbloatGrade
import com.netpulse.app.diagnostics.DiagnosticAnalyzer
import com.netpulse.app.diagnostics.DnsBenchmarkReport
import com.netpulse.app.diagnostics.HomeNetworkDiagnosticEngine
import com.netpulse.app.diagnostics.IdleStabilityReport
import com.netpulse.app.diagnostics.ProxyEnvironmentReport
import com.netpulse.app.diagnostics.ProxyMode
import com.netpulse.app.diagnostics.SeverityLevel
import com.netpulse.app.diagnostics.ThroughputBufferbloatReport
import com.netpulse.app.diagnostics.WifiRfReport
import com.netpulse.app.network.DnsProbeEngine
import com.netpulse.app.network.DnsWireProtocol
import com.netpulse.app.network.SingleDnsProbeResult
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetPulseCoreTest {

    @Test
    fun dnsWireQueryAndIpv4UdpRoundTrip() {
        val query = DnsWireProtocol.buildQueryPacket("api.bilibili.com", txId = 0x1234)
        assertEquals("api.bilibili.com", DnsWireProtocol.extractQueryDomain(query))

        val srcIp = byteArrayOf(10, 215.toByte(), 173.toByte(), 1)
        val dstIp = byteArrayOf(10, 215.toByte(), 173.toByte(), 2)
        val raw = DnsWireProtocol.buildIpv4UdpPacket(srcIp, dstIp, 54321, 53, query)

        // IPv4 header checksum over header including checksum itself must yield 0
        assertEquals(0, DnsWireProtocol.computeChecksum(raw, 0, 20))

        val parsed = DnsWireProtocol.parseIpv4UdpPacket(raw, raw.size)
        assertNotNull(parsed)
        assertArrayEquals(srcIp, parsed!!.srcIpBytes)
        assertArrayEquals(dstIp, parsed.dstIpBytes)
        assertEquals(54321, parsed.srcPort)
        assertEquals(53, parsed.dstPort)
        assertArrayEquals(query, parsed.payload)
    }

    @Test
    fun fakeIpDetectionMatchesRfc2544Range() {
        assertTrue(DnsWireProtocol.isFakeIp("198.18.0.1"))
        assertTrue(DnsWireProtocol.isFakeIp("198.19.255.254"))
        assertFalse(DnsWireProtocol.isFakeIp("198.20.0.1"))
        assertFalse(DnsWireProtocol.isFakeIp("223.5.5.5"))
        assertFalse(DnsWireProtocol.isFakeIp(null))
    }

    @Test
    fun cityAndDnsCatalogResolvesShanghaiAndAliDnsHangzhou() {
        val sh = ChinaCityCatalog.resolveCity("上海市", "上海")
        assertNotNull(sh)
        assertEquals("上海", sh!!.name)
        assertEquals("SH", sh.provinceId)

        val ali = ChinaCityCatalog.matchKnownDnsByIp("223.5.5.5")
        assertNotNull(ali)
        assertEquals("杭州", ali!!.city)
        assertEquals("ZJ", ali.provinceId)
    }

    @Test
    fun wifiChannelAndCgnatHelpersWorkAccurately() {
        assertEquals(1, HomeNetworkDiagnosticEngine.frequencyToChannel(2412))
        assertEquals(6, HomeNetworkDiagnosticEngine.frequencyToChannel(2437))
        assertEquals(11, HomeNetworkDiagnosticEngine.frequencyToChannel(2462))
        assertEquals(36, HomeNetworkDiagnosticEngine.frequencyToChannel(5180))
        assertEquals(149, HomeNetworkDiagnosticEngine.frequencyToChannel(5745))

        assertTrue(HomeNetworkDiagnosticEngine.isCgnatIp("100.64.12.3"))
        assertTrue(HomeNetworkDiagnosticEngine.isCgnatIp("100.127.0.1"))
        assertFalse(HomeNetworkDiagnosticEngine.isCgnatIp("100.63.1.1"))
    }

    @Test
    fun dnsProbeMetricsRollingAggregation() {
        var m = DnsProbeEngine.updateMetrics(null, "alidns", SingleDnsProbeResult(true, 12))
        m = DnsProbeEngine.updateMetrics(m, "alidns", SingleDnsProbeResult(true, 16))
        m = DnsProbeEngine.updateMetrics(m, "alidns", SingleDnsProbeResult(true, 14))
        assertEquals(14, m.avgLatencyMs)
        assertEquals(12, m.minLatencyMs)
        assertEquals(0f, m.packetLossPercent, 0.01f)
        assertTrue(m.score >= 85)
    }

    @Test
    fun diagnosticAnalyzerDetectsDoubleProxyAndComparesBaselines() {
        assertEquals(BufferbloatGrade.A_PLUS, DiagnosticAnalyzer.gradeBufferbloat(5f))
        assertEquals(BufferbloatGrade.F, DiagnosticAnalyzer.gradeBufferbloat(320f))

        val proxy = ProxyEnvironmentReport(
            osInfo = "Android 15",
            isMainlandChina = true,
            regionLabel = "中国大陆 · 上海",
            proxyMode = ProxyMode.DOUBLE_PROXY,
            hasExternalLocalVpn = true,
            isNetPulseDnsTunnelActive = false,
            detectedTunInterfaces = listOf("tun0"),
            systemHttpProxy = null,
            fakeIpDetected = true,
            fakeIpSampleDomain = "www.google.com",
            fakeIpSampleAddress = "198.18.0.5",
            domesticExitIp = "1.2.3.4",
            domesticExitLocation = "上海 电信",
            overseasExitIp = "5.6.7.8",
            overseasExitLocation = "Japan Tokyo",
            splitRoutingDetected = true,
            softRouterSuspected = true,
            gatewayIp = "192.168.1.1",
            hasIpv6 = true,
            warningBanner = "双重代理预警",
            evidenceNotes = listOf("tun0 + gateway Fake-IP")
        )
        val wifi = WifiRfReport(
            isWifiConnected = true, ssid = "Home5G", bssid = "aa:bb:cc:dd:ee:ff",
            wifiStandardLabel = "Wi-Fi 6 (802.11ax)", bandLabel = "5 GHz",
            frequencyMhz = 5745, channel = 149, channelWidthMhz = 80,
            isCurrentChannelDfs = false, rssiDbm = -55, estimatedSnrDb = 37,
            txLinkSpeedMbps = 866, rxLinkSpeedMbps = 866, interfaceName = "wlan0",
            rxErrors = 0, rxDrops = 0, txErrors = 0, txDrops = 0,
            scanPermissionGranted = true, totalNearbyAps = 6,
            channelCongestion24G = emptyList(), channelCongestion5G = emptyList(),
            recommended24GChannel = 6, recommended5GChannel = 149
        )
        val idle = IdleStabilityReport(
            gatewayPing = null, primaryPublicPing = null, secondaryPublicPing = null,
            ipv6PublicPing = null, tracerouteHops = emptyList(),
            doubleNatDetected = false, softRouterHopDetected = false,
            idleBackgroundKbps = 10f, backgroundTrafficWarning = false,
            wifiRoamingEventsCount = 0, usedPureIpDueToFakeIp = true
        )
        val dns = DnsBenchmarkReport("Fake-IP", "192.168.1.1", false, emptyList(), "223.5.5.5", "阿里DNS", 14)
        val load = ThroughputBufferbloatReport(
            downloadMbps = 180f, uploadMbps = 35f, idleRttMs = 15f,
            loadedDownloadRttMs = 180f, loadedUploadRttMs = 210f,
            downloadBloatDeltaMs = 165f, uploadBloatDeltaMs = 195f,
            responsivenessRpm = 285, grade = BufferbloatGrade.D,
            testEndpointLabel = "Test", bottleneckAttribution = "套娃", ecnNote = ""
        )

        val bottlenecks = DiagnosticAnalyzer.rankBottlenecks(proxy, wifi, idle, dns, load)
        assertTrue(bottlenecks.isNotEmpty())
        assertEquals(SeverityLevel.CRITICAL, bottlenecks.first().severity)
        assertTrue(bottlenecks.first().title.contains("双重代理"))

        val before = BaselineSnapshot(
            timestampMs = 1L, proxyMode = ProxyMode.NO_PROXY, primaryTargetIp = "223.5.5.5",
            wifiStandard = "Wi-Fi 6", wifiChannel = 52, wifiWidthMhz = 40, rssiDbm = -68,
            txLinkSpeedMbps = 240, gatewayAvgMs = 12f, gatewayLossPercent = 2f,
            publicAvgMs = 35f, publicJitterMs = 8f, publicLossPercent = 2f,
            activeDnsUncachedMs = 95, downloadMbps = 120f, uploadMbps = 25f,
            loadedRttMs = 190f, bufferbloatGrade = BufferbloatGrade.D, responsivenessRpm = 315
        )
        val after = before.copy(
            timestampMs = 2L, wifiChannel = 149, wifiWidthMhz = 80, txLinkSpeedMbps = 866,
            gatewayAvgMs = 3f, gatewayLossPercent = 0f, publicAvgMs = 14f, publicJitterMs = 2f,
            publicLossPercent = 0f, activeDnsUncachedMs = 16, downloadMbps = 320f, uploadMbps = 48f,
            loadedRttMs = 28f, bufferbloatGrade = BufferbloatGrade.A, responsivenessRpm = 2142
        )
        val cmp = DiagnosticAnalyzer.compareBaselines(before, after)
        assertTrue(cmp.proxyModeMatched)
        assertTrue(cmp.targetIpMatched)
        assertTrue(cmp.rows.all { it.improved == true })
    }
}

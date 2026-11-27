import XCTest
@testable import NetPulse

final class NetPulseCoreTests: XCTestCase {

    func testDnsQueryPacketAndFakeIpDetection() {
        let query = DnsWireProtocol.buildQueryPacket(domain: "api.bilibili.com", txId: 0x1234)
        XCTAssertGreaterThan(query.count, 20)
        XCTAssertEqual(query[0], 0x12)
        XCTAssertEqual(query[1], 0x34)

        XCTAssertTrue(DnsWireProtocol.isFakeIp("198.18.0.1"))
        XCTAssertTrue(DnsWireProtocol.isFakeIp("198.19.255.254"))
        XCTAssertFalse(DnsWireProtocol.isFakeIp("198.20.0.1"))
        XCTAssertFalse(DnsWireProtocol.isFakeIp("223.5.5.5"))
    }

    func testMobileConfigGenerationContainsManagedDnsPayload() {
        let ali = ChinaCityCatalog.defaultDnsServers.first { $0.id == "alidns" }!
        let data = DnsWireProtocol.generateMobileConfig(for: ali)
        let xml = String(data: data, encoding: .utf8) ?? ""
        XCTAssertTrue(xml.contains("com.apple.dnsSettings.managed"))
        XCTAssertTrue(xml.contains("https://dns.alidns.com/dns-query"))
        XCTAssertTrue(xml.contains("223.5.5.5"))
    }

    func testIcmpChecksumVerification() {
        var packet: [UInt8] = [8, 0, 0, 0, 0x12, 0x34, 0x00, 0x01, 0x4E, 0x50]
        let sum = IcmpPingAndTrace.internetChecksum(packet)
        packet[2] = UInt8((sum >> 8) & 0xFF)
        packet[3] = UInt8(sum & 0xFF)
        XCTAssertEqual(IcmpPingAndTrace.internetChecksum(packet), 0)
    }

    func testCityCatalogAndAliDnsHangzhouMapping() {
        let sh = ChinaCityCatalog.resolveCity(cityRaw: "上海市", provinceRaw: "上海")
        XCTAssertEqual(sh?.name, "上海")
        XCTAssertEqual(sh?.provinceId, "SH")

        let ali = ChinaCityCatalog.matchKnownDnsByIp("223.5.5.5")
        XCTAssertEqual(ali?.city, "杭州")
        XCTAssertEqual(ali?.provinceId, "ZJ")
    }

    func testDoubleProxyRankingAndBaselineComparison() {
        XCTAssertEqual(DiagnosticAnalyzer.gradeBufferbloat(6), .aPlus)
        XCTAssertEqual(DiagnosticAnalyzer.gradeBufferbloat(280), .f)

        let before = BaselineSnapshot(
            timestamp: Date(timeIntervalSince1970: 1),
            proxyMode: .noProxy,
            primaryTargetIp: "223.5.5.5",
            gatewayAvgMs: 12,
            gatewayLossPercent: 2,
            publicAvgMs: 36,
            publicJitterMs: 9,
            publicLossPercent: 2,
            activeDnsUncachedMs: 92,
            downloadMbps: 110,
            uploadMbps: 22,
            loadedRttMs: 185,
            bufferbloatGrade: .d,
            responsivenessRpm: 324
        )
        let after = BaselineSnapshot(
            timestamp: Date(timeIntervalSince1970: 2),
            proxyMode: .noProxy,
            primaryTargetIp: "223.5.5.5",
            gatewayAvgMs: 3,
            gatewayLossPercent: 0,
            publicAvgMs: 14,
            publicJitterMs: 2,
            publicLossPercent: 0,
            activeDnsUncachedMs: 15,
            downloadMbps: 340,
            uploadMbps: 48,
            loadedRttMs: 26,
            bufferbloatGrade: .a,
            responsivenessRpm: 2307
        )
        let cmp = DiagnosticAnalyzer.compareBaselines(before: before, after: after)
        XCTAssertTrue(cmp.proxyModeMatched)
        XCTAssertTrue(cmp.targetIpMatched)
        XCTAssertTrue(cmp.rows.allSatisfy { $0.improved == true })
    }
}

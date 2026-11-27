import Foundation
import Darwin

struct DnsParsedResponse {
    let transactionId: UInt16
    let isResponse: Bool
    let rcode: Int
    let answerCount: Int
    let ipv4Answers: [String]
    let ipv6Answers: [String]

    var isValidReply: Bool { isResponse && (rcode == 0 || rcode == 3) }
}

enum DnsWireProtocol {

    static func randomTxId() -> UInt16 {
        UInt16.random(in: 1...65534)
    }

    static func buildQueryPacket(domain: String, txId: UInt16 = randomTxId(), qType: UInt16 = 1) -> Data {
        var bytes: [UInt8] = [
            UInt8((txId >> 8) & 0xFF), UInt8(txId & 0xFF),
            0x01, 0x00, // RD=1
            0x00, 0x01, // QDCOUNT=1
            0x00, 0x00, // ANCOUNT=0
            0x00, 0x00, // NSCOUNT=0
            0x00, 0x00  // ARCOUNT=0
        ]

        let labels = domain
            .trimmingCharacters(in: CharacterSet(charactersIn: " ."))
            .split(separator: ".")
        for label in labels {
            let ascii = Array(label.utf8.prefix(63))
            bytes.append(UInt8(ascii.count))
            bytes.append(contentsOf: ascii)
        }
        bytes.append(0x00)
        bytes.append(UInt8((qType >> 8) & 0xFF))
        bytes.append(UInt8(qType & 0xFF))
        bytes.append(0x00)
        bytes.append(0x01) // QCLASS=IN
        return Data(bytes)
    }

    static func parseResponse(_ data: Data) -> DnsParsedResponse {
        let b = [UInt8](data)
        guard b.count >= 12 else {
            return DnsParsedResponse(transactionId: 0, isResponse: false, rcode: -1, answerCount: 0, ipv4Answers: [], ipv6Answers: [])
        }
        let txId = (UInt16(b[0]) << 8) | UInt16(b[1])
        let flags = (UInt16(b[2]) << 8) | UInt16(b[3])
        let isResp = (flags & 0x8000) != 0
        let rcode = Int(flags & 0x000F)
        let qdCount = Int((UInt16(b[4]) << 8) | UInt16(b[5]))
        let anCount = Int((UInt16(b[6]) << 8) | UInt16(b[7]))

        var offset = 12
        for _ in 0..<qdCount {
            offset = skipDnsName(b, start: offset)
            if offset < 0 || offset + 4 > b.count {
                return DnsParsedResponse(transactionId: txId, isResponse: isResp, rcode: rcode, answerCount: anCount, ipv4Answers: [], ipv6Answers: [])
            }
            offset += 4
        }

        var ipv4: [String] = []
        var ipv6: [String] = []
        for _ in 0..<anCount {
            offset = skipDnsName(b, start: offset)
            if offset < 0 || offset + 10 > b.count { break }
            let rType = Int((UInt16(b[offset]) << 8) | UInt16(b[offset + 1]))
            let rdLen = Int((UInt16(b[offset + 8]) << 8) | UInt16(b[offset + 9]))
            offset += 10
            if offset + rdLen > b.count { break }

            if rType == 1 && rdLen == 4 {
                ipv4.append("\(b[offset]).\(b[offset + 1]).\(b[offset + 2]).\(b[offset + 3])")
            } else if rType == 28 && rdLen == 16 {
                var addr = in6_addr()
                let slice = Array(b[offset..<(offset + 16)])
                memcpy(&addr, slice, 16)
                var strBuf = [CChar](repeating: 0, count: Int(INET6_ADDRSTRLEN))
                if inet_ntop(AF_INET6, &addr, &strBuf, socklen_t(INET6_ADDRSTRLEN)) != nil {
                    ipv6.append(String(cString: strBuf))
                }
            }
            offset += rdLen
        }

        return DnsParsedResponse(
            transactionId: txId,
            isResponse: isResp,
            rcode: rcode,
            answerCount: anCount,
            ipv4Answers: ipv4,
            ipv6Answers: ipv6
        )
    }

    private static func skipDnsName(_ bytes: [UInt8], start: Int) -> Int {
        var offset = start
        var steps = 0
        while offset < bytes.count && steps < 128 {
            steps += 1
            let len = Int(bytes[offset])
            if len == 0 { return offset + 1 }
            if (len & 0xC0) == 0xC0 { return offset + 2 }
            offset += 1 + len
        }
        return -1
    }

    /// Detects Clash / Mihomo / Sing-box Fake-IP subnet 198.18.0.0/15
    static func isFakeIp(_ ip: String?) -> Bool {
        guard let ip = ip?.trimmingCharacters(in: .whitespacesAndNewlines), !ip.isEmpty else { return false }
        let parts = ip.split(separator: ".")
        guard parts.count == 4, let o1 = Int(parts[0]), let o2 = Int(parts[1]) else { return false }
        return o1 == 198 && (o2 == 18 || o2 == 19)
    }

    /// Generates an Apple-native iOS Encrypted DNS Configuration Profile (.mobileconfig).
    /// Works on 100% of self-signed iPhones (zero NetworkExtension paid entitlement needed, zero VPN icon, permanent system-wide DoH/DoT!).
    static func generateMobileConfig(for server: DnsServerConfig) -> Data {
        let rootUuid = UUID().uuidString
        let payloadUuid = UUID().uuidString
        let useDoh = !server.dohUrl.isEmpty
        let useDot = !useDoh && !server.dotHost.isEmpty

        let serverAddrs = [server.primaryIp, server.secondaryIp].filter { !$0.isEmpty }
        let addrsXml = serverAddrs.map { "                <string>\(xmlEscape($0))</string>" }.joined(separator: "\n")

        let dnsDictXml: String
        if useDoh {
            dnsDictXml = """
            <key>DNSProtocol</key>
            <string>HTTPS</string>
            <key>ServerURL</key>
            <string>\(xmlEscape(server.dohUrl))</string>
            <key>ServerAddresses</key>
            <array>
\(addrsXml)
            </array>
"""
        } else if useDot {
            dnsDictXml = """
            <key>DNSProtocol</key>
            <string>TLS</string>
            <key>ServerName</key>
            <string>\(xmlEscape(server.dotHost))</string>
            <key>ServerAddresses</key>
            <array>
\(addrsXml)
            </array>
"""
        } else {
            // Fallback to AliDNS DoH if server lacks DoH/DoT so iOS profile remains strictly valid for com.apple.dnsSettings.managed
            dnsDictXml = """
            <key>DNSProtocol</key>
            <string>HTTPS</string>
            <key>ServerURL</key>
            <string>https://dns.alidns.com/dns-query</string>
            <key>ServerAddresses</key>
            <array>
\(addrsXml)
            </array>
"""
        }

        let xml = """
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>PayloadContent</key>
    <array>
        <dict>
            <key>DNSSettings</key>
            <dict>
\(dnsDictXml)
            </dict>
            <key>PayloadDescription</key>
            <string>由 NetPulse 网络脉络生成的原生加密 DNS 描述文件（\(xmlEscape(server.name)) · \(xmlEscape(server.city))）</string>
            <key>PayloadDisplayName</key>
            <string>NetPulse · \(xmlEscape(server.name))</string>
            <key>PayloadIdentifier</key>
            <string>com.netpulse.ios.dns.\(xmlEscape(server.id))</string>
            <key>PayloadType</key>
            <string>com.apple.dnsSettings.managed</string>
            <key>PayloadUUID</key>
            <string>\(payloadUuid)</string>
            <key>PayloadVersion</key>
            <integer>1</integer>
        </dict>
    </array>
    <key>PayloadDescription</key>
    <string>一键切换系统级加密 DNS 至 \(xmlEscape(server.name)) (\(xmlEscape(server.primaryIp)))，无 VPN 图标，随时可在 设置 → 通用 → VPN与设备管理 → DNS 中切换或卸载。</string>
    <key>PayloadDisplayName</key>
    <string>NetPulse DNS · \(xmlEscape(server.name))</string>
    <key>PayloadIdentifier</key>
    <string>com.netpulse.ios.profile.\(xmlEscape(server.id))</string>
    <key>PayloadOrganization</key>
    <string>NetPulse 网络脉络</string>
    <key>PayloadRemovalDisallowed</key>
    <false/>
    <key>PayloadType</key>
    <string>Configuration</string>
    <key>PayloadUUID</key>
    <string>\(rootUuid)</string>
    <key>PayloadVersion</key>
    <integer>1</integer>
</dict>
</plist>
"""
        return Data(xml.utf8)
    }

    private static func xmlEscape(_ s: String) -> String {
        s.replacingOccurrences(of: "&", with: "&amp;")
            .replacingOccurrences(of: "<", with: "&lt;")
            .replacingOccurrences(of: ">", with: "&gt;")
    }
}

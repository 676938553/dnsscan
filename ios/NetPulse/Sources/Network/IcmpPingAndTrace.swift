import Foundation
import Darwin

/// Unprivileged iOS ICMP Echo & TTL Traceroute engine.
/// Uses Apple's App-Store-safe SOCK_DGRAM + IPPROTO_ICMP socket (zero root/entitlement required),
/// automatically falling back to non-blocking TCP connect timing if ICMP is filtered by a network.
enum IcmpPingAndTrace {

    static func internetChecksum(_ bytes: [UInt8]) -> UInt16 {
        var sum: UInt32 = 0
        var i = 0
        while i + 1 < bytes.count {
            sum += (UInt32(bytes[i]) << 8) | UInt32(bytes[i + 1])
            i += 2
        }
        if i < bytes.count {
            sum += UInt32(bytes[i]) << 8
        }
        while (sum >> 16) != 0 {
            sum = (sum & 0xFFFF) + (sum >> 16)
        }
        return ~UInt16(sum & 0xFFFF)
    }

    static func singleIcmpEcho(targetIp: String, seq: UInt16 = 1, ttl: Int32 = 64, timeoutMs: Int = 1000) -> (rttMs: Double?, responderIp: String?, isTimeExceeded: Bool) {
        let fd = Darwin.socket(AF_INET, SOCK_DGRAM, IPPROTO_ICMP)
        guard fd >= 0 else { return (nil, nil, false) }
        defer { Darwin.close(fd) }

        var ttlVal = ttl
        setsockopt(fd, IPPROTO_IP, IP_TTL, &ttlVal, socklen_t(MemoryLayout<Int32>.size))

        var tv = timeval(tv_sec: timeoutMs / 1000, tv_usec: Int32((timeoutMs % 1000) * 1000))
        setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))

        var dest = sockaddr_in()
        dest.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        dest.sin_family = sa_family_t(AF_INET)
        dest.sin_port = 0
        guard inet_pton(AF_INET, targetIp, &dest.sin_addr) == 1 else { return (nil, nil, false) }

        let ident = UInt16.random(in: 1...65000)
        var packet: [UInt8] = [
            8, 0, // ICMP Echo Request (type=8, code=0)
            0, 0, // Checksum placeholder
            UInt8((ident >> 8) & 0xFF), UInt8(ident & 0xFF),
            UInt8((seq >> 8) & 0xFF), UInt8(seq & 0xFF),
            0x4E, 0x50, 0x49, 0x4F, 0x53, 0x31, 0x36, 0x21
        ]
        let csum = internetChecksum(packet)
        packet[2] = UInt8((csum >> 8) & 0xFF)
        packet[3] = UInt8(csum & 0xFF)

        let startNs = DispatchTime.now().uptimeNanoseconds
        let sent = withUnsafePointer(to: &dest) { ptr -> Int in
            ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { saPtr in
                Darwin.sendto(fd, packet, packet.count, 0, saPtr, socklen_t(MemoryLayout<sockaddr_in>.size))
            }
        }
        guard sent > 0 else { return (nil, nil, false) }

        var recvBuf = [UInt8](repeating: 0, count: 512)
        var fromAddr = sockaddr_in()
        var fromLen = socklen_t(MemoryLayout<sockaddr_in>.size)

        let received = withUnsafeMutablePointer(to: &fromAddr) { ptr -> Int in
            ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { saPtr in
                Darwin.recvfrom(fd, &recvBuf, recvBuf.count, 0, saPtr, &fromLen)
            }
        }
        guard received > 0 else { return (nil, nil, false) }
        let rttMs = max(0.2, Double(DispatchTime.now().uptimeNanoseconds - startNs) / 1_000_000.0)

        var ipBuf = [CChar](repeating: 0, count: Int(INET_ADDRSTRLEN))
        let responder = inet_ntop(AF_INET, &fromAddr.sin_addr, &ipBuf, socklen_t(INET_ADDRSTRLEN)) != nil
            ? String(cString: ipBuf)
            : nil

        // Parse ICMP type (on Darwin SOCK_DGRAM ICMP, IPv4 header is usually included on recvfrom)
        var icmpOffset = 0
        if received >= 20 && (recvBuf[0] >> 4) == 4 {
            icmpOffset = Int(recvBuf[0] & 0x0F) * 4
        }
        let icmpType = (icmpOffset < received) ? recvBuf[icmpOffset] : 0
        let isTimeExceeded = (icmpType == 11)

        return (rttMs, responder, isTimeExceeded)
    }

    static func singleTcpConnectMs(ip: String, port: UInt16, timeoutMs: Int = 1200) -> Double? {
        let fd = Darwin.socket(AF_INET, SOCK_STREAM, 0)
        guard fd >= 0 else { return nil }
        defer { Darwin.close(fd) }

        let flags = fcntl(fd, F_GETFL, 0)
        _ = fcntl(fd, F_SETFL, flags | O_NONBLOCK)

        var addr = sockaddr_in()
        addr.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        addr.sin_family = sa_family_t(AF_INET)
        addr.sin_port = port.bigEndian
        guard inet_pton(AF_INET, ip, &addr.sin_addr) == 1 else { return nil }

        let startNs = DispatchTime.now().uptimeNanoseconds
        let res = withUnsafePointer(to: &addr) { ptr -> Int32 in
            ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { saPtr in
                Darwin.connect(fd, saPtr, socklen_t(MemoryLayout<sockaddr_in>.size))
            }
        }
        if res == 0 {
            return max(0.3, Double(DispatchTime.now().uptimeNanoseconds - startNs) / 1_000_000.0)
        }
        guard errno == EINPROGRESS else { return nil }

        var pfd = pollfd(fd: fd, events: Int16(POLLOUT), revents: 0)
        let pollRes = poll(&pfd, 1, Int32(timeoutMs))
        guard pollRes > 0 else { return nil }

        var soError: Int32 = 0
        var len = socklen_t(MemoryLayout<Int32>.size)
        getsockopt(fd, SOL_SOCKET, SO_ERROR, &soError, &len)
        guard soError == 0 else { return nil }

        return max(0.3, Double(DispatchTime.now().uptimeNanoseconds - startNs) / 1_000_000.0)
    }

    static func pingBatch(label: String, targetIp: String, count: Int = 30) async -> PingStats {
        var samples: [Double] = []
        var method = "ICMP"

        // Probe first packet to verify ICMP reachability; fall back cleanly to TCP if ICMP blocked
        let probe0 = singleIcmpEcho(targetIp: targetIp, seq: 1, timeoutMs: 900)
        let useIcmp = probe0.rttMs != nil
        if let first = probe0.rttMs {
            samples.append(first)
        }

        if useIcmp {
            for seq in 2...max(2, count) {
                try? await Task.sleep(nanoseconds: 120_000_000)
                let res = singleIcmpEcho(targetIp: targetIp, seq: UInt16(seq), timeoutMs: 900)
                if let rtt = res.rttMs {
                    samples.append(rtt)
                }
            }
        } else {
            method = "TCP-Fallback"
            let port: UInt16 = ChinaCityCatalog.isPrivateIpv4(targetIp) ? 80 : 53
            let fallbackCount = min(count, 15)
            for _ in 0..<fallbackCount {
                if let ms = singleTcpConnectMs(ip: targetIp, port: port, timeoutMs: 1000) {
                    samples.append(ms)
                }
                try? await Task.sleep(nanoseconds: 120_000_000)
            }
            let loss = Double(fallbackCount - samples.count) * 100.0 / Double(fallbackCount)
            return PingStats(
                targetLabel: label,
                targetIp: targetIp,
                sent: fallbackCount,
                received: samples.count,
                lossPercent: loss,
                minMs: samples.min(),
                avgMs: samples.isEmpty ? nil : samples.reduce(0, +) / Double(samples.count),
                maxMs: samples.max(),
                jitterMs: computeJitter(samples),
                methodUsed: method
            )
        }

        let loss = Double(max(0, count - samples.count)) * 100.0 / Double(count)
        return PingStats(
            targetLabel: label,
            targetIp: targetIp,
            sent: count,
            received: samples.count,
            lossPercent: loss,
            minMs: samples.min(),
            avgMs: samples.isEmpty ? nil : samples.reduce(0, +) / Double(samples.count),
            maxMs: samples.max(),
            jitterMs: computeJitter(samples),
            methodUsed: method
        )
    }

    static func first5HopTraceroute(targetIp: String) -> [TracerouteHop] {
        var hops: [TracerouteHop] = []
        for ttl in Int32(1)...Int32(5) {
            let res = singleIcmpEcho(targetIp: targetIp, seq: UInt16(ttl), ttl: ttl, timeoutMs: 1000)
            if let ip = res.responderIp {
                let isPrivate = ChinaCityCatalog.isPrivateIpv4(ip)
                let isCgnat = ChinaCityCatalog.isCgnatIp(ip)
                let cls: String
                if ip == targetIp {
                    cls = "目标公网节点"
                } else if ttl == 1 && isPrivate {
                    cls = "本地路由器 / 软路由网关"
                } else if ttl == 2 && isPrivate {
                    cls = "上游路由 / 光猫路由层 (疑似双重 NAT)"
                } else if isPrivate {
                    cls = "局域网内网转发跳"
                } else if isCgnat {
                    cls = "运营商城域网 CGNAT (100.64.x.x)"
                } else {
                    cls = "运营商骨干 / 接入节点 (ISP)"
                }
                hops.append(TracerouteHop(ttl: Int(ttl), ip: ip, rttMs: res.rttMs, classification: cls, isPrivateLan: isPrivate))
                if ip == targetIp { break }
            } else {
                hops.append(TracerouteHop(ttl: Int(ttl), ip: "*", rttMs: nil, classification: "节点禁 Ping / 超时", isPrivateLan: false))
            }
        }
        return hops
    }

    static func singleSampleMs(targetIp: String) -> Double? {
        if let icmp = singleIcmpEcho(targetIp: targetIp, timeoutMs: 900).rttMs {
            return icmp
        }
        let port: UInt16 = ChinaCityCatalog.isPrivateIpv4(targetIp) ? 80 : 53
        return singleTcpConnectMs(ip: targetIp, port: port, timeoutMs: 1000)
    }

    private static func computeJitter(_ samples: [Double]) -> Double? {
        guard samples.count >= 2 else { return samples.isEmpty ? nil : 0 }
        var diffSum = 0.0
        for i in 1..<samples.count {
            diffSum += abs(samples[i] - samples[i - 1])
        }
        return diffSum / Double(samples.count - 1)
    }
}

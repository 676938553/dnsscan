import Foundation
import Network
import Darwin
import CFNetwork

struct GeoLookupInfo {
    let ip: String
    let country: String
    let province: String
    let city: String
    let isp: String
    let location: GeoPoint?
    let provinceId: String?
}

struct InterfaceSnapshot {
    let localIpv4: String
    let localIpv6: String
    let activeInterface: String
    let estimatedGateway: String
    let tunInterfaces: [String]
    let totalBytesIn: UInt64
    let totalBytesOut: UInt64
}

final class NetworkEnvironmentDetector {

    private let session: URLSession = {
        let cfg = URLSessionConfiguration.ephemeral
        cfg.timeoutIntervalForRequest = 4.0
        cfg.timeoutIntervalForResource = 5.0
        return URLSession(configuration: cfg)
    }()

    private var cachedGeo: GeoLookupInfo?
    private var lastGeoFetch: Date = .distantPast
    private let pathMonitor = NWPathMonitor()
    private let monitorQueue = DispatchQueue(label: "com.netpulse.pathmonitor")
    private var latestPath: NWPath?

    var onPathChanged: (() -> Void)?

    init() {
        pathMonitor.pathUpdateHandler = { [weak self] path in
            self?.latestPath = path
            self?.onPathChanged?()
        }
        pathMonitor.start(queue: monitorQueue)
    }

    deinit {
        pathMonitor.cancel()
    }

    func inspectInterfaces() -> InterfaceSnapshot {
        var ipv4 = "--"
        var ipv6 = ""
        var activeIface = ""
        var estGateway = ""
        var tunList: [String] = []
        var bytesIn: UInt64 = 0
        var bytesOut: UInt64 = 0

        var ifaddrPtr: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifaddrPtr) == 0, let first = ifaddrPtr else {
            return InterfaceSnapshot(localIpv4: "--", localIpv6: "", activeInterface: "", estimatedGateway: "", tunInterfaces: [], totalBytesIn: 0, totalBytesOut: 0)
        }
        defer { freeifaddrs(first) }

        var ptr: UnsafeMutablePointer<ifaddrs>? = first
        while let current = ptr {
            let flags = Int32(current.pointee.ifa_flags)
            let isUp = (flags & IFF_UP) != 0 && (flags & IFF_RUNNING) != 0
            let isLoopback = (flags & IFF_LOOPBACK) != 0
            let name = String(cString: current.pointee.ifa_name)

            if isUp && !isLoopback, let addr = current.pointee.ifa_addr {
                let family = addr.pointee.sa_family

                if family == UInt8(AF_LINK), let dataPtr = current.pointee.ifa_data {
                    let ifData = dataPtr.assumingMemoryBound(to: if_data.self).pointee
                    if name.hasPrefix("en") || name.hasPrefix("pdp_ip") {
                        bytesIn += UInt64(ifData.ifi_ibytes)
                        bytesOut += UInt64(ifData.ifi_obytes)
                    }
                }

                // Detect active VPN / TUN virtual interfaces (utun / ipsec / ppp / wg)
                if (name.hasPrefix("utun") || name.hasPrefix("ipsec") || name.hasPrefix("ppp") || name.hasPrefix("wg")) &&
                    (family == UInt8(AF_INET) || family == UInt8(AF_INET6)) {
                    var ipStr = ""
                    if family == UInt8(AF_INET) {
                        var sin = addr.withMemoryRebound(to: sockaddr_in.self, capacity: 1) { $0.pointee }
                        var buf = [CChar](repeating: 0, count: Int(INET_ADDRSTRLEN))
                        if inet_ntop(AF_INET, &sin.sin_addr, &buf, socklen_t(INET_ADDRSTRLEN)) != nil {
                            ipStr = String(cString: buf)
                        }
                    }
                    // Exclude Apple's internal link-local-only utun interfaces that have no IPv4 tunnel address
                    if !ipStr.isEmpty && !ipStr.hasPrefix("169.254.") {
                        if !tunList.contains("\(name)(\(ipStr))") {
                            tunList.append("\(name)(\(ipStr))")
                        }
                    }
                }

                if family == UInt8(AF_INET) && (name == "en0" || (activeIface.isEmpty && name.hasPrefix("pdp_ip"))) {
                    var sin = addr.withMemoryRebound(to: sockaddr_in.self, capacity: 1) { $0.pointee }
                    var buf = [CChar](repeating: 0, count: Int(INET_ADDRSTRLEN))
                    if inet_ntop(AF_INET, &sin.sin_addr, &buf, socklen_t(INET_ADDRSTRLEN)) != nil {
                        ipv4 = String(cString: buf)
                        activeIface = name
                        if name == "en0" {
                            let parts = ipv4.split(separator: ".")
                            if parts.count == 4 {
                                estGateway = "\(parts[0]).\(parts[1]).\(parts[2]).1"
                            }
                        }
                    }
                } else if family == UInt8(AF_INET6) && ipv6.isEmpty && (name == "en0" || name.hasPrefix("pdp_ip")) {
                    var sin6 = addr.withMemoryRebound(to: sockaddr_in6.self, capacity: 1) { $0.pointee }
                    var buf = [CChar](repeating: 0, count: Int(INET6_ADDRSTRLEN))
                    if inet_ntop(AF_INET6, &sin6.sin6_addr, &buf, socklen_t(INET6_ADDRSTRLEN)) != nil {
                        let candidate = String(cString: buf)
                        if !candidate.hasPrefix("fe80") {
                            ipv6 = candidate
                        }
                    }
                }
            }
            ptr = current.pointee.ifa_next
        }

        return InterfaceSnapshot(
            localIpv4: ipv4,
            localIpv6: ipv6,
            activeInterface: activeIface,
            estimatedGateway: estGateway,
            tunInterfaces: tunList,
            totalBytesIn: bytesIn,
            totalBytesOut: bytesOut
        )
    }

    func detectSystemHttpProxy() -> String? {
        guard let proxyDict = CFNetworkCopySystemProxySettings()?.takeRetainedValue() as? [String: Any] else {
            return nil
        }
        if let httpEnable = proxyDict["HTTPEnable"] as? Int, httpEnable == 1,
           let host = proxyDict["HTTPProxy"] as? String, !host.isEmpty {
            let port = proxyDict["HTTPPort"] as? Int ?? 0
            return "\(host):\(port)"
        }
        if let socksEnable = proxyDict["SOCKSEnable"] as? Int, socksEnable == 1,
           let host = proxyDict["SOCKSProxy"] as? String, !host.isEmpty {
            let port = proxyDict["SOCKSPort"] as? Int ?? 0
            return "SOCKS \(host):\(port)"
        }
        return nil
    }

    func currentPathInfo() -> (connected: Bool, transport: NetworkTransportType, isExpensive: Bool, isConstrained: Bool) {
        guard let path = latestPath else { return (true, .wifi, false, false) }
        let connected = path.status == .satisfied
        let transport: NetworkTransportType
        if path.usesInterfaceType(.wifi) { transport = .wifi }
        else if path.usesInterfaceType(.cellular) { transport = .cellular }
        else if path.usesInterfaceType(.wiredEthernet) { transport = .wired }
        else if path.usesInterfaceType(.other) { transport = .vpn }
        else { transport = .unknown }
        return (connected, transport, path.isExpensive, path.isConstrained)
    }

    func detectEnvironment(activeProfile: ActiveDnsProfileState, forceGeoRefresh: Bool = false) async -> NetworkEnvironment {
        let iface = inspectInterfaces()
        let pathInfo = currentPathInfo()
        let systemDns = NPSystemDnsReader.currentSystemDnsServers()
        let httpProxy = detectSystemHttpProxy()

        // Try TTL=1 ICMP discovery to get true gateway IP if available, else subnet .1 estimate
        var gateway = iface.estimatedGateway
        if pathInfo.transport == .wifi {
            let hop1 = IcmpPingAndTrace.singleIcmpEcho(targetIp: "223.5.5.5", seq: 1, ttl: 1, timeoutMs: 450)
            if let gw = hop1.responderIp, ChinaCityCatalog.isPrivateIpv4(gw) {
                gateway = gw
            }
        }

        let now = Date()
        let geo: GeoLookupInfo?
        if pathInfo.connected && (forceGeoRefresh || cachedGeo == nil || now.timeIntervalSince(lastGeoFetch) > 60) {
            if let fetched = await fetchPublicGeoInfo() {
                cachedGeo = fetched
                lastGeoFetch = now
                geo = fetched
            } else {
                geo = cachedGeo
            }
        } else {
            geo = cachedGeo
        }

        let cityNode: CityNode
        if let g = geo {
            cityNode = ChinaCityCatalog.resolveCity(cityRaw: g.city, provinceRaw: g.province)
                ?? g.location.map { ChinaCityCatalog.nearestCity(to: $0) }
                ?? ChinaCityCatalog.shanghai
        } else {
            cityNode = ChinaCityCatalog.shanghai
        }

        var activeDnsIp = systemDns.first ?? gateway
        var activeDnsName = "系统默认 DNS"
        var activeDnsCity = cityNode.name
        var activeDnsProvId = cityNode.provinceId
        var activeDnsLoc = cityNode.location

        if activeProfile.isProfileGenerated && !activeProfile.selectedUpstreamIp.isEmpty {
            activeDnsIp = activeProfile.selectedUpstreamIp
            activeDnsName = "\(activeProfile.selectedServerName) (描述文件)"
            if let known = ChinaCityCatalog.matchKnownDnsByIp(activeDnsIp) {
                activeDnsCity = known.city
                activeDnsProvId = known.provinceId
                activeDnsLoc = known.location
            }
        } else if !activeDnsIp.isEmpty {
            if let known = ChinaCityCatalog.matchKnownDnsByIp(activeDnsIp) {
                activeDnsName = known.name
                activeDnsCity = known.city
                activeDnsProvId = known.provinceId
                activeDnsLoc = known.location
            } else if DnsWireProtocol.isFakeIp(activeDnsIp) {
                activeDnsName = "代理 Fake-IP DNS"
                activeDnsCity = "\(cityNode.name) (代理接管)"
            } else if ChinaCityCatalog.isPrivateIpv4(activeDnsIp) {
                activeDnsName = "本地路由器网关 DNS"
                activeDnsCity = "\(cityNode.name) (局域网)"
            } else {
                activeDnsName = "运营商 DNS (\(activeDnsIp))"
            }
        }

        return NetworkEnvironment(
            isConnected: pathInfo.connected,
            transportType: pathInfo.transport,
            interfaceName: iface.activeInterface,
            localIpv4: iface.localIpv4,
            localIpv6: iface.localIpv6,
            gatewayIp: gateway,
            publicIp: geo?.ip ?? (pathInfo.connected ? "获取失败" : "未联网"),
            isp: geo?.isp.isEmpty == false ? geo!.isp : (pathInfo.connected ? "宽带/移动运营商" : "--"),
            country: geo?.country ?? "中国",
            province: geo?.province.isEmpty == false ? geo!.province : cityNode.provinceName,
            provinceId: cityNode.provinceId,
            city: cityNode.name,
            location: cityNode.location,
            systemDnsServers: systemDns,
            activeDnsIp: activeDnsIp,
            activeDnsName: activeDnsName,
            activeDnsCity: activeDnsCity,
            activeDnsProvinceId: activeDnsProvId,
            activeDnsLocation: activeDnsLoc,
            detectedTunInterfaces: iface.tunInterfaces,
            systemHttpProxy: httpProxy,
            lastUpdated: now,
            isGeoResolved: geo != nil
        )
    }

    func fetchDomesticGeoInfo() async -> GeoLookupInfo? {
        if let url = URL(string: "https://whois.pconline.com.cn/ipJson.jsp?json=true"),
           let (data, resp) = try? await session.data(from: url),
           (resp as? HTTPURLResponse)?.statusCode == 200 {
            let gbkEnc = String.Encoding(rawValue: CFStringConvertEncodingToNSStringEncoding(CFStringEncoding(CFStringEncodings.GB_18030_2000.rawValue)))
            let text = String(data: data, encoding: .utf8) ?? String(data: data, encoding: gbkEnc) ?? ""
            if let jsonData = text.data(using: .utf8),
               let obj = try? JSONSerialization.jsonObject(with: jsonData) as? [String: Any],
               let ip = obj["ip"] as? String, !ip.isEmpty {
                let prov = ((obj["pro"] as? String) ?? "").replacingOccurrences(of: "省", with: "").replacingOccurrences(of: "市", with: "")
                let city = ((obj["city"] as? String) ?? "").replacingOccurrences(of: "市", with: "")
                let addr = (obj["addr"] as? String) ?? ""
                let isp = addr.split(separator: " ").last.map(String.init) ?? "中国运营商"
                let node = ChinaCityCatalog.resolveCity(cityRaw: city, provinceRaw: prov)
                return GeoLookupInfo(
                    ip: ip, country: "中国",
                    province: prov.isEmpty ? (node?.provinceName ?? "上海") : prov,
                    city: city.isEmpty ? (node?.name ?? "上海") : city,
                    isp: isp, location: node?.location, provinceId: node?.provinceId
                )
            }
        }
        if let url = URL(string: "https://myip.ipip.net/json"),
           let (data, resp) = try? await session.data(from: url),
           (resp as? HTTPURLResponse)?.statusCode == 200,
           let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
           let d = root["data"] as? [String: Any],
           let ip = d["ip"] as? String, !ip.isEmpty {
            let loc = d["location"] as? [String] ?? []
            let country = loc.indices.contains(0) ? loc[0] : "中国"
            let prov = loc.indices.contains(1) ? loc[1] : ""
            let city = loc.indices.contains(2) ? loc[2] : ""
            let isp = loc.indices.contains(4) && !loc[4].isEmpty ? loc[4] : (loc.indices.contains(3) ? loc[3] : "")
            let node = ChinaCityCatalog.resolveCity(cityRaw: city, provinceRaw: prov)
            return GeoLookupInfo(ip: ip, country: country, province: prov, city: city.isEmpty ? (node?.name ?? "") : city, isp: isp, location: node?.location, provinceId: node?.provinceId)
        }
        return nil
    }

    func fetchOverseasGeoInfo() async -> GeoLookupInfo? {
        if let url = URL(string: "https://api.ip.sb/geoip"),
           let (data, resp) = try? await session.data(from: url),
           (resp as? HTTPURLResponse)?.statusCode == 200,
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
           let ip = obj["ip"] as? String, !ip.isEmpty {
            let country = (obj["country"] as? String) ?? ""
            let region = (obj["region"] as? String) ?? ""
            let city = (obj["city"] as? String) ?? ""
            let isp = (obj["organization"] as? String) ?? (obj["isp"] as? String) ?? ""
            let pt: GeoPoint?
            if let lat = obj["latitude"] as? Double, let lon = obj["longitude"] as? Double {
                pt = GeoPoint(lon: lon, lat: lat)
            } else { pt = nil }
            let node = ChinaCityCatalog.resolveCity(cityRaw: city, provinceRaw: region)
            return GeoLookupInfo(ip: ip, country: country, province: region, city: node?.name ?? city, isp: isp, location: node?.location ?? pt, provinceId: node?.provinceId)
        }
        return nil
    }

    func fetchPublicGeoInfo() async -> GeoLookupInfo? {
        if let dom = await fetchDomesticGeoInfo() { return dom }
        return await fetchOverseasGeoInfo()
    }

    func lookupIpGeoQuick(_ ip: String) async -> GeoLookupInfo? {
        guard !ip.isEmpty, !ChinaCityCatalog.isPrivateIpv4(ip), !DnsWireProtocol.isFakeIp(ip),
              let url = URL(string: "https://whois.pconline.com.cn/ipJson.jsp?ip=\(ip)&json=true"),
              let (data, resp) = try? await session.data(from: url),
              (resp as? HTTPURLResponse)?.statusCode == 200 else { return nil }
        let gbkEnc = String.Encoding(rawValue: CFStringConvertEncodingToNSStringEncoding(CFStringEncoding(CFStringEncodings.GB_18030_2000.rawValue)))
        let text = String(data: data, encoding: .utf8) ?? String(data: data, encoding: gbkEnc) ?? ""
        guard let jd = text.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: jd) as? [String: Any] else { return nil }
        let prov = ((obj["pro"] as? String) ?? "").replacingOccurrences(of: "省", with: "").replacingOccurrences(of: "市", with: "")
        let city = ((obj["city"] as? String) ?? "").replacingOccurrences(of: "市", with: "")
        let node = ChinaCityCatalog.resolveCity(cityRaw: city, provinceRaw: prov)
        return GeoLookupInfo(ip: ip, country: "中国", province: prov, city: node?.name ?? city, isp: "", location: node?.location, provinceId: node?.provinceId)
    }
}

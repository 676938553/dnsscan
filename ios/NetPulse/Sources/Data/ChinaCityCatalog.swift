import Foundation

enum ChinaCityCatalog {

    static let cities: [CityNode] = [
        // Tier 1 hubs
        CityNode(name: "北京", provinceId: "BJ", provinceName: "北京市", location: GeoPoint(lon: 116.40, lat: 39.90), tier: 1, aliases: ["Beijing", "BJ"]),
        CityNode(name: "上海", provinceId: "SH", provinceName: "上海市", location: GeoPoint(lon: 121.47, lat: 31.23), tier: 1, aliases: ["Shanghai", "SH"]),
        CityNode(name: "广州", provinceId: "GD", provinceName: "广东省", location: GeoPoint(lon: 113.26, lat: 23.13), tier: 1, aliases: ["Guangzhou", "Canton"]),
        CityNode(name: "深圳", provinceId: "GD", provinceName: "广东省", location: GeoPoint(lon: 114.06, lat: 22.54), tier: 1, aliases: ["Shenzhen"]),
        CityNode(name: "杭州", provinceId: "ZJ", provinceName: "浙江省", location: GeoPoint(lon: 120.15, lat: 30.27), tier: 1, aliases: ["Hangzhou"]),
        CityNode(name: "成都", provinceId: "SC", provinceName: "四川省", location: GeoPoint(lon: 104.07, lat: 30.67), tier: 1, aliases: ["Chengdu"]),
        CityNode(name: "南京", provinceId: "JS", provinceName: "江苏省", location: GeoPoint(lon: 118.80, lat: 32.06), tier: 1, aliases: ["Nanjing"]),
        CityNode(name: "武汉", provinceId: "HB", provinceName: "湖北省", location: GeoPoint(lon: 114.30, lat: 30.59), tier: 1, aliases: ["Wuhan"]),
        CityNode(name: "重庆", provinceId: "CQ", provinceName: "重庆市", location: GeoPoint(lon: 106.55, lat: 29.56), tier: 1, aliases: ["Chongqing"]),
        CityNode(name: "西安", provinceId: "SN", provinceName: "陕西省", location: GeoPoint(lon: 108.94, lat: 34.34), tier: 1, aliases: ["Xi'an", "Xian"]),
        CityNode(name: "天津", provinceId: "TJ", provinceName: "天津市", location: GeoPoint(lon: 117.20, lat: 39.08), tier: 1, aliases: ["Tianjin"]),
        CityNode(name: "香港", provinceId: "HK", provinceName: "香港特别行政区", location: GeoPoint(lon: 114.17, lat: 22.32), tier: 1, aliases: ["Hong Kong", "HongKong"]),
        CityNode(name: "台北", provinceId: "TW", provinceName: "台湾省", location: GeoPoint(lon: 121.56, lat: 25.03), tier: 1, aliases: ["Taipei"]),

        // Tier 2 capitals & regional centers
        CityNode(name: "苏州", provinceId: "JS", provinceName: "江苏省", location: GeoPoint(lon: 120.59, lat: 31.30), tier: 2, aliases: ["Suzhou"]),
        CityNode(name: "宁波", provinceId: "ZJ", provinceName: "浙江省", location: GeoPoint(lon: 121.55, lat: 29.87), tier: 2, aliases: ["Ningbo"]),
        CityNode(name: "青岛", provinceId: "SD", provinceName: "山东省", location: GeoPoint(lon: 120.38, lat: 36.07), tier: 2, aliases: ["Qingdao"]),
        CityNode(name: "济南", provinceId: "SD", provinceName: "山东省", location: GeoPoint(lon: 117.12, lat: 36.65), tier: 2, aliases: ["Jinan"]),
        CityNode(name: "郑州", provinceId: "HEN", provinceName: "河南省", location: GeoPoint(lon: 113.62, lat: 34.75), tier: 2, aliases: ["Zhengzhou"]),
        CityNode(name: "长沙", provinceId: "HN", provinceName: "湖南省", location: GeoPoint(lon: 112.94, lat: 28.23), tier: 2, aliases: ["Changsha"]),
        CityNode(name: "合肥", provinceId: "AH", provinceName: "安徽省", location: GeoPoint(lon: 117.23, lat: 31.82), tier: 2, aliases: ["Hefei"]),
        CityNode(name: "福州", provinceId: "FJ", provinceName: "福建省", location: GeoPoint(lon: 119.30, lat: 26.08), tier: 2, aliases: ["Fuzhou"]),
        CityNode(name: "厦门", provinceId: "FJ", provinceName: "福建省", location: GeoPoint(lon: 118.09, lat: 24.48), tier: 2, aliases: ["Xiamen"]),
        CityNode(name: "南昌", provinceId: "JX", provinceName: "江西省", location: GeoPoint(lon: 115.86, lat: 28.68), tier: 2, aliases: ["Nanchang"]),
        CityNode(name: "沈阳", provinceId: "LN", provinceName: "辽宁省", location: GeoPoint(lon: 123.43, lat: 41.80), tier: 2, aliases: ["Shenyang"]),
        CityNode(name: "大连", provinceId: "LN", provinceName: "辽宁省", location: GeoPoint(lon: 121.61, lat: 38.91), tier: 2, aliases: ["Dalian"]),
        CityNode(name: "哈尔滨", provinceId: "HLJ", provinceName: "黑龙江省", location: GeoPoint(lon: 126.64, lat: 45.75), tier: 2, aliases: ["Harbin"]),
        CityNode(name: "长春", provinceId: "JL", provinceName: "吉林省", location: GeoPoint(lon: 125.32, lat: 43.82), tier: 2, aliases: ["Changchun"]),
        CityNode(name: "石家庄", provinceId: "HEB", provinceName: "河北省", location: GeoPoint(lon: 114.51, lat: 38.04), tier: 2, aliases: ["Shijiazhuang"]),
        CityNode(name: "太原", provinceId: "SX", provinceName: "山西省", location: GeoPoint(lon: 112.55, lat: 37.87), tier: 2, aliases: ["Taiyuan"]),
        CityNode(name: "呼和浩特", provinceId: "IM", provinceName: "内蒙古自治区", location: GeoPoint(lon: 111.75, lat: 40.84), tier: 2, aliases: ["Hohhot"]),
        CityNode(name: "昆明", provinceId: "YN", provinceName: "云南省", location: GeoPoint(lon: 102.83, lat: 24.88), tier: 2, aliases: ["Kunming"]),
        CityNode(name: "贵阳", provinceId: "GZ", provinceName: "贵州省", location: GeoPoint(lon: 106.63, lat: 26.65), tier: 2, aliases: ["Guiyang"]),
        CityNode(name: "南宁", provinceId: "GX", provinceName: "广西壮族自治区", location: GeoPoint(lon: 108.37, lat: 22.82), tier: 2, aliases: ["Nanning"]),
        CityNode(name: "海口", provinceId: "HI", provinceName: "海南省", location: GeoPoint(lon: 110.20, lat: 20.04), tier: 2, aliases: ["Haikou"]),
        CityNode(name: "兰州", provinceId: "GS", provinceName: "甘肃省", location: GeoPoint(lon: 103.83, lat: 36.06), tier: 2, aliases: ["Lanzhou"]),
        CityNode(name: "西宁", provinceId: "QH", provinceName: "青海省", location: GeoPoint(lon: 101.78, lat: 36.62), tier: 2, aliases: ["Xining"]),
        CityNode(name: "银川", provinceId: "NX", provinceName: "宁夏回族自治区", location: GeoPoint(lon: 106.23, lat: 38.49), tier: 2, aliases: ["Yinchuan"]),
        CityNode(name: "乌鲁木齐", provinceId: "XJ", provinceName: "新疆维吾尔自治区", location: GeoPoint(lon: 87.62, lat: 43.83), tier: 2, aliases: ["Urumqi"]),
        CityNode(name: "拉萨", provinceId: "XZ", provinceName: "西藏自治区", location: GeoPoint(lon: 91.17, lat: 29.65), tier: 2, aliases: ["Lhasa"]),
        CityNode(name: "澳门", provinceId: "MO", provinceName: "澳门特别行政区", location: GeoPoint(lon: 113.54, lat: 22.19), tier: 2, aliases: ["Macau", "Macao"]),

        // Tier 3 prefecture cities
        CityNode(name: "无锡", provinceId: "JS", provinceName: "江苏省", location: GeoPoint(lon: 120.31, lat: 31.49), tier: 3, aliases: ["Wuxi"]),
        CityNode(name: "常州", provinceId: "JS", provinceName: "江苏省", location: GeoPoint(lon: 119.97, lat: 31.81), tier: 3, aliases: ["Changzhou"]),
        CityNode(name: "南通", provinceId: "JS", provinceName: "江苏省", location: GeoPoint(lon: 120.89, lat: 31.98), tier: 3, aliases: ["Nantong"]),
        CityNode(name: "温州", provinceId: "ZJ", provinceName: "浙江省", location: GeoPoint(lon: 120.70, lat: 28.00), tier: 3, aliases: ["Wenzhou"]),
        CityNode(name: "嘉兴", provinceId: "ZJ", provinceName: "浙江省", location: GeoPoint(lon: 120.76, lat: 30.75), tier: 3, aliases: ["Jiaxing"]),
        CityNode(name: "绍兴", provinceId: "ZJ", provinceName: "浙江省", location: GeoPoint(lon: 120.58, lat: 30.00), tier: 3, aliases: ["Shaoxing"]),
        CityNode(name: "东莞", provinceId: "GD", provinceName: "广东省", location: GeoPoint(lon: 113.75, lat: 23.02), tier: 3, aliases: ["Dongguan"]),
        CityNode(name: "佛山", provinceId: "GD", provinceName: "广东省", location: GeoPoint(lon: 113.12, lat: 23.02), tier: 3, aliases: ["Foshan"]),
        CityNode(name: "珠海", provinceId: "GD", provinceName: "广东省", location: GeoPoint(lon: 113.58, lat: 22.27), tier: 3, aliases: ["Zhuhai"]),
        CityNode(name: "泉州", provinceId: "FJ", provinceName: "福建省", location: GeoPoint(lon: 118.68, lat: 24.87), tier: 3, aliases: ["Quanzhou"]),
        CityNode(name: "烟台", provinceId: "SD", provinceName: "山东省", location: GeoPoint(lon: 121.45, lat: 37.46), tier: 3, aliases: ["Yantai"]),
        CityNode(name: "洛阳", provinceId: "HEN", provinceName: "河南省", location: GeoPoint(lon: 112.45, lat: 34.62), tier: 3, aliases: ["Luoyang"]),
        CityNode(name: "三亚", provinceId: "HI", provinceName: "海南省", location: GeoPoint(lon: 109.51, lat: 18.25), tier: 3, aliases: ["Sanya"]),
        CityNode(name: "高雄", provinceId: "TW", provinceName: "台湾省", location: GeoPoint(lon: 120.30, lat: 22.63), tier: 3, aliases: ["Kaohsiung"])
    ]

    static let shanghai: CityNode = cities.first(where: { $0.name == "上海" })!

    static func resolveCity(cityRaw: String?, provinceRaw: String? = nil) -> CityNode? {
        let cleanedCity = (cityRaw ?? "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "特别行政区", with: "")
            .replacingOccurrences(of: "市", with: "")
        if !cleanedCity.isEmpty {
            if let hit = cities.first(where: { node in
                node.name == cleanedCity ||
                cleanedCity.contains(node.name) ||
                node.aliases.contains(where: { $0.caseInsensitiveCompare(cleanedCity) == .orderedSame })
            }) {
                return hit
            }
        }
        let cleanedProv = (provinceRaw ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if !cleanedProv.isEmpty {
            let provMap: [String: String] = [
                "北京": "北京", "上海": "上海", "天津": "天津", "重庆": "重庆",
                "浙江": "杭州", "江苏": "南京", "广东": "广州", "四川": "成都",
                "湖北": "武汉", "湖南": "长沙", "陕西": "西安", "山东": "济南",
                "河南": "郑州", "安徽": "合肥", "福建": "福州", "江西": "南昌",
                "辽宁": "沈阳", "吉林": "长春", "黑龙江": "哈尔滨", "河北": "石家庄",
                "山西": "太原", "内蒙古": "呼和浩特", "云南": "昆明", "贵州": "贵阳",
                "广西": "南宁", "海南": "海口", "甘肃": "兰州", "青海": "西宁",
                "宁夏": "银川", "新疆": "乌鲁木齐", "西藏": "拉萨", "香港": "香港",
                "澳门": "澳门", "台湾": "台北"
            ]
            for (k, cap) in provMap where cleanedProv.contains(k) {
                if let hit = cities.first(where: { $0.name == cap }) { return hit }
            }
            if let hit = cities.first(where: { node in
                node.aliases.contains(where: { cleanedProv.localizedCaseInsensitiveContains($0) })
            }) {
                return hit
            }
        }
        return nil
    }

    static func nearestCity(to point: GeoPoint) -> CityNode {
        cities.min { a, b in
            let da = pow(a.location.lon - point.lon, 2) + pow(a.location.lat - point.lat, 2)
            let db = pow(b.location.lon - point.lon, 2) + pow(b.location.lat - point.lat, 2)
            return da < db
        } ?? shanghai
    }

    static let defaultDnsServers: [DnsServerConfig] = [
        DnsServerConfig(
            id: "alidns", name: "阿里公共 DNS", provider: "阿里云",
            primaryIp: "223.5.5.5", secondaryIp: "223.6.6.6",
            dohUrl: "https://dns.alidns.com/dns-query", dotHost: "dns.alidns.com",
            city: "杭州", provinceId: "ZJ", location: GeoPoint(lon: 120.15, lat: 30.27),
            tags: ["国内低延迟", "支持 DoH/DoT"]
        ),
        DnsServerConfig(
            id: "dnspod", name: "腾讯 DNSPod", provider: "腾讯云",
            primaryIp: "119.29.29.29", secondaryIp: "182.254.116.116",
            dohUrl: "https://doh.pub/dns-query", dotHost: "dot.pub",
            city: "深圳", provinceId: "GD", location: GeoPoint(lon: 114.06, lat: 22.54),
            tags: ["EDNS精准调度", "支持 DoH/DoT"]
        ),
        DnsServerConfig(
            id: "volcdns", name: "火山引擎 TrafficRoute", provider: "字节跳动",
            primaryIp: "180.184.1.1", secondaryIp: "180.184.2.2",
            dohUrl: "", dotHost: "",
            city: "北京", provinceId: "BJ", location: GeoPoint(lon: 116.40, lat: 39.90),
            tags: ["抖音系优选", "华北BGP"]
        ),
        DnsServerConfig(
            id: "dns114", name: "114 公共 DNS", provider: "南京信风",
            primaryIp: "114.114.114.114", secondaryIp: "114.114.115.115",
            dohUrl: "", dotHost: "",
            city: "南京", provinceId: "JS", location: GeoPoint(lon: 118.80, lat: 32.06),
            tags: ["老牌稳定", "三网覆盖"]
        ),
        DnsServerConfig(
            id: "baidudns", name: "百度公共 DNS", provider: "百度云",
            primaryIp: "180.76.76.76", secondaryIp: "",
            dohUrl: "", dotHost: "",
            city: "北京", provinceId: "BJ", location: GeoPoint(lon: 116.40, lat: 39.90),
            tags: ["纯净无劫持"]
        ),
        DnsServerConfig(
            id: "cnnic", name: "CNNIC SDNS", provider: "中科院",
            primaryIp: "1.2.4.8", secondaryIp: "210.2.4.8",
            dohUrl: "", dotHost: "",
            city: "北京", provinceId: "BJ", location: GeoPoint(lon: 116.40, lat: 39.90),
            tags: ["国家级节点"]
        ),
        DnsServerConfig(
            id: "cloudflare", name: "Cloudflare DNS", provider: "Cloudflare",
            primaryIp: "1.1.1.1", secondaryIp: "1.0.0.1",
            dohUrl: "https://cloudflare-dns.com/dns-query", dotHost: "one.one.one.one",
            city: "香港", provinceId: "HK", location: GeoPoint(lon: 114.17, lat: 22.32),
            tags: ["隐私保护", "支持 DoH/DoT"]
        ),
        DnsServerConfig(
            id: "google", name: "Google Public DNS", provider: "Google",
            primaryIp: "8.8.8.8", secondaryIp: "8.8.4.4",
            dohUrl: "https://dns.google/dns-query", dotHost: "dns.google",
            city: "台北", provinceId: "TW", location: GeoPoint(lon: 121.56, lat: 25.03),
            tags: ["全球解析", "支持 DoH/DoT"]
        ),
        DnsServerConfig(
            id: "quad9", name: "Quad9 安全 DNS", provider: "Quad9",
            primaryIp: "9.9.9.9", secondaryIp: "149.112.112.112",
            dohUrl: "https://dns.quad9.net/dns-query", dotHost: "dns.quad9.net",
            city: "香港", provinceId: "HK", location: GeoPoint(lon: 114.17, lat: 22.32),
            tags: ["安全拦截", "支持 DoH/DoT"]
        )
    ]

    static func matchKnownDnsByIp(_ ip: String) -> DnsServerConfig? {
        if let hit = defaultDnsServers.first(where: { $0.primaryIp == ip || (!$0.secondaryIp.isEmpty && $0.secondaryIp == ip) }) {
            return hit
        }
        switch ip {
        case "202.96.209.5", "202.96.209.133", "116.228.111.118":
            return DnsServerConfig(id: "isp_sh_ct", name: "上海电信 DNS", provider: "中国电信", primaryIp: ip, city: "上海", provinceId: "SH", location: GeoPoint(lon: 121.47, lat: 31.23), isSystemDetected: true)
        case "202.101.172.35", "202.101.172.47":
            return DnsServerConfig(id: "isp_zj_ct", name: "浙江电信 DNS", provider: "中国电信", primaryIp: ip, city: "杭州", provinceId: "ZJ", location: GeoPoint(lon: 120.15, lat: 30.27), isSystemDetected: true)
        case "202.96.128.86", "202.96.128.166":
            return DnsServerConfig(id: "isp_gd_ct", name: "广东电信 DNS", provider: "中国电信", primaryIp: ip, city: "广州", provinceId: "GD", location: GeoPoint(lon: 113.26, lat: 23.13), isSystemDetected: true)
        case "202.106.0.20", "202.106.196.115":
            return DnsServerConfig(id: "isp_bj_cu", name: "北京联通 DNS", provider: "中国联通", primaryIp: ip, city: "北京", provinceId: "BJ", location: GeoPoint(lon: 116.40, lat: 39.90), isSystemDetected: true)
        default:
            return nil
        }
    }

    static func isPrivateIpv4(_ ip: String) -> Bool {
        if ip.hasPrefix("192.168.") || ip.hasPrefix("10.") || ip.hasPrefix("127.") || ip.hasPrefix("169.254.") {
            return true
        }
        if ip.hasPrefix("172.") {
            let parts = ip.split(separator: ".")
            if parts.count == 4, let o2 = Int(parts[1]), (16...31).contains(o2) {
                return true
            }
        }
        return false
    }

    static func isCgnatIp(_ ip: String) -> Bool {
        let parts = ip.split(separator: ".")
        guard parts.count == 4, let o1 = Int(parts[0]), let o2 = Int(parts[1]) else { return false }
        return o1 == 100 && (64...127).contains(o2)
    }

    static let defaultServiceTargets: [ServiceTarget] = [
        ServiceTarget(id: "bilibili", name: "哔哩哔哩 (B站)", shortName: "B站", category: "视频", host: "api.bilibili.com", probePath: "/x/web-interface/nav", useHttps: true, defaultCity: "上海", defaultProvinceId: "SH", defaultLocation: GeoPoint(lon: 121.47, lat: 31.23), accentHex: 0xFB7299),
        ServiceTarget(id: "xiaohongshu", name: "小红书", shortName: "小红书", category: "社区", host: "www.xiaohongshu.com", probePath: "/explore", useHttps: true, defaultCity: "上海", defaultProvinceId: "SH", defaultLocation: GeoPoint(lon: 121.47, lat: 31.23), accentHex: 0xFF2442),
        ServiceTarget(id: "douyin", name: "抖音", shortName: "抖音", category: "短视频", host: "www.douyin.com", probePath: "/", useHttps: true, defaultCity: "北京", defaultProvinceId: "BJ", defaultLocation: GeoPoint(lon: 116.40, lat: 39.90), accentHex: 0x00F2EA),
        ServiceTarget(id: "wechat", name: "微信 / 腾讯服务", shortName: "微信", category: "社交", host: "weixin.qq.com", probePath: "/", useHttps: true, defaultCity: "深圳", defaultProvinceId: "GD", defaultLocation: GeoPoint(lon: 114.06, lat: 22.54), accentHex: 0x07C160),
        ServiceTarget(id: "taobao", name: "淘宝 / 阿里云", shortName: "淘宝", category: "电商", host: "www.taobao.com", probePath: "/", useHttps: true, defaultCity: "杭州", defaultProvinceId: "ZJ", defaultLocation: GeoPoint(lon: 120.15, lat: 30.27), accentHex: 0xFF6A00),
        ServiceTarget(id: "weibo", name: "新浪微博", shortName: "微博", category: "资讯", host: "m.weibo.cn", probePath: "/", useHttps: true, defaultCity: "北京", defaultProvinceId: "BJ", defaultLocation: GeoPoint(lon: 116.40, lat: 39.90), accentHex: 0xE6162D),
        ServiceTarget(id: "zhihu", name: "知乎", shortName: "知乎", category: "问答", host: "www.zhihu.com", probePath: "/", useHttps: true, defaultCity: "北京", defaultProvinceId: "BJ", defaultLocation: GeoPoint(lon: 116.40, lat: 39.90), accentHex: 0x0084FF),
        ServiceTarget(id: "netease_music", name: "网易云音乐", shortName: "网易云", category: "音乐", host: "music.163.com", probePath: "/", useHttps: true, defaultCity: "杭州", defaultProvinceId: "ZJ", defaultLocation: GeoPoint(lon: 120.15, lat: 30.27), accentHex: 0xC20C0C),
        ServiceTarget(id: "mihoyo", name: "米哈游 / 原神", shortName: "米哈游", category: "游戏", host: "www.mihoyo.com", probePath: "/", useHttps: true, defaultCity: "上海", defaultProvinceId: "SH", defaultLocation: GeoPoint(lon: 121.47, lat: 31.23), accentHex: 0x4CC9F0),
        ServiceTarget(id: "github", name: "GitHub", shortName: "GitHub", category: "开发", host: "github.com", probePath: "/", useHttps: true, defaultCity: "香港", defaultProvinceId: "HK", defaultLocation: GeoPoint(lon: 114.17, lat: 22.32), accentHex: 0xA78BFA)
    ]
}

final class ChinaMapRepository {
    static let shared = ChinaMapRepository()
    private var cached: ChinaMapData?

    func loadMapData() -> ChinaMapData? {
        if let cached { return cached }
        guard let url = Bundle.main.url(forResource: "china_provinces", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let parsed = Self.parseMapJson(data: data) else {
            return nil
        }
        cached = parsed
        return parsed
    }

    static func parseMapJson(data: Data) -> ChinaMapData? {
        guard let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let boundsObj = root["bounds"] as? [String: Double],
              let provincesArr = root["provinces"] as? [[String: Any]] else {
            return nil
        }

        let bounds = GeoBounds(
            minLon: boundsObj["minLon"] ?? 73.0,
            maxLon: boundsObj["maxLon"] ?? 135.5,
            minLat: boundsObj["minLat"] ?? 17.5,
            maxLat: boundsObj["maxLat"] ?? 54.0
        )

        var provinces: [ProvinceGeometry] = []
        provinces.reserveCapacity(provincesArr.count)
        for p in provincesArr {
            guard let id = p["id"] as? String,
                  let name = p["name"] as? String,
                  let shortName = p["shortName"] as? String,
                  let centerArr = p["center"] as? [Double], centerArr.count >= 2,
                  let rawPolys = p["polygons"] as? [[[Double]]] else { continue }

            let polygons: [[GeoPoint]] = rawPolys.map { ring in
                ring.compactMap { pt in
                    guard pt.count >= 2 else { return nil }
                    return GeoPoint(lon: pt[0], lat: pt[1])
                }
            }
            provinces.append(
                ProvinceGeometry(
                    id: id,
                    name: name,
                    shortName: shortName,
                    center: GeoPoint(lon: centerArr[0], lat: centerArr[1]),
                    polygons: polygons
                )
            )
        }

        var nineDash: [(GeoPoint, GeoPoint)] = []
        if let rawDash = root["nineDashLine"] as? [[[Double]]] {
            for seg in rawDash where seg.count >= 2 && seg[0].count >= 2 && seg[1].count >= 2 {
                nineDash.append((GeoPoint(lon: seg[0][0], lat: seg[0][1]), GeoPoint(lon: seg[1][0], lat: seg[1][1])))
            }
        }

        return ChinaMapData(bounds: bounds, provinces: provinces, nineDashLine: nineDash)
    }
}

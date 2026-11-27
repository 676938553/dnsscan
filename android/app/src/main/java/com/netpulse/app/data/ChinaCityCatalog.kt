package com.netpulse.app.data

import com.netpulse.app.model.CityNode
import com.netpulse.app.model.DnsServerConfig
import com.netpulse.app.model.GeoPoint
import com.netpulse.app.model.ServiceTarget

object ChinaCityCatalog {

    val cities: List<CityNode> = listOf(
        // Tier 1: Direct municipalities & top national internet hubs
        CityNode("北京", "BJ", "北京市", GeoPoint(116.40, 39.90), 1, listOf("Beijing", "BJ")),
        CityNode("上海", "SH", "上海市", GeoPoint(121.47, 31.23), 1, listOf("Shanghai", "SH")),
        CityNode("广州", "GD", "广东省", GeoPoint(113.26, 23.13), 1, listOf("Guangzhou", "Canton")),
        CityNode("深圳", "GD", "广东省", GeoPoint(114.06, 22.54), 1, listOf("Shenzhen")),
        CityNode("杭州", "ZJ", "浙江省", GeoPoint(120.15, 30.27), 1, listOf("Hangzhou")),
        CityNode("成都", "SC", "四川省", GeoPoint(104.07, 30.67), 1, listOf("Chengdu")),
        CityNode("南京", "JS", "江苏省", GeoPoint(118.80, 32.06), 1, listOf("Nanjing")),
        CityNode("武汉", "HB", "湖北省", GeoPoint(114.30, 30.59), 1, listOf("Wuhan")),
        CityNode("重庆", "CQ", "重庆市", GeoPoint(106.55, 29.56), 1, listOf("Chongqing")),
        CityNode("西安", "SN", "陕西省", GeoPoint(108.94, 34.34), 1, listOf("Xi'an", "Xian")),
        CityNode("天津", "TJ", "天津市", GeoPoint(117.20, 39.08), 1, listOf("Tianjin")),
        CityNode("香港", "HK", "香港特别行政区", GeoPoint(114.17, 22.32), 1, listOf("Hong Kong", "HongKong")),
        CityNode("台北", "TW", "台湾省", GeoPoint(121.56, 25.03), 1, listOf("Taipei")),

        // Tier 2: Provincial capitals & major regional hubs
        CityNode("苏州", "JS", "江苏省", GeoPoint(120.59, 31.30), 2, listOf("Suzhou")),
        CityNode("宁波", "ZJ", "浙江省", GeoPoint(121.55, 29.87), 2, listOf("Ningbo")),
        CityNode("青岛", "SD", "山东省", GeoPoint(120.38, 36.07), 2, listOf("Qingdao")),
        CityNode("济南", "SD", "山东省", GeoPoint(117.12, 36.65), 2, listOf("Jinan")),
        CityNode("郑州", "HEN", "河南省", GeoPoint(113.62, 34.75), 2, listOf("Zhengzhou")),
        CityNode("长沙", "HN", "湖南省", GeoPoint(112.94, 28.23), 2, listOf("Changsha")),
        CityNode("合肥", "AH", "安徽省", GeoPoint(117.23, 31.82), 2, listOf("Hefei")),
        CityNode("福州", "FJ", "福建省", GeoPoint(119.30, 26.08), 2, listOf("Fuzhou")),
        CityNode("厦门", "FJ", "福建省", GeoPoint(118.09, 24.48), 2, listOf("Xiamen")),
        CityNode("南昌", "JX", "江西省", GeoPoint(115.86, 28.68), 2, listOf("Nanchang")),
        CityNode("沈阳", "LN", "辽宁省", GeoPoint(123.43, 41.80), 2, listOf("Shenyang")),
        CityNode("大连", "LN", "辽宁省", GeoPoint(121.61, 38.91), 2, listOf("Dalian")),
        CityNode("哈尔滨", "HLJ", "黑龙江省", GeoPoint(126.64, 45.75), 2, listOf("Harbin")),
        CityNode("长春", "JL", "吉林省", GeoPoint(125.32, 43.82), 2, listOf("Changchun")),
        CityNode("石家庄", "HEB", "河北省", GeoPoint(114.51, 38.04), 2, listOf("Shijiazhuang")),
        CityNode("太原", "SX", "山西省", GeoPoint(112.55, 37.87), 2, listOf("Taiyuan")),
        CityNode("呼和浩特", "IM", "内蒙古自治区", GeoPoint(111.75, 40.84), 2, listOf("Hohhot")),
        CityNode("昆明", "YN", "云南省", GeoPoint(102.83, 24.88), 2, listOf("Kunming")),
        CityNode("贵阳", "GZ", "贵州省", GeoPoint(106.63, 26.65), 2, listOf("Guiyang")),
        CityNode("南宁", "GX", "广西壮族自治区", GeoPoint(108.37, 22.82), 2, listOf("Nanning")),
        CityNode("海口", "HI", "海南省", GeoPoint(110.20, 20.04), 2, listOf("Haikou")),
        CityNode("兰州", "GS", "甘肃省", GeoPoint(103.83, 36.06), 2, listOf("Lanzhou")),
        CityNode("西宁", "QH", "青海省", GeoPoint(101.78, 36.62), 2, listOf("Xining")),
        CityNode("银川", "NX", "宁夏回族自治区", GeoPoint(106.23, 38.49), 2, listOf("Yinchuan")),
        CityNode("乌鲁木齐", "XJ", "新疆维吾尔自治区", GeoPoint(87.62, 43.83), 2, listOf("Urumqi")),
        CityNode("拉萨", "XZ", "西藏自治区", GeoPoint(91.17, 29.65), 2, listOf("Lhasa")),
        CityNode("澳门", "MO", "澳门特别行政区", GeoPoint(113.54, 22.19), 2, listOf("Macau", "Macao")),

        // Tier 3: Major prefecture-level cities (visible on zoom-in & exact IP matching)
        CityNode("无锡", "JS", "江苏省", GeoPoint(120.31, 31.49), 3, listOf("Wuxi")),
        CityNode("常州", "JS", "江苏省", GeoPoint(119.97, 31.81), 3, listOf("Changzhou")),
        CityNode("南通", "JS", "江苏省", GeoPoint(120.89, 31.98), 3, listOf("Nantong")),
        CityNode("徐州", "JS", "江苏省", GeoPoint(117.28, 34.21), 3, listOf("Xuzhou")),
        CityNode("扬州", "JS", "江苏省", GeoPoint(119.41, 32.39), 3, listOf("Yangzhou")),
        CityNode("温州", "ZJ", "浙江省", GeoPoint(120.70, 28.00), 3, listOf("Wenzhou")),
        CityNode("嘉兴", "ZJ", "浙江省", GeoPoint(120.76, 30.75), 3, listOf("Jiaxing")),
        CityNode("绍兴", "ZJ", "浙江省", GeoPoint(120.58, 30.00), 3, listOf("Shaoxing")),
        CityNode("金华", "ZJ", "浙江省", GeoPoint(119.65, 29.08), 3, listOf("Jinhua")),
        CityNode("台州", "ZJ", "浙江省", GeoPoint(121.42, 28.66), 3, listOf("Taizhou")),
        CityNode("东莞", "GD", "广东省", GeoPoint(113.75, 23.02), 3, listOf("Dongguan")),
        CityNode("佛山", "GD", "广东省", GeoPoint(113.12, 23.02), 3, listOf("Foshan")),
        CityNode("珠海", "GD", "广东省", GeoPoint(113.58, 22.27), 3, listOf("Zhuhai")),
        CityNode("惠州", "GD", "广东省", GeoPoint(114.42, 23.11), 3, listOf("Huizhou")),
        CityNode("中山", "GD", "广东省", GeoPoint(113.39, 22.52), 3, listOf("Zhongshan")),
        CityNode("汕头", "GD", "广东省", GeoPoint(116.68, 23.35), 3, listOf("Shantou")),
        CityNode("泉州", "FJ", "福建省", GeoPoint(118.68, 24.87), 3, listOf("Quanzhou")),
        CityNode("烟台", "SD", "山东省", GeoPoint(121.45, 37.46), 3, listOf("Yantai")),
        CityNode("威海", "SD", "山东省", GeoPoint(122.12, 37.51), 3, listOf("Weihai")),
        CityNode("潍坊", "SD", "山东省", GeoPoint(119.16, 36.71), 3, listOf("Weifang")),
        CityNode("唐山", "HEB", "河北省", GeoPoint(118.18, 39.63), 3, listOf("Tangshan")),
        CityNode("保定", "HEB", "河北省", GeoPoint(115.46, 38.87), 3, listOf("Baoding")),
        CityNode("洛阳", "HEN", "河南省", GeoPoint(112.45, 34.62), 3, listOf("Luoyang")),
        CityNode("芜湖", "AH", "安徽省", GeoPoint(118.43, 31.35), 3, listOf("Wuhu")),
        CityNode("宜昌", "HB", "湖北省", GeoPoint(111.29, 30.69), 3, listOf("Yichang")),
        CityNode("襄阳", "HB", "湖北省", GeoPoint(112.12, 32.01), 3, listOf("Xiangyang")),
        CityNode("株洲", "HN", "湖南省", GeoPoint(113.13, 27.83), 3, listOf("Zhuzhou")),
        CityNode("桂林", "GX", "广西壮族自治区", GeoPoint(110.29, 25.27), 3, listOf("Guilin")),
        CityNode("三亚", "HI", "海南省", GeoPoint(109.51, 18.25), 3, listOf("Sanya")),
        CityNode("绵阳", "SC", "四川省", GeoPoint(104.68, 31.47), 3, listOf("Mianyang")),
        CityNode("大理", "YN", "云南省", GeoPoint(100.27, 25.61), 3, listOf("Dali")),
        CityNode("包头", "IM", "内蒙古自治区", GeoPoint(109.84, 40.66), 3, listOf("Baotou")),
        CityNode("喀什", "XJ", "新疆维吾尔自治区", GeoPoint(75.99, 39.47), 3, listOf("Kashgar")),
        CityNode("高雄", "TW", "台湾省", GeoPoint(120.30, 22.63), 3, listOf("Kaohsiung")),
        CityNode("台中", "TW", "台湾省", GeoPoint(120.67, 24.15), 3, listOf("Taichung"))
    )

    private val provinceNameToCapital: Map<String, CityNode> = mapOf(
        "北京" to cities.first { it.name == "北京" },
        "上海" to cities.first { it.name == "上海" },
        "天津" to cities.first { it.name == "天津" },
        "重庆" to cities.first { it.name == "重庆" },
        "浙江" to cities.first { it.name == "杭州" },
        "江苏" to cities.first { it.name == "南京" },
        "广东" to cities.first { it.name == "广州" },
        "四川" to cities.first { it.name == "成都" },
        "湖北" to cities.first { it.name == "武汉" },
        "湖南" to cities.first { it.name == "长沙" },
        "陕西" to cities.first { it.name == "西安" },
        "山东" to cities.first { it.name == "济南" },
        "河南" to cities.first { it.name == "郑州" },
        "安徽" to cities.first { it.name == "合肥" },
        "福建" to cities.first { it.name == "福州" },
        "江西" to cities.first { it.name == "南昌" },
        "辽宁" to cities.first { it.name == "沈阳" },
        "吉林" to cities.first { it.name == "长春" },
        "黑龙江" to cities.first { it.name == "哈尔滨" },
        "河北" to cities.first { it.name == "石家庄" },
        "山西" to cities.first { it.name == "太原" },
        "内蒙古" to cities.first { it.name == "呼和浩特" },
        "云南" to cities.first { it.name == "昆明" },
        "贵州" to cities.first { it.name == "贵阳" },
        "广西" to cities.first { it.name == "南宁" },
        "海南" to cities.first { it.name == "海口" },
        "甘肃" to cities.first { it.name == "兰州" },
        "青海" to cities.first { it.name == "西宁" },
        "宁夏" to cities.first { it.name == "银川" },
        "新疆" to cities.first { it.name == "乌鲁木齐" },
        "西藏" to cities.first { it.name == "拉萨" },
        "香港" to cities.first { it.name == "香港" },
        "澳门" to cities.first { it.name == "澳门" },
        "台湾" to cities.first { it.name == "台北" }
    )

    fun resolveCity(cityRaw: String?, provinceRaw: String? = null): CityNode? {
        val cleanedCity = cityRaw.orEmpty().trim()
            .removeSuffix("市")
            .removeSuffix("区")
            .removeSuffix("县")
            .removeSuffix("特别行政区")
        if (cleanedCity.isNotEmpty()) {
            cities.firstOrNull { node ->
                node.name == cleanedCity ||
                    cleanedCity.contains(node.name) ||
                    node.aliases.any { it.equals(cleanedCity, ignoreCase = true) }
            }?.let { return it }
        }
        val cleanedProv = provinceRaw.orEmpty().trim()
        if (cleanedProv.isNotEmpty()) {
            provinceNameToCapital.entries.firstOrNull { (k, _) ->
                cleanedProv.contains(k)
            }?.let { return it.value }
            cities.firstOrNull { node ->
                node.aliases.any { cleanedProv.contains(it, ignoreCase = true) }
            }?.let { return it }
        }
        return null
    }

    fun nearestCity(point: GeoPoint): CityNode {
        return cities.minBy { c ->
            val dLon = c.location.lon - point.lon
            val dLat = c.location.lat - point.lat
            dLon * dLon + dLat * dLat
        }
    }

    val defaultDnsServers: List<DnsServerConfig> = listOf(
        DnsServerConfig(
            id = "alidns",
            name = "阿里公共 DNS",
            provider = "阿里云",
            primaryIp = "223.5.5.5",
            secondaryIp = "223.6.6.6",
            dohUrl = "https://dns.alidns.com/dns-query",
            dotHost = "dns.alidns.com",
            city = "杭州",
            provinceId = "ZJ",
            location = GeoPoint(120.15, 30.27),
            tags = listOf("国内低延迟", "BGP Anycast", "支持 DoH/DoT")
        ),
        DnsServerConfig(
            id = "dnspod",
            name = "腾讯 DNSPod",
            provider = "腾讯云",
            primaryIp = "119.29.29.29",
            secondaryIp = "182.254.116.116",
            dohUrl = "https://doh.pub/dns-query",
            dotHost = "dot.pub",
            city = "深圳",
            provinceId = "GD",
            location = GeoPoint(114.06, 22.54),
            tags = listOf("EDNS精准调度", "华南优选", "支持 DoH/DoT")
        ),
        DnsServerConfig(
            id = "volcdns",
            name = "火山引擎 TrafficRoute",
            provider = "字节跳动",
            primaryIp = "180.184.1.1",
            secondaryIp = "180.184.2.2",
            dohUrl = "",
            dotHost = "",
            city = "北京",
            provinceId = "BJ",
            location = GeoPoint(116.40, 39.90),
            tags = listOf("抖音系优选", "华北BGP")
        ),
        DnsServerConfig(
            id = "dns114",
            name = "114 公共 DNS",
            provider = "南京信风",
            primaryIp = "114.114.114.114",
            secondaryIp = "114.114.115.115",
            dohUrl = "",
            dotHost = "",
            city = "南京",
            provinceId = "JS",
            location = GeoPoint(118.80, 32.06),
            tags = listOf("老牌稳定", "三网覆盖")
        ),
        DnsServerConfig(
            id = "baidudns",
            name = "百度公共 DNS",
            provider = "百度云",
            primaryIp = "180.76.76.76",
            secondaryIp = "",
            dohUrl = "",
            dotHost = "",
            city = "北京",
            provinceId = "BJ",
            location = GeoPoint(116.40, 39.90),
            tags = listOf("纯净无劫持", "华北节点")
        ),
        DnsServerConfig(
            id = "cnnic",
            name = "CNNIC SDNS",
            provider = "中科院互联网络信息中心",
            primaryIp = "1.2.4.8",
            secondaryIp = "210.2.4.8",
            dohUrl = "",
            dotHost = "",
            city = "北京",
            provinceId = "BJ",
            location = GeoPoint(116.40, 39.90),
            tags = listOf("国家级节点", "教育网友好")
        ),
        DnsServerConfig(
            id = "cloudflare",
            name = "Cloudflare DNS",
            provider = "Cloudflare",
            primaryIp = "1.1.1.1",
            secondaryIp = "1.0.0.1",
            dohUrl = "https://cloudflare-dns.com/dns-query",
            dotHost = "one.one.one.one",
            city = "香港",
            provinceId = "HK",
            location = GeoPoint(114.17, 22.32),
            tags = listOf("隐私保护", "跨境 Anycast")
        ),
        DnsServerConfig(
            id = "google",
            name = "Google Public DNS",
            provider = "Google",
            primaryIp = "8.8.8.8",
            secondaryIp = "8.8.4.4",
            dohUrl = "https://dns.google/dns-query",
            dotHost = "dns.google",
            city = "台北",
            provinceId = "TW",
            location = GeoPoint(121.56, 25.03),
            tags = listOf("全球解析", "支持 DoH/DoT")
        ),
        DnsServerConfig(
            id = "quad9",
            name = "Quad9 安全 DNS",
            provider = "Quad9",
            primaryIp = "9.9.9.9",
            secondaryIp = "149.112.112.112",
            dohUrl = "https://dns.quad9.net/dns-query",
            dotHost = "dns.quad9.net",
            city = "香港",
            provinceId = "HK",
            location = GeoPoint(114.17, 22.32),
            tags = listOf("恶意域名拦截", "跨境")
        )
    )

    // Well-known Chinese ISP DNS prefix/IP hints for accurate city/provider tagging
    fun matchKnownDnsByIp(ip: String): DnsServerConfig? {
        defaultDnsServers.firstOrNull {
            it.primaryIp == ip || (it.secondaryIp.isNotEmpty() && it.secondaryIp == ip)
        }?.let { return it }

        return when {
            ip == "202.96.209.5" || ip == "202.96.209.133" || ip == "116.228.111.118" ->
                DnsServerConfig("isp_sh_ct", "上海电信 DNS", "中国电信", ip, city = "上海", provinceId = "SH", location = GeoPoint(121.47, 31.23), isSystemDetected = true)
            ip == "202.101.172.35" || ip == "202.101.172.47" ->
                DnsServerConfig("isp_zj_ct", "浙江电信 DNS", "中国电信", ip, city = "杭州", provinceId = "ZJ", location = GeoPoint(120.15, 30.27), isSystemDetected = true)
            ip == "202.96.128.86" || ip == "202.96.128.166" ->
                DnsServerConfig("isp_gd_ct", "广东电信 DNS", "中国电信", ip, city = "广州", provinceId = "GD", location = GeoPoint(113.26, 23.13), isSystemDetected = true)
            ip == "202.96.134.133" ->
                DnsServerConfig("isp_sz_ct", "深圳电信 DNS", "中国电信", ip, city = "深圳", provinceId = "GD", location = GeoPoint(114.06, 22.54), isSystemDetected = true)
            ip == "202.106.0.20" || ip == "202.106.196.115" ->
                DnsServerConfig("isp_bj_cu", "北京联通 DNS", "中国联通", ip, city = "北京", provinceId = "BJ", location = GeoPoint(116.40, 39.90), isSystemDetected = true)
            ip == "211.136.112.50" || ip == "211.136.150.66" ->
                DnsServerConfig("isp_sh_cm", "上海移动 DNS", "中国移动", ip, city = "上海", provinceId = "SH", location = GeoPoint(121.47, 31.23), isSystemDetected = true)
            ip == "61.139.2.69" ->
                DnsServerConfig("isp_sc_ct", "四川电信 DNS", "中国电信", ip, city = "成都", provinceId = "SC", location = GeoPoint(104.07, 30.67), isSystemDetected = true)
            ip == "218.2.135.1" ->
                DnsServerConfig("isp_js_ct", "江苏电信 DNS", "中国电信", ip, city = "南京", provinceId = "JS", location = GeoPoint(118.80, 32.06), isSystemDetected = true)
            else -> null
        }
    }

    fun isPrivateIpv4(ip: String): Boolean {
        return ip.startsWith("192.168.") ||
            ip.startsWith("10.") ||
            ip.startsWith("127.") ||
            ip.startsWith("169.254.") ||
            (ip.startsWith("172.") && ip.split(".").getOrNull(1)?.toIntOrNull() in 16..31)
    }

    val defaultServiceTargets: List<ServiceTarget> = listOf(
        ServiceTarget(
            id = "bilibili",
            name = "哔哩哔哩 (B站)",
            shortName = "B站",
            category = "视频",
            host = "api.bilibili.com",
            probePath = "/x/web-interface/nav",
            defaultCity = "上海",
            defaultProvinceId = "SH",
            defaultLocation = GeoPoint(121.47, 31.23),
            accentHex = 0xFFFB7299
        ),
        ServiceTarget(
            id = "xiaohongshu",
            name = "小红书",
            shortName = "小红书",
            category = "社区",
            host = "www.xiaohongshu.com",
            probePath = "/explore",
            defaultCity = "上海",
            defaultProvinceId = "SH",
            defaultLocation = GeoPoint(121.47, 31.23),
            accentHex = 0xFFFF2442
        ),
        ServiceTarget(
            id = "douyin",
            name = "抖音",
            shortName = "抖音",
            category = "短视频",
            host = "www.douyin.com",
            probePath = "/",
            defaultCity = "北京",
            defaultProvinceId = "BJ",
            defaultLocation = GeoPoint(116.40, 39.90),
            accentHex = 0xFF00F2EA
        ),
        ServiceTarget(
            id = "wechat",
            name = "微信 / 腾讯服务",
            shortName = "微信",
            category = "社交",
            host = "weixin.qq.com",
            probePath = "/",
            defaultCity = "深圳",
            defaultProvinceId = "GD",
            defaultLocation = GeoPoint(114.06, 22.54),
            accentHex = 0xFF07C160
        ),
        ServiceTarget(
            id = "taobao",
            name = "淘宝 / 阿里云",
            shortName = "淘宝",
            category = "电商",
            host = "www.taobao.com",
            probePath = "/",
            defaultCity = "杭州",
            defaultProvinceId = "ZJ",
            defaultLocation = GeoPoint(120.15, 30.27),
            accentHex = 0xFFFF6A00
        ),
        ServiceTarget(
            id = "weibo",
            name = "新浪微博",
            shortName = "微博",
            category = "资讯",
            host = "m.weibo.cn",
            probePath = "/",
            defaultCity = "北京",
            defaultProvinceId = "BJ",
            defaultLocation = GeoPoint(116.40, 39.90),
            accentHex = 0xFFE6162D
        ),
        ServiceTarget(
            id = "zhihu",
            name = "知乎",
            shortName = "知乎",
            category = "问答",
            host = "www.zhihu.com",
            probePath = "/",
            defaultCity = "北京",
            defaultProvinceId = "BJ",
            defaultLocation = GeoPoint(116.40, 39.90),
            accentHex = 0xFF0084FF
        ),
        ServiceTarget(
            id = "netease_music",
            name = "网易云音乐",
            shortName = "网易云",
            category = "音乐",
            host = "music.163.com",
            probePath = "/",
            defaultCity = "杭州",
            defaultProvinceId = "ZJ",
            defaultLocation = GeoPoint(120.15, 30.27),
            accentHex = 0xFFC20C0C
        ),
        ServiceTarget(
            id = "mihoyo",
            name = "米哈游 / 原神",
            shortName = "米哈游",
            category = "游戏",
            host = "www.mihoyo.com",
            probePath = "/",
            defaultCity = "上海",
            defaultProvinceId = "SH",
            defaultLocation = GeoPoint(121.47, 31.23),
            accentHex = 0xFF4CC9F0
        ),
        ServiceTarget(
            id = "github",
            name = "GitHub",
            shortName = "GitHub",
            category = "开发",
            host = "github.com",
            probePath = "/",
            defaultCity = "香港",
            defaultProvinceId = "HK",
            defaultLocation = GeoPoint(114.17, 22.32),
            accentHex = 0xFFA78BFA
        )
    )
}

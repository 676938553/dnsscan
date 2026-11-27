# NetPulse 网络脉络（Android + iOS）

暗色科技感风格的移动端全链路网络可视化、DNS 持续探测与一键切换、热门应用质量监控，以及 **Wi-Fi & 家庭网络严格顺序 4 阶段深度诊断优化** 应用。

## 直接下载体验（无需登录 GitHub）

打开本仓库右侧的 **[Releases (latest)](../../releases/latest)** 即可一键下载最新自动构建安装包：

- **Android 安装包**：`NetPulse-Android-debug.apk`（Android 8.0 – Android 15，下载后直接安装）
- **iOS 自签包**：`NetPulse-iOS-unsigned.ipa`（iOS 16+，零付费权限，100% 兼容个人免费 Apple ID 自签）
  - **TrollStore（巨魔商店）**：直接导入 `.ipa` 永久免签安装。
  - **普通未越狱 iPhone**：用免费工具 **Sideloadly** / **爱思助手** / **AltStore** 拖入 `.ipa`，填入个人 Apple ID 签名装入手机 -> 在「设置 → 通用 → VPN与设备管理」信任证书并在「隐私与安全性」开启开发者模式即可使用。

---

## 核心功能亮点

1. **当前网络环境测绘 & 省市级动态地图航线**
   - 实时识别公网出口 IP、省市、运营商、内网 IPv4/IPv6、Wi-Fi 链路状态与生效 DNS。
   - 内置全国 34 省级行政区无缝矢量地图与 70+ 省市坐标，60/120fps 暗黑科技 Canvas 渲染声纳雷达、发光省域及带光球拖尾的贝塞尔跃点航线（例如 **上海 → 杭州 阿里公共 DNS**）。
2. **常用 DNS 持续探测 & 一键优选切换**
   - 原生 RFC 1035 UDP `:53` 与 DoH 持续探测阿里、腾讯 DNSPod、火山引擎、114、百度、CNNIC、Cloudflare、Google、Quad9 及自定义 DNS。
   - **Android 切换**：轻量级本地 `VpnService` 仅接管虚拟 DNS (`10.215.173.2/32`)，业务流量 100% 直连零损耗；同时支持系统私人 DNS (DoT) 快捷复制跳转。
   - **iOS 自签切换**：内置本地回环 HTTP 服务实时生成苹果官方 `.mobileconfig` 加密 DNS 描述文件 (`com.apple.dnsSettings.managed`)，Safari 一键弹窗安装，免 VPN 图标、永久生效。
3. **热门国内服务连接质量探测**
   - 实时分阶段探测 **B站、小红书、抖音、微信、淘宝、微博、知乎、网易云音乐、米哈游、GitHub** 的 DNS / TCP / HTTP 首包耗时与边缘节点，点击即可在地图高亮航线。
4. **Wi-Fi & 家庭网络严格顺序 4 阶段深度诊断**
   - **前置 · 代理与套娃识别**：自动识别物理直连、本机 TUN 虚拟网卡、软路由/旁路由透明代理（`198.18.0.0/15` Fake-IP + 国内外出口分流）以及 **双重代理（套娃）标红预警**。
   - **阶段 1 · Wi-Fi 射频与信道分析**：Android 支持实时扫描周边 AP 并绘制 2.4 GHz（仅推荐 1/6/11）与 5 GHz（避开 DFS 雷达信道）拥堵图；iOS 结合底层接口与网关抖动提供完整无线排查指南。
   - **阶段 2 · 空闲逐跳延迟与前 5 跳追踪**：30 包默认网关 + 30 包纯 IP 公网 Ping（防 Fake-IP `0ms` 失真）、前 5 跳追踪识别光猫双重 NAT 与软路由转发。
   - **阶段 3 · 未缓存 DNS 对比**：随机子域实测当前 DNS、网关 DNS 与公共 DNS 未缓存延迟。
   - **阶段 4 · 满载吞吐与缓冲膨胀 (Bufferbloat)**：多线程上下行饱和测速 + 同步满载 Ping，输出 Bufferbloat 评级 (`A+`–`F`)、RPM 响应力、4 层分层优化方案、交互式路由点击清单及**优化前 vs. 优化后同参数对比表**。

---

## 目录结构

- `android/` — Android 原生工程（Kotlin + Jetpack Compose + Material 3 + Gradle 8.11）
- `ios/` — iOS 原生工程（Swift 5.9 + SwiftUI + XcodeGen + 零付费权限自签适配）
- `.github/workflows/build-release.yml` — 双平台自动测试、打包 APK & `.ipa` 并发布至 GitHub Releases

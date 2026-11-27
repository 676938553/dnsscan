# NetPulse 网络脉络 (iOS 原生 SwiftUI 自签版)

专为 **免付费开发者账号自签分发**（Sideloadly / AltStore / SideStore / 爱思助手 / TrollStore 巨魔）设计的原生 iOS 16+ SwiftUI 移植版，与 Android 版保持全功能一致。

## iOS 移植与自签关键适配

1. **零付费权限（100% 兼容个人免费 Apple ID 自签）**
   - iOS 的 `NetworkExtension`（VPN/NEDNSSettingsManager）仅限 \$99/年付费开发者账号。本工程**不声明任何付费 Entitlement**，确保使用普通免费 Apple ID 即可在 Sideloadly / AltStore / 爱思助手 / Xcode 中一次性签名通过。
2. **免 VPN 图标的一键系统级加密 DNS 切换**
   - 内置轻量本地回环 HTTP 服务 (`DnsProfileServer`)，点击「一键智能优化」或任意 DNS「一键切换」后，实时生成苹果官方标准 **`.mobileconfig` 加密 DNS 描述文件 (`com.apple.dnsSettings.managed`, DoH/DoT)** 并拉起 Safari 弹窗安装（也可隔空投送/导出）。
   - 安装后在 **设置 → 通用 → VPN与设备管理 → DNS** 永久接管全系统 DNS，**无状态栏 VPN 图标、不耗电、且不受 7 天 App 自签过期影响**。
3. **非特权原生 ICMP 30 包 Ping 与前 5 跳路由追踪**
   - 利用 iOS 沙盒合法支持的 `SOCK_DGRAM + IPPROTO_ICMP` 接口实现真实 30 包网关/公网纯 IP Ping 与 `IP_TTL = 1..5` 前 5 跳追踪（自动识别光猫双重 NAT 与软路由转发），并在禁 ICMP 环境下平滑降级 TCP 探测。
4. **严格顺序 4 阶段家庭网络诊断 + 双重代理（套娃）预警**
   - 通过 `getifaddrs` (`utun*`) + `CFNetworkCopySystemProxySettings` + `198.18.0.0/15` Fake-IP + 国内外出口 IP 分流识别本机代理、软路由透明代理与 **双重代理套娃标红预警**。
   - 内置优化前基准持久化与同参数复测「优化前 vs. 优化后」对比表，以及按家庭拓扑和路由器固件生成的交互式点击清单。

---

## 如何打包 `.ipa` 并直接交付给朋友试用？

> **说明**：iOS ARM64 二进制只能由 macOS 上的 Xcode 编译（Windows 无法本地编译 `.ipa`），但本工程已内置 **GitHub Actions 免费 `macos-15` 自动打包流水线**，在 Windows 上 3 分钟即可产出免签 `.ipa` 发给朋友！

### 方案 A（推荐，纯 Windows 零 Mac）：GitHub Actions 云端自动出 `.ipa`

1. 在 GitHub 创建一个新仓库（公开或私有均可），将本目录推送上去：
   ```powershell
   cd C:\Users\Demos\.gemini\antigravity\scratch\NetPulse-iOS
   git init
   git add .
   git commit -m "Initial NetPulse iOS"
   git branch -M main
   git remote add origin https://github.com/<你的用户名>/NetPulse-iOS.git
   git push -u origin main
   ```
2. 打开 GitHub 仓库的 **Actions** 页，等待 `Build NetPulse iOS Unsigned IPA` 自动运行完成（约 2–3 分钟，自动跑完模拟器 XCTest 并打包 ARM64 Release `.ipa`）。
3. 在页面底部 **Artifacts** 下载 `NetPulse-iOS-unsigned-ipa.zip`，解压得到 **`NetPulse-iOS-unsigned.ipa`**，直接发给朋友！

### 朋友如何安装自签 `.ipa`？

- **情况 1：朋友手机有 TrollStore（巨魔商店，iOS 14–17.0）**
  - 直接微信/隔空投送把 `NetPulse-iOS-unsigned.ipa` 发给朋友 -> 用 TrollStore 打开即**永久安装，永不过期**！
- **情况 2：朋友普通未越狱 iPhone（iOS 16 / 17 / 18 / 26）**
  - 朋友在自己的电脑（Windows 或 Mac 均可）安装免费工具 **Sideloadly**（[sideloadly.io](https://sideloadly.io)）或 **爱思助手 / AltStore / SideStore**；
  - USB 连上 iPhone，拖入 `NetPulse-iOS-unsigned.ipa`，输入朋友自己的普通 Apple ID 点 Start（无需付费账号，7 天有效，AltStore/SideStore 支持连家里 Wi-Fi 自动续签）；
  - 首次打开前在 iPhone **设置 → 通用 → VPN与设备管理** 信任个人开发者证书，并在 **设置 → 隐私与安全性** 开启「开发者模式」即可使用。

### 方案 B：如果自己或朋友有 Mac（Xcode 直连安装）

```bash
brew install xcodegen
cd NetPulse-iOS
xcodegen generate
open NetPulse.xcodeproj
```
在 Xcode 的 `Signing & Capabilities` 中选择个人 Apple ID Team，连上 iPhone 按 `Cmd + R` 直接装到真机。

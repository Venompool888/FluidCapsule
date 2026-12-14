<p align="center">
  <img src="design/material-icon-v1/icon-fluidcapsule-b4-preview.png" width="160" alt="FluidCapsule Logo">
</p>

<h1 align="center">流体胶囊 · FluidCapsule</h1>

<p align="center">
  <strong>把验证码、下载进度、重要消息与实时提醒，变成一眼看清、点一下就能用的系统原生实时胶囊。</strong><br>
  <strong>Turn OTPs, live downloads, important messages, and alerts into native live capsules — in English, 简体中文, and Русский.</strong>
</p>

<p align="center">
  <a href="https://developer.android.com/about/versions/16"><img src="https://img.shields.io/badge/Android-16%2B%20%7C%20API%2036%2B-2952FF?style=for-the-badge&logo=android&logoColor=white" alt="Android 16+"></a>
  <img src="https://img.shields.io/badge/Release-v1.7.0-0A9188?style=for-the-badge" alt="v1.7.0">
  <img src="https://img.shields.io/badge/Languages-EN%20%7C%20%E4%B8%AD%E6%96%87%20%7C%20RU-5B4CFF?style=for-the-badge" alt="EN / ZH / RU">
  <a href="https://github.com/Venompool888/FluidCapsule/actions/workflows/android.yml"><img src="https://img.shields.io/github/actions/workflow/status/Venompool888/FluidCapsule/.github/workflows/android.yml?branch=main&style=for-the-badge&logo=githubactions&logoColor=white&label=CI" alt="CI"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/Venompool888/FluidCapsule?style=for-the-badge&color=0A9188" alt="MIT License"></a>
  <a href="docs/PRIVACY.md"><img src="https://img.shields.io/badge/Privacy-Local%20First-FF7849?style=for-the-badge" alt="Local First"></a>
</p>

---

> [!IMPORTANT]
> FluidCapsule 是独立的非官方开源项目，与 OPPO、Google、Samsung、腾讯或任何应用厂商没有隶属或授权关系。  
> FluidCapsule is an independent, unofficial open-source project not affiliated with OPPO, Google, Samsung, or any third-party vendor.

## 为什么做流体胶囊？ / Why FluidCapsule?

平时收个验证码、看一眼外卖或文件传输进度、或者回一条微信，总要反复下拉通知栏、切进切出应用。  
**流体胶囊**站在系统通知监听服务与 Android 16+ 原生实时通知（Live Updates / 流体云 / Now Bar）之间：只挑你真正关心的通知提炼成高信息密度的实时胶囊——多余的推广自动略过，重要的验证码可以直接点按复制，甚至支持用另一部备用机接收短信。

Instead of pulling down the shade for every OTP, chat ping, or delivery update, FluidCapsule turns the notifications you trust into compact, interactive system live capsules — keeping everything local on your phone.

---

## 核心体验 / What It Does

### 1. 验证码与验证链接 · OTPs & Verification Links
- **一眼看清 + 点一下复制**：自动识别短信、邮件与各类登录验证码并高亮显示，支持复制时开启系统剪贴板掩码保护。
- **顶部灵动岛一键复制弹窗**：亮屏解锁状态下，支持在顶部前摄挖孔区域弹出纯黑「验证码胶囊弹窗」，点一下直接复制，不挡视野也不留冗余横幅（支持无障碍贴顶或悬浮窗兜底）。
- **直达验证动作**：识别明确的邮箱/账号验证通知，直接提供 `打开验证链接`（或直达原通知）操作；普通营销网址不会被误判。

### 2. 重要消息与快捷回复 · Messages & Smart Replies
- **干净镜像白名单通知**：只处理你手动选中的应用，保留原应用图标、发送者头像、标题与正文。
- **微信 / QQ 连续消息重构**：在监听器在线期间，把连续更新的摘要通知按顺序还原成可读的多条消息。
- **直回、智能回复与清理**：来源支持 Android `RemoteInput` 时可直接在胶囊内发送回复、一键发智能回复或标为已读；没有原生回复按钮时提供「打开回复」，点「关闭」还会一并清理原通知栏条目。
- **8 槽位优先级排队**：内存保留最多 8 个待展示胶囊，新消息可即时抢占，处理完或超时后自动恢复上一条有效胶囊。

### 3. 下载进度灵动岛与实时适配 · Live Downloads & App Polish
- **下载进度挖孔灵动岛（Google Drive · 浏览器 · 系统下载）**：在亮屏解锁状态下于前摄挖孔区域呈现渐变进度圆环（默认支持 120Hz 高刷物理弹簧动效），智能接管 Google Drive `Int.MAX_VALUE` 不确定进度与浏览器/下载器的字节进度和剩余时间，支持点按圆环在 **百分比（%）/ 已下载体积（MB/GB）** 间瞬切并在完成后自动变形收尾（✓）。
- **常见应用实时进度与聚合**：将 LocalSend 文件传输与美团订单动态转换为带进度的实时胶囊（并过滤可识别的美团推广通知），同时把 Speedtest 测速卡片整理成干净摘要。

### 4. 完整三语国际化 · Trilingual Localization (EN / 简体中文 / Русский)
- **默认自动跟随系统语言**：通过 Android per-app language (`LocaleConfig` / `LocaleManager`) 支持英语、简体中文与俄语完整本地化（涵盖界面、Live Updates 通知、灵动岛、规则沙盒、云同步与相对时间/斯拉夫复数语法），并可在「设置」一键切换语言或切回「跟随系统」。
- **三语智能解析引擎**：同时支持英文、简繁中文与西里尔俄文通知中的验证码提取、验证链接识别、下载/上传/字节单位（含 `Б`/`КБ`/`МБ`/`ГБ`）与剩余时间解析。

### 5. 跨设备短信云同步 · Cross-Device SMS Sync
- **备用机收码主力机用**：配合另一部安装 [胶囊短信 (Capsule SMS)](https://github.com/Venompool888/CapsuleSMS) 的手机，通过自建加密中继服务器，将对方收到的短信秒级推送到主力机的流体胶囊里（支持注册码/账号密码登录、设备级路由开关、端到端加密与单应用规则过滤）。

### 6. 历史记录、规则与极客能力 · History, Rules & Power Tools
- **Material 3 全新界面与物理动效**：采用 Jetpack Compose Material 3 与动态取色，支持浅色 / 深色 / 跟随系统外观，内置弹性微交互与滚轮数字动画。
- **可控的本地通知历史**：支持按天、月、年或永久保留历史记录，可按时间线或按应用计数分组浏览；随时导出/导入完整 JSON 备份（合并去重、不覆盖旧数据，见 [备份说明](docs/HISTORY_BACKUP.md)）。
- **热更新签名规则包**：可按需通过固定官方 GitHub 规则源检查并手动更新已签名的验证码/链接识别规则，也可在「规则」页随时关闭检查。
- **ADB CLI 与明确保活**：支持通过 ADB 脚本一键配置全部开关与单应用规则（见 [CLI 文档](docs/CLI.md)），并提供显式的前台服务与无障碍保活开关。

---

## 平台与已验证设备 / Platform Support

FluidCapsule 1.x 有意将 `minSdk` 设为 **36（Android 16+）**，依托原生 Promoted / Live Updates 通道运行。不同系统厂商对状态栏胶囊的最终样式与白名单策略拥有决定权：

| 品牌 / 系统 | 已验证机型 | 系统基线 | 说明文档 |
| --- | --- | --- | --- |
| **OPPO / ColorOS** | CPH2797 | Android 16 (`CPH2797_16.0.9.400(EX01)`) | [ColorOS 说明](docs/COLOROS.md) |
| **Google Pixel** | Pixel 11 Pro XL | Android 17 / API 37 | [Pixel 说明](docs/PIXEL.md) |
| **Samsung One UI** | SM-S948B | Android 17 / One UI 9 (`90000`, Promoted Live Updates & Now Bar · v1.7.0 真机全项验证) | [Samsung 说明](docs/SAMSUNG.md) |

> [!NOTE]
> 请确保在系统设置中授予 FluidCapsule **通知读取**、**发送通知** 以及系统允许的 **实时通知提升（Promoted / Live Notifications）** 权限。

---

## 隐私与存储估算 / Privacy & Local Storage

### 隐私原则（说清楚联网用来干嘛）
- **通知正文不出设备**：日常通知解析、历史数据库与智能回复全部在本地完成，不上传任何通知内容或使用统计。
- **仅有的两处联网权限用途**：
  1. **规则订阅检查（默认开启、可随时关闭）**：仅在打开应用时检查固定的 GitHub 官方签名规则索引，只有你主动点击更新时才会下载签名规则包。
  2. **短信云同步（默认关闭、主动配置才启用）**：仅连接到你自己的自建服务器，只向授权设备转发端到端加密后的短信信封。
- **诊断日志脱敏**：验证码、验证链接和回复内容不会写入诊断日志。关闭历史记录不会删除已有数据，你也可以随时按单条、按应用或清空全部。更多细节请见 [隐私与安全说明](docs/PRIVACY.md)。

### 存储体积参考
根据 2026-08-11 实测 OPPO 快照（758 条记录占用 `663,552` 字节 / `0.63 MiB`，含索引平均约 `875` 字节/条；按日均约 108 条估算）：

| 保留时长 | 预计记录数 | 线性空间估算 | 建议预留空间 |
| --- | ---: | ---: | ---: |
| 1 年 | 39,500 | ~33 MiB | ~50 MiB |
| 3 年 | 118,500 | ~99 MiB | ~150 MiB |
| 10 年 | 395,000 | ~330 MiB | ~500 MiB |

*(注：SQLite 删除记录后可能保留已分配页，且实际通知数量与长度因人而异；长期保留更应关注本地物理设备访问隐私。)*

---

## 快速上手 / Initial Setup

1. 安装并打开流体胶囊。
2. 按首页引导授予 **通知读取** 与 **发送通知** 权限；Android 15+ 若「受限敏感通知权限」未开启（系统设置本身无开关），可在 **设置 → 权限与后台保活 → 受限敏感通知权限** 中使用 **Shizuku 本机一键授权（无电脑）** 或 **一键复制 ADB 命令（有电脑）** 完成一次授权。
3. 在系统的 **实时通知 / 流体云** 设置中允许流体胶囊使用实时通知提升（三星 One UI 若需在状态栏左上角常驻胶囊，参见 [Samsung 说明](docs/SAMSUNG.md)）。
4. 在「应用与规则」里勾选你需要接管的通知来源。
5. （可选）按需开启「验证码一键复制胶囊弹窗」以及前台 / 无障碍保活；也可用 [ADB CLI](docs/CLI.md) 一键脚本配置。

---

## 工作原理 / How It Works

```text
Source notification / synced SMS / explicit foreground state
        ↓
NotificationListenerService / SyncRealtimeService / package-scoped accessibility
        ↓
Normalize → OTP & link parser / known-app adapter / per-app rules
        ↓
CapsuleEvent → In-memory 8-slot priority queue
        ↓
OS Live Update / Promoted notification  (+ optional unlocked-screen OTP island overlay)
```

更多模块与队列调度细节请参阅 [架构文档](docs/ARCHITECTURE.md)。

---

## 构建与升级 / Build & Upgrade

### 环境要求 / Requirements
- JDK 21 · Android SDK 36+ · Android `platform-tools` (`adb`)

### 本地构建与测试
```bash
# 单元测试 + Debug APK + 仪器测试包 + Lint
./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug

# 安装 Debug 包（仅用于本地调试，不可覆盖 Release 正式包）
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 正式签名构建 / Signed Release
正式发行版使用仓库外的 keystore 与保存在 macOS 钥匙串中的签名密码：
```bash
./scripts/build-release.sh
# 输出：app/build/outputs/apk/release/app-release.apk
```

### 覆盖升级提示 / In-Place Upgrade
从 [Releases](https://github.com/Venompool888/FluidCapsule/releases) 下载正式签名 APK 与 `SHA256SUMS.txt` 校验文件，校验通过后直接 `adb install -r` 或系统安装器覆盖升级即可完整保留白名单、单应用规则、历史记录、授权与短信云同步连接（**不要卸载旧版**）。Debug 包与正式版签名密钥不同，无法直接互相覆盖。

---

## 已知边界与质量门 / Limitations & Quality Gate

- **回复边界**：只有来源通知本身提供有效的 `RemoteInput` 操作时才能直接回复；FluidCapsule 不会也不可能伪造其他应用的私有发信接口。
- **交互细节**：点击智能回复会直接发出；手动输入回复仍需点击发送按钮。可选无障碍服务仅用于保活与贴顶弹窗展示，不读取屏幕内容。
- **质量门槛**：
  - 本地 JVM 单元测试：**222 项**（38 个测试套件）+ Android Lint（已恢复严格 `SetTextI18n` 检查）零错误。
  - 真机验证覆盖 **Samsung SM-S948B (Android 17 / One UI 9)** 覆盖升级、EN/ZH/RU 与跟随系统语言、Promoted Live Updates、验证码与下载进度 120Hz 挖孔灵动岛及云同步保活；另有 OPPO CPH2797 与 Pixel 仪器测试覆盖。
  - GitHub Actions 每次推送 `main` 或发起 PR 自动执行单元测试、Debug 构建与 Lint 检查。

---

## 参与贡献与开源协议 / Contributing & License

欢迎提交 Issue 或 Pull Request。发帖或附带日志、截图前，**请务必脱敏去除真实通知正文、验证码、手机号、用户名、头像与设备序列号**。详情请参阅 [CONTRIBUTING.md](CONTRIBUTING.md)。

本项目基于 [MIT License](LICENSE) 开源 © 2026 FluidCapsule contributors。

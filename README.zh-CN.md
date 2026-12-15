<p align="center">
  <a href="README.md"><img src="https://img.shields.io/badge/English-Switch-2952FF?style=flat-square" alt="English"></a>
  <a href="README.zh-CN.md"><img src="https://img.shields.io/badge/%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-%E5%BD%93%E5%89%8D-0A9188?style=flat-square" alt="简体中文"></a>
  <a href="README.ru.md"><img src="https://img.shields.io/badge/%D0%A0%D1%83%D1%81%D1%81%D0%BA%D0%B8%D0%B9-Switch-5B4CFF?style=flat-square" alt="Русский"></a>
</p>

<p align="center">
  <a href="https://github.com/Venompool888/FluidCapsule/releases/tag/v1.8.0">
    <img src="docs/assets/hero-banner.svg" alt="FluidCapsule 流体胶囊 v1.8.0 展示横幅" width="100%">
  </a>
</p>

<h1 align="center">流体胶囊 · FluidCapsule</h1>

<p align="center">
  <strong>把验证码、验证链接、实时下载进度、同步短信与重要消息，变成系统原生实时胶囊与前摄挖孔灵动岛。</strong><br>
  <sub>本地优先的 Android 16+ 胶囊引擎 · 完整三语界面与解析（English · 简体中文 · Русский）</sub>
</p>

<p align="center">
  <a href="https://developer.android.com/about/versions/16"><img src="https://img.shields.io/badge/Android-16%2B%20%7C%20API%2036%2B-2952FF?style=for-the-badge&logo=android&logoColor=white" alt="Android 16+"></a>
  <a href="https://github.com/Venompool888/FluidCapsule/releases/tag/v1.8.0"><img src="https://img.shields.io/badge/Release-v1.8.0-0A9188?style=for-the-badge" alt="v1.8.0"></a>
  <a href="#trilingual"><img src="https://img.shields.io/badge/Languages-EN%20%7C%20%E4%B8%AD%E6%96%87%20%7C%20RU-5B4CFF?style=for-the-badge" alt="EN | 中文 | RU"></a>
  <a href="https://github.com/Venompool888/FluidCapsule/actions/workflows/android.yml"><img src="https://img.shields.io/github/actions/workflow/status/Venompool888/FluidCapsule/.github/workflows/android.yml?branch=main&style=for-the-badge&logo=githubactions&logoColor=white&label=CI" alt="CI"></a>
  <img src="https://img.shields.io/badge/Unit%20Tests-378%20Passing%20(60%20Suites)-14B8A6?style=for-the-badge" alt="378 项单元测试通过">
  <a href="https://github.com/Venompool888/FluidCapsule/releases"><img src="https://img.shields.io/github/downloads/Venompool888/FluidCapsule/total?style=for-the-badge&color=2952FF" alt="Downloads"></a>
  <a href="docs/PRIVACY.md"><img src="https://img.shields.io/badge/Privacy-Local%20First-FF7849?style=for-the-badge" alt="本地优先"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/Venompool888/FluidCapsule?style=for-the-badge&color=0A9188" alt="MIT License"></a>
</p>

<p align="center">
  <a href="https://github.com/Venompool888/FluidCapsule/releases/tag/v1.8.0">下载正式版 APK (v1.8.0)</a> ·
  <a href="#gallery">真机实测截图</a> ·
  <a href="#trilingual">三语本地化</a> ·
  <a href="#platforms">三星 One UI 9 / ColorOS / Pixel</a> ·
  <a href="#architecture">架构流水线</a> ·
  <a href="docs/releases/1.8.0.md">更新日志</a>
</p>

---

> [!IMPORTANT]
> FluidCapsule 是独立的非官方开源项目，与 OPPO、Google、Samsung、腾讯或任何第三方应用厂商不存在隶属、合作或官方授权关系。

## ✨ 为什么选择流体胶囊？

平时查一条验证码、看一眼 Google Drive 下载进度、或者回复一条重要消息，总要频繁下拉通知栏、反复切换应用。  
**流体胶囊**安静运行在系统 `NotificationListenerService` 与 Android 16+ 原生实时通知（**Live Updates** / 三星 **Now Bar** / ColorOS **流体云**）之间：只精选你手动勾选白名单的信任应用，将核心信息提炼为高密度可交互实时胶囊——自动过滤推广噪音，所有日常解析与历史存储完全留在手机本地。

---

<a id="gallery"></a>
## 📸 真机实测画廊（`Samsung SM-S948B · One UI 9`）

> 以下全部画面均直接在 **Samsung Galaxy `SM-S948B`** 物理真机主屏幕实拍采集（**Android 17 / API 37 · One UI 9.0**，`1440x3120` QHD+，`120Hz`）。

### 1. 顶部前摄挖孔「验证码灵动岛」（识别 → 轻触一键复制）

在亮屏解锁状态下，验证码可精准锚定在前摄挖孔区域弹出黑曜胶囊，点一下即可完成复制并配合系统剪贴板敏感掩码保护——三语原生反馈即时呈现。

<table>
  <thead>
    <tr>
      <th align="center">界面语言</th>
      <th align="center">识别弹出状态（点按复制）</th>
      <th align="center">硬件点按已复制状态</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center"><strong>English</strong></td>
      <td align="center"><img src="docs/screenshots/island-otp-en.png" width="320" alt="英文验证码灵动岛"></td>
      <td align="center"><img src="docs/screenshots/island-otp-copied.png" width="320" alt="英文验证码已复制状态"></td>
    </tr>
    <tr>
      <td align="center"><strong>简体中文</strong></td>
      <td align="center"><img src="docs/screenshots/island-otp-zh.png" width="320" alt="简体中文验证码灵动岛"></td>
      <td align="center"><img src="docs/screenshots/island-otp-copied-zh.png" width="320" alt="简体中文验证码已复制状态"></td>
    </tr>
    <tr>
      <td align="center"><strong>Русский</strong></td>
      <td align="center"><img src="docs/screenshots/island-otp-ru.png" width="320" alt="俄语验证码灵动岛"></td>
      <td align="center"><img src="docs/screenshots/island-otp-copied-ru.png" width="320" alt="俄语验证码已复制状态"></td>
    </tr>
  </tbody>
</table>

### 2. 下载进度挖孔灵动岛（120Hz 弹簧物理 · 点按圆环切换 `% / MB`）

智能接管 Google Drive（兼容 `Int.MAX_VALUE` 不确定态切换至真实字节进度）、浏览器与系统下载器的字节体积和实时 ETA。随时轻触右侧环形进度圈，可在 **百分比（`%`）** 与 **已下载体积（`MB/GB`）** 之间即时切换，下载完成后自动变形绿色收尾（`✓`）。

<table>
  <thead>
    <tr>
      <th align="center">进度圆环（<code>%</code> 模式）</th>
      <th align="center">点按切换体积（<code>MB/GB</code> 模式）</th>
      <th align="center">完成变形收尾（<code>✓</code>）</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center"><img src="docs/screenshots/island-dl-percent.png" width="290" alt="下载胶囊百分比模式"></td>
      <td align="center"><img src="docs/screenshots/island-dl-size.png" width="290" alt="下载胶囊体积模式"></td>
      <td align="center"><img src="docs/screenshots/island-dl-done.png" width="290" alt="下载胶囊完成态"></td>
    </tr>
  </tbody>
</table>

<table>
  <thead>
    <tr>
      <th align="center">下载胶囊 · 简体中文</th>
      <th align="center">下载胶囊 · Русский</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center"><img src="docs/screenshots/island-dl-zh.png" width="380" alt="中文下载进度灵动岛"></td>
      <td align="center"><img src="docs/screenshots/island-dl-ru.png" width="380" alt="俄语下载进度灵动岛"></td>
    </tr>
  </tbody>
</table>

### 3. 三星 One UI 9 原生实时通知卡片（`PROMOTED_ONGOING`）

<table>
  <tr>
    <td width="52%" align="center">
      <img src="docs/screenshots/oneui-live-update.png" width="100%" alt="Samsung One UI 9 原生实时通知卡片">
    </td>
    <td width="48%">
      <ul>
        <li><strong>纯正 AOSP 实时规范</strong>：完全基于公开的 Android 16+ <code>Notification.ProgressStyle</code> 与 Standard/<code>BigTextStyle</code> 构建，无私有 API、无易碎的 <code>RemoteViews</code>。</li>
        <li><strong>来源小图标与品牌色同步</strong>：通过 <code>android.app.preferSmallIcon</code> 与来源主色（回退品牌青 <code>#0A9188</code>），适配 One UI 9 简洁弹窗与侧屏闪光。</li>
        <li><strong>直达快捷操作</strong>：支持卡片内直接 <code>复制验证码</code>、<code>打开验证链接</code>、内联 <code>RemoteInput</code> 回复，以及 <code>关闭</code> 时一并清理原始通知。</li>
      </ul>
    </td>
  </tr>
</table>

---

<a id="trilingual"></a>
## 🌍 完整三语体验（`English · 简体中文 · Русский`）

默认通过 Android `locales_config.xml` 与 `LocaleManager` **自动跟随系统语言**，同时可在「设置」页内随时指定单应用界面语言——并包含完整简繁中/英/西里尔俄文通知解析（支持俄语字节单位 `Б`/`КБ`/`МБ`/`ГБ`/`КиБ`/`МиБ`/`ГиБ`、三语剩余时间估算及斯拉夫语复数变化规则）。

<table>
  <thead>
    <tr>
      <th align="center">English（<code>跟随系统</code>）</th>
      <th align="center">简体中文（<code>应用内切换</code>）</th>
      <th align="center">Русский（<code>应用内切换</code>）</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center"><img src="docs/screenshots/ui-settings-en.png" width="250" alt="英文设置界面"></td>
      <td align="center"><img src="docs/screenshots/ui-settings-zh.png" width="250" alt="简体中文设置界面"></td>
      <td align="center"><img src="docs/screenshots/ui-settings-ru.png" width="250" alt="俄语设置界面"></td>
    </tr>
  </tbody>
</table>

<table>
  <thead>
    <tr>
      <th align="center">单应用规则测试沙盒（Русский）</th>
      <th align="center">本地历史记录管理与归档（Русский）</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center"><img src="docs/screenshots/ui-rule-sandbox-ru.png" width="260" alt="俄语规则沙盒截图"></td>
      <td align="center"><img src="docs/screenshots/ui-history-ru.png" width="260" alt="俄语历史管理界面截图"></td>
    </tr>
  </tbody>
</table>

---

## 🚀 核心功能一览

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>🔐 验证码与验证链接</h3>
      <ul>
        <li>跨中/英/俄三语精准提取短信、邮件与各类 2FA 验证码，点击一键复制并支持剪贴板敏感保护。</li>
        <li>识别账号激活/邮箱验证/重置密码链接并生成直达操作按钮（不误判普通推广 URL）。</li>
        <li><strong>8 槽位优先级队列</strong>：内存维护最多 8 个活跃事件，高优验证码即时抢占、超时或处理后无缝恢复上一进度。</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>💬 信任消息与快捷回复</h3>
      <ul>
        <li>仅监听白名单应用，忠实保留原应用图标、联系人头像、标题与正文。</li>
        <li>在线期间自动重构微信 / QQ 连续更新的多条摘要消息。</li>
        <li>支持来源原生 Android <code>RemoteInput</code> 直回与智能快捷回复；点「关闭」联动清除系统通知栏原条目。</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>📦 下载灵动岛与常用应用适配</h3>
      <ul>
        <li>Google Drive、浏览器与系统下载器 120Hz 挖孔进度岛，支持实时 ETA 与点击 <code>%</code> ↔ <code>MB/GB</code> 切换。</li>
        <li><strong>LocalSend</strong> 文件传输与 <strong>美团</strong> 订单进度分段胶囊（自动过滤美团可识别广告通知）。</li>
        <li><strong>Speedtest</strong> 测速结果整理为干净的摘要卡片，支持三语解析。</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>📡 跨设备短信云同步与极客工具</h3>
      <ul>
        <li>搭配备用机上的 <a href="https://github.com/Venompool888/CapsuleSMS"><strong>胶囊短信 (CapsuleSMS)</strong></a> 与自建加密中继服务器，实现端到端加密短信秒级投递主力机胶囊。</li>
        <li>可控本地历史数据库（保留 <code>7 天</code> … <code>永久</code>），支持合并去重 JSON 导入导出（见 <a href="docs/HISTORY_BACKUP.md">备份说明</a>）。</li>
        <li>官方签名规则包热更新、完整 <a href="docs/CLI.md">ADB CLI</a> 配置脚本，以及 Jetpack Compose Material 3 界面。</li>
      </ul>
    </td>
  </tr>
</table>

---

<a id="platforms"></a>
## 📱 平台适配与实测机型矩阵

FluidCapsule 1.x 将 `minSdk` 设为 **36（Android 16+）**，依托标准系统 Promoted / Live Updates 通道运行。不同 ROM 厂商对状态栏胶囊几何形态和白名单机制各有要求：

| 品牌 / 系统 | 已验证物理机型 | 系统版本与基线 | 专题适配指南 |
| :--- | :--- | :--- | :--- |
| **Samsung One UI** | `SM-S948B` | Android 17 / API 37 · One UI 9.0（<code>90000</code>，<code>v1.7.0+</code> 真机全项验证 Now Bar 与 Live Updates） | [Samsung One UI 适配指南](docs/SAMSUNG.md) |
| **OPPO / ColorOS** | `CPH2797` | Android 16 / API 36（<code>CPH2797_16.0.9.400(EX01)</code>） | [OPPO ColorOS 指南](docs/COLOROS.md) |
| **Google Pixel** | `Pixel 11 Pro XL` | Android 17 / API 37（`v1.8.0` 实机全项验证与 Pixel 极简默认皮肤） | [Google Pixel 指南](docs/PIXEL.md) |

> [!NOTE]
> 请确保在系统设置中为 FluidCapsule 开启 **通知读取**、**发送通知** 以及 OEM **实时通知提升（Promoted / Live Notifications）** 权限。Android 15+ 若系统折叠含验证码的敏感通知，可在应用 **设置 → 权限与后台保活 → 受限敏感通知权限** 中一键通过 **Shizuku（免电脑）** 或 **3 行 ADB 命令** 完成授权，详见 [docs/SAMSUNG.md](docs/SAMSUNG.md)。

---

<a id="architecture"></a>
## 🧭 架构处理流水线

```mermaid
flowchart LR
    A["源通知 / CapsuleSMS 端到端同步 / 前台服务状态"] --> B["通知监听 · SyncRealtimeService · 定向无障碍"]
    B --> C["标准化 + 中英俄三语解析引擎 + 单应用规则"]
    C --> D["CapsuleEvent · 内存 8 槽位优先级队列"]
    D --> E["Android 16+ 原生 Live Update 卡片"]
    D --> F["120Hz 顶部前摄挖孔灵动岛"]
```

完整队列抢占策略与窗口仲裁逻辑请参阅 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

---

## 🔒 隐私原则与本地存储估算

### 隐私与最小联网说明
- **通知正文绝不出设备**：日常通知解析、规则过滤、历史数据库与回复构建均在手机本地完成，不包含任何统计埋点或云端分析。
- **仅有的两项可选联网用途**：
  1. **签名规则索引检查（默认开启、可在「规则」页关闭）**：启动时仅比对固定官方 GitHub 规则索引；签名规则包仅在点击更新后下载。
  2. **跨设备短信云同步（默认关闭）**：主动配置后仅连接 **你自己部署的加密中继服务器**，在授权设备间透传 E2EE 加密信封。
- **诊断日志脱敏**：验证码、验证链接与用户回复内容永不写入诊断日志。详情见 [docs/PRIVACY.md](docs/PRIVACY.md)。

### SQLite 历史体积参考
根据 `2026-08-11` 实测 OPPO 快照（`758` 条历史占用 `663,552` 字节 / `0.63 MiB`，含索引约 `875` 字节/条，按日均 `108` 条推算）：

| 保留周期 | 预计记录数 | 线性空间估算 | 建议预留空间 |
| :--- | ---: | ---: | ---: |
| `1 年` | `39,500` | `~33 MiB` | `~50 MiB` |
| `3 年` | `118,500` | `~99 MiB` | `~150 MiB` |
| `10 年` | `395,000` | `~330 MiB` | `~500 MiB` |

*(注：SQLite 删除记录后可能保留已分配页，且实际占用因个人通知密度而异；长期保留建议注意手机锁屏与物理访问安全。)*

---

## 🛠️ 快速上手、CLI、本地构建与质量门

<details>
<summary><strong>1. 快速上手与三星 One UI 权限配置</strong></summary>

1. 从 [GitHub Releases](https://github.com/Venompool888/FluidCapsule/releases/tag/v1.8.0) 下载安装正式版 `app-release.apk`。
2. 根据首页卡片授予 **通知读取** 与 **发送通知** 权限。
3. 在 Android 15+ / One UI 上若敏感验证码通知被系统脱敏，打开 **设置 → 权限与后台保活 → 受限敏感通知权限**，点击 **Shizuku 一键授权（本机免电脑）** 或复制 **3 行 ADB 命令** 执行（也可执行 `./scripts/fluid-capsule-cli.sh system sensitive-notifications true`）。
4. 在系统设置启用 FluidCapsule 实时通知提升（三星 Now Bar 状态栏小胶囊设置见 [docs/SAMSUNG.md](docs/SAMSUNG.md)）。
5. 在「规则」页勾选信任应用，按需打开验证码/下载进度挖孔灵动岛弹窗。

</details>

<details>
<summary><strong>2. ADB CLI 脚本化控制示例</strong></summary>

```bash
# 查看运行状态与实时权限
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL status

# 全局开关与历史保留策略
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL set show-otp true
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL set mask-clipboard false
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL set history-enabled true
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL set history-retention 30 days

# 单应用规则关键词过滤（支持中英俄混合关键词）
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL app-rule com.google.android.gm set include '验证码,verification,код'
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL app-rule com.google.android.gm set exclude '广告,promotion,реклама'
```

完整命令手册见 [docs/CLI.md](docs/CLI.md)。

</details>

<details>
<summary><strong>3. 本地构建、正式签名与覆盖升级</strong></summary>

**环境依赖**：JDK 21 · Android SDK 36+ · Android `platform-tools` (`adb`)

```bash
# 单元测试 + Debug APK + 仪器测试包 + 严格 Lint
./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug

# 正式签名 Release 构建（读取本地仓库外 keystore 与 macOS 钥匙串）
./scripts/build-release.sh
# 产物路径：app/build/outputs/apk/release/app-release.apk
```

**无损覆盖升级**：从 [Releases](https://github.com/Venompool888/FluidCapsule/releases/tag/v1.8.0) 获取正式签名 APK 与 `SHA256SUMS.txt` 校验并直接覆盖安装（`adb install -r` 或系统安装器），**无需卸载旧版**——全部白名单、单应用规则、历史数据库、权限与短信云同步配置完整保留。*(Debug 包与 Release 正式版签名证书不同，不可直接交叉覆盖。)*

</details>

<details>
<summary><strong>4. 能力边界与 v1.8.0 质量门禁报告</strong></summary>

- **回复边界**：仅当来源通知本身携带有效 Android `RemoteInput` 操作时才能快捷直接回复；FluidCapsule 绝不伪造第三方私有发信通道。
- **交互细节**：点击智能回复选项会立即发送；手动输入文本需确认发送按钮。可选无障碍服务仅用于显式保活和前摄贴顶悬浮展示，不采集屏幕文本。
- **v1.8.0 验证记录**：
  - **378 项单元测试（60 个测试套件）全部通过**（`0` 失败、`0` 跳过），严格 Android Lint（含 `SetTextI18n`）**零错误**。
  - **真机实测覆盖**：Samsung `SM-S948B`（Android 17 / One UI 9）与 Google `Pixel 11 Pro XL`（Android 17）同签名无损覆盖升级、93% 安装包瘦身（~3.6 MB Release APK）、统一单槽灵动岛宿主与锁屏/AOD 即时销毁、E2EE TOFU 短信云同步、SQLite v6 FTS5 历史检索与加密备份、EN/ZH/RU 与跟随系统语言及 Promoted Live Updates，并辅以 OPPO `CPH2797` 仪器测试覆盖。
  - **GitHub Actions CI**：每次推送或 PR 自动跑通全套单元测试、Debug 构建与 Lint。

</details>

---

## 🤝 参与贡献与开源协议

欢迎提交 Issue 或 PR！附上日志或截图前，请**务必先隐藏真实通知内容、验证码、手机号、邮箱、用户名、头像与设备序列号**。详情请参阅 [CONTRIBUTING.md](CONTRIBUTING.md)。

基于 [MIT License](LICENSE) 开源 · © 2026 FluidCapsule contributors。

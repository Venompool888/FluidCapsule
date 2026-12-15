<p align="center">
  <a href="README.md"><img src="https://img.shields.io/badge/English-Active-2952FF?style=flat-square" alt="English"></a>
  <a href="README.zh-CN.md"><img src="https://img.shields.io/badge/%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-Switch-0A9188?style=flat-square" alt="简体中文"></a>
  <a href="README.ru.md"><img src="https://img.shields.io/badge/%D0%A0%D1%83%D1%81%D1%81%D0%BA%D0%B8%D0%B9-Switch-5B4CFF?style=flat-square" alt="Русский"></a>
</p>

<p align="center">
  <a href="https://github.com/Venompool888/FluidCapsule/releases/tag/v1.8.0">
    <img src="docs/assets/hero-banner.svg" alt="FluidCapsule v1.8.0 Showcase Banner" width="100%">
  </a>
</p>

<h1 align="center">FluidCapsule · 流体胶囊</h1>

<p align="center">
  <strong>Turn OTPs, verification links, live downloads, synced SMS, and trusted messages into glanceable system Live Updates &amp; cutout capsules.</strong><br>
  <sub>Local-first Android 16+ capsule engine · Full trilingual UI &amp; parser (English · 简体中文 · Русский)</sub>
</p>

<p align="center">
  <a href="https://developer.android.com/about/versions/16"><img src="https://img.shields.io/badge/Android-16%2B%20%7C%20API%2036%2B-2952FF?style=for-the-badge&logo=android&logoColor=white" alt="Android 16+"></a>
  <a href="https://github.com/Venompool888/FluidCapsule/releases/tag/v1.8.0"><img src="https://img.shields.io/badge/Release-v1.8.0-0A9188?style=for-the-badge" alt="v1.8.0"></a>
  <a href="#trilingual"><img src="https://img.shields.io/badge/Languages-EN%20%7C%20%E4%B8%AD%E6%96%87%20%7C%20RU-5B4CFF?style=for-the-badge" alt="EN | 中文 | RU"></a>
  <a href="https://github.com/Venompool888/FluidCapsule/actions/workflows/android.yml"><img src="https://img.shields.io/github/actions/workflow/status/Venompool888/FluidCapsule/.github/workflows/android.yml?branch=main&style=for-the-badge&logo=githubactions&logoColor=white&label=CI" alt="CI"></a>
  <img src="https://img.shields.io/badge/Unit%20Tests-378%20Passing%20(60%20Suites)-14B8A6?style=for-the-badge" alt="378 Unit Tests Passing">
  <a href="https://github.com/Venompool888/FluidCapsule/releases"><img src="https://img.shields.io/github/downloads/Venompool888/FluidCapsule/total?style=for-the-badge&color=2952FF" alt="Downloads"></a>
  <a href="docs/PRIVACY.md"><img src="https://img.shields.io/badge/Privacy-Local%20First-FF7849?style=for-the-badge" alt="Local First"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/Venompool888/FluidCapsule?style=for-the-badge&color=0A9188" alt="MIT License"></a>
</p>

<p align="center">
  <a href="https://github.com/Venompool888/FluidCapsule/releases/tag/v1.8.0">Download APK (v1.8.0)</a> ·
  <a href="#gallery">Live Screenshots</a> ·
  <a href="#trilingual">Trilingual UI</a> ·
  <a href="#platforms">One UI 9 / ColorOS / Pixel</a> ·
  <a href="#architecture">Architecture</a> ·
  <a href="docs/releases/1.8.0.md">Changelog</a>
</p>

---

> [!IMPORTANT]
> FluidCapsule is an independent, unofficial open-source project and is not affiliated with or endorsed by OPPO, Google, Samsung, Tencent, or any third-party app vendor.

## ✨ Why FluidCapsule?

Checking an OTP, watching a Google Drive download, or replying to an important ping usually means pulling down the notification shade and context-switching out of whatever you are doing.  
**FluidCapsule** sits quietly between Android's `NotificationListenerService` and Android 16+ **Live Updates** (`PROMOTED_ONGOING` / One UI Now Bar / ColorOS Fluid Cloud): only notifications from apps you explicitly whitelist are distilled into high-density interactive capsules — keeping promotional noise filtered out while preserving complete local privacy.

---

<a id="gallery"></a>
## 📸 Live Hardware Gallery (`Samsung SM-S948B · One UI 9`)

> All screenshots below were captured directly on physical **Samsung Galaxy `SM-S948B`** hardware running **Android 17 (API 37) / One UI 9.0** (`1440x3120` QHD+, `120Hz`).

### 1. Camera-Cutout OTP Dynamic Island (`Detect → 1-Tap Copy`)

On an unlocked screen, verified codes can anchor cleanly around the front camera punch-hole for instant one-tap copying with clipboard masking — across English, Chinese, and Russian.

<table>
  <thead>
    <tr>
      <th align="center">Language</th>
      <th align="center">Detected Capsule (Tap to Copy)</th>
      <th align="center">1-Tap Hardware Confirmation</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center"><strong>English</strong></td>
      <td align="center"><img src="docs/screenshots/island-otp-en.png" width="320" alt="OTP Dynamic Island in English"></td>
      <td align="center"><img src="docs/screenshots/island-otp-copied.png" width="320" alt="OTP Copied State in English"></td>
    </tr>
    <tr>
      <td align="center"><strong>简体中文</strong></td>
      <td align="center"><img src="docs/screenshots/island-otp-zh.png" width="320" alt="OTP Dynamic Island in Simplified Chinese"></td>
      <td align="center"><img src="docs/screenshots/island-otp-copied-zh.png" width="320" alt="OTP Copied State in Simplified Chinese"></td>
    </tr>
    <tr>
      <td align="center"><strong>Русский</strong></td>
      <td align="center"><img src="docs/screenshots/island-otp-ru.png" width="320" alt="OTP Dynamic Island in Russian"></td>
      <td align="center"><img src="docs/screenshots/island-otp-copied-ru.png" width="320" alt="OTP Copied State in Russian"></td>
    </tr>
  </tbody>
</table>

### 2. Cutout Download Progress Dynamic Island (`120Hz Spring · Tap to Toggle % / MB`)

Tracks Google Drive (`Int.MAX_VALUE` indeterminate transitions), browsers, and system downloaders with live ETA and remaining size. Tap the right circular progress ring at any moment to toggle between **Percentage (`%`)** and **Downloaded Size (`MB/GB`)**, followed by a green completion morph (`✓`).

<table>
  <thead>
    <tr>
      <th align="center">Progress Ring (<code>%</code>)</th>
      <th align="center">Tap Ring → Size Mode (<code>MB/GB</code>)</th>
      <th align="center">Completion Morph (<code>✓</code>)</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center"><img src="docs/screenshots/island-dl-percent.png" width="290" alt="Download Island Percent Mode"></td>
      <td align="center"><img src="docs/screenshots/island-dl-size.png" width="290" alt="Download Island Size Mode"></td>
      <td align="center"><img src="docs/screenshots/island-dl-done.png" width="290" alt="Download Island Done State"></td>
    </tr>
  </tbody>
</table>

<table>
  <thead>
    <tr>
      <th align="center">Download Capsule · 简体中文</th>
      <th align="center">Download Capsule · Русский</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center"><img src="docs/screenshots/island-dl-zh.png" width="380" alt="Download Island in Chinese"></td>
      <td align="center"><img src="docs/screenshots/island-dl-ru.png" width="380" alt="Download Island in Russian"></td>
    </tr>
  </tbody>
</table>

### 3. Samsung One UI 9 Native Live Update Card (`PROMOTED_ONGOING`)

<table>
  <tr>
    <td width="52%" align="center">
      <img src="docs/screenshots/oneui-live-update.png" width="100%" alt="Samsung One UI 9 Live Update Notification Card">
    </td>
    <td width="48%">
      <ul>
        <li><strong>AOSP Promoted Standards</strong>: Built purely on public Android 16+ <code>Notification.ProgressStyle</code> &amp; Standard/<code>BigTextStyle</code> — zero private APIs or fragile <code>RemoteViews</code>.</li>
        <li><strong>Icon &amp; Tint Preservation</strong>: Uses <code>android.app.preferSmallIcon</code> + source brand accent fallback (<code>#0A9188</code>) for Brief Pop-up and Edge Lighting.</li>
        <li><strong>Instant Native Actions</strong>: Direct <code>Copy Code</code>, <code>Open Verification Link</code>, inline <code>RemoteInput</code> reply, and <code>Dismiss</code> (clears source notification too).</li>
      </ul>
    </td>
  </tr>
</table>

---

<a id="trilingual"></a>
## 🌍 Trilingual Experience (`English · 简体中文 · Русский`)

FluidCapsule defaults to **Auto (Follow system language)** via Android `locales_config.xml` and `LocaleManager`, with an instant per-app switcher right inside Settings — plus full Cyrillic &amp; CJK notification parsing (`Б`/`КБ`/`МБ`/`ГБ`/`КиБ`/`МиБ`/`ГиБ`, localized ETA/code extraction, and Slavic pluralization).

<table>
  <thead>
    <tr>
      <th align="center">English (<code>Auto</code>)</th>
      <th align="center">简体中文 (<code>Per-App Switch</code>)</th>
      <th align="center">Русский (<code>Per-App Switch</code>)</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center"><img src="docs/screenshots/ui-settings-en.png" width="250" alt="FluidCapsule Settings in English"></td>
      <td align="center"><img src="docs/screenshots/ui-settings-zh.png" width="250" alt="FluidCapsule Settings in Simplified Chinese"></td>
      <td align="center"><img src="docs/screenshots/ui-settings-ru.png" width="250" alt="FluidCapsule Settings in Russian"></td>
    </tr>
  </tbody>
</table>

<table>
  <thead>
    <tr>
      <th align="center">Rule Sandbox &amp; Per-App Filters (Русский)</th>
      <th align="center">Local History Archive &amp; Retention (Русский)</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center"><img src="docs/screenshots/ui-rule-sandbox-ru.png" width="260" alt="Russian Rule Sandbox UI"></td>
      <td align="center"><img src="docs/screenshots/ui-history-ru.png" width="260" alt="Russian History Management UI"></td>
    </tr>
  </tbody>
</table>

---

## 🚀 Feature Highlights

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>🔐 OTP &amp; Verification Links</h3>
      <ul>
        <li>Extracts SMS, email, and 2FA codes across EN/ZH/RU with one-tap copy &amp; Android clipboard masking.</li>
        <li>Detects explicit account verification / password-reset links and exposes a direct action button (ignores promo URLs).</li>
        <li><strong>8-Slot Priority Queue</strong>: Keeps up to 8 live candidates in memory; urgent OTPs preempt seamlessly and restore prior progress automatically.</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>💬 Trusted Messages &amp; Replies</h3>
      <ul>
        <li>Strict app whitelist preserves source icon, sender avatar, title, and body without spying on unlisted apps.</li>
        <li>Reconstructs consecutive WeChat / QQ summary pings while the listener is active.</li>
        <li>Inline Android <code>RemoteInput</code> direct replies + one-tap smart replies; <code>Dismiss</code> clears both the capsule and the source alert.</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>📦 Downloads &amp; App Adapters</h3>
      <ul>
        <li>120Hz cutout progress island for Google Drive, Chrome/browsers, and Android DownloadManager with live ETA and <code>%</code> ↔ <code>MB/GB</code> toggle.</li>
        <li>Segmented Live Progress capsules for <strong>LocalSend</strong> file transfers &amp; <strong>Meituan</strong> orders (filters promo spam).</li>
        <li>Clean single-card summaries for <strong>Speedtest</strong> results across EN/ZH/RU.</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>📡 Cross-Device SMS Sync &amp; Tools</h3>
      <ul>
        <li>Pairs with <a href="https://github.com/Venompool888/CapsuleSMS"><strong>CapsuleSMS</strong></a> on a secondary phone via your self-hosted relay for E2EE SMS → main-device capsule forwarding.</li>
        <li>Searchable local notification history with configurable retention (<code>7 days</code> … <code>forever</code>) and deduplicating JSON export/import (<a href="docs/HISTORY_BACKUP.md">backup guide</a>).</li>
        <li>On-demand signed Rule Packs, full <a href="docs/CLI.md">ADB CLI</a> automation, and Jetpack Compose Material 3 UI (<code>Light</code> / <code>Dark</code> / <code>System</code>).</li>
      </ul>
    </td>
  </tr>
</table>

---

<a id="platforms"></a>
## 📱 Platform Support &amp; Verified Devices

FluidCapsule targets `minSdk = 36` (**Android 16+**) using public OS Promoted / Live Updates APIs. Final status-bar pill geometry and OEM promotion behavior depend on each vendor's SystemUI policy:

| Brand / ROM | Verified Device | OS / Firmware Baseline | Integration Guide |
| :--- | :--- | :--- | :--- |
| **Samsung One UI** | `SM-S948B` | Android 17 / API 37 · One UI 9.0 (`90000`, Now Bar &amp; Live Updates verified on `v1.7.0+`) | [Samsung One UI Guide](docs/SAMSUNG.md) |
| **OPPO / ColorOS** | `CPH2797` | Android 16 / API 36 (`CPH2797_16.0.9.400(EX01)`) | [ColorOS Guide](docs/COLOROS.md) |
| **Google Pixel** | `Pixel 11 Pro XL` | Android 17 / API 37 (Pixel Minimal skin &amp; `v1.8.0` QA verified) | [Pixel Guide](docs/PIXEL.md) |

> [!NOTE]
> Grant **Notification Access**, **Post Notifications**, and OEM **Live Notifications / Promoted Updates** permission in system settings. On Android 15+, grant restricted `RECEIVE_SENSITIVE_NOTIFICATIONS` via the built-in **Shizuku 1-tap helper (no PC)** or the **1-click ADB command** inside **Settings → Permissions &amp; Keep-Alive**. See [docs/SAMSUNG.md](docs/SAMSUNG.md) for details.

---

<a id="architecture"></a>
## 🧭 Architecture Pipeline

```mermaid
flowchart LR
    A["Source Notifications / CapsuleSMS E2EE / Foreground State"] --> B["Listener · SyncRealtimeService · Scoped Accessibility"]
    B --> C["Normalizer + EN/ZH/RU Parsers + App Rules"]
    C --> D["CapsuleEvent · 8-Slot Priority Queue"]
    D --> E["Android 16+ Live Update Card"]
    D --> F["120Hz Cutout Dynamic Island Overlay"]
```

For full module responsibilities, queue preemption rules, and overlay arbitration, read [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

---

## 🔒 Privacy & Local Storage Estimate

### Privacy Commitments (All Network Permissions Accounted For)
- **Zero notification exfiltration**: Notification parsing, history indexing, rule evaluation, and reply generation stay strictly on your device — zero analytics or telemetry.
- **Only two optional network capabilities**:
  1. **Signed Rule Index Check** *(on by default, toggleable anytime in Rules)*: Checks a pinned official GitHub rule index on app open; signed rule packs only download on explicit user confirmation.
  2. **Cross-Device SMS Sync** *(off by default)*: Connects strictly to **your own self-hosted relay** to deliver E2EE encrypted SMS envelopes between authorized devices.
- **Redacted diagnostics**: Verification codes, verification links, and reply text are excluded from diagnostic logs. See [docs/PRIVACY.md](docs/PRIVACY.md).

### Local SQLite Growth Projection
Based on an observed OPPO snapshot recorded on `2026-08-11` (`758` rows = `663,552` bytes / `0.63 MiB`, ~`875` bytes/row including indexes, ~`108` rows/day baseline):

| Retention Window | Estimated Rows | Linear Database Estimate | Suggested Storage Headroom |
| :--- | ---: | ---: | ---: |
| `1 Year` | `39,500` | `~33 MiB` | `~50 MiB` |
| `3 Years` | `118,500` | `~99 MiB` | `~150 MiB` |
| `10 Years` | `395,000` | `~330 MiB` | `~500 MiB` |

*(Note: SQLite may retain freed pages until vacuumed, and actual volume depends on personal notification frequency. For multi-year retention, protect physical device access accordingly.)*

---

## 🛠️ Setup, CLI, Build & Quality Gate

<details>
<summary><strong>1. Quick Initial Setup (Includes Samsung Android 15+ Sensitive OTP Permission)</strong></summary>

1. Install `app-release.apk` from [GitHub Releases](https://github.com/Venompool888/FluidCapsule/releases/tag/v1.8.0) and open **FluidCapsule**.
2. Grant **Notification Access** and **Post Notifications** on the Overview onboarding card.
3. On Android 15+, if OS redacts 2FA notification bodies, open **Settings → Permissions &amp; Keep-Alive → Restricted Sensitive Notifications** and apply either **Shizuku 1-Tap Grant (on-device)** or copy the **3-line ADB command** (also available via `./scripts/fluid-capsule-cli.sh system sensitive-notifications true`).
4. Enable OEM **Live Notifications / Promoted Notifications** for FluidCapsule (see [docs/SAMSUNG.md](docs/SAMSUNG.md) / [docs/COLOROS.md](docs/COLOROS.md) / [docs/PIXEL.md](docs/PIXEL.md)).
5. Pick trusted source apps inside the **Rules** tab and optionally enable the unlocked-screen OTP Dynamic Island and Download Progress Island overlays.

</details>

<details>
<summary><strong>2. Scriptable Configuration via ADB CLI</strong></summary>

```bash
# Inspect runtime state & permissions
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL status

# Configure global toggles & trilingual history retention
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL set show-otp true
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL set mask-clipboard false
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL set history-enabled true
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL set history-retention 30 days

# Configure per-app rules locally
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL app-rule com.google.android.gm set include '验证码,verification,код'
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL app-rule com.google.android.gm set exclude '广告,promotion,реклама'
```

Full reference: [docs/CLI.md](docs/CLI.md).

</details>

<details>
<summary><strong>3. Build, Signed Release &amp; In-Place Upgrade</strong></summary>

**Requirements**: JDK 21 · Android SDK 36+ · Android `platform-tools` (`adb`)

```bash
# Run JVM unit tests, Debug APK, instrumentation test APK, and strict Android Lint
./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug

# Build signed Release APK (uses local outside-repo keystore + macOS Keychain credentials)
./scripts/build-release.sh
# Output: app/build/outputs/apk/release/app-release.apk
```

**In-Place Upgrade**: Download the official signed APK and `SHA256SUMS.txt` from [Releases](https://github.com/Venompool888/FluidCapsule/releases/tag/v1.8.0), verify checksums, and upgrade directly (`adb install -r` or package installer) **without uninstalling** to preserve your whitelist, per-app rules, history database, permissions, and Cloud SMS Sync pairing. *(Debug and Release APKs use different signing certificates and cannot overwrite each other.)*

</details>

<details>
<summary><strong>4. Limitations &amp; v1.8.0 Quality Gate</strong></summary>

- **Reply Scope**: Inline direct replies only activate when the source notification exposes a valid Android `RemoteInput` action; FluidCapsule never spoofs private app messaging APIs.
- **Interaction Details**: Smart reply chips send immediately; manual inline replies require tapping send. Optional Accessibility service is strictly scoped for explicit keep-alive and status-bar cutout overlay placement — it never scrapes screen content.
- **v1.8.0 Verification**:
  - **378 JVM unit tests across 60 suites** passing (`0` failures, `0` skipped) + **0 Android Lint errors** (with strict `SetTextI18n` re-enabled).
  - **Real-Device Verified**: Samsung `SM-S948B` (Android 17 / One UI 9) and Google `Pixel 11 Pro XL` (Android 17) lossless in-place upgrades, 93% APK slimming (~3.6 MB Release APK), unified single-slot overlay host &amp; lockscreen/AOD teardown, E2EE TOFU Cloud SMS Sync, SQLite v6 FTS5 history &amp; encrypted backups, EN/ZH/RU + `Auto` language switching, and Promoted Live Updates; backed by OPPO `CPH2797` instrumentation coverage.
  - **GitHub Actions CI**: Runs unit tests, Debug APK assembly, and Lint on every push/PR to `main`.

</details>

---

## 🤝 Contributing & License

Pull requests and issues are welcome! Before posting logs or screenshots, please **redact real notification text, OTP codes, phone numbers, email addresses, usernames, avatars, and device serials**. See [CONTRIBUTING.md](CONTRIBUTING.md).

Released under the [MIT License](LICENSE) · © 2026 FluidCapsule contributors.

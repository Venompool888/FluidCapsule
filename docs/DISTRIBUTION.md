# FluidCapsule Distribution Guide

This document collects the release distribution assets, 1-click upload links, and ready-to-paste packaging configs for **FluidCapsule** (`io.github.venompool888.fluidcapsule`).

---

## 1. GitHub Social Preview (`1280×640`)

GitHub repository social preview images must be uploaded via the web UI (no public REST/CLI upload endpoint exists).

1. Open Repository Settings: **[https://github.com/Venompool888/FluidCapsule/settings](https://github.com/Venompool888/FluidCapsule/settings)**
2. Scroll to **Social preview** → click **Edit** → **Upload an image...**
3. Select [`docs/assets/social-preview.png`](assets/social-preview.png) (`1280×640` PNG, `< 1 MB`, safe margins for GitHub/X/Telegram/Discord cards).

---

## 2. IzzyOnDroid — Request for Packaging (RFP)

Fastlane metadata for IzzyOnDroid and F-Droid clients is maintained in [`fastlane/metadata/android/`](../fastlane/metadata/android/) for `en-US`, `zh-CN`, and `ru-RU` (including `title.txt`, `short_description.txt`, `full_description.txt`, `changelogs/<versionCode>.txt`, `images/icon.png` at `512×512`, and localized `images/phoneScreenshots/`).

1. Open the pre-filled issue form:
   **[https://gitlab.com/IzzyOnDroid/repo/-/issues/new?issuable_template=Request_For_Packaging](https://gitlab.com/IzzyOnDroid/repo/-/issues/new?issuable_template=Request_For_Packaging)**
2. Use title: `Add FluidCapsule (io.github.venompool888.fluidcapsule)`
3. Paste the body below:

```markdown
### App Details

* **App Name:** FluidCapsule
* **Application ID:** `io.github.venompool888.fluidcapsule`
* **License:** MIT (`https://github.com/Venompool888/FluidCapsule/blob/main/LICENSE`)
* **Source Repository:** https://github.com/Venompool888/FluidCapsule
* **Releases (Signed APKs):** https://github.com/Venompool888/FluidCapsule/releases
* **Latest Release:** v1.8.0 (`versionCode = 45`), `app-release.apk` (3.56 MB, SHA-256 published in `SHA256SUMS.txt`)
* **Issue Tracker:** https://github.com/Venompool888/FluidCapsule/issues
* **Minimum Android Version:** Android 16 (API 36)
* **Suggested Categories:** System

### Short Description

Turn OTPs, links & downloads into Android 16+ Live Updates & Dynamic Island

### Why It Fits IzzyOnDroid

FluidCapsule is a local-first, MIT-licensed Android 16+ notification capsule engine built with Jetpack Compose and Material 3. It transforms whitelisted notifications (OTPs, verification links, active download progress, trusted messages, and optional E2EE CapsuleSMS envelopes) into native Android 16+ `PROMOTED_ONGOING` Live Updates (Samsung One UI Now Bar, OPPO ColorOS Fluid Cloud, Google Pixel Live Updates) and camera-cutout Dynamic Island pills.

### Privacy, Dependencies & Repo Readiness Checklist

- [x] **100% FOSS dependencies**: Jetpack Compose, Material 3, AndroidX Core, and `dev.rikka.shizuku:{api,provider}` (optional). Zero GMS, zero Firebase, zero analytics, zero ads, zero proprietary blobs.
- [x] **Local-first privacy**: All notification parsing runs strictly on-device against a user-defined whitelist. Optional Ed25519-signed rule pack updates from GitHub Raw can be disabled in-app; optional E2EE CapsuleSMS sync uses TOFU peer key pinning and verifiable Safety Numbers.
- [x] **Fastlane metadata included**: `fastlane/metadata/android/{en-US,zh-CN,ru-RU}` with valid `title.txt`, `short_description.txt`, `full_description.txt`, `changelogs/45.txt`, `images/icon.png` (`512x512`), and `images/phoneScreenshots/`.
- [x] **Consistent release signing & checksums**: Signed `app-release.apk` plus `SHA256SUMS.txt` attached to every GitHub Release.
```

---

## 3. Obtainium Auto-Update Configuration

Users running **[Obtainium](https://obtainium.imranr.dev/)** can track signed GitHub Releases automatically (`app-release.apk` with `SHA256SUMS.txt`).

### Option A — Import JSON in Obtainium

In Obtainium, open **Import/Export** → **Obtainium Import** (or **Add App** → paste the app object) with the configuration below:

```json
{
  "id": "io.github.venompool888.fluidcapsule",
  "url": "https://github.com/Venompool888/FluidCapsule",
  "author": "Venompool888",
  "name": "FluidCapsule",
  "preferredApkIndex": 0,
  "additionalSettings": "{\"includePrereleases\":false,\"fallbackToOlderReleases\":true,\"filterReleaseTitlesByRegEx\":\"\",\"filterReleaseNotesByRegEx\":\"\",\"verifyLatestTag\":false,\"dontSortReleasesList\":false,\"useLatestAssetDateAsReleaseDate\":false,\"trackOnly\":false,\"versionExtractionRegEx\":\"\",\"matchGroupToUse\":\"\",\"versionDetection\":true,\"releaseDateAsVersion\":false,\"useVersionCodeAsOSVersion\":false,\"apkFilterRegEx\":\"^app-release\\\\.apk$\",\"invertAPKFilter\":false,\"autoApkFilterByArch\":false,\"appName\":\"FluidCapsule\",\"appAuthor\":\"Venompool888\",\"shizukuPretendToBeGooglePlay\":false,\"allowInsecure\":false,\"exemptFromBackgroundUpdates\":false,\"skipUpdateNotifications\":false,\"about\":\"Turn OTPs, links & downloads into Android 16+ Live Updates & Dynamic Island\"}"
}
```

### Option B — Manual Add in Obtainium

1. Tap **Add App**
2. **App Source URL**: `https://github.com/Venompool888/FluidCapsule`
3. **Filter APKs by Regular Expression**: `^app-release\.apk$`
4. Tap **Add** → **Install**

---

## 4. Release Distribution Checklist

When cutting a new version (`versionCode = N`, `versionName = X.Y.Z`):

1. Add `fastlane/metadata/android/{en-US,zh-CN,ru-RU}/changelogs/<N>.txt` (`<= 500` chars per locale).
2. Attach signed `app-release.apk` and `SHA256SUMS.txt` to GitHub Release `vX.Y.Z`.
3. Confirm Fastlane text limits (`title.txt <= 30`, `short_description.txt <= 80`, `full_description.txt <= 4000`, `changelogs/<N>.txt <= 500`) and PNG validity before tagging.

# Samsung One UI 7 / 8 / 9 原生通知与 Now Bar 适配

FluidCapsule 在三星设备上完全基于公开的 AOSP Notification API 与 Android 16+ Live Updates 规范实现，不使用任何未公开的私有接口，也不依赖自定义 `RemoteViews`。

以下机制已通过真机 `SM-S948B`（Android 17 / SDK 37，One UI 9.0 `oneui=90000`，固件 `CP2A.260605.016.S948BXXU4BZI6`）提取的 `/system_ext/priv-app/SystemUI/SystemUI.apk` 字节码核实。

## 设备配置（`NotificationDeviceProfile.SAMSUNG`）

当设备 `Build.MANUFACTURER` 或 `Build.BRAND` 为 `Samsung`（忽略大小写）时，自动启用 `SAMSUNG` 配置：

- `preferSourceSmallIcon = true`：One UI 9.0（Android 17）开启系统设置 `show_notification_app_icon=1` 时，`NotificationRowIconViewInflaterFactory` 与 `PromotedNotificationContentExtractorImpl` 会优先检查 `android.app.preferSmallIcon`；若未设为 `true`，`NotificationIconStyleProviderImpl.packageHasAppIcon` 会对所有第三方应用返回 `true`，导致通知栏与 Now Bar 强制显示 FluidCapsule 启动图标而非来源应用小图标。在胶囊本体、锁屏隐私版及保活/云同步前台服务通知上均附加该 extra 后，可稳定呈现高对比小图标；旧版本 One UI 会安全忽略该字段。
- `forceProgressStyleForAlerts = false`：验证码与验证请求不再附带无意义的 100% 假进度条，保持清爽的原生卡片布局。

## Brief Pop-up（简洁弹窗）与 Edge Lighting（侧屏闪光）

在 One UI 7 / 8 / 9 中，当胶囊通道保持 `IMPORTANCE_HIGH` 且系统开启简洁弹窗时：

- **小图标与品牌主色**：`NotificationNormalizer` 提取来源通知的 `notification.color`，并在缺失时回退到流体胶囊品牌色（`#0A9188`），通过 `setColor(...)`（绝不调用 `setColorized(true)`）驱动简洁弹窗左侧圆形徽标底色以及 `EdgeLightingService` 在“应用颜色”模式下的 `notification_color` 自动匹配（无白名单覆盖时）。
- **验证码高亮与延展提示**：`NotificationEffect` / `MorphView` 会对 `contentText` 调用 `VerificationCodeUtils.isVerificationCode(...)`，当正文可直接识别验证码（如 `"482913 · 5 分钟内有效"`）时自动以高亮下划线徽标展示并延长弹窗停留时长。
- **单行紧凑 + 展开多行**：`MessageDisplayFormatter` 为 `contentText` 生成干净的单行文本（适配简洁弹窗较窄的单行胶囊宽度），同时为多条累计消息或多行正文生成换行分隔的 `expandedBody`，在下拉通知栏通过原生 `BigTextStyle` 展开阅读。
- **新事件抢占弹窗**：`CapsuleCoordinator` 仅在更新同一 `eventId` 时设置 `onlyAlertOnce = true`；当新的 `eventId` 抢占固定通知 ID（`2001`）时使用 `onlyAlertOnce = false`，避免新验证码或新消息被静默吞掉而无法弹出 Brief Pop-up。
- **语义图标与时间戳**：保留来源通知的 `sourcePostedAtMillis` 并开启 `setShowWhen(true)`；锁屏隐私版保持 `setShowWhen(false)` 并同步强调色。

## Now Bar（实时通知，One UI 8 / 9，Android 16+）

- FluidCapsule 为实时进度事件（如美团订单、LocalSend 传输）使用原生 `Notification.ProgressStyle`（支持彩色分段 `Segment` 与不确定进度 `setProgressIndeterminate(true)`），为普通消息与验证码使用可提升的 Standard / `BigTextStyle`，避免使用 `MessagingStyle`、`RemoteViews` 或 `setColorized(true)`，从而保持 `hasPromotableCharacteristics() == true`。
- 状态栏短文本（`shortCriticalText`）对非验证码事件收敛到 ≤ 7 个字符，同时保留完整验证码数字。
- 实测 One UI 9.0 `SystemUI.apk`（`NotificationEntry.isPromotedState()` / `mIsRon` / `AllowedOngoingActivityListManager`）：标准 Android 16/17 的 `hasPromotableCharacteristics()` 实时通知会被识别为 RON（Rich Ongoing Notification，`mIsRon = true`）并按 `Notification.isPromotedOngoing()`（即 `canPostPromotedNotifications()`，在实测设备上已为 `true`）决定提升展示，除非包名被加入 `blockedRONAppList`；而三星私有的 `android.ongoingActivityNoti.*` 扩展字段属于传统 Ongoing Activity 通道（`mIsRon = false`），受 `AllowedOngoingActivityListManager.allowedList` 白名单管控。

### OEM 限制与开发者选项说明

在部分 One UI 8 / 9 版本中，系统默认按白名单放行第三方应用进入状态栏左上角实时胶囊与 Now Bar（即使 `canPostPromotedNotifications()` 已为 `true`）：

1. 确认已授予流体胶囊“实时更新 / 实时通知”相关权限（`POST_PROMOTED_NOTIFICATIONS`）。
2. 如需让流体胶囊在状态栏左上角实时胶囊（Live Notification / Now Bar）中稳定显示，可在系统 **设置 → 开发者选项** 中开启 **“为所有应用启用实时通知”（Live notifications for all apps）**，或通过 ADB 执行 `settings put secure enable_notification_nowbar_test 1`。
3. 实测 `SystemUI.apk`（`OngoingActivityDataHelper.shouldHide`）：当通知来源应用自身正在前台时，系统会自动隐藏其状态栏左上角胶囊；切回桌面或其他应用时即正常显示。且 `quickstar_indicator_hide_ongoing_chip = 1` 在 One UI 9.0 中表示允许显示（`isOnToHideOngoingChipByQuickStar = !isQuickStarIndicatorShowOngoingChip`），无需更改。
4. 若需要针对验证码“点一下直接复制”而不必二次展开状态栏胶囊卡片，可在应用 **设置 → 全局胶囊时长与隐私** 中开启 **「验证码一键复制胶囊弹窗」**。

## 受限敏感通知权限（Android 15+ / One UI）

- **为什么系统设置里没有开关**：Android 15 起系统引入了 `RECEIVE_SENSITIVE_NOTIFICATIONS`（AppOp 148，`signature|preinstalled|role|knownSigner`）保护机制；当应用监听到的通知被系统识别为包含敏感验证码时，未获信任的通知监听者会收到脱敏后的占位内容。核实 One UI `SecSettings.apk` 与原生 `SettingsGoogle.apk` 均**未向第三方应用提供该项的开关**。
- **应用详情「允许受限设置」为何无效**：应用信息右上角菜单的「允许受限设置」对应的是 `ACCESS_RESTRICTED_SETTINGS`（AppOp 119，`EnhancedConfirmationManager.clearRestriction()`），仅用于解锁侧载 APK 开启无障碍与通知读取，**不会**放行 `RECEIVE_SENSITIVE_NOTIFICATIONS`。
- **双路径授权（设置一次，重启与覆盖升级均保留，仅卸载重装重置）**：在流体胶囊 **设置 → 权限与后台保活 → 受限敏感通知权限** 中已内置两条路径：
  1. **无电脑 · Shizuku 本机一键授权**：通过 Shizuku 启动一次性的 `SensitiveNotificationGrantUserService`，自动授予 `RECEIVE_SENSITIVE_NOTIFICATIONS allow` 并重绑 `CapsuleNotificationListenerService`，刷新系统 `mTrustedListenerUids` 缓存。
  2. **有电脑 · 一次性 ADB 命令**：弹窗内支持一键复制 3 行 ADB 命令，或直接执行项目脚本：
     ```bash
     ./scripts/fluid-capsule-cli.sh system sensitive-notifications true
     ```

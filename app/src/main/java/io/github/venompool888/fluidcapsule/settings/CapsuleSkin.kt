package io.github.venompool888.fluidcapsule.settings

import android.os.Build
import io.github.venompool888.fluidcapsule.publisher.NotificationDeviceProfile

enum class ResolvedCapsuleSkin(
    val storageValue: String,
    val defaultDynamicColorEnabled: Boolean,
) {
    SAMSUNG_LUMINOUS("samsung_luminous", defaultDynamicColorEnabled = false),
    PIXEL_MINIMAL("pixel_minimal", defaultDynamicColorEnabled = false),
}

enum class CapsuleSkin(val storageValue: String) {
    AUTO("auto"),
    SAMSUNG_LUMINOUS("samsung_luminous"),
    PIXEL_MINIMAL("pixel_minimal");

    internal fun resolve(deviceProfile: NotificationDeviceProfile): ResolvedCapsuleSkin = when (this) {
        AUTO -> when (deviceProfile) {
            NotificationDeviceProfile.PIXEL -> ResolvedCapsuleSkin.PIXEL_MINIMAL
            NotificationDeviceProfile.SAMSUNG,
            NotificationDeviceProfile.OPPO,
            NotificationDeviceProfile.DEFAULT -> ResolvedCapsuleSkin.SAMSUNG_LUMINOUS
        }
        SAMSUNG_LUMINOUS -> ResolvedCapsuleSkin.SAMSUNG_LUMINOUS
        PIXEL_MINIMAL -> ResolvedCapsuleSkin.PIXEL_MINIMAL
    }

    fun resolveCurrent(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty(),
        model: String = Build.MODEL.orEmpty(),
    ): ResolvedCapsuleSkin = resolve(NotificationDeviceProfile.detect(manufacturer, brand, model))

    companion object {
        fun fromStorageValue(raw: String?): CapsuleSkin = when (raw?.trim()?.lowercase()) {
            "samsung_luminous", "luminous", "samsung", "glow" -> SAMSUNG_LUMINOUS
            "pixel_minimal", "minimal", "pixel" -> PIXEL_MINIMAL
            else -> AUTO
        }
    }
}

package io.github.venompool888.fluidcapsule.settings

import io.github.venompool888.fluidcapsule.publisher.NotificationDeviceProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CapsuleSkinTest {
    @Test
    fun storedValuesAndAliasesRoundTrip() {
        CapsuleSkin.entries.forEach { skin ->
            assertEquals(skin, CapsuleSkin.fromStorageValue(skin.storageValue))
        }
        assertEquals(CapsuleSkin.SAMSUNG_LUMINOUS, CapsuleSkin.fromStorageValue("luminous"))
        assertEquals(CapsuleSkin.SAMSUNG_LUMINOUS, CapsuleSkin.fromStorageValue("SAMSUNG"))
        assertEquals(CapsuleSkin.SAMSUNG_LUMINOUS, CapsuleSkin.fromStorageValue("glow"))
        assertEquals(CapsuleSkin.PIXEL_MINIMAL, CapsuleSkin.fromStorageValue("minimal"))
        assertEquals(CapsuleSkin.PIXEL_MINIMAL, CapsuleSkin.fromStorageValue("PIXEL"))
        assertEquals(CapsuleSkin.AUTO, CapsuleSkin.fromStorageValue(null))
        assertEquals(CapsuleSkin.AUTO, CapsuleSkin.fromStorageValue("unknown"))
    }

    @Test
    fun autoResolvesByDeviceProfile() {
        assertEquals(
            ResolvedCapsuleSkin.PIXEL_MINIMAL,
            CapsuleSkin.AUTO.resolve(NotificationDeviceProfile.PIXEL),
        )
        assertEquals(
            ResolvedCapsuleSkin.SAMSUNG_LUMINOUS,
            CapsuleSkin.AUTO.resolve(NotificationDeviceProfile.SAMSUNG),
        )
        assertEquals(
            ResolvedCapsuleSkin.SAMSUNG_LUMINOUS,
            CapsuleSkin.AUTO.resolve(NotificationDeviceProfile.OPPO),
        )
        assertEquals(
            ResolvedCapsuleSkin.SAMSUNG_LUMINOUS,
            CapsuleSkin.AUTO.resolve(NotificationDeviceProfile.DEFAULT),
        )
    }

    @Test
    fun explicitSelectionOverridesDeviceProfile() {
        NotificationDeviceProfile.entries.forEach { profile ->
            assertEquals(
                ResolvedCapsuleSkin.SAMSUNG_LUMINOUS,
                CapsuleSkin.SAMSUNG_LUMINOUS.resolve(profile),
            )
            assertEquals(
                ResolvedCapsuleSkin.PIXEL_MINIMAL,
                CapsuleSkin.PIXEL_MINIMAL.resolve(profile),
            )
        }
    }

    @Test
    fun defaultDynamicColorIsDisabledForBothSkins() {
        assertFalse(ResolvedCapsuleSkin.PIXEL_MINIMAL.defaultDynamicColorEnabled)
        assertFalse(ResolvedCapsuleSkin.SAMSUNG_LUMINOUS.defaultDynamicColorEnabled)
    }
}

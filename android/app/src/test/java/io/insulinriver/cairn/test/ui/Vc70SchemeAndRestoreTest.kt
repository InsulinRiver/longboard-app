package io.insulinriver.cairn.test.ui

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import io.insulinriver.cairn.test.shadow.SetupState
import io.insulinriver.cairn.test.ui.theme.contrastRatio
import io.insulinriver.cairn.test.ui.theme.longboardFallbackScheme
import io.insulinriver.cairn.test.ui.theme.schemeContrastOk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class Vc70SchemeAndRestoreTest {
    @Test fun lowContrastDynamicSchemeFallsBack() {
        val muddy = darkColorScheme(
            surfaceContainer = Color.White,
            onSurface = Color(0xFFF2F2F2),
            onSurfaceVariant = Color(0xFFE8E8E8),
            primary = Color(0xFFF7F7F7),
        )
        assertFalse(schemeContrastOk(muddy))
        val fallback = longboardFallbackScheme()
        assertTrue(contrastRatio(fallback.onSurface, fallback.surface) >= 4.5)
        assertTrue(contrastRatio(fallback.primary, fallback.surface) >= 4.5)
    }

    @Test fun restoreTurnsOffBothSafetyFlags() {
        val context = RuntimeEnvironment.getApplication()
        SafetyFlags.acknowledge(context)
        assertTrue(SafetyFlags.seen(context))
        val next = SafetyFlags.resetForRestore(context, SetupState(promise = true, done = true, gmail = "connected"))
        assertFalse(next.promise)
        assertFalse(next.done)
        assertFalse(SafetyFlags.seen(context))
        assertFalse(SafetyFlags.restorePending(context))
        assertEquals("connected", next.gmail)
    }
}

package io.insulinriver.cairn.test.aapsdirect

import android.content.Intent
import io.insulinriver.cairn.test.onboard.OnboardingBoard
import io.insulinriver.cairn.test.onboard.OnboardingStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Read-only AAPS broadcasts are stored even when the wizard was skipped. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AapsBroadcastSkippedOnboardingTest {
    @Test fun storesBroadcastWhenOnboardingSkipped() {
        val app = RuntimeEnvironment.getApplication()
        OnboardingStore.save(app, OnboardingBoard(aapsSkipped = true, completed = true))
        assertFalse(OnboardingStore.aapsTabVisible(app))
        AapsBroadcastReceiver.resetRateLimitForTest()
        val now = System.currentTimeMillis()
        val json = """[{"sgv":142,"date":${now - 60_000},"direction":"Flat"}]"""
        val intent = Intent(AapsBroadcastParser.ACTION_SGV).putExtra(AapsBroadcastParser.EXTRA_SGV, json)
        AapsBroadcastReceiver().onReceive(app, intent)
        val shot = AapsDirectStore(app).snapshot()
        assertTrue(shot != null)
        assertEquals(142.0, shot!!.glucose!!.value, 0.001)
        AapsBroadcastReceiver.resetRateLimitForTest()
    }
}

package io.insulinriver.cairn.test.glasses

import android.app.Activity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PendingGlassesActionTest {
    @Test fun connectResumesOnceAndASecondGrantDoesNotRepeat() {
        val activity = activity()
        DatWearables.bindNearbyRequest { }
        DatWearables.connect(activity)
        assertEquals("connect", pending())
        DatWearables.onNearbyPermission(activity, true)
        assertNull(pending())
        val after = starts()
        DatWearables.onNearbyPermission(activity, true)
        assertEquals(after, starts())
    }

    @Test fun voiceResumesOnce() {
        val activity = activity()
        DatWearables.bindNearbyRequest { }
        DatWearables.onVoice(activity as androidx.activity.ComponentActivity)
        assertEquals("voice", pending())
        DatWearables.onNearbyPermission(activity, true)
        assertNull(pending())
    }

    @Test fun callbackResumesOnce() {
        val activity = activity()
        DatWearables.bindNearbyRequest { }
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("longboard://back"))
        DatWearables.onCallback(activity, intent)
        assertEquals("callback", pending())
        DatWearables.onNearbyPermission(activity, true)
        assertNull(pending())
    }

    @Test fun denialClearsThePendingAction() {
        val activity = activity()
        DatWearables.bindNearbyRequest { }
        DatWearables.connect(activity)
        assertEquals("connect", pending())
        DatWearables.onNearbyPermission(activity, false)
        assertNull(pending())
        assertEquals(GlassesStrings.ALLOW_NEARBY, DatWearables.lastError)
        DatWearables.onNearbyPermission(activity, true)
        assertNull(pending())
    }

    private fun activity(): Activity = Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().get()

    private fun pending(): String? {
        val method = DatWearables.javaClass.methods.firstOrNull { it.name == "pendingActionName" }
        if (method == null) fail("pending action is not remembered")
        return method!!.invoke(DatWearables) as String?
    }

    private fun starts(): Int {
        val method = DatWearables.javaClass.methods.firstOrNull { it.name == "registrationStartCount" }
        if (method == null) fail("registration start count is missing")
        return method!!.invoke(DatWearables) as Int
    }
}

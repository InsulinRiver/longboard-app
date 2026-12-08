package io.insulinriver.cairn.test.ui.r29

import android.content.Context
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.insulinriver.cairn.test.mail.MailWake
import io.insulinriver.cairn.test.mail.MailWakeState
import io.insulinriver.cairn.test.mail.wakeForPackage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.concurrent.TimeUnit

/** One-time mail pull enqueue. No Gmail sign-in. EXAMPLE only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class R29NotifyWakeEnqueueTest {
    private val now: Instant = Instant.parse("2026-11-27T22:00:00Z")

    @Before fun resetWork() {
        val context = RuntimeEnvironment.getApplication()
        ensureWork(context)
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(MailWake.SOON)
        wm.pruneWork()
    }

    @Test fun burstEnqueuesOnePullAndALaterWakeMayEnqueueAgain() {
        val context = RuntimeEnvironment.getApplication()
        val state = MailWakeState()
        wakeForPackage(context, "com.google.android.gm", true, true, now, state)
        wakeForPackage(context, "com.google.android.gm", true, true, now.plusSeconds(1), state)
        assertEquals(1, queued())
        wakeForPackage(context, "com.google.android.gm", true, true, now.plusSeconds(5), state)
        assertTrue("queued ${queued()}", queued() in 1..2)
    }

    @Test fun otherPackagesDoNotEnqueue() {
        val context = RuntimeEnvironment.getApplication()
        val state = MailWakeState()
        val before = queued()
        wakeForPackage(context, "com.android.vending", true, true, now, state)
        wakeForPackage(context, "com.google.android.gm", false, true, now, state)
        wakeForPackage(context, "com.google.android.gm", true, false, now, state)
        assertEquals(before, queued())
    }

    private fun queued(): Int {
        val infos = WorkManager.getInstance(RuntimeEnvironment.getApplication())
            .getWorkInfosForUniqueWork(MailWake.SOON)
            .get(5, TimeUnit.SECONDS)
        return infos.count { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.BLOCKED }
    }

    private fun ensureWork(context: Context) {
        try {
            WorkManager.getInstance(context)
        } catch (_: IllegalStateException) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
    }
}

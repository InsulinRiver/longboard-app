package io.insulinriver.cairn.test.aapsdirect

import android.content.Intent
import android.os.Bundle
import io.insulinriver.cairn.test.model.Trend
import io.insulinriver.cairn.test.model.present
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

/**
 * Companion extras match AAPS TizenPlugin.kt on master:
 * glucoseMgdl, glucoseTimeStamp, slopeArrow, deltaMgdl, iob, cob (-1 = none), pumpReservoir, profile.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AapsStatusBroadcastTest {
    private val at = 1_700_000_000_000L

    @Test fun trendNamesFollowAapsTrendArrowText() {
        assertEquals("Flat", AapsBroadcastParser.trendName("Flat"))
        assertEquals("FortyFiveUp", AapsBroadcastParser.trendName("FortyFiveUp"))
        assertEquals("SingleUp", AapsBroadcastParser.trendName("SingleUp"))
        assertEquals("DoubleUp", AapsBroadcastParser.trendName("DoubleUp"))
        assertEquals("FortyFiveDown", AapsBroadcastParser.trendName("FortyFiveDown"))
        assertEquals("SingleDown", AapsBroadcastParser.trendName("SingleDown"))
        assertEquals("DoubleDown", AapsBroadcastParser.trendName("DoubleDown"))
        assertEquals("DoubleUp", AapsBroadcastParser.trendName("TripleUp"))
        assertEquals("DoubleDown", AapsBroadcastParser.trendName("TripleDown"))
        assertEquals("Unknown", AapsBroadcastParser.trendName("NONE"))
        assertEquals("Unknown", AapsBroadcastParser.trendName("NOT COMPUTABLE"))
        assertEquals("Unknown", AapsBroadcastParser.trendName("RATE OUT OF RANGE"))
    }

    @Test fun companionBoundsDropBadNumbersAndKeepDisplayValues() {
        val ok = AapsBroadcastParser.companionFromNumbers(
            glucoseMgDl = 142.0,
            glucoseAtMillis = at,
            slopeArrow = "Flat",
            deltaMgDl = -2.0,
            iob = 1.2,
            cob = 12.0,
            reservoirUnits = 40.0,
            profile = "Weekend",
        )
        assertEquals(142.0, ok.glucose!!.mgDl, 0.001)
        assertEquals(1.2, ok.iob!!, 0.001)
        assertEquals(12.0, ok.cob!!, 0.001)
        assertEquals("40 U", ok.reservoirText)
        assertEquals("Weekend", ok.profileName)
        val none = AapsBroadcastParser.companionFromNumbers(cob = -1.0)
        assertTrue(none.clearCob)
        assertNull(none.cob)
        val wild = AapsBroadcastParser.companionFromNumbers(
            glucoseMgDl = 10.0,
            glucoseAtMillis = at,
            iob = 80.0,
            cob = 900.0,
            reservoirUnits = 500.0,
            profile = "x".repeat(90),
        )
        assertFalse(wild.hasAnything())
    }

    @Test fun statusExtrasFillTheOverviewAndLeaveTargetBlank() {
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences(AapsDirectStore.PREFS, 0).edit().clear().commit()
        AapsBroadcastReceiver.resetRateLimitForTest()
        val intent = Intent(AapsBroadcastParser.ACTION_STATUS)
        intent.putExtra("glucoseMgdl", 142.0)
        intent.putExtra("glucoseTimeStamp", at)
        intent.putExtra("slopeArrow", "FortyFiveUp")
        intent.putExtra("deltaMgdl", 3.0)
        intent.putExtra("iob", 1.2)
        intent.putExtra("cob", 12.0)
        intent.putExtra("pumpReservoir", 40.0)
        intent.putExtra("profile", "Weekend")
        intent.putExtra("high", 180.0)
        intent.putExtra("low", 70.0)
        AapsStatusReceiver().onReceive(app, intent)
        val shot = AapsDirectStore(app).snapshot()!!
        assertEquals(142.0, shot.glucose!!.value, 0.001)
        assertEquals(Trend.FortyFiveUp, shot.trend)
        assertEquals(1.2, shot.iob!!.value, 0.001)
        assertEquals(12.0, shot.cob!!.value, 0.001)
        assertEquals("40 U", shot.reservoirText)
        assertEquals("Weekend", shot.profileName)
        assertNull(shot.loopTarget)
        assertNull(shot.thresholds)
        val shown = present(shot, Instant.now().plusSeconds(2), false, null, ZoneId.of("UTC"))
        assertEquals("142", shown.glucose.value)
        assertEquals("1.20", shown.iob.value)
        assertEquals("12", shown.cob.value)
        assertEquals("40 U", shown.reservoir.value)
        assertEquals("Weekend", shown.profile)
        assertNull(shown.target)
        val stored = AapsDirectStore.Cache.fromJson(AapsDirectStore(app).load().toJson())
        assertEquals("Weekend", stored.profileName)
        assertEquals("40 U", stored.reservoirText)
    }

    @Test fun wrongTypesAreIgnoredAndOlderGlucoseDoesNotReplaceSgv() {
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences(AapsDirectStore.PREFS, 0).edit().clear().commit()
        AapsDirectStore(app).ingest(
            AapsBroadcastParser.ACTION_SGV,
            """[{"mgdl":150,"mills":$at,"isValid":true,"direction":"Flat"}]""",
            at,
        )
        val extras = Bundle()
        extras.putString("glucoseMgdl", "999")
        extras.putLong("glucoseTimeStamp", at - 60_000)
        extras.putDouble("iob", 2.0)
        extras.putString("cob", "nope")
        val status = AapsBroadcastParser.companionFromNumbers(
            glucoseMgDl = AapsStatusReceiver.doubleExtra(extras, "glucoseMgdl"),
            glucoseAtMillis = AapsStatusReceiver.longExtra(extras, "glucoseTimeStamp"),
            iob = AapsStatusReceiver.doubleExtra(extras, "iob"),
            cob = AapsStatusReceiver.doubleExtra(extras, "cob"),
        )
        assertNull(status.glucose)
        assertEquals(2.0, status.iob!!, 0.001)
        assertNull(status.cob)
        AapsDirectStore(app).ingestCompanion(
            AapsBroadcastParser.companionFromNumbers(
                glucoseMgDl = 110.0,
                glucoseAtMillis = at - 60_000,
                slopeArrow = "DoubleDown",
                iob = 2.0,
            ),
            at + 1_000,
        )
        val shot = AapsDirectStore(app).snapshot()!!
        assertEquals(150.0, shot.glucose!!.value, 0.001)
        assertEquals(Trend.Flat, shot.trend)
        assertEquals(2.0, shot.iob!!.value, 0.001)
        AapsDirectStore(app).ingestCompanion(
            AapsBroadcastParser.companionFromNumbers(
                glucoseMgDl = 160.0,
                glucoseAtMillis = at + 60_000,
                slopeArrow = "SingleUp",
            ),
            at + 60_000,
        )
        val newer = AapsDirectStore(app).snapshot()!!
        assertEquals(160.0, newer.glucose!!.value, 0.001)
        assertEquals(Trend.SingleUp, newer.trend)
        AapsDirectStore(app).ingestCompanion(
            AapsBroadcastParser.companionFromNumbers(cob = -1.0),
            at + 61_000,
        )
        assertNull(AapsDirectStore(app).snapshot()!!.cob)
    }
}

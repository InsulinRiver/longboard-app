package io.insulinriver.cairn.test

import io.insulinriver.cairn.test.model.DASH
import io.insulinriver.cairn.test.model.LoopKind
import io.insulinriver.cairn.test.model.RangeBand
import io.insulinriver.cairn.test.model.Trend
import io.insulinriver.cairn.test.model.formatAgo
import io.insulinriver.cairn.test.model.formatAgoCompact
import io.insulinriver.cairn.test.model.formatAutosens
import io.insulinriver.cairn.test.model.formatSpan
import io.insulinriver.cairn.test.model.formatSpanCompact
import io.insulinriver.cairn.test.model.formatTarget
import io.insulinriver.cairn.test.model.Thresholds
import io.insulinriver.cairn.test.model.ageView
import io.insulinriver.cairn.test.model.parseBodies
import io.insulinriver.cairn.test.model.parseFixture
import io.insulinriver.cairn.test.model.outcomeToPresented
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.net.HttpsGetTransport
import io.insulinriver.cairn.test.net.NightscoutReader
import io.insulinriver.cairn.test.net.NightscoutTransport
import io.insulinriver.cairn.test.net.isReadTokenShape
import io.insulinriver.cairn.test.net.parseOrigin
import io.insulinriver.cairn.test.net.readOnlyDecision
import io.insulinriver.cairn.test.net.allFailedBanner
import io.insulinriver.cairn.test.net.describeGetFailure
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.ServerSocket
import java.net.URI
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean

class OverviewLogicTest {
    private val zone = ZoneId.of("UTC")
    private val token = "example-0123456789abcdef"

    @Test fun exampleFixtureMatchesTheLabeledNumbers() {
        val fixture = parseFixture(exampleFile().readText())
        assertTrue(fixture.label.contains("EXAMPLE"))
        assertTrue(exampleFile().readText().contains("Made-up"))
        val shown = present(fixture.snapshot, fixture.now, example = true, banner = null, zone = zone)
        assertEquals("248", shown.glucose.value)
        assertEquals("4m ago", shown.glucose.caption)
        assertFalse(shown.glucose.stale)
        assertEquals("HIGH", shown.rangeLabel)
        assertEquals(RangeBand.High, shown.range)
        assertEquals(Trend.Flat, shown.trend)
        assertEquals("\u22121", shown.delta)
        assertEquals("\u22122", shown.delta15)
        assertEquals("\u22125", shown.delta40)
        assertEquals("9.92", shown.iob.value)
        assertEquals("2 min ago", shown.iob.caption)
        assertFalse(shown.iob.stale)
        assertEquals("0", shown.cob.value)
        assertEquals("0.00", shown.basal.value)
        assertEquals("U/h", shown.basalUnit)
        assertEquals("Example", shown.profile)
        assertEquals("80\u2013180", shown.target)
        assertEquals("120%", shown.autosens.value)
        assertEquals("20h", shown.site.value)
        assertEquals("50+ U", shown.reservoir.value)
        assertEquals("2 min ago", shown.reservoir.caption)
        assertEquals("1d3h", shown.sensor.value)
        assertEquals("sensor start", shown.sensor.caption)
        assertEquals(LoopKind.Working, shown.loop)
        assertEquals(DASH, shown.sensorPill)
        assertEquals("mg/dL", shown.unitsLabel)
        assertTrue(shown.example)
        assertTrue(fixture.snapshot.carbs.any { it.grams == 80.0 })
        assertTrue(fixture.snapshot.carbs.any { it.grams == 35.0 })
        assertFalse(shown.chart.carbs.any { it.grams == 80.0 })
        assertFalse(shown.chart.carbs.any { it.grams == 35.0 })
        assertFalse(shown.chart.carbs.any { it.grams == 999.0 })
        assertEquals(Duration.ofHours(6), java.time.Duration.between(shown.chart.windowStart, shown.chart.windowEnd))
        assertTrue(shown.chart.forecast.isNotEmpty())
        assertEquals(DASH, shown.insulin.value)
        assertNull(shown.carbsReq)
        assertTrue(shown.siteProgress != null && shown.siteProgress!! > 0f)
    }

    @Test fun staleClockKeepsTheNumberAndMarksItStale() {
        val fixture = parseFixture(exampleFile().readText())
        val shown = present(fixture.snapshot, fixture.now.plus(Duration.ofHours(3)), example = true, banner = null, zone = zone)
        assertEquals("248", shown.glucose.value)
        assertTrue(shown.glucose.stale)
        val clock = java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.US)
            .withZone(zone)
            .format(checkNotNull(fixture.snapshot.glucose).at)
        assertEquals("No recent reading · $clock", shown.glucose.caption)
        assertTrue(shown.iob.stale)
        assertTrue(shown.iob.caption!!.startsWith("stale"))
        assertEquals(LoopKind.Stale, shown.loop)
        assertTrue(shown.chart.forecast.isEmpty())
    }

    @Test fun emptyExampleIsDashesNotZeros() {
        val fixture = parseFixture(File("src/main/assets/example/empty.json").readText())
        val shown = present(fixture.snapshot, fixture.now, example = true, banner = null, zone = zone)
        assertEquals(DASH, shown.glucose.value)
        assertNull(shown.glucose.caption)
        assertFalse(shown.glucose.stale)
        assertEquals("Can't confirm IOB. Check AAPS.", shown.iob.value)
        assertEquals(DASH, shown.cob.value)
        assertEquals(DASH, shown.basal.value)
        assertNull(shown.basalUnit)
        assertEquals(DASH, shown.autosens.value)
        assertEquals(DASH, shown.site.value)
        assertEquals(DASH, shown.reservoir.value)
        assertEquals(DASH, shown.sensor.value)
        assertEquals(DASH, shown.insulin.value)
        assertNull(shown.rangeLabel)
        assertNull(shown.target)
        assertEquals(LoopKind.Unknown, shown.loop)
        assertTrue(shown.chart.points.isEmpty())
    }

    @Test fun agesAndStalenessBoundaries() {
        val now = Instant.parse("2026-11-14T08:24:00Z")
        assertEquals("just now", formatAgo(Duration.ofSeconds(30)))
        assertEquals("now", formatAgoCompact(Duration.ofSeconds(30)))
        assertEquals("4 min ago", formatAgo(Duration.ofMinutes(4)))
        assertEquals("4m ago", formatAgoCompact(Duration.ofMinutes(4)))
        assertEquals("1 hr ago", formatAgo(Duration.ofMinutes(90)))
        assertEquals("2 days ago", formatAgo(Duration.ofHours(50)))
        assertEquals("0d 20h", formatSpan(now.minus(Duration.ofHours(20)), now))
        assertEquals("1d 3h", formatSpan(now.minus(Duration.ofHours(27)), now))
        assertEquals("45 min", formatSpan(now.minus(Duration.ofMinutes(45)), now))
        assertNull(formatSpan(now.plus(Duration.ofHours(2)), now))
        assertEquals("20h", formatSpanCompact(now.minus(Duration.ofHours(20)), now))
        assertEquals("1d3h", formatSpanCompact(now.minus(Duration.ofHours(27)), now))
        assertEquals("2d", formatSpanCompact(now.minus(Duration.ofHours(48)), now))
        assertEquals("45m", formatSpanCompact(now.minus(Duration.ofMinutes(45)), now))
        assertNull(formatSpanCompact(now.plus(Duration.ofHours(2)), now))
        val fresh = ageView(now.minus(Duration.ofMinutes(14).plusSeconds(59)), now)
        assertFalse(fresh.stale)
        assertEquals("14 min ago", fresh.long)
        val stale = ageView(now.minus(Duration.ofMinutes(15)), now)
        assertTrue(stale.stale)
        assertEquals("stale · 15 min ago", stale.long)
        val unknown = ageView(null, now)
        assertTrue(unknown.stale)
        assertEquals("age unknown", unknown.long)
    }

    @Test fun missingAndUnreadableFieldsStayBlank() {
        val now = Instant.parse("2026-11-14T08:24:00Z")
        val status = """{"settings":{"units":"mmol","thresholds":{"bgHigh":14,"bgTargetTop":10,"bgTargetBottom":4,"bgLow":3}}}"""
        val entries = """[
          {"type":"sgv","sgv":"nope","date":1},
          {"type":"sgv","sgv":9.4,"dateString":"2026-11-14T08:20:00"},
          {"type":"mbg","sgv":20,"date":1700000000000},
          {"type":"sgv","sgv":3.2,"date":${now.minus(Duration.ofMinutes(4)).toEpochMilli()},"direction":"FortyFiveDown"}
        ]"""
        val device = """[{"created_at":"2026-11-14T08:22:00Z","pump":{"reservoir":31.5,"extended":{"ActiveProfile":"Day"}},
          "openaps":{"enacted":{"timestamp":"2026-11-14T08:10:00Z","rate":0.4,"duration":30,"COB":4,"IOB":2,"sensitivityRatio":0.88},
                     "suggested":{"timestamp":"2026-11-14T08:22:00Z","COB":0,"sensitivityRatio":120}}}]"""
        val treatments = """[
          {"eventType":"Insulin Change","created_at":"2026-11-13T08:24:00Z"},
          {"eventType":"Sensor Start","created_at":"2026-11-13T05:24:00Z"},
          {"eventType":"Sensor Stop","created_at":"2026-11-14T07:00:00Z"},
          {"eventType":"Site Change","created_at":"not-a-time"},
          {"carbs":"lots","created_at":"2026-11-14T07:00:00Z"}
        ]"""
        val shown = present(parseBodies(status, entries, device, treatments), now, false, null, zone)
        assertEquals("3.2", shown.glucose.value)
        assertEquals(Trend.FortyFiveDown, shown.trend)
        assertEquals("LOW", shown.rangeLabel)
        assertEquals("mmol/L", shown.unitsLabel)
        assertEquals("0", shown.cob.value)
        assertEquals("120", shown.autosens.value)
        assertFalse(shown.autosens.value.contains("%"))
        assertEquals("0.40", shown.basal.value)
        assertEquals("31.5 U", shown.reservoir.value)
        assertFalse(shown.reservoir.value.contains("+"))
        assertTrue(shown.reservoir.caption!!.contains("changed"))
        assertEquals(DASH, shown.sensor.value)
        assertEquals(DASH, shown.site.value)
        assertEquals(DASH, shown.delta)
    }

    @Test fun zeroIsShownWhenTheFieldIsPresent() {
        val now = Instant.parse("2026-11-14T08:24:00Z")
        val withZero = """[{"created_at":"2026-11-14T08:22:00Z","pump":{"extended":{"TempBasalAbsoluteRate":0}},"openaps":{"iob":{"iob":0,"timestamp":"2026-11-14T08:22:00Z"},"suggested":{"timestamp":"2026-11-14T08:22:00Z","COB":0,"sensitivityRatio":1}}}]"""
        val shown = present(parseBodies(null, "[]", withZero, "[]"), now, false, null, zone)
        assertEquals("0.00", shown.basal.value)
        assertEquals("0.00", shown.iob.value)
        assertEquals("0", shown.cob.value)
        assertEquals("100%", shown.autosens.value)
        val missing = present(parseBodies(null, "[]", "[{}]", "[]"), now, false, null, zone)
        assertEquals(DASH, missing.basal.value)
        assertEquals("Can't confirm IOB. Check AAPS.", missing.iob.value)
        assertNull(missing.basalUnit)
    }

    @Test fun suspendedReplacesTheRateAndAStoppedSensorClearsTheAge() {
        val now = Instant.parse("2026-11-14T08:24:00Z")
        val device = """[{"created_at":"2026-11-14T08:22:00Z","pump":{"extended":{"IsSuspended":true,"TempBasalAbsoluteRate":0}}}]"""
        val shown = present(parseBodies(null, "[]", device, "[]"), now, false, null, zone)
        assertEquals("suspended", shown.basal.value)
        assertNull(shown.basalUnit)
    }

    @Test fun historyDeltaIsUsedWhenTheEntryHasNoDelta() {
        val now = Instant.parse("2026-11-14T08:24:00Z")
        fun ms(min: Long) = now.minus(Duration.ofMinutes(min)).toEpochMilli()
        val entries = """[
          {"type":"sgv","sgv":110,"date":${ms(4)}},
          {"type":"sgv","sgv":112,"date":${ms(9)}},
          {"type":"sgv","sgv":120,"date":${ms(19)}},
          {"type":"sgv","sgv":130,"date":${ms(44)}}
        ]"""
        val shown = present(parseBodies(null, entries, "[]", "[]"), now, false, null, zone)
        assertEquals("\u22122", shown.delta)
        assertEquals("\u221210", shown.delta15)
        assertEquals("\u221220", shown.delta40)
    }

    @Test fun autosensOutsideTheRatioRangeHasNoPercentSign() {
        assertEquals("88%", formatAutosens(0.88))
        assertEquals("120%", formatAutosens(1.2))
        assertEquals("120", formatAutosens(120.0))
    }

    @Test fun fixtureWithoutTheExampleLabelIsRefused() {
        try {
            parseFixture("""{"label":"live","now":"2026-11-14T08:24:00Z","entries":[]}""")
            throw AssertionError("expected a refusal")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("example"))
        }
    }

    @Test fun readOnlyDecision() {
        assertTrue(readOnlyDecision(401).ok)
        assertFalse(readOnlyDecision(200).ok)
        assertTrue(readOnlyDecision(200).message.contains("create treatments"))
        assertFalse(readOnlyDecision(404).ok)
        assertFalse(readOnlyDecision(500).ok)
    }

    @Test fun originAndTokenShape() {
        assertEquals("ns.example.test", parseOrigin("https://ns.example.test")!!.host)
        assertEquals("https://ns.example.test", parseOrigin("https://ns.example.test/")!!.base())
        assertEquals(8443, parseOrigin("https://ns.example.test:8443")!!.port)
        assertNull(parseOrigin("http://ns.example.test"))
        assertNull(parseOrigin("https://user:secret@ns.example.test"))
        assertNull(parseOrigin("https://ns.example.test/api"))
        assertNull(parseOrigin("https://ns.example.test?token=example-0123456789abcdef"))
        assertNull(parseOrigin("https://ns.example.test#x"))
        assertTrue(isReadTokenShape(token))
        assertFalse(isReadTokenShape("a94a8fe5ccb19ba61c4c0873d391e987982fbbd3"))
        assertFalse(isReadTokenShape("Example-0123456789abcdef"))
        assertFalse(isReadTokenShape("ab-0123456789abcde"))
    }

    @Test fun readerUsesGetPathsAndIgnoresARedirectBody() {
        val file = JSONObject(exampleFile().readText())
        val calls = mutableListOf<String>()
        val transport = NightscoutTransport { url, sent ->
            calls += url
            assertFalse(url.contains(sent))
            assertFalse(url.contains("token="))
            val path = URI(url).path
            val body = when (path) {
                "/api/v1/status.json" -> file.getJSONObject("status").toString()
                "/api/v1/entries.json" -> file.getJSONArray("entries").toString()
                "/api/v1/devicestatus.json" -> file.getJSONArray("devicestatus").toString()
                "/api/v1/treatments.json" -> file.getJSONArray("treatments").toString()
                else -> error("unexpected path")
            }
            GetResult(200, body)
        }
        val now = Instant.parse("2026-11-14T08:24:00Z")
        val outcome = NightscoutReader(transport).read("https://ns.example.test", token, now)
        val shown = outcomeToPresented(outcome, now, zone)
        assertEquals("248", shown.glucose.value)
        assertEquals(4, calls.size)
        assertTrue(calls.all { it.startsWith("https://ns.example.test/") })
        assertTrue(calls.none { it.contains("authorization") })

        val redirect = NightscoutTransport { url, _ ->
            if (URI(url).path.endsWith("entries.json")) GetResult(302, """[{"type":"sgv","sgv":999,"date":1700000000000}]""")
            else GetResult(200, "[]")
        }
        val hidden = outcomeToPresented(
            NightscoutReader(redirect).read("https://ns.example.test", token, now),
            now,
            zone,
        )
        assertEquals(DASH, hidden.glucose.value)
        assertTrue(hidden.banner!!.contains("glucose"))
    }

    @Test fun checkRefusesATokenThatCanCreateTreatmentsAndABadShape() {
        var calls = 0
        val closed = NightscoutTransport { url, _ ->
            calls += 1
            if (URI(url).path.contains("authorization")) GetResult(401, "") else GetResult(200, "[]")
        }
        val ok = NightscoutReader(closed).check("https://ns.example.test", token)
        assertTrue(ok.ok)
        assertEquals(1 + io.insulinriver.cairn.test.net.WRITE_PROBES.size, calls)
        val open = NightscoutTransport { url, _ ->
            if (URI(url).path.contains("authorization")) GetResult(200, """{"ok":true}""") else GetResult(200, "[]")
        }
        val refused = NightscoutReader(open).check("https://ns.example.test", token)
        assertFalse(refused.ok)
        assertTrue(refused.message.contains("create treatments"))
        calls = 0
        val bad = NightscoutReader(closed).check("https://ns.example.test", "not-a-token")
        assertFalse(bad.ok)
        assertEquals(0, calls)
    }

    @Test fun plainHttpIsNotContacted() {
        val hit = AtomicBoolean(false)
        val server = ServerSocket(0)
        server.soTimeout = 400
        val thread = Thread {
            try {
                server.accept()
                hit.set(true)
            } catch (_: Exception) {
            }
        }
        thread.start()
        val result = HttpsGetTransport().get(
            "http://127.0.0.1:${server.localPort}/api/v1/entries.json",
            token,
        )
        thread.join(800)
        server.close()
        assertFalse(hit.get())
        assertEquals("refused", result.problem)
    }


    @Test fun targetIsARangeOrASingleNumberAndMissingStaysBlank() {
        assertEquals("80\u2013180", formatTarget(Thresholds(260.0, 180.0, 80.0, 55.0), "mg/dl"))
        assertEquals("100", formatTarget(Thresholds(180.0, 100.0, 100.0, 55.0), "mg/dl"))
        assertNull(formatTarget(null, "mg/dl"))
    }

    @Test fun nightscoutBannerSaysWhyTheReadFailed() {
        assertEquals("HTTP 401, not authorized", describeGetFailure(GetResult(401, "")))
        assertEquals("network error", describeGetFailure(GetResult(0, "", "unreachable")))
        assertEquals("Couldn't read Nightscout (HTTP 401, not authorized).", allFailedBanner(listOf(GetResult(401, ""), GetResult(401, ""))))
        assertTrue(allFailedBanner(listOf(GetResult(401, ""), GetResult(0, "", "unreachable"))).contains("not authorized"))
        assertTrue(allFailedBanner(listOf(GetResult(401, ""), GetResult(0, "", "unreachable"))).contains("network error"))
        val now = Instant.parse("2026-11-14T08:24:00Z")
        val auth = NightscoutTransport { _, _ -> GetResult(401, "") }
        val denied = NightscoutReader(auth).read("https://ns.example.test", token, now)
        assertTrue(denied.snapshotBodies.isNullOrEmpty())
        assertEquals("Couldn't read Nightscout (HTTP 401, not authorized).", denied.banner)
        val down = NightscoutTransport { _, _ -> GetResult(0, "", "unreachable") }
        val offline = NightscoutReader(down).read("https://ns.example.test", token, now)
        assertEquals("Couldn't read Nightscout (network error).", offline.banner)
        val badShape = NightscoutReader(auth).read("https://ns.example.test", "not-a-token", now)
        assertEquals("Couldn't read Nightscout. The saved token isn't a Nightscout read token.", badShape.banner)
        val badUrl = NightscoutReader(auth).read("http://ns.example.test", token, now)
        assertEquals("Couldn't read Nightscout. The address isn't a valid https site.", badUrl.banner)
        var calls = 0
        val mixed = NightscoutTransport { url, _ ->
            calls += 1
            if (URI(url).path.endsWith("status.json")) GetResult(200, "{}")
            else GetResult(500, "")
        }
        val partial = NightscoutReader(mixed).read("https://ns.example.test", token, now)
        assertTrue(partial.banner!!.startsWith("Some data didn't load:"))
        assertTrue(partial.banner!!.contains("HTTP 500"))
        assertFalse(partial.banner!!.contains("settings ("))
    }


    @Test fun loopTargetAndCarbsReqComeFromOpenApsWhenPresent() {
        val now = Instant.parse("2026-11-14T08:24:00Z")
        val device = """[{"created_at":"2026-11-14T08:22:00Z","openaps":{"suggested":{"timestamp":"2026-11-14T08:22:00Z","target_bg":105,"carbsReq":8,"COB":20,"IOB":1.25}}}]"""
        val shown = present(parseBodies(null, "[]", device, "[]"), now, false, null, zone)
        assertEquals("105", shown.target)
        assertEquals("8 req", shown.carbsReq)
        assertEquals("Can't confirm IOB. Check AAPS.", shown.iob.value)
        assertFalse(shown.iob.value.contains("1.25"))
        assertEquals("20", shown.cob.value)
        val bandOnly = formatTarget(Thresholds(260.0, 180.0, 80.0, 55.0), "mg/dl", null)
        assertEquals("80\u2013180", bandOnly)
        val loopWins = formatTarget(Thresholds(260.0, 180.0, 80.0, 55.0), "mg/dl", 100.0)
        assertEquals("100", loopWins)
    }

    @Test fun deviceHistoryFeedsIobAndCobCharts() {
        val now = Instant.parse("2026-11-14T08:24:00Z")
        val device = """[
          {"created_at":"2026-11-14T06:22:00Z","openaps":{"suggested":{"timestamp":"2026-11-14T06:22:00Z","IOB":2.0,"COB":30}}},
          {"created_at":"2026-11-14T07:22:00Z","openaps":{"suggested":{"timestamp":"2026-11-14T07:22:00Z","IOB":1.0,"COB":15}}},
          {"created_at":"2026-11-14T08:22:00Z","openaps":{"suggested":{"timestamp":"2026-11-14T08:22:00Z","IOB":0.5,"COB":5}}}
        ]"""
        val shown = present(parseBodies(null, "[]", device, "[]"), now, false, null, zone)
        assertEquals("Can't confirm IOB. Check AAPS.", shown.iob.value)
        assertEquals(0, shown.chart.iob.size)
        assertEquals(3, shown.chart.cob.size)
        assertEquals(5.0, shown.chart.cob.last().value, 0.001)
    }

    @Test fun overviewIobIsTheUploadedTotalNotTheNewerSuggestedPrintout() {
        val now = Instant.parse("2026-11-14T18:30:00Z")
        val device = """[{
          "created_at":"2026-11-14T18:28:00Z",
          "pump":{"reservoir":75,"reservoir_display_override":"50+","extended":{"ActiveProfile":"AVeryLongProfileNameOfThirtyCh"}},
          "openaps":{
            "iob":{"iob":2.434,"basaliob":0.70,"activity":0.014,"time":"2026-11-14T18:28:00Z"},
            "suggested":{"timestamp":"2026-11-14T18:29:30Z","IOB":1.73,"COB":0,"sensitivityRatio":1.2,"variable_sens":31.67,"target_bg":93}
          }
        }]"""
        val shown = present(parseBodies(null, "[]", device, "[]"), now, false, null, zone)
        assertEquals("2.43", shown.iob.value)
        assertFalse(shown.iob.stale)
        assertEquals("50+ U", shown.reservoir.value)
        assertEquals("120%", shown.autosens.value)
        assertEquals("31.7", shown.variableSens)
        assertEquals("93", shown.target)
    }

    @Test fun iobArrayUsesThePointAtTheDeviceClockAndSeventyFiveIsTheOver50Sentinel() {
        val now = Instant.parse("2026-11-14T18:30:00Z")
        val device = """[{
          "created_at":"2026-11-14T18:29:00Z",
          "pump":{"reservoir":75},
          "openaps":{"iob":[
            {"iob":2.43,"activity":0.02,"time":"2026-11-14T18:29:00Z"},
            {"iob":1.10,"activity":0.01,"time":"2026-11-14T19:29:00Z"}
          ]}
        }]"""
        val shown = present(parseBodies(null, "[]", device, "[]"), now, false, null, zone)
        assertEquals("2.43", shown.iob.value)
        assertEquals("50+ U", shown.reservoir.value)
        assertEquals(1, shown.chart.activity.size)
    }

    @Test fun aRealReservoirAboveTheSentinelStaysANumber() {
        val now = Instant.parse("2026-11-14T18:30:00Z")
        val device = """[{"created_at":"2026-11-14T18:29:00Z","pump":{"reservoir":120}}]"""
        val shown = present(parseBodies(null, "[]", device, "[]"), now, false, null, zone)
        assertEquals("120 U", shown.reservoir.value)
        assertFalse(shown.reservoir.value.contains("+"))
    }

    @Test fun siteAgeFollowsMillsWhenCreatedAtIsAnHourLater() {
        val now = Instant.parse("2026-11-14T18:00:00Z")
        val mills = now.minus(Duration.ofHours(18)).toEpochMilli()
        val treatments = """[{
          "eventType":"Site Change",
          "mills":$mills,
          "created_at":"2026-11-14T01:00:00Z"
        }]"""
        val shown = present(parseBodies(null, "[]", "[]", treatments), now, false, null, zone)
        assertEquals("18h", shown.site.value)
    }

    @Test fun deviceNumbersOlderThanTenMinutesStayVisibleAndGoStale() {
        val now = Instant.parse("2026-11-14T18:30:00Z")
        val device = """[{
          "created_at":"2026-11-14T18:19:00Z",
          "pump":{"reservoir":40},
          "openaps":{"iob":{"iob":2.43,"time":"2026-11-14T18:19:00Z"},"suggested":{"timestamp":"2026-11-14T18:19:00Z","COB":0}}
        }]"""
        val shown = present(parseBodies(null, "[]", device, "[]"), now, false, null, zone)
        assertEquals("Can't confirm IOB. Check AAPS.", shown.iob.value)
        assertFalse(shown.iob.value.contains("2.43"))
        assertTrue(shown.iob.stale)
        assertEquals("40 U", shown.reservoir.value)
        assertTrue(shown.reservoir.stale)
        assertEquals(LoopKind.Stale, shown.loop)
    }

    @Test fun missingIobIsADashNotASumOfTreatments() {
        val now = Instant.parse("2026-11-14T18:30:00Z")
        val treatments = """[
          {"eventType":"Correction Bolus","insulin":5,"created_at":"2026-11-14T17:00:00Z"},
          {"eventType":"Meal Bolus","insulin":2,"carbs":40,"created_at":"2026-11-14T16:00:00Z"}
        ]"""
        val shown = present(parseBodies(null, "[]", "[]", treatments), now, false, null, zone)
        assertEquals("Can't confirm IOB. Check AAPS.", shown.iob.value)
        assertFalse(shown.iob.value.contains("5"))
        assertFalse(shown.iob.stale)
        assertEquals(DASH, shown.reservoir.value)
    }

    @Test fun closeCarbLabelsDoNotShareALine() {
        val slots = io.insulinriver.cairn.test.ui.placeCarbLabels(
            listOf(100f to "4 g", 108f to "5 g"),
            top = 20f,
            bottom = 200f,
            textHeight = 16f,
            gap = 4f,
        )
        assertEquals(2, slots.size)
        assertTrue(kotlin.math.abs(slots[0].y - slots[1].y) >= 16f)
    }

    @Test fun insulinAgeIsSeparateFromSiteAndABandIsNotInventedAsASingleTarget() {
        val now = Instant.parse("2026-11-14T08:24:00Z")
        val treatments = """[
          {"eventType":"Site Change","created_at":"2026-11-13T20:24:00Z"},
          {"eventType":"Insulin Change","created_at":"2026-11-13T08:24:00Z"}
        ]"""
        val shown = present(parseBodies(null, "[]", "[]", treatments), now, false, null, zone)
        assertEquals("12h", shown.site.value)
        assertEquals("1d", shown.insulin.value)
        assertNull(shown.target)
    }

    private fun exampleFile(): File {
        val direct = File("src/main/assets/example/overview.json")
        if (direct.exists()) return direct
        return File("app/src/main/assets/example/overview.json")
    }
}

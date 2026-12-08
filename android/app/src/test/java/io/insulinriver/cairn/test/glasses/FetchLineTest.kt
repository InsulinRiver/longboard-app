package io.insulinriver.cairn.test.glasses

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.net.NightscoutTransport
import io.insulinriver.cairn.test.ui.GlassesViewContent
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class FetchLineTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val now = Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()

    @Test fun fetchLineNamesCodesUnreachableAndTimeout() {
        val pull = GlassesFetch.pullWithStatus(fake(), "https://ns.example", "example-0123456789abcdef", now)
        assertEquals(
            "Glasses fetch: entries=200 device=500 treatments=unreachable:NetworkOnMainThreadException status=timeout",
            report(pull),
        )
    }

    @Test fun glassesViewShowsTheFetchLineUnderTheStatus() {
        val line = "Glasses fetch: entries=200 device=200 treatments=200 status=200"
        val shown = statusWithFetch("Registered", line)
        assertEquals("Registered\n$line", shown)
        rule.setContent {
            GlassesViewContent(null, shown, null, {}, {}, {}, {})
        }
        rule.onNodeWithText("Registered").assertIsDisplayed()
        rule.onNodeWithText(line).assertIsDisplayed()
    }

    private fun fake() = NightscoutTransport { url, _ ->
        when {
            url.contains("devicestatus") -> GetResult(500, "")
            url.contains("status.json") -> GetResult(0, "", "timeout", exceptionClass = "SocketTimeoutException")
            url.contains("entries") -> GetResult(200, "[]")
            else -> GetResult(0, "", "unreachable", exceptionClass = "NetworkOnMainThreadException")
        }
    }

    private fun report(pull: Any): String {
        val method = pull.javaClass.methods.firstOrNull { it.name == "getReport" }
        if (method == null) fail("fetch report is missing")
        return method!!.invoke(pull) as String
    }

    private fun statusWithFetch(base: String, fetch: String): String {
        val method = Class.forName("io.insulinriver.cairn.test.ui.GlassesViewScreenKt").methods
            .firstOrNull { it.name == "glassesViewStatus" }
        if (method == null) fail("glasses fetch line is missing")
        return method!!.invoke(null, base, fetch) as String
    }
}

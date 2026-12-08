package io.insulinriver.cairn.test.ui.v2

import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.gmailReconnectNotice
import io.insulinriver.cairn.test.shadow.openAapsNotice
import io.insulinriver.cairn.test.ui.TodayScreen
import io.insulinriver.cairn.test.ui.WhyScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp", fontScale = 1f)
class UiV2CopyAndIconTest {
    @get:Rule
    val rule = idleComposeRule()

    @Test fun whyTitleNamesWhatLongboardDid() {
        rule.setContent { WhyScreen(emptyList()) }
        rule.onNodeWithText("What Longboard did, and why").assertExists()
        rule.onNodeWithText("Why did Longboard ask?").assertDoesNotExist()
    }

    @Test fun openAapsNoticeKeepsTheGramsAndDropsWritesNothing() {
        val notice = openAapsNotice(32, "EXAMPLE fixture, not an official chain value", true, "2 Spicy Chicken sandwiches")
        assertTrue(notice.text, notice.text.contains("2 Spicy Chicken sandwiches"))
        assertTrue(notice.text, notice.text.contains("32 g"))
        assertTrue(notice.text, notice.text.contains("Open AAPS to log them"))
        assertFalse(notice.text, notice.text.contains("writes nothing"))
        assertFalse(notice.text, notice.text.contains("type them yourself"))
        val quiet = openAapsNotice(32, "EXAMPLE fixture", showTotal = false, breakdown = "Example Side")
        assertFalse(quiet.text, quiet.text.contains("32 g"))
        assertTrue(quiet.text, quiet.text.contains("Example Side"))
        assertFalse(quiet.text, quiet.text.contains("writes nothing"))
    }

    @Test fun smallIconIsIconB() {
        val file = mainFile("src/main/res/drawable-nodpi/lb_notify.png")
        val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        val hex = digest.joinToString("") { "%02x".format(it) }
        assertEquals("edaed8644effa27ad341c71cfa380ee6eb206b5713831d2557af9ae88bd7c7a9", hex)
    }

    @Test fun todayGmailCardUsesTheNewBodyAndTheNoticeStays() {
        rule.setContent {
            TodayScreen(
                rows = emptyList(),
                message = "Gmail needs to be connected again. Tap Reconnect Gmail.",
                onOpen = {},
                onDismiss = {},
                onClearAll = {},
                onCheckMail = {},
                showReconnect = true,
                onWeekly = {},
            )
        }
        rule.onNodeWithText("Longboard is not checking your mail until you reconnect Gmail.").assertExists()
        rule.onNodeWithText("Tap to reconnect Gmail.").assertDoesNotExist()
        assertEquals("Tap to reconnect Gmail.", gmailReconnectNotice().text)
    }

    @Test fun versionIs062Shadow() {
        val gradle = mainFile("build.gradle.kts").readText()
        assertTrue(gradle.contains("versionCode = 70"))
        assertTrue(gradle.contains("versionName = \"0.7.0-shadow\""))
    }

    @Test fun decisionCardDoesNotShowARawRule() {
        rule.setContent {
            WhyScreen(
                listOf(
                    DecisionRow(
                        "w",
                        "2026-11-20T19:14:00Z",
                        "w",
                        "INFORM",
                        "INFORM",
                        "inform_with_unknown",
                        "Example only.",
                        "",
                        null,
                        null,
                        "",
                        "inform",
                        """{"from":"Example Cafe","dateUtc":"2026-11-20T19:14:00Z","body":"EXAMPLE","proposedAt":1}""",
                    ),
                ),
            )
        }
        rule.onNodeWithText("inform_with_unknown").assertDoesNotExist()
        rule.onNodeWithText("Stayed quiet").assertExists()
    }
}

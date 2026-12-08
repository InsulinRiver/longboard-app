package io.insulinriver.cairn.test.onboard

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.ui.TodayScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OnboardingTest {
    @get:Rule
    val rule = createComposeRule()

    @Test fun wizardSkipsForwardAndBackKeepsTheChoice() {
        var board = OnboardingBoard()
        assertEquals(OnboardingStep.Health, board.step)
        board = board.skip()
        assertEquals(OnboardingStep.Aaps, board.step)
        assertTrue(board.healthSkipped)
        board = board.chooseDirect()
        assertEquals("direct", board.aapsChoice)
        assertEquals(OnboardingStep.Gmail, board.step)
        board = board.back()
        assertEquals(OnboardingStep.Aaps, board.step)
        assertEquals("direct", board.aapsChoice)
        assertTrue(board.healthSkipped)
    }

    @Test fun errorStaysOnTheStepAndSuccessAdvances() {
        var board = OnboardingBoard(step = OnboardingStep.Gmail)
        board = board.fail()
        assertEquals(OnboardingStep.Gmail, board.step)
        assertEquals(CONNECT_ERROR, board.error)
        board = board.succeed()
        assertEquals(OnboardingStep.Glasses, board.step)
        assertNull(board.error)
        board = board.skip()
        assertEquals(OnboardingStep.Ready, board.step)
        board = board.finish()
        assertTrue(board.completed)
    }

    @Test fun nightscoutCancelLeavesTheStepAndABadSaveStays() {
        var board = OnboardingBoard(step = OnboardingStep.Aaps).openNightscout()
        assertTrue(board.nightscoutOpen)
        board = board.cancelNightscout()
        assertEquals(OnboardingStep.Aaps, board.step)
        assertFalse(board.nightscoutOpen)
        board = board.openNightscout().saveNightscout(ok = false)
        assertEquals(OnboardingStep.Aaps, board.step)
        assertEquals(CONNECT_ERROR, board.error)
        board = board.saveNightscout(ok = true)
        assertEquals(OnboardingStep.Gmail, board.step)
        assertEquals("nightscout", board.aapsChoice)
    }

    @Test fun existingConnectionSkipsTheWizard() {
        assertTrue(alreadyConnected(gmailOn = true, nightscoutOn = false, aapsDirect = false))
        assertTrue(alreadyConnected(gmailOn = false, nightscoutOn = true, aapsDirect = false))
        assertTrue(alreadyConnected(gmailOn = false, nightscoutOn = false, aapsDirect = true))
        assertFalse(alreadyConnected(gmailOn = false, nightscoutOn = false, aapsDirect = false))
    }

    @Test fun todayHeroAndFinishSetupCount() {
        assertTrue(showGmailHero(gmailConnected = false))
        assertFalse(showCheckMail(gmailConnected = false))
        assertFalse(showGmailHero(gmailConnected = true))
        assertTrue(showCheckMail(gmailConnected = true))
        val none = ConnectionLive()
        assertEquals(3, optionalSetupCount(none))
        assertEquals("3 optional items", optionalSetupLabel(3))
        assertEquals("1 optional item", optionalSetupLabel(1))
        assertNull(optionalSetupLabel(0))
        val gmailOnly = ConnectionLive(gmailOn = true)
        assertEquals(3, optionalSetupCount(gmailOnly))
        val allButGmail = ConnectionLive(healthOn = true, aapsDirect = true, glassesOn = true)
        assertEquals(0, optionalSetupCount(allButGmail))
        assertEquals(OnboardingStep.Aaps, nextUnconnected(ConnectionLive(healthOn = true)))
        assertEquals("✓ On", summaryMark(true))
        assertEquals("Later", summaryMark(false))
    }

    @Test fun disconnectedTodayShowsTheHeroAndHidesCheckMail() {
        rule.setContent {
            TodayScreen(
                rows = emptyList(),
                message = null,
                onOpen = {},
                onDismiss = {},
                onClearAll = {},
                onCheckMail = {},
                gmailConnected = false,
                finishSetupCount = 2,
                onWeekly = {},
            )
        }
        rule.onNodeWithText("Gmail isn't connected").assertIsDisplayed()
        rule.onNodeWithText("Connect Gmail").assertIsDisplayed()
        rule.onNodeWithText("Finish setup").assertIsDisplayed()
        rule.onNodeWithText("2 optional items").assertIsDisplayed()
        rule.onNodeWithText("Check mail").assertDoesNotExist()
    }

    @Test fun connectedTodayKeepsCheckMailAndHidesFinishSetupAtZero() {
        rule.setContent {
            TodayScreen(
                rows = emptyList(),
                message = null,
                onOpen = {},
                onDismiss = {},
                onClearAll = {},
                onCheckMail = {},
                gmailConnected = true,
                finishSetupCount = 0,
                onWeekly = {},
            )
        }
        rule.onNodeWithText("Check mail").assertIsDisplayed()
        rule.onNodeWithText("Gmail isn't connected").assertDoesNotExist()
        rule.onNodeWithText("Finish setup").assertDoesNotExist()
    }

    @Test fun onboardingSourcesStayReadOnly() {
        val root = repoRoot()
        val dir = File(root, "android/app/src/main/java/io/insulinriver/cairn/test/onboard")
        val banned = listOf(
            "gmail.send",
            "gmail.modify",
            "gmail.compose",
            "sendBroadcast",
            "putExtra",
            "HttpURLConnection",
            "OkHttp",
            "requestMethod",
            "FLAG_SECURE",
        )
        val files = dir.walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue(files.size >= 3)
        files.forEach { file ->
            val text = file.readText()
            banned.forEach { word -> assertFalse("${file.name} $word", text.contains(word)) }
        }
        val release = File(root, "android/app/src/release/java/io/insulinriver/cairn/test/SecureWindow.kt").readText()
        assertFalse(release.contains("FLAG_SECURE"))
    }

    private fun repoRoot(): File {
        var dir = File(".").absoluteFile
        while (dir.parentFile != null && !File(dir, "android/app/build.gradle.kts").isFile) dir = dir.parentFile ?: dir
        return dir
    }
}

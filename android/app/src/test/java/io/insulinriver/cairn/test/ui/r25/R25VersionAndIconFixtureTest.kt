package io.insulinriver.cairn.test.ui.r25

import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.R
import io.insulinriver.cairn.test.shadow.openAapsNotice
import io.insulinriver.cairn.test.ui.CairnSans
import io.insulinriver.cairn.test.ui.Paper
import io.insulinriver.cairn.test.ui.ShadowScaffold
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp", fontScale = 1f)
class R25VersionAndIconFixtureTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test fun versionIs061Shadow() {
        val gradle = mainFile("build.gradle.kts").readText()
        assertTrue("versionCode = 70 missing", gradle.contains("versionCode = 70"))
        assertTrue("versionName 0.7.0-shadow missing", gradle.contains("versionName = \"0.7.0-shadow\""))
    }

    @Test fun iconBMatchesTheApprovedFileAndTheNoticeDrawsIt() {
        val file = mainFile("src/main/res/drawable-nodpi/lb_notify.png")
        val bytes = file.readBytes()
        val hex = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        assertEquals("edaed8644effa27ad341c71cfa380ee6eb206b5713831d2557af9ae88bd7c7a9", hex)
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertNotNull(decoded)
        val notice = openAapsNotice(32, "EXAMPLE fixture, not an official chain value", true, "Example Sandwich")
        assertTrue(notice.text, notice.text.contains("Example Sandwich"))
        assertTrue(notice.text, notice.text.contains("32 g"))
        assertTrue(notice.text, notice.text.contains("Open AAPS to log them."))
        rule.setContent {
            Column(Modifier.fillMaxSize().background(Paper)) {
                AapsDockFixture("Loop")
                IconBNoticeRow(notice.text)
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("AAPS").assertExists()
        rule.onNodeWithText("Loop").assertDoesNotExist()
        rule.onNodeWithText("Open AAPS to log them.", substring = true).assertExists()
        rule.onNodeWithText("Longboard notification icon").assertDoesNotExist()
        val described = rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Longboard notification icon"), useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertEquals(1, described.size)
    }
}

/** ShadowHost dock. Tab id "Loop" is the overview; the visible label is AAPS. */
@Composable
internal fun AapsDockFixture(tab: String) {
    ShadowScaffold(tab, {}) {
        Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopStart) {
            Text(
                if (tab == "Loop") "EXAMPLE overview" else "EXAMPLE ${tab}",
                color = LongboardColors.NightIndigo,
                fontFamily = CairnSans,
                fontSize = 16.sp,
            )
        }
    }
}

/** Notification shade row: icon B plus the grams notice. Not a MealNotifier behavior change. */
@Composable
internal fun IconBNoticeRow(copy: String) {
    Row(
        Modifier.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(48.dp)
                .background(LongboardColors.NightIndigo, RoundedCornerShape(12.dp))
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painterResource(R.drawable.lb_notify),
                contentDescription = "Longboard notification icon",
                modifier = Modifier.size(32.dp),
            )
        }
        Text(
            copy,
            color = LongboardColors.NightIndigo,
            fontFamily = CairnSans,
            fontSize = 14.sp,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

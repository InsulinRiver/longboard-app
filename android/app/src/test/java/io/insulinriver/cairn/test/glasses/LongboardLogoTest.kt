package io.insulinriver.cairn.test.glasses

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import io.insulinriver.cairn.test.ui.GlassesViewContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LongboardLogoTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun hudHeaderLogoMatchesTheScaledBoard() {
        val board = scaledBoard()
        val card = paint()
        val missed = mismatches(card, board, LOGO_X, LOGO_Y)
        assertTrue("logo mismatches $missed", missed < 40)
    }

    @Test fun glassesViewDoesNotDrawTheInsulinRiverCircle() {
        val board = scaledBoard()
        val card = paint()
        assertTrue(mismatches(card, board, LOGO_X, LOGO_Y) < 40)
        rule.setContent {
            GlassesViewContent(
                bitmap = card,
                status = "Registered",
                error = null,
                onBack = {},
                onRefresh = {},
                onConnect = {},
                onSend = {},
            )
        }
        rule.onNodeWithContentDescription("Glasses view").assertIsDisplayed()
        val shown = rule.onNodeWithContentDescription("Glasses view").fetchSemanticsNode()
        assertTrue(shown.boundsInRoot.width > 0f)
        assertTrue(mismatches(card, board, LOGO_X, LOGO_Y) < 40)
    }

    private fun paint(): Bitmap {
        val card = GlassesCard(
            "Glucose 142, steady, 2 minutes ago.",
            "142 mg/dL, steady, 2 min ago",
            "IOB 1.2 U, 3 min ago",
            RangeColor.GREEN,
            RangeColor.NEUTRAL,
            null,
        )
        return checkNotNull(CardPainter.draw(card, rule.activity))
    }

    private fun scaledBoard(): Bitmap {
        val file = repo("design/longboard-v3.2/assets/longboard-board-v2-1024.png")
        val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }
        assertEquals("adea73e03b28ec35c2534272e94c7ecb7c29a13eb08de8f0407abf763286901a", digest)
        val source = checkNotNull(BitmapFactory.decodeFile(file.path))
        assertEquals(1024, source.width)
        assertEquals(1024, source.height)
        return Bitmap.createScaledBitmap(source, LOGO, LOGO, true)
    }

    private fun mismatches(card: Bitmap, board: Bitmap, x0: Int, y0: Int): Int {
        var missed = 0
        var seen = 0
        for (y in 0 until board.height) {
            for (x in 0 until board.width) {
                val ref = board.getPixel(x, y)
                if ((ref ushr 24) < 240) continue
                seen += 1
                val got = card.getPixel(x0 + x, y0 + y)
                if (channel(got, 16) - channel(ref, 16) > 12 || channel(ref, 16) - channel(got, 16) > 12) missed += 1
                else if (channel(got, 8) - channel(ref, 8) > 12 || channel(ref, 8) - channel(got, 8) > 12) missed += 1
                else if (channel(got, 0) - channel(ref, 0) > 12 || channel(ref, 0) - channel(got, 0) > 12) missed += 1
            }
        }
        assertTrue("opaque board pixels $seen", seen > 800)
        return missed
    }

    private fun channel(color: Int, shift: Int): Int = (color shr shift) and 255

    private fun repo(rel: String): File {
        var dir = File(".").absoluteFile
        while (dir.parentFile != null && !File(dir, rel).isFile) dir = dir.parentFile ?: dir
        return File(dir, rel)
    }

    private companion object {
        const val LOGO = 72
        const val LOGO_X = 31
        const val LOGO_Y = 17
    }
}

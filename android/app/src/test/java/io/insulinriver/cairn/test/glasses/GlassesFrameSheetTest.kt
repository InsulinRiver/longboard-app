package io.insulinriver.cairn.test.glasses

import android.content.Context
import android.graphics.BitmapFactory
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GlassesFrameSheetTest {
    @Test fun normalCardMatchesTheCommittedSheet() {
        val context = RuntimeEnvironment.getApplication() as Context
        val now = Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()
        val older = listOf(180 to 128, 171 to 131, 162 to 134, 153 to 135, 144 to 142, 135 to 141, 126 to 141, 118 to 138, 109 to 134, 100 to 128, 91 to 126, 82 to 122, 73 to 120, 64 to 122, 55 to 122, 46 to 128, 37 to 133, 28 to 138, 19 to 141, 10 to 141)
        val rows = older.joinToString(",") { (ago, mg) -> """{"type":"sgv","sgv":$mg,"date":${now - ago * 60_000}}""" } +
            """,{"type":"sgv","sgv":142,"date":${now - 3 * 60_000},"direction":"Flat"}"""
        val card = GlassesEngine.card(
            "[$rows]",
            """[{"created_at":"${Instant.ofEpochMilli(now - 4 * 60_000)}","openaps":{"iob":{"iob":1.2,"time":"${Instant.ofEpochMilli(now - 4 * 60_000)}"}}}]""",
            "[]",
            now,
            true,
            70.0,
            180.0,
            true,
        )
        val rendered = checkNotNull(CardPainter.draw(card, context))
        val sheet = checkNotNull(BitmapFactory.decodeFile(sheet("normal-mgdl.png").path))
        var ours = 0L
        var headerDrift = 0L
        var count = 0
        for (y in 0 until 600) {
            for (x in 0 until 600) {
                ours += channelGap(rendered.getPixel(x, y), sheet.getPixel(x + 608, y))
                if (y in 24..96) headerDrift += channelGap(rendered.getPixel(x, y), sheet.getPixel(x, y))
                count += 1
            }
        }
        val headerCount = 600 * (96 - 24 + 1)
        assertTrue("renderer drifted from the committed sheet", ours / count < 2)
        assertTrue("header drifted from the reference frame", headerDrift / headerCount < 60)
    }

    private fun channelGap(left: Int, right: Int): Int {
        val dr = abs((left and 255) - (right and 255))
        val dg = abs(((left shr 8) and 255) - ((right shr 8) and 255))
        val db = abs(((left shr 16) and 255) - ((right shr 16) and 255))
        return dr + dg + db
    }

    private fun sheet(name: String): File {
        var dir = File(".").absoluteFile
        while (dir.parentFile != null && !File(dir, "docs/glasses-renders").isDirectory) {
            dir = dir.parentFile ?: dir
        }
        return File(dir, "docs/glasses-renders/$name")
    }
}

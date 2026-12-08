package io.insulinriver.cairn.test.glasses

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import io.insulinriver.cairn.test.R
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class HudGlyph(
    val x: Int,
    val y: Int,
    val w: Int,
    val h: Int,
    val advance: Int,
    val baseX: Int,
    val baseY: Int,
)

internal object HudAtlas {
    private var glyphs: HashMap<Int, HudGlyph>? = null
    private var sheet: Bitmap? = null
    private var header: Bitmap? = null
    private var logo: Bitmap? = null

    fun sheet(context: Context): Bitmap {
        val cached = sheet
        if (cached != null) return cached
        val decoded = BitmapFactory.decodeResource(context.resources, R.drawable.hud_glyphs)
        sheet = decoded
        return decoded
    }

    fun header(context: Context): Bitmap {
        val cached = header
        if (cached != null) return cached
        val decoded = BitmapFactory.decodeResource(context.resources, R.drawable.hud_header)
        header = decoded
        return decoded
    }

    fun logo(context: Context): Bitmap {
        val cached = logo
        if (cached != null) return cached
        val decoded = BitmapFactory.decodeResource(context.resources, R.drawable.hud_logo)
        logo = decoded
        return decoded
    }

    fun glyph(context: Context, style: Int, ch: Char): HudGlyph? {
        val map = glyphs ?: load(context)
        return map[style * 65536 + ch.code]
    }

    private fun load(context: Context): HashMap<Int, HudGlyph> {
        val bytes = context.resources.openRawResource(R.raw.hud_glyph_metrics).use { it.readBytes() }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val count = buf.int
        val map = HashMap<Int, HudGlyph>(count)
        repeat(count) {
            val style = buf.int
            val code = buf.int
            val glyph = HudGlyph(buf.int, buf.int, buf.int, buf.int, buf.int, buf.int, buf.int)
            map[style * 65536 + code] = glyph
        }
        glyphs = map
        return map
    }
}

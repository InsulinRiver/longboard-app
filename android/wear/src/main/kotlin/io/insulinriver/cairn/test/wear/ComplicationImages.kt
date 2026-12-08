package io.insulinriver.cairn.test.wear

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageType
import io.insulinriver.cairn.test.watchcore.FaceDecision
import io.insulinriver.cairn.test.watchcore.HeroWindow
import io.insulinriver.cairn.test.watchcore.Layout
import io.insulinriver.cairn.test.watchcore.NumberStyle
import io.insulinriver.cairn.test.watchcore.Sample
import io.insulinriver.cairn.test.watchcore.WearPacket
import io.insulinriver.cairn.test.watchcore.crop
import io.insulinriver.cairn.test.watchcore.decide
import io.insulinriver.cairn.test.watchcore.directionAngle
import io.insulinriver.cairn.test.watchcore.frameInsetFor
import io.insulinriver.cairn.test.watchcore.heroInk
import io.insulinriver.cairn.test.watchcore.paintTrendArrow
import io.insulinriver.cairn.test.watchcore.placeGroup
import io.insulinriver.cairn.test.watchcore.renderHotRod
import io.insulinriver.cairn.test.watchcore.faceInputOf
import io.insulinriver.cairn.test.watchcore.futureTransitions
import io.insulinriver.cairn.test.watchcore.noDataDash
import io.insulinriver.cairn.test.watchcore.renderChart
import java.time.ZoneId
import android.graphics.drawable.Icon

object ComplicationImages {
    fun decision(packet: WearPacket?, now: Long, phoneNode: Boolean): FaceDecision =
        decide(faceInputOf(packet, now, phoneNode))

    fun text(value: String): ComplicationText = PlainComplicationText.Builder(value).build()

    fun chartIcons(
        context: Context,
        packet: WearPacket?,
        now: Long,
        neutral: Boolean,
        mode24: Boolean = false,
    ): SmallImage {
        val samples = packet?.samples?.mapNotNull { row ->
            val mg = row.mgdl ?: return@mapNotNull null
            Sample(row.dateMillis, mg)
        }.orEmpty()
        val zone = ZoneId.systemDefault()
        val active = crop(
            renderChart(samples, now, ambient = false, neutral = neutral, zone = zone, mode24 = mode24),
            Layout.FACE, 40, 170, 370, 120,
        )
        val ambient = crop(
            renderChart(samples, now, ambient = true, neutral = neutral, zone = zone, mode24 = mode24),
            Layout.FACE, 40, 170, 370, 120,
        )
        return SmallImage.Builder(icon(active, 370, 120), SmallImageType.ICON)
            .setAmbientImage(icon(ambient, 370, 120))
            .build()
    }

    /** Number, hot-rod plate, and nothing else. The arrow is the trend image, in the same window. */
    fun glucoseImage(context: Context, face: FaceDecision): SmallImage {
        val active = heroBitmap(context, face, ambient = false)
        val ambient = heroBitmap(context, face, ambient = true)
        return SmallImage.Builder(icon(active), SmallImageType.ICON)
            .setAmbientImage(icon(ambient))
            .build()
    }

    fun dashIcon(): SmallImage {
        val active = stampDash(ambient = false)
        val ambient = stampDash(ambient = true)
        return SmallImage.Builder(icon(active), SmallImageType.ICON).setAmbientImage(icon(ambient)).build()
    }

    fun arrowIcon(
        context: Context,
        stem: String?,
        hero: String = "151",
        plate: Boolean = false,
        style: NumberStyle = NumberStyle.IN_RANGE,
    ): SmallImage {
        val active = arrowBitmap(context, hero, stem, plate, style, ambient = false)
        val ambient = arrowBitmap(context, hero, stem, plate, style, ambient = true)
        return SmallImage.Builder(icon(active), SmallImageType.ICON).setAmbientImage(icon(ambient)).build()
    }

    fun transitions(dateMillis: Long?, now: Long): List<Long> =
        if (dateMillis == null) emptyList() else futureTransitions(dateMillis, now)

    private fun icon(bitmap: Bitmap): Icon = Icon.createWithBitmap(bitmap)

    private fun icon(pixels: IntArray, w: Int, h: Int): Icon {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        return Icon.createWithBitmap(bitmap)
    }

    private fun inter(context: Context): Typeface =
        Typeface.createFromAsset(context.assets, "fonts/Inter-ExtraBold.ttf")

    private fun layoutFor(context: Context, hero: String, direction: String?, plate: Boolean) =
        placeGroup(
            inkWidth = inkOf(context, hero),
            angleDeg = directionAngle(direction),
            frameInset = frameInsetFor(hero, plate),
            reserveArrow = direction != null && direction != "NONE",
        )

    private fun inkOf(context: Context, text: String): Double {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = inter(context)
            textSize = 78f
        }
        val bounds = Rect()
        paint.getTextBounds(text, 0, text.length, bounds)
        return bounds.width().toDouble().coerceAtLeast(1.0)
    }

    private fun heroBitmap(context: Context, face: FaceDecision, ambient: Boolean): Bitmap {
        val bitmap = Bitmap.createBitmap(HeroWindow.W, HeroWindow.H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val layout = layoutFor(context, face.hero, face.arrow, face.plate)
        if (face.plate) {
            val plate = renderHotRod(face.hero == "LOW", ambient, face.plateDim)
            val layer = Bitmap.createBitmap(Layout.FACE, Layout.FACE, Bitmap.Config.ARGB_8888)
            layer.setPixels(plate, 0, Layout.FACE, 0, 0, Layout.FACE, Layout.FACE)
            val dx = (layout.digitsCx - Layout.CENTER_X).toFloat()
            canvas.drawBitmap(layer, dx - HeroWindow.X, -HeroWindow.Y.toFloat(), null)
            layer.recycle()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = inter(context)
            textSize = 78f
        }
        val bounds = Rect()
        paint.getTextBounds(face.hero, 0, face.hero.length, bounds)
        val cx = (layout.digitsCx - HeroWindow.X).toFloat()
        val cy = (Layout.Y_NUM - HeroWindow.Y).toFloat()
        val x = cx - (bounds.left + bounds.right) / 2f
        val baseline = cy - (bounds.top + bounds.bottom) / 2f
        val fill = heroInk(face.hero, face.style, ambient)
        val stroke = if (ambient) android.graphics.Color.BLACK else 0xFF1C1951.toInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.4f
        paint.color = stroke
        canvas.drawText(face.hero, x, baseline, paint)
        paint.style = Paint.Style.FILL
        paint.color = android.graphics.Color.rgb(fill.r, fill.g, fill.b)
        canvas.drawText(face.hero, x, baseline, paint)
        return bitmap
    }

    private fun arrowBitmap(
        context: Context,
        hero: String,
        direction: String?,
        plate: Boolean,
        style: NumberStyle,
        ambient: Boolean,
    ): Bitmap {
        val pixels = IntArray(HeroWindow.W * HeroWindow.H)
        if (direction != null && direction != "NONE") {
            val layout = layoutFor(context, hero, direction, plate)
            val fill = heroInk(hero, style, ambient)
            val color = android.graphics.Color.rgb(fill.r, fill.g, fill.b)
            val night = if (ambient) android.graphics.Color.BLACK else 0xFF1C1951.toInt()
            paintTrendArrow(
                pixels, HeroWindow.W, HeroWindow.H,
                layout.originX - HeroWindow.X, layout.originY - HeroWindow.Y,
                layout.arrowLength, directionAngle(direction), layout.arrowWidth * 1.55, night,
            )
            paintTrendArrow(
                pixels, HeroWindow.W, HeroWindow.H,
                layout.originX - HeroWindow.X, layout.originY - HeroWindow.Y,
                layout.arrowLength, directionAngle(direction), layout.arrowWidth, color,
            )
        }
        val bitmap = Bitmap.createBitmap(HeroWindow.W, HeroWindow.H, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, HeroWindow.W, 0, 0, HeroWindow.W, HeroWindow.H)
        return bitmap
    }

    private fun stampDash(ambient: Boolean): Bitmap {
        val bitmap = Bitmap.createBitmap(HeroWindow.W, HeroWindow.H, Bitmap.Config.ARGB_8888)
        val dash = noDataDash(48)
        val layer = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        layer.setPixels(dash, 0, 48, 0, 0, 48, 48)
        val canvas = Canvas(bitmap)
        val left = (HeroWindow.W - 48) / 2f
        val top = (HeroWindow.H - 48) / 2f
        val paint = Paint().apply { alpha = if (ambient) 180 else 255 }
        canvas.drawBitmap(layer, left, top, paint)
        layer.recycle()
        return bitmap
    }
}

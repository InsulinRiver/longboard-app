package io.insulinriver.cairn.test.store

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import io.insulinriver.cairn.test.shadow.UsualRow
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

const val SAVED_MEAL_HINT = "The photo and your number stay on this phone. Next time you have this meal, you can use this saved count."

const val SAVED_MEAL_CONFIRM = "Saved on this phone."

fun parseCarbCount(text: String): Int? {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed.any { !it.isDigit() }) return null
    val number = trimmed.toIntOrNull() ?: return null
    return number.takeIf { it in 1..500 }
}

fun typedCarbCount(typed: String, prefill: Int?): Int? {
    prefill?.let { }
    return parseCarbCount(typed)
}

data class MealDraft(
    val name: String,
    val carbs: String,
    val timeIso: String,
    val chain: String = "",
)

data class MealReuse(
    val name: String,
    val carbGrams: Int,
)

fun reuseSavedMeal(row: UsualRow): MealReuse? {
    val grams = row.carbGrams ?: return null
    if (grams !in 1..500 || row.mealTime.isNullOrBlank() || row.name.isBlank()) return null
    return MealReuse(row.name, grams)
}

fun formatSavedWhen(iso: String, now: ZonedDateTime = ZonedDateTime.now()): String {
    val time = runCatching { Instant.parse(iso).atZone(now.zone) }.getOrNull() ?: return iso
    val clock = DateTimeFormatter.ofPattern("h:mm a", Locale.US).format(time)
    return if (time.toLocalDate() == now.toLocalDate()) "Today, $clock" else {
        DateTimeFormatter.ofPattern("EEE MMM d, h:mm a", Locale.US).format(time)
    }
}

fun parseSavedWhen(text: String, fallbackIso: String, zone: ZoneId = ZoneId.systemDefault()): String {
    val trimmed = text.trim()
    runCatching { Instant.parse(trimmed) }.getOrNull()?.let { return it.toString() }
    val clock = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    val today = trimmed.removePrefix("Today,").trim()
    val parsed = runCatching { java.time.LocalTime.parse(today, clock) }.getOrNull()
    if (parsed != null) {
        return ZonedDateTime.now(zone).toLocalDate().atTime(parsed).atZone(zone).toInstant().toString()
    }
    val full = DateTimeFormatter.ofPattern("EEE MMM d, h:mm a", Locale.US)
    val dated = runCatching { java.time.LocalDateTime.parse(trimmed, full) }.getOrNull()
    if (dated != null) return dated.atZone(zone).withYear(ZonedDateTime.now(zone).year).toInstant().toString()
    return fallbackIso
}

object SavedMealPhotos {
    const val FOLDER = "saved-meals"

    fun folder(context: Context): File = File(context.applicationContext.filesDir, FOLDER).apply { mkdirs() }

    fun file(context: Context, relative: String?): File? {
        if (relative.isNullOrBlank()) return null
        val root = folder(context).canonicalFile
        val target = File(context.applicationContext.filesDir, relative).canonicalFile
        if (!target.path.startsWith(root.path)) return null
        return target
    }

    fun writeJpeg(context: Context, bitmap: Bitmap): String? {
        val scaled = scaleDown(bitmap, 1280)
        val name = "${UUID.randomUUID()}.jpg"
        val dest = File(folder(context), name)
        return try {
            dest.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            "$FOLDER/$name"
        } catch (_: Exception) {
            null
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    fun writeBytes(context: Context, bytes: ByteArray): String? {
        val bitmap = decodeSampled(bytes, 1280) ?: return null
        return try {
            writeJpeg(context, bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    fun delete(context: Context, relative: String?) {
        file(context, relative)?.delete()
    }

    fun decode(context: Context, relative: String?): Bitmap? {
        val target = file(context, relative) ?: return null
        if (!target.isFile) return null
        return decodeSampled(target.readBytes(), 1024)
    }
}

private fun scaleDown(source: Bitmap, maxEdge: Int): Bitmap {
    val edge = maxOf(source.width, source.height)
    if (edge <= maxEdge) return source
    val scale = maxEdge.toFloat() / edge
    return Bitmap.createScaledBitmap(source, (source.width * scale).toInt().coerceAtLeast(1), (source.height * scale).toInt().coerceAtLeast(1), true)
}

private fun decodeSampled(bytes: ByteArray, maxEdge: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxEdge) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}

package io.insulinriver.cairn.test.glasses

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object TieDyeMath {
    fun colorAt(t: Double): Int {
        val pct = t.coerceIn(0.0, 1.0) * 100.0
        val stops = TieDyeConfig.TIEDYE_STOPS
        if (pct <= stops.first().atPercent) return stops.first().rgb
        if (pct >= stops.last().atPercent) return stops.last().rgb
        for (i in 0 until stops.lastIndex) {
            val left = stops[i]
            val right = stops[i + 1]
            if (pct <= right.atPercent) {
                val u = (pct - left.atPercent) / (right.atPercent - left.atPercent)
                return mix(left.rgb, right.rgb, u)
            }
        }
        return stops.last().rgb
    }

    fun png(text: String): ByteArray {
        val scale = 8
        val gap = scale
        val glyphW = 5 * scale
        val glyphH = 7 * scale
        val width = (text.length * (glyphW + gap)).coerceAtLeast(1)
        val height = glyphH
        val argb = IntArray(width * height)
        var pen = 0
        for (ch in text) {
            val rows = glyph(ch)
            for (row in rows.indices) {
                val bits = rows[row]
                for (col in 0 until 5) {
                    val on = (bits shr (4 - col)) and 1 == 1
                    if (!on) continue
                    for (dy in 0 until scale) {
                        for (dx in 0 until scale) {
                            val x = pen + col * scale + dx
                            val y = row * scale + dy
                            if (x in 0 until width && y in 0 until height) argb[y * width + x] = 0xFF000000.toInt()
                        }
                    }
                }
            }
            pen += glyphW + gap
        }
        paintGradient(argb, width, height)
        return PngBytes.encode(width, height, argb)
    }

    private fun paintGradient(argb: IntArray, width: Int, height: Int) {
        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (argb[y * width + x] == 0) continue
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
            }
        }
        if (maxX < minX) return
        val rad = Math.toRadians(TieDyeConfig.TIEDYE_ANGLE_DEG)
        val dx = sin(rad)
        val dy = -cos(rad)
        val cx = (minX + maxX) / 2.0
        val cy = (minY + maxY) / 2.0
        val half = abs((maxX - minX) / 2.0 * dx) + abs((maxY - minY) / 2.0 * dy)
        val lut = IntArray(1024) { colorAt(it / 1023.0) }
        for (y in minY..maxY) {
            for (x in minX..maxX) {
                val index = y * width + x
                if (argb[index] == 0) continue
                val t = if (half == 0.0) 0.5 else ((x - cx) * dx + (y - cy) * dy) / (2.0 * half) + 0.5
                val clamped = t.coerceIn(0.0, 1.0)
                val slot = (clamped * 1023.0).toInt().coerceIn(0, 1023)
                val rgb = lut[slot]
                argb[index] = (0xFF shl 24) or rgb
            }
        }
    }

    private fun mix(left: Int, right: Int, u: Double): Int {
        val r = srgb(lin(left shr 16) * (1.0 - u) + lin(right shr 16) * u)
        val g = srgb(lin(left shr 8) * (1.0 - u) + lin(right shr 8) * u)
        val b = srgb(lin(left) * (1.0 - u) + lin(right) * u)
        return (r shl 16) or (g shl 8) or b
    }

    private fun lin(channel: Int): Double {
        val s = (channel and 255) / 255.0
        return if (s <= 0.04045) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
    }

    private fun srgb(v: Double): Int {
        val x = v.coerceIn(0.0, 1.0)
        val s = if (x <= 0.0031308) x * 12.92 else 1.055 * Math.pow(x, 1.0 / 2.4) - 0.055
        return (255.0 * s).roundToInt().coerceIn(0, 255)
    }

    private fun glyph(ch: Char): IntArray = when (ch) {
        '0' -> intArrayOf(0b01110, 0b10001, 0b10011, 0b10101, 0b11001, 0b10001, 0b01110)
        '1' -> intArrayOf(0b00100, 0b01100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110)
        '2' -> intArrayOf(0b01110, 0b10001, 0b00001, 0b00010, 0b00100, 0b01000, 0b11111)
        '3' -> intArrayOf(0b01110, 0b10001, 0b00001, 0b00110, 0b00001, 0b10001, 0b01110)
        '4' -> intArrayOf(0b00010, 0b00110, 0b01010, 0b10010, 0b11111, 0b00010, 0b00010)
        '5' -> intArrayOf(0b11111, 0b10000, 0b11110, 0b00001, 0b00001, 0b10001, 0b01110)
        '6' -> intArrayOf(0b00110, 0b01000, 0b10000, 0b11110, 0b10001, 0b10001, 0b01110)
        '7' -> intArrayOf(0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b01000, 0b01000)
        '8' -> intArrayOf(0b01110, 0b10001, 0b10001, 0b01110, 0b10001, 0b10001, 0b01110)
        '9' -> intArrayOf(0b01110, 0b10001, 0b10001, 0b01111, 0b00001, 0b00010, 0b01100)
        '.' -> intArrayOf(0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b01100, 0b01100)
        else -> intArrayOf(0, 0, 0, 0, 0, 0, 0)
    }
}

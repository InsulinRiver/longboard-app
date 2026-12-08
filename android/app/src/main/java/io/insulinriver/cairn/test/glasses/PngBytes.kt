package io.insulinriver.cairn.test.glasses

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

object PngBytes {
    fun encode(width: Int, height: Int, argb: IntArray): ByteArray {
        val raw = ByteArrayOutputStream()
        val row = ByteArray(1 + width * 4)
        for (y in 0 until height) {
            row[0] = 0
            for (x in 0 until width) {
                val pixel = argb[y * width + x]
                val o = 1 + x * 4
                row[o] = (pixel shr 16).toByte()
                row[o + 1] = (pixel shr 8).toByte()
                row[o + 2] = pixel.toByte()
                row[o + 3] = (pixel shr 24).toByte()
            }
            raw.write(row)
        }
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        deflater.setInput(raw.toByteArray())
        deflater.finish()
        val compressed = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            compressed.write(buf, 0, n)
        }
        deflater.end()
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10))
        writeChunk(out, byteArrayOf(73, 72, 68, 82), ihdr(width, height))
        writeChunk(out, byteArrayOf(73, 68, 65, 84), compressed.toByteArray())
        writeChunk(out, byteArrayOf(73, 69, 78, 68), ByteArray(0))
        return out.toByteArray()
    }

    fun card(color: Int): ByteArray {
        val argb = IntArray(8 * 8) { (0xFF shl 24) or (color and 0xFFFFFF) }
        return encode(8, 8, argb)
    }

    private fun ihdr(width: Int, height: Int): ByteArray {
        val data = ByteArray(13)
        putInt(data, 0, width)
        putInt(data, 4, height)
        data[8] = 8
        data[9] = 6
        return data
    }

    private fun writeChunk(out: ByteArrayOutputStream, kind: ByteArray, data: ByteArray) {
        val len = ByteArray(4)
        putInt(len, 0, data.size)
        out.write(len)
        out.write(kind)
        out.write(data)
        val crc = CRC32()
        crc.update(kind)
        crc.update(data)
        val sum = ByteArray(4)
        putInt(sum, 0, crc.value.toInt())
        out.write(sum)
    }

    private fun putInt(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value shr 24).toByte()
        data[offset + 1] = (value shr 16).toByte()
        data[offset + 2] = (value shr 8).toByte()
        data[offset + 3] = value.toByte()
    }
}

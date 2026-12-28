package com.asiman.kudryashkacam.lut

import android.graphics.BitmapFactory
import java.io.File
import kotlin.math.roundToInt

/**
 * PNG Hald CLUT parser.
 * A Hald CLUT of level L is an L^3 x L^3 image made of L x L tiles.
 * Each tile is L x L patches; the resulting 3D LUT size is L^2.
 * Red changes fastest inside a tile, green along tile rows, blue across tiles.
 */
object HaldClutParser {
    const val MIN_LEVEL = 2
    const val MAX_LEVEL = 12 // size 144, 1728 x 1728 px

    fun parse(file: File): ParsedLut {
        if (!file.isFile) throw LutParseException("Файл Hald CLUT не найден")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) throw LutParseException("Не удалось прочитать PNG Hald CLUT")
        if (w != h) throw LutParseException("Hald CLUT должен быть квадратным: ${w}×${h}")

        val level = integerCubeRoot(w)
        if (level < MIN_LEVEL || level * level * level != w) {
            throw LutParseException("Размер ${w}×${h} не является Hald-сеткой (сторона = level³, например 512 или 1728)")
        }
        if (level > MAX_LEVEL) {
            throw LutParseException("Hald CLUT level $level слишком большой. Максимум level $MAX_LEVEL (1728×1728)")
        }
        val size = level * level

        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
            ?: throw LutParseException("PNG Hald CLUT повреждён или не декодируется")
        try {
            if (bmp.width != w || bmp.height != h) throw LutParseException("PNG декодирован с неожиданным размером")
            val pixels = IntArray(w * h)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)
            val data = FloatArray(size * size * size * 3)
            val center = level / 2
            var dst = 0
            for (bi in 0 until size) {
                val tileCol = bi % level
                val tileRow = bi / level
                for (gi in 0 until size) {
                    val gy = gi % level
                    for (ri in 0 until size) {
                        val rx = ri % level
                        val px = (tileCol * level + rx) * level + center
                        val py = (tileRow * level + gy) * level + center
                        val c = pixels[py.coerceIn(0, h - 1) * w + px.coerceIn(0, w - 1)]
                        data[dst++] = ((c ushr 16) and 0xFF) / 255f
                        data[dst++] = ((c ushr 8) and 0xFF) / 255f
                        data[dst++] = (c and 0xFF) / 255f
                    }
                }
            }
            return ParsedLut(
                title = file.nameWithoutExtension,
                size = size,
                data = data,
                domainMin = floatArrayOf(0f, 0f, 0f),
                domainMax = floatArrayOf(1f, 1f, 1f)
            )
        } finally {
            bmp.recycle()
        }
    }

    private fun integerCubeRoot(v: Int): Int {
        var r = Math.cbrt(v.toDouble()).roundToInt()
        while (r * r * r > v) r--
        while ((r + 1) * (r + 1) * (r + 1) <= v) r++
        return r
    }
}

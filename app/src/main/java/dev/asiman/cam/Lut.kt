package dev.asiman.cam

import android.graphics.Bitmap

class Lut(val n: Int, private val d: FloatArray, private val lo: FloatArray = floatArrayOf(0f, 0f, 0f), private val hi: FloatArray = floatArrayOf(1f, 1f, 1f)) {
    fun apply(src: Bitmap, strength: Float): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h); src.getPixels(px, 0, w, 0, 0, w, h)
        val idx = Array(3) { IntArray(256) }; val fr = Array(3) { FloatArray(256) }
        for (c in 0..2) for (v in 0..255) {
            val p = ((v / 255f - lo[c]) / (hi[c] - lo[c])).coerceIn(0f, 1f) * (n - 1)
            idx[c][v] = p.toInt().coerceAtMost(n - 2); fr[c][v] = p - idx[c][v]
        }
        val step = intArrayOf(3, 3 * n, 3 * n * n)
        val out = FloatArray(3); val inp = IntArray(3)
        for (i in px.indices) {
            val p = px[i]
            inp[0] = p shr 16 and 255; inp[1] = p shr 8 and 255; inp[2] = p and 255
            val base = idx[0][inp[0]] * step[0] + idx[1][inp[1]] * step[1] + idx[2][inp[2]] * step[2]
            val x = fr[0][inp[0]]; val y = fr[1][inp[1]]; val z = fr[2][inp[2]]
            for (c in 0..2) {
                val o = base + c
                val a = d[o] + (d[o + step[0]] - d[o]) * x
                val b = d[o + step[1]] + (d[o + step[1] + step[0]] - d[o + step[1]]) * x
                val e = d[o + step[2]] + (d[o + step[2] + step[0]] - d[o + step[2]]) * x
                val f = d[o + step[2] + step[1]] + (d[o + step[2] + step[1] + step[0]] - d[o + step[2] + step[1]]) * x
                val g = a + (b - a) * y
                val v = g + (e + (f - e) * y - g) * z
                out[c] = inp[c] + (v * 255f - inp[c]) * strength
            }
            px[i] = (255 shl 24) or (out[0].toInt().coerceIn(0, 255) shl 16) or (out[1].toInt().coerceIn(0, 255) shl 8) or out[2].toInt().coerceIn(0, 255)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    companion object {
        fun cube(text: String): Lut {
            var n = 0; var lo = floatArrayOf(0f, 0f, 0f); var hi = floatArrayOf(1f, 1f, 1f)
            var d = FloatArray(0); var i = 0
            text.lineSequence().forEachIndexed { line, raw ->
                val s = raw.trim()
                if (s.isEmpty() || s.startsWith("#") || s.startsWith("TITLE")) return@forEachIndexed
                val t = s.split(Regex("\\s+"))
                fun three(from: Int) = FloatArray(3) { requireNotNull(t.getOrNull(from + it)?.toFloatOrNull()) { "Ошибка в строке ${line + 1}" } }
                when (t[0]) {
                    "LUT_3D_SIZE" -> { n = t.getOrNull(1)?.toIntOrNull() ?: 0; require(n in 2..65) { "Неверный размер сетки" }; d = FloatArray(n * n * n * 3) }
                    "DOMAIN_MIN" -> lo = three(1)
                    "DOMAIN_MAX" -> hi = three(1)
                    "LUT_1D_SIZE" -> error("1D LUT не поддерживается")
                    else -> { require(n > 0 && i + 3 <= d.size) { "Нет LUT_3D_SIZE или лишние данные" }; three(0).copyInto(d, i); i += 3 }
                }
            }
            require(n > 0 && i == d.size) { "Файл неполный" }
            require((0..2).all { hi[it] > lo[it] }) { "Неверный DOMAIN" }
            return Lut(n, d, lo, hi)
        }

        fun hald(b: Bitmap): Lut {
            val level = Math.round(Math.cbrt(b.width.toDouble())).toInt()
            require(b.width == b.height && level * level * level == b.width && level in 2..8) { "Это не Hald CLUT (нужно 64, 216 или 512 px)" }
            val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
            val d = FloatArray(px.size * 3)
            px.forEachIndexed { i, p -> for (c in 0..2) d[i * 3 + c] = (p shr (16 - 8 * c) and 255) / 255f }
            return Lut(level * level, d)
        }

        private fun make(f: (Float, Float, Float) -> FloatArray): Lut {
            val n = 17; val d = FloatArray(n * n * n * 3)
            for (b in 0 until n) for (g in 0 until n) for (r in 0 until n)
                f(r / 16f, g / 16f, b / 16f).forEachIndexed { c, v -> d[(r + g * n + b * n * n) * 3 + c] = v.coerceIn(0f, 1f) }
            return Lut(n, d)
        }
        private fun s(v: Float) = v * 0.6f + v * v * (3 - 2 * v) * 0.4f

        val builtIn: Map<String, Lut> by lazy { linkedMapOf(
            "Контраст" to make { r, g, b -> floatArrayOf(s(r), s(g), s(b)) },
            "Кино" to make { r, g, b -> val l = (r + g + b) / 3 - 0.5f; floatArrayOf(s(r) + l * 0.1f, s(g), s(b) - l * 0.12f) },
            "Ночь" to make { r, g, b -> floatArrayOf(r + r * (1 - r) * 0.5f, g + g * (1 - g) * 0.5f, b + b * (1 - b) * 0.55f) },
            "Портрет" to make { r, g, b -> floatArrayOf(r * 0.96f + 0.05f, g * 0.97f + 0.025f, b * 0.95f + 0.02f) },
            "Плёнка" to make { r, g, b -> floatArrayOf(s(r) * 0.9f + 0.07f, s(g) * 0.9f + 0.055f, s(b) * 0.82f + 0.08f) })
        }
    }
}

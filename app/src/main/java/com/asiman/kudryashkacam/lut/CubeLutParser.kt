package com.asiman.kudryashkacam.lut

import java.io.File
import kotlin.math.abs

/**
 * Adobe/Resolve .cube 3D LUT parser.
 * Data order in .cube: red changes fastest, then green, then blue.
 * The same order is required by GLES30 sampler3D (x=red, y=green, z=blue).
 */
object CubeLutParser {
    const val MIN_SIZE = 2
    const val MAX_SIZE = 128

    fun parse(file: File): ParsedLut {
        if (!file.isFile) throw LutParseException("Файл LUT не найден")
        if (file.length() > 96L * 1024L * 1024L) throw LutParseException("Файл LUT слишком большой (> 96 МБ)")
        val text = file.readText(Charsets.UTF_8)
        return parseText(text)
    }

    fun parseText(text: String): ParsedLut {
        var title = ""
        var size = -1
        var declared1D = false
        val domainMin = floatArrayOf(0f, 0f, 0f)
        val domainMax = floatArrayOf(1f, 1f, 1f)
        val values = ArrayList<Float>(4913)
        var dataStarted = false

        val lines = text.lineSequence().toList()
        for ((lineIndex, rawLine) in lines.withIndex()) {
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) continue
            val upper = line.uppercase()
            try {
                when {
                    upper.startsWith("TITLE") -> {
                        title = line.substring(5).trim().trim('"')
                    }
                    upper.startsWith("LUT_3D_SIZE") -> {
                        if (dataStarted) throw LutParseException("LUT_3D_SIZE указан после таблицы значений")
                        size = line.split(Regex("\\s+")).getOrNull(1)?.toIntOrNull()
                            ?: throw LutParseException("Некорректный LUT_3D_SIZE в строке ${lineIndex + 1}")
                    }
                    upper.startsWith("LUT_1D_SIZE") -> {
                        declared1D = true
                    }
                    upper.startsWith("DOMAIN_MIN") -> {
                        val p = line.split(Regex("\\s+"))
                        if (p.size >= 4) {
                            for (c in 0..2) domainMin[c] = p[c + 1].toFloatOrNull() ?: throw LutParseException("Некорректный DOMAIN_MIN")
                        }
                    }
                    upper.startsWith("DOMAIN_MAX") -> {
                        val p = line.split(Regex("\\s+"))
                        if (p.size >= 4) {
                            for (c in 0..2) domainMax[c] = p[c + 1].toFloatOrNull() ?: throw LutParseException("Некорректный DOMAIN_MAX")
                        }
                    }
                    upper.startsWith("LUT_3D_INPUT_RANGE") -> {
                        val p = line.split(Regex("\\s+")).drop(1).mapNotNull { it.toFloatOrNull() }
                        if (p.size >= 2) {
                            for (c in 0..2) {
                                domainMin[c] = p[0]
                                domainMax[c] = p[1]
                            }
                        }
                    }
                    upper.startsWith("LUT_") || upper.startsWith("BEGIN") || upper.startsWith("END") -> {
                        // Unknown but harmless metadata keyword.
                    }
                    else -> {
                        dataStarted = true
                        val parts = line.split(Regex("[\\s,]+"))
                        if (parts.size < 3) throw LutParseException("Строка ${lineIndex + 1}: нужно 3 значения RGB")
                        for (i in 0..2) {
                            val v = parts[i].toFloatOrNull() ?: throw LutParseException("Строка ${lineIndex + 1}: не число «${parts[i]}»")
                            if (v.isNaN() || v.isInfinite()) throw LutParseException("Строка ${lineIndex + 1}: NaN/Inf недопустимы")
                            values.add(v)
                        }
                    }
                }
            } catch (e: NumberFormatException) {
                throw LutParseException("Строка ${lineIndex + 1}: ошибка формата числа")
            }
        }

        if (declared1D && size < 0) throw LutParseException("1D LUT не поддерживается. Нужен 3D .cube (LUT_3D_SIZE)")
        if (size < 0) throw LutParseException("В файле нет LUT_3D_SIZE — это не 3D .cube")
        if (size < MIN_SIZE || size > MAX_SIZE) throw LutParseException("Размер LUT $size не поддерживается (допустимо $MIN_SIZE…$MAX_SIZE)")
        for (c in 0..2) {
            if (!domainMin[c].isFinite() || !domainMax[c].isFinite() || abs(domainMax[c] - domainMin[c]) < 1e-6f) {
                throw LutParseException("Некорректный DOMAIN_MIN/DOMAIN_MAX")
            }
        }
        val expected = size * size * size * 3
        if (values.size != expected) {
            throw LutParseException("Повреждённый LUT: найдено ${values.size / 3} строк из ${size * size * size}")
        }
        val data = FloatArray(expected)
        for (i in data.indices) {
            val v = values[i]
            if (v.isNaN() || v.isInfinite()) throw LutParseException("LUT содержит NaN/Inf")
            data[i] = v.coerceIn(-0.25f, 2.0f)
        }
        return ParsedLut(title = title, size = size, data = data, domainMin = domainMin, domainMax = domainMax)
    }
}

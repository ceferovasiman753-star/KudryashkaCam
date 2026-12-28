package com.asiman.kudryashkacam.lut

import java.io.File

enum class LutSource(val label: String) {
    CUBE("Adobe .cube"),
    HALD_PNG("Hald CLUT PNG"),
    BUILTIN("Встроенный")
}

data class Lut3DData(
    val id: String,
    val name: String,
    val title: String,
    val size: Int,
    val data: FloatArray,
    val domainMin: FloatArray,
    val domainMax: FloatArray,
    val source: LutSource,
    val filePath: String?,
    val builtIn: Boolean,
    val favorite: Boolean
) {
    val memoryBytes: Long get() = data.size.toLong() * 4L
}

data class LutInfo(
    val id: String,
    val name: String,
    val title: String,
    val size: Int,
    val source: LutSource,
    val filePath: String?,
    val builtIn: Boolean,
    val favorite: Boolean,
    val valid: Boolean,
    val error: String? = null,
    val memoryBytes: Long = 0L,
    val importedAt: Long = 0L
) {
    fun to3D(): Lut3DData? {
        val path = filePath ?: return null
        if (!valid) return null
        return runCatching {
            val parsed = if (source == LutSource.HALD_PNG) {
                HaldClutParser.parse(File(path))
            } else {
                CubeLutParser.parse(File(path))
            }
            Lut3DData(
                id = id,
                name = name,
                title = parsed.title.ifBlank { title },
                size = parsed.size,
                data = parsed.data,
                domainMin = parsed.domainMin,
                domainMax = parsed.domainMax,
                source = source,
                filePath = path,
                builtIn = builtIn,
                favorite = favorite
            )
        }.getOrNull()
    }
}

class LutParseException(message: String) : Exception(message)

data class ParsedLut(
    val title: String,
    val size: Int,
    val data: FloatArray,
    val domainMin: FloatArray = floatArrayOf(0f, 0f, 0f),
    val domainMax: FloatArray = floatArrayOf(1f, 1f, 1f)
)

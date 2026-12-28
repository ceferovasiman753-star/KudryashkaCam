package com.asiman.kudryashkacam.data

data class FilterParams(
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val fade: Float = 0f,
    val shadowsLift: Float = 0f,
    val highlightsRoll: Float = 0f,
    val vignette: Float = 0f,
    val grain: Float = 0f,
    val sharpen: Float = 0f
)

data class FilterPreset(
    val id: String,
    val name: String,
    val description: String,
    val params: FilterParams
)

object Filters {
    val presets: List<FilterPreset> = listOf(
        FilterPreset("none", "Original", "Без цветокоррекции", FilterParams()),
        FilterPreset(
            "clean", "Clean", "Чистый контраст и естественные цвета",
            FilterParams(temperature = -0.02f, contrast = 0.08f, saturation = 0.05f, sharpen = 0.10f)
        ),
        FilterPreset(
            "warm", "Amber", "Тёплый золотистый портрет",
            FilterParams(temperature = 0.16f, tint = 0.02f, contrast = 0.03f, saturation = 0.06f, shadowsLift = 0.025f, vignette = 0.10f, sharpen = 0.08f)
        ),
        FilterPreset(
            "cool", "Arctic", "Холодный синий кинематографичный тон",
            FilterParams(temperature = -0.16f, tint = -0.02f, contrast = 0.12f, saturation = -0.04f, shadowsLift = 0.03f, highlightsRoll = 0.03f, vignette = 0.14f)
        ),
        FilterPreset(
            "noir", "Noir", "Монохром с глубоким контрастом",
            FilterParams(temperature = 0f, tint = 0f, contrast = 0.24f, saturation = -1f, fade = -0.02f, shadowsLift = 0.02f, vignette = 0.30f, grain = 0.34f, sharpen = 0.22f)
        ),
        FilterPreset(
            "fade", "Fade", "Матовое кино, приподнятые тени",
            FilterParams(temperature = 0.04f, contrast = -0.08f, saturation = -0.14f, fade = 0.12f, shadowsLift = 0.06f, highlightsRoll = 0.06f, vignette = 0.10f, grain = 0.22f)
        ),
        FilterPreset(
            "vivid", "Vivid", "Насыщенный динамичный кадр",
            FilterParams(contrast = 0.16f, saturation = 0.28f, shadowsLift = 0.01f, sharpen = 0.28f, vignette = 0.06f)
        ),
        FilterPreset(
            "dream", "Dream", "Мягкий свет, тёплое свечение и лёгкое зерно",
            FilterParams(temperature = 0.08f, tint = 0.04f, contrast = -0.04f, saturation = 0.05f, fade = 0.06f, shadowsLift = 0.05f, highlightsRoll = 0.04f, vignette = 0.18f, grain = 0.18f)
        )
    )

    fun byId(id: String): FilterPreset = presets.firstOrNull { it.id == id } ?: presets[1]
}

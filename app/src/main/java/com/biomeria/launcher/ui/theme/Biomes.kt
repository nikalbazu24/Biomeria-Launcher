package com.biomeria.launcher.ui.theme

import com.biomeria.launcher.engine.rust.bundledRustEngine
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import com.biomeria.launcher.R
import com.biomeria.launcher.data.EngineType

/** Each engine lives in a biome: Java is the forest, Bedrock the ocean, Starling the Nether. */
internal val EngineType.biomeName: String
    get() = when (this) {
        EngineType.JAVA -> "Bosque"
        EngineType.BEDROCK -> "Océano"
        EngineType.RUST -> "Nether"
    }

/** The engine as players know it: Starling rather than the language it is written in. */
internal val EngineType.engineLabel: String
    get() = when (this) {
        EngineType.JAVA -> "Java"
        EngineType.BEDROCK -> "Bedrock"
        EngineType.RUST -> bundledRustEngine.title
    }

internal val EngineType.biomeLabel: String get() = "$biomeName · $engineLabel"

@get:DrawableRes
internal val EngineType.biomeImage: Int
    get() = when (this) {
        EngineType.JAVA -> R.drawable.biomeria_valley
        EngineType.BEDROCK -> R.drawable.biome_ocean
        EngineType.RUST -> R.drawable.biome_nether
    }

internal val EngineType.biomeColor: Color get() = Biomeria.colors.engineColor(name)

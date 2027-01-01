package com.tranchihieu.offlinesing.feature.player

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** The light caught by the edge of a piece of glass: bright above, fainter below. */
internal fun glassRim(): Brush = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.45f)),
)

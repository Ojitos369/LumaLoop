package com.ojitos369.lumaloop.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Páginas del pager principal, para que una pantalla pueda dibujar los indicadores. */
@Immutable
data class PageIndicatorState(val count: Int, val current: Int)

val LocalPageIndicator = compositionLocalOf<PageIndicatorState?> { null }

@Composable
fun PageIndicatorDots(
    count: Int,
    current: Int,
    modifier: Modifier = Modifier,
    /** Sobre fotos: píldora oscura y puntos blancos para que se lean con cualquier fondo. */
    onMedia: Boolean = false,
) {
    val base = if (onMedia) Color.White else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = if (onMedia) {
            modifier
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 10.dp, vertical = 6.dp)
        } else modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { index ->
            Box(
                Modifier
                    .size(if (index == current) 7.dp else 5.dp)
                    .clip(CircleShape)
                    .background(
                        base.copy(
                            alpha = if (index == current) (if (onMedia) 0.95f else 0.72f)
                                    else (if (onMedia) 0.45f else 0.28f)
                        )
                    )
            )
        }
    }
}

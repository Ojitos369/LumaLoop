package com.ojitos369.lumaloop.editor

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Contrato compartido: botón de solo icono cuyo texto simplificado ([ayuda]) aparece únicamente
 * como tooltip (hover con puntero o pulsación larga en táctil). [ayuda] también es la descripción de accesibilidad.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConAyuda(ayuda: String, contenido: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(ayuda) } },
        state = rememberTooltipState(),
    ) { contenido() }
}

@Composable
fun IconoAyuda(
    icono: ImageVector,
    ayuda: String,
    alClic: () -> Unit,
    modifier: Modifier = Modifier,
    habilitado: Boolean = true,
    tinte: Color = LocalContentColor.current,
) {
    ConAyuda(ayuda) {
        IconButton(onClick = alClic, enabled = habilitado, modifier = modifier) { Icon(icono, contentDescription = ayuda, tint = tinte) }
    }
}

package com.ojitos369.lumaloop.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object BotleryPalette {
    val Accent = Color(0xFF3E7BFA)
    val AccentDark = Color(0xFF8AB0FF)
    val LightBackground = Color(0xFFFFFFFF)
    val LightSurface = Color(0xFFF2F3F5)
    val LightText = Color(0xFF16181C)
    val LightSecondaryText = Color(0xFF6B7078)
    val DarkBackground = Color(0xFF000000)
    val DarkSurface = Color(0xFF1A1C20)
    val DarkText = Color(0xFFF1F2F4)
    val DarkSecondaryText = Color(0xFF9AA0A8)
    val ViewerBackground = Color(0xFF000000)
    val ViewerText = Color(0xFFFFFFFF)
    val Veil = Color(0x99000000)
}

object BotleryMetrics {
    val CellSpacing = 1.dp
    val BadgeRadius = 6.dp
    val PageSpacing = 12.dp
    val BottomBarHeight = 76.dp
}

// Compatibility with existing wallpaper and neumorphism code.
val NeuBase = BotleryPalette.DarkBackground
val NeuBaseRaised = BotleryPalette.DarkSurface
val NeuBaseInset = Color(0xFF101114)
val NeuShadowDark = Color(0xCC000000)
val NeuShadowLight = Color(0x14FFFFFF)
val md_theme_dark_primary = BotleryPalette.AccentDark
val md_theme_dark_onPrimary = Color(0xFF101A30)
val md_theme_dark_primaryContainer = Color(0xFF263D67)
val md_theme_dark_onPrimaryContainer = BotleryPalette.DarkText
val md_theme_dark_secondary = BotleryPalette.Accent
val md_theme_dark_onSecondary = Color.White
val md_theme_dark_secondaryContainer = BotleryPalette.DarkSurface
val md_theme_dark_onSecondaryContainer = BotleryPalette.DarkText
val md_theme_dark_tertiary = BotleryPalette.AccentDark
val md_theme_dark_onTertiary = Color.Black
val md_theme_dark_tertiaryContainer = BotleryPalette.DarkSurface
val md_theme_dark_onTertiaryContainer = BotleryPalette.DarkText
val md_theme_dark_error = Color(0xFFF28B8B)
val md_theme_dark_onError = Color(0xFF3C1212)
val md_theme_dark_errorContainer = Color(0xFF5C2626)
val md_theme_dark_onErrorContainer = Color(0xFFFFDAD6)
val md_theme_dark_background = BotleryPalette.DarkBackground
val md_theme_dark_onBackground = BotleryPalette.DarkText
val md_theme_dark_surface = BotleryPalette.DarkBackground
val md_theme_dark_onSurface = BotleryPalette.DarkText
val md_theme_dark_surfaceVariant = BotleryPalette.DarkSurface
val md_theme_dark_onSurfaceVariant = BotleryPalette.DarkSecondaryText
val md_theme_dark_outline = Color(0xFF5A5F6B)
val md_theme_dark_outlineVariant = Color(0xFF353A43)

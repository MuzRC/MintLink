package com.muzrc.mintlink.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Palet Warna Universal: AMOLED Dark Tonal Minimalism
 */
object MintLinkColors {
    val Background = Color(0xFF000000)       // AMOLED True Black
    val Surface = Color(0xFF0D1117)          // Dark Base
    val SurfaceVariant = Color(0xFF161B22)   // Elevated Tonal Surface
    val Outline = Color(0xFF262C36)          // Subtle Divider / Inactive Border

    val AccentPrimary = Color(0xFF00E5FF)    // Electric Cyan
    val SemanticSuccess = Color(0xFF00E676)  // Neon Green
    val SemanticWarning = Color(0xFFFFAB00)  // Amber
    val SemanticDanger = Color(0xFFFF5252)   // Coral Red

    val TextPrimary = Color(0xFFF0F6FC)      // High-Contrast Crisp White
    val TextSecondary = Color(0xFF8B949E)    // Muted Label / Subtitle
    val OnAccentDark = Color(0xFF000000)     // Bold Black Text on Bright CTA

    // Formula Gradasi & Sempadan Tonal
    fun activeCardBackground(accent: Color): Brush = Brush.linearGradient(
        colors = listOf(
            accent.copy(alpha = 0.12f),
            Surface
        )
    )

    fun passiveCardBackground(): Brush = Brush.verticalGradient(
        colors = listOf(
            SurfaceVariant.copy(alpha = 0.65f),
            Surface
        )
    )

    fun activeCardBorder(accent: Color): Brush = Brush.linearGradient(
        colors = listOf(
            accent.copy(alpha = 0.50f),
            Outline
        )
    )

    fun primaryActionGradient(): Brush = Brush.horizontalGradient(
        colors = listOf(
            AccentPrimary,
            SemanticSuccess
        )
    )
}

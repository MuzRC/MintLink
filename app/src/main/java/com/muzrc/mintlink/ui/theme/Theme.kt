package com.muzrc.mintlink.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

private val MintLinkDarkColorScheme = darkColorScheme(
    primary = MintLinkColors.AccentPrimary,
    onPrimary = MintLinkColors.OnAccentDark,
    primaryContainer = MintLinkColors.SurfaceVariant,
    onPrimaryContainer = MintLinkColors.AccentPrimary,
    secondary = MintLinkColors.SemanticSuccess,
    onSecondary = MintLinkColors.OnAccentDark,
    secondaryContainer = MintLinkColors.SurfaceVariant,
    onSecondaryContainer = MintLinkColors.SemanticSuccess,
    tertiary = MintLinkColors.SemanticWarning,
    onTertiary = MintLinkColors.OnAccentDark,
    background = MintLinkColors.Background,
    onBackground = MintLinkColors.TextPrimary,
    surface = MintLinkColors.Surface,
    onSurface = MintLinkColors.TextPrimary,
    surfaceVariant = MintLinkColors.SurfaceVariant,
    onSurfaceVariant = MintLinkColors.TextSecondary,
    outline = MintLinkColors.Outline,
    outlineVariant = MintLinkColors.Outline,
    error = MintLinkColors.SemanticDanger,
    onError = MintLinkColors.OnAccentDark
)

private val MintLinkTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp,
        color = MintLinkColors.TextPrimary
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        color = MintLinkColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        color = MintLinkColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = MintLinkColors.TextPrimary
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = MintLinkColors.TextSecondary
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.2.sp,
        color = MintLinkColors.TextPrimary
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp,
        color = MintLinkColors.TextSecondary
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        letterSpacing = 0.3.sp,
        color = MintLinkColors.TextSecondary
    )
)

@Composable
fun MintLinkTheme(
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                window.statusBarColor = MintLinkColors.Background.toArgb()
                window.navigationBarColor = MintLinkColors.Surface.toArgb()
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = false
                insetsController.isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = MintLinkDarkColorScheme,
        typography = MintLinkTypography,
        content = content
    )
}

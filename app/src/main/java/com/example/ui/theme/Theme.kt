package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = PrussianNavy,
    onPrimary = Color.White,
    primaryContainer = PrussianNavyContainer,
    onPrimaryContainer = OnPrussianContainer,
    secondary = VermilionInk,
    onSecondary = Color.White,
    secondaryContainer = VermilionContainer,
    onSecondaryContainer = OnVermilionContainer,
    tertiary = SageTeal,
    onTertiary = Color.White,
    tertiaryContainer = SageTealContainer,
    onTertiaryContainer = OnSageContainer,
    background = ArchivalPaper,
    onBackground = CharcoalInk,
    surface = CrispCardSurface,
    onSurface = CharcoalInk,
    surfaceVariant = WarmParchment,
    onSurfaceVariant = MutedSlate,
    outline = StudioOutline,
    outlineVariant = Color(0xFFE7E2D8)
)

private val DarkColorScheme = darkColorScheme(
    primary = CoolSteelBlue,
    onPrimary = Color(0xFF081A30),
    primaryContainer = CoolSteelContainer,
    onPrimaryContainer = Color(0xFFD9E7F8),
    secondary = WarmCoral,
    onSecondary = Color(0xFF3A1006),
    secondaryContainer = WarmCoralContainer,
    onSecondaryContainer = Color(0xFFFFDBD0),
    tertiary = SoftMint,
    onTertiary = Color(0xFF06291F),
    tertiaryContainer = SoftMintContainer,
    onTertiaryContainer = Color(0xFFC2EFE1),
    background = NightSlate,
    onBackground = OffWhiteInk,
    surface = NightSurface,
    onSurface = OffWhiteInk,
    surfaceVariant = NightSurfaceElevated,
    onSurfaceVariant = NightMuted,
    outline = NightOutline,
    outlineVariant = Color(0xFF282E38)
)

val FolioShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun FolioPdfTheme(
    darkTheme: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = FolioTypography,
        shapes = FolioShapes,
        content = content
    )
}

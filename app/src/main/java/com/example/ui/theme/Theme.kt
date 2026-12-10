package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val TapLogDarkColorScheme = darkColorScheme(
    primary = CoralRecordAccent,
    onPrimary = Color.White,
    primaryContainer = CoralRecordDim,
    onPrimaryContainer = CoralRecordAccent,
    secondary = TextPrimary,
    onSecondary = MatteCharcoal,
    secondaryContainer = MatteElevatedSurface,
    onSecondaryContainer = TextPrimary,
    tertiary = CategoryNoteText,
    onTertiary = MatteCharcoal,
    tertiaryContainer = CategoryNoteContainer,
    onTertiaryContainer = CategoryNoteText,
    background = MatteCharcoal,
    onBackground = TextPrimary,
    surface = MatteCharcoal,
    onSurface = TextPrimary,
    surfaceVariant = MatteCardSurface,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = MatteCharcoal,
    surfaceContainerLow = MatteDockSurface,
    surfaceContainer = MatteCardSurface,
    surfaceContainerHigh = MatteElevatedSurface,
    surfaceContainerHighest = Color(0xFF2B2B2B),
    outline = MatteHairlineStrong,
    outlineVariant = MatteHairline,
    error = CoralRecordAccent,
    onError = Color.White,
    errorContainer = StatusFailedContainer,
    onErrorContainer = StatusFailedText
)

private val TapLogShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun TapLogTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = TapLogDarkColorScheme,
        typography = TapLogTypography,
        shapes = TapLogShapes,
        content = content
    )
}

package com.example.ui.theme

import android.os.Build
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

private val BRidesDarkColorScheme = darkColorScheme(
  primary = Color(0xFF38BDF8),
  onPrimary = Color(0xFF002638),
  primaryContainer = SeaBlueDeep,
  onPrimaryContainer = Color(0xFFE0F4FC),
  secondary = Color(0xFF7DD3FC),
  onSecondary = Color(0xFF002638),
  secondaryContainer = Color(0xFF0B4A6F),
  onSecondaryContainer = SeaBlueContainer,
  tertiary = SignalEmerald,
  onTertiary = PureWhite,
  background = SurfaceDark,
  onBackground = OnSurfaceDark,
  surface = SurfaceCardDark,
  onSurface = OnSurfaceDark,
  surfaceVariant = SurfaceVariantDark,
  onSurfaceVariant = OnSurfaceVariantDark,
  outline = OutlineDark,
  error = Color(0xFFF87171),
  errorContainer = Color(0xFF7F1D1D),
  onErrorContainer = Color(0xFFFEE2E2)
)

private val BRidesLightColorScheme = lightColorScheme(
  primary = SeaBluePrimary,
  onPrimary = PureWhite,
  primaryContainer = SeaBlueContainer,
  onPrimaryContainer = SeaBlueDeep,
  secondary = SeaBlueBright,
  onSecondary = PureWhite,
  secondaryContainer = SeaBlueContainer,
  onSecondaryContainer = SeaBlueDeep,
  tertiary = SignalEmerald,
  onTertiary = PureWhite,
  background = SurfaceLight,
  onBackground = OnSurfaceLight,
  surface = PureWhite,
  onSurface = OnSurfaceLight,
  surfaceVariant = SurfaceVariantLight,
  onSurfaceVariant = OnSurfaceVariantLight,
  outline = OutlineLight,
  error = SignalCrimson,
  errorContainer = SignalCrimsonContainer,
  onErrorContainer = Color(0xFF7F1D1D)
)

val BRidesShapes = Shapes(
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(22.dp),
  extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun BRidesDriverTheme(
  darkTheme: Boolean = false,
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit
) {
  val colorScheme = when {
    dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
      val context = LocalContext.current
      if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    darkTheme -> BRidesDarkColorScheme
    else -> BRidesLightColorScheme
  }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = BRidesTypography,
    shapes = BRidesShapes,
    content = content
  )
}

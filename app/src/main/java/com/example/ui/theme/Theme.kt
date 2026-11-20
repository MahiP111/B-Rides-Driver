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

private val BRidesDarkColorScheme = darkColorScheme(
  primary = Color(0xFF60A5FA),
  onPrimary = Color(0xFF06204A),
  primaryContainer = Color(0xFF1E3A8A),
  onPrimaryContainer = Color(0xFFDBEAFE),
  secondary = BrandAmber,
  onSecondary = Color(0xFF2B1700),
  secondaryContainer = Color(0xFF78350F),
  onSecondaryContainer = BrandAmberContainer,
  tertiary = SignalEmerald,
  onTertiary = Color(0xFF002114),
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
  primary = BrandCobalt,
  onPrimary = Color.White,
  primaryContainer = BrandCobaltContainer,
  onPrimaryContainer = BrandCobaltDark,
  secondary = BrandAmber,
  onSecondary = Color(0xFF1F1300),
  secondaryContainer = BrandAmberContainer,
  onSecondaryContainer = BrandAmberDark,
  tertiary = SignalEmerald,
  onTertiary = Color.White,
  background = SurfaceLight,
  onBackground = OnSurfaceLight,
  surface = SurfaceCardLight,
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
  darkTheme: Boolean = isSystemInDarkTheme(),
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

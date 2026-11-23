package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// B RIDES Visakhapatnam — Sea Blue & White Palette
val SeaBluePrimary = Color(0xFF006994)      // Signature Bay of Bengal Sea Blue
val SeaBlueDeep = Color(0xFF004C6D)         // Deep Ocean Blue
val SeaBlueBright = Color(0xFF0288D1)       // Vibrant Coastal Sea Blue
val SeaBlueLight = Color(0xFFBAE6FD)        // Soft Sea Spray
val SeaBlueContainer = Color(0xFFE0F4FC)    // Airy Sea Mist Container
val PureWhite = Color(0xFFFFFFFF)           // Crisp White

// Legacy aliases mapped directly to Sea Blue & White tokens for full consistency
val BrandCobalt = SeaBluePrimary
val BrandCobaltDark = SeaBlueDeep
val BrandCobaltLight = SeaBlueLight
val BrandCobaltContainer = SeaBlueContainer

val BrandAmber = Color(0xFF0284C7)          // Coastal Blue Accent (replaces yellow/amber on accents)
val BrandAmberDark = SeaBlueDeep
val BrandAmberContainer = SeaBlueContainer

// Semantic status signals
val SignalEmerald = Color(0xFF0D9488)       // Ocean Teal-Emerald (Online / Approved)
val SignalEmeraldContainer = Color(0xFFCCFBF1)
val SignalCrimson = Color(0xFFDC2626)       // Error / Cancel / Rejected
val SignalCrimsonContainer = Color(0xFFFEE2E2)
val SignalSlate = Color(0xFF426678)

// Light surfaces — Crisp White & Sea Mist
val SurfaceLight = Color(0xFFF3FAFD)
val SurfaceCardLight = PureWhite
val SurfaceVariantLight = Color(0xFFE6F4FA)
val OnSurfaceLight = Color(0xFF072230)
val OnSurfaceVariantLight = Color(0xFF426678)
val OutlineLight = Color(0xFFB8DCEB)

// Dark surfaces (Deep Ocean Blue night mode)
val SurfaceDark = Color(0xFF041C2C)
val SurfaceCardDark = Color(0xFF082A40)
val SurfaceVariantDark = Color(0xFF0E3A54)
val OnSurfaceDark = Color(0xFFF0F9FF)
val OnSurfaceVariantDark = Color(0xFF93C5DF)
val OutlineDark = Color(0xFF1D4E6E)

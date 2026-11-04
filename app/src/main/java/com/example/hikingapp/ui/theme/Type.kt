package com.example.hikingapp.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.hikingapp.R

@OptIn(ExperimentalTextApi::class)
private val Roboto = FontFamily(listOf(400, 500, 600, 700).map { weight ->
    Font(R.font.roboto, weight = FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
})

private fun type(size: Int, height: Int, weight: FontWeight = FontWeight.Normal, spacing: Double = 0.0) = TextStyle(
    fontFamily = Roboto, fontSize = size.sp, lineHeight = height.sp, fontWeight = weight, letterSpacing = spacing.sp
)

val Typography = Typography(
    displayLarge = type(46, 52, FontWeight.SemiBold, -1.0),
    displayMedium = type(40, 46, FontWeight.Medium, -0.8),
    displaySmall = type(34, 40, FontWeight.SemiBold, -0.6),
    headlineLarge = type(30, 36, FontWeight.SemiBold, -0.5),
    headlineMedium = type(26, 32, FontWeight.SemiBold, -0.4),
    headlineSmall = type(24, 30, FontWeight.Medium, -0.3),
    titleLarge = type(20, 26, FontWeight.Medium, -0.2),
    titleMedium = type(16, 22, FontWeight.Medium),
    titleSmall = type(14, 20, FontWeight.Medium),
    bodyLarge = type(16, 24),
    bodyMedium = type(16, 24),
    bodySmall = type(13, 18),
    labelLarge = type(14, 20, FontWeight.Medium),
    labelMedium = type(12, 16, FontWeight.Medium, 0.1),
    labelSmall = type(11, 16, FontWeight.Medium, 0.2)
)

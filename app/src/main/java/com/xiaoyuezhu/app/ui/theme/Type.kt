package com.xiaoyuezhu.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Sans = FontFamily.SansSerif

val XiaoyuezhuTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = Sans, fontSize = 42.sp, fontWeight = FontWeight.Bold,
        lineHeight = 48.sp, letterSpacing = (-0.5).sp
    ),
    displayMedium = TextStyle(
        fontFamily = Sans, fontSize = 36.sp, fontWeight = FontWeight.Bold,
        lineHeight = 42.sp, letterSpacing = (-0.4).sp
    ),
    displaySmall = TextStyle(
        fontFamily = Sans, fontSize = 30.sp, fontWeight = FontWeight.Bold,
        lineHeight = 36.sp, letterSpacing = (-0.2).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = Sans, fontSize = 26.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = Sans, fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = Sans, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp
    ),
    titleLarge = TextStyle(
        fontFamily = Sans, fontSize = 19.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = Sans, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = Sans, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = Sans, fontSize = 15.sp, fontWeight = FontWeight.Normal, lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = Sans, fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 21.sp
    ),
    bodySmall = TextStyle(
        fontFamily = Sans, fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = Sans, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = Sans, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = Sans, fontSize = 11.sp, fontWeight = FontWeight.Medium, lineHeight = 14.sp
    ),
)

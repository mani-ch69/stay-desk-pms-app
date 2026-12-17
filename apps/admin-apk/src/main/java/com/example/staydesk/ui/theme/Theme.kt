package com.example.staydesk.ui.theme

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = PrimaryBlue,
    secondary = SecondaryBlue,
    tertiary = AccentTeal
)

private val LightColorScheme = lightColorScheme(
    primary = PrimaryBlue,
    secondary = SecondaryBlue,
    tertiary = AccentTeal,
    background = BackgroundLight,
    surface = SurfaceWhite
)

object StayDeskGlass {
    val CardColor = Color.White.copy(alpha = 0.62f)
    val HeaderColor = Color.White.copy(alpha = 0.78f)
    val BarColor = Color.White.copy(alpha = 0.88f)
    val BorderColor = Color.White.copy(alpha = 0.85f)
    val BackdropOverlay = Color(0xFFF1F5F9).copy(alpha = 0.32f)
    val CardShape = RoundedCornerShape(16.dp)
    val LargeCardShape = RoundedCornerShape(20.dp)

    @Composable
    fun cardColors() = CardDefaults.cardColors(containerColor = CardColor)

    @Composable
    fun cardElevation() = CardDefaults.cardElevation(defaultElevation = 0.dp)

    fun cardBorder() = BorderStroke(1.dp, BorderColor)
}

@Composable
fun StayDeskTheme(
    darkTheme: Boolean = false, // Force Light Theme always to prevent evening text blurring/darkening
    content: @Composable () -> Unit
) {
    val colorScheme = LightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.primary.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}

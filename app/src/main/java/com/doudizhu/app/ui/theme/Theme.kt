package com.doudizhu.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object TableColors {
    val FeltCenter = Color(0xFF145C46)
    val FeltMid = Color(0xFF0C3D2E)
    val FeltEdge = Color(0xFF07261D)
    val DarkHudBg = Color(0xC2041913)
    val DarkPanelBg = Color(0xD6052119)
    val GoldLight = Color(0xFFFFE28A)
    val Gold = Color(0xFFE5B94C)
    val GoldDark = Color(0xFFC8962E)
    val CardFace = Color(0xFFFFFDF7)
    val CardBorder = Color(0xFFD6CFC0)
    val CardRed = Color(0xFFD32F2F)
    val CardBlack = Color(0xFF1E242B)
    val LandlordBg = Color(0xFFB71C1C)
    val LandlordBorder = Color(0xFFFFD54F)
    val FarmerBg = Color(0xFF1B5E20)
    val FarmerBorder = Color(0xFFA5D6A7)
    val AlarmRed = Color(0xFFE53935)
    val EmeraldBtn = Color(0xFF1E7E5A)
    val CoralWarn = Color(0xFFFF8A65)
    val TextPrimary = Color(0xFFF6F4EE)
    val TextSecondary = Color(0xFFB7CCC4)
}

private val DouDizhuColorScheme = darkColorScheme(
    primary = TableColors.Gold,
    onPrimary = Color(0xFF1E1400),
    secondary = TableColors.EmeraldBtn,
    onSecondary = Color.White,
    background = TableColors.FeltMid,
    onBackground = TableColors.TextPrimary,
    surface = TableColors.DarkPanelBg,
    onSurface = TableColors.TextPrimary,
    error = TableColors.AlarmRed,
    onError = Color.White
)

@Composable
fun DouDizhuTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DouDizhuColorScheme,
        content = content
    )
}

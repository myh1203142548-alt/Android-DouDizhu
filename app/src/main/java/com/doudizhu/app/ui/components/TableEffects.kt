package com.doudizhu.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doudizhu.app.game.EffectStyle
import com.doudizhu.app.game.TableEffect
import com.doudizhu.app.ui.theme.TableColors

@Composable
fun TableEffectsOverlay(
    effect: TableEffect?,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = effect != null,
        enter = fadeIn() + scaleIn(initialScale = 0.72f),
        exit = fadeOut() + scaleOut(targetScale = 0.88f),
        modifier = modifier
    ) {
        if (effect != null) {
            val bgColor = when (effect.style) {
                EffectStyle.ROCKET -> Color(0xE67B1FA2)
                EffectStyle.BOMB -> Color(0xE6B71C1C)
                EffectStyle.SPRING -> Color(0xE6B26A00)
                EffectStyle.COMBO -> Color(0xD90A4D3C)
                EffectStyle.INFO -> Color(0xD90D2B23)
            }
            val borderColor = when (effect.style) {
                EffectStyle.ROCKET, EffectStyle.BOMB, EffectStyle.SPRING -> TableColors.GoldLight
                else -> TableColors.Gold
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = bgColor,
                border = BorderStroke(1.5.dp, borderColor),
                shadowElevation = 10.dp
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = effect.title,
                        color = TableColors.GoldLight,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (!effect.subtitle.isNullOrBlank()) {
                        Text(
                            text = effect.subtitle,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

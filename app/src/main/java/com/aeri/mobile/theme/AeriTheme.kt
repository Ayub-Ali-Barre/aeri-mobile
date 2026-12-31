package com.aeri.mobile.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.aeri.mobile.model.AppSettings
import com.aeri.mobile.model.ThemePresetId

data class AeriColors(
    val bg: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val borderSubtle: Color,
    val accent: Color,
    val textPrimary: Color,
    val textDim: Color,
    val coverRadius: Dp,
    val cardRadius: Dp,
    val useAccentGradient: Boolean
)

val LocalAeriColors = staticCompositionLocalOf {
    AeriColors(
        bg = Color(0xFF0C0A0E),
        surface = Color(0xFF17141B),
        surfaceElevated = Color(0xFF211C26),
        borderSubtle = Color(0x22FFFFFF),
        accent = Color(0xFFFF3048),
        textPrimary = Color(0xFFF5F3F7),
        textDim = Color(0xFFB2ACBA),
        coverRadius = 12.dp,
        cardRadius = 8.dp,
        useAccentGradient = true
    )
}

@Composable
fun AeriTheme(
    settings: AppSettings,
    dynamicAccent: Color?,
    content: @Composable () -> Unit
) {
    val preset = settings.preset
    val rawAccent = if ((preset == ThemePresetId.DYNAMIC || settings.dynamicAccentFromCover) && dynamicAccent != null) {
        dynamicAccent
    } else {
        Color(preset.accentHex)
    }
    val accent by animateColorAsState(
        targetValue = rawAccent,
        animationSpec = tween(450),
        label = "accent"
    )
    val bg = Color(preset.bgHex)
    val surfaceAlpha = if (settings.glassEffect) preset.barAlpha else 0.94f
    val surface = Color(
        red = (bg.red + 0.05f).coerceAtMost(1f),
        green = (bg.green + 0.05f).coerceAtMost(1f),
        blue = (bg.blue + 0.07f).coerceAtMost(1f),
        alpha = surfaceAlpha
    )
    val surfaceElevated = Color(
        red = (bg.red + 0.09f).coerceAtMost(1f),
        green = (bg.green + 0.09f).coerceAtMost(1f),
        blue = (bg.blue + 0.12f).coerceAtMost(1f),
        alpha = (surfaceAlpha + 0.12f).coerceAtMost(0.98f)
    )

    val aeriColors = AeriColors(
        bg = bg,
        surface = surface,
        surfaceElevated = surfaceElevated,
        borderSubtle = if (settings.glassEffect) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.07f),
        accent = accent,
        textPrimary = Color(0xFFF5F3F7),
        textDim = Color(preset.textDimHex),
        coverRadius = preset.coverRadiusDp.dp,
        cardRadius = preset.cardRadiusDp.dp,
        useAccentGradient = preset.useAccentGradient
    )

    val m3 = darkColorScheme(
        primary = accent,
        background = bg,
        surface = surface,
        onPrimary = Color.White,
        onBackground = aeriColors.textPrimary,
        onSurface = aeriColors.textPrimary
    )

    CompositionLocalProvider(LocalAeriColors provides aeriColors) {
        MaterialTheme(
            colorScheme = m3,
            content = content
        )
    }
}

@Composable
fun CoverArt(
    coverUrl: String?,
    fallbackTitle: String,
    fallbackColor: Int,
    modifier: Modifier = Modifier,
    radius: Dp = LocalAeriColors.current.coverRadius
) {
    val shape = RoundedCornerShape(radius)
    val base = Color(fallbackColor)
    val darker = Color(
        red = (base.red * 0.65f).coerceIn(0f, 1f),
        green = (base.green * 0.65f).coerceIn(0f, 1f),
        blue = (base.blue * 0.65f).coerceIn(0f, 1f)
    )

    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(base, darker)))
            .border(0.5.dp, Color.White.copy(alpha = 0.14f), shape),
        contentAlignment = Alignment.Center
    ) {
        if (!coverUrl.isNullOrBlank()) {
            SubcomposeAsyncImage(
                model = coverUrl,
                contentDescription = fallbackTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                error = {
                    CoverInitial(fallbackTitle)
                }
            )
        } else {
            CoverInitial(fallbackTitle)
        }
    }
}

@Composable
private fun CoverInitial(title: String) {
    val ch = title.firstOrNull()?.uppercaseChar()?.toString() ?: "A"
    Text(
        text = ch,
        color = Color.White.copy(alpha = 0.88f),
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp
    )
}

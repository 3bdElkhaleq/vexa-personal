package com.music.bitchord.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.AppUi
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint

/**
 * The page's Haze state, supplied by the host so a card anywhere on the page
 * can frost what scrolls behind it without every screen's signature carrying
 * it. Null on hosts without one: the card draws its tint alone.
 */
val LocalVexaHaze = compositionLocalOf<HazeState?> { null }

private val GLASS_EDGE = 0.5.dp

/** The user's Blur strength (0-100) as a Haze blur radius. 65 is a 14dp frost. */
private fun hazeBlurDp(strength: Int): Dp = (1f + strength * 0.2f).dp

/** The user's Panel opacity (0-100) as the tint alpha. */
private fun tintAlpha(opacity: Int): Float = opacity / 100f * 0.85f

/**
 * A frosted Vexa panel: the mesh and whatever scrolls under it blurred and
 * tinted, a hairline bright edge, rounded corners. Real blur wherever Haze can
 * draw it (Android 12+, and the desktop); the tint alone stands in below that,
 * which over the soft mesh reads as the same frost. All three of the user's
 * Glass look settings move it live.
 */
@OptIn(ExperimentalHazeApi::class)
@Composable
fun Modifier.vexaGlassCard(
    shape: CornerBasedShape = RoundedCornerShape(14.dp),
): Modifier {
    val blur by AppUi.host.glassBlur.collectAsState()
    val opacity by AppUi.host.glassOpacity.collectAsState()
    val borderOn by AppUi.host.glassBorder.collectAsState()
    val liveBlur by AppUi.host.glassBackdrop.collectAsState()
    val haze = LocalVexaHaze.current
    val fill = MaterialTheme.colorScheme.surface
    val alpha = tintAlpha(opacity)
    val edge = Color.White.copy(alpha = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) 0.35f else 0.10f)

    // A card is a repeated surface: one live frost per card is what a list of
    // them cannot pay for, so the tint alone is the default and the live blur
    // is the user's choice. See [com.music.bitchord.data.settings.AppSettings.glassBackdrop].
    val glassed = if (haze != null && liveBlur) {
        Modifier.optimizedHazeEffect(
            state = haze,
            style = HazeStyle(
                backgroundColor = fill,
                tints = listOf(HazeTint(fill.copy(alpha = alpha))),
                blurRadius = hazeBlurDp(blur),
                noiseFactor = 0f,
                fallbackTint = HazeTint(fill.copy(alpha = alpha.coerceAtLeast(0.55f))),
            ),
        )
    } else {
        Modifier.background(fill.copy(alpha = alpha.coerceAtLeast(0.55f)), shape)
    }
    return this
        .clip(shape)
        .then(glassed)
        .then(if (borderOn) Modifier.border(GLASS_EDGE, edge, shape) else Modifier)
}

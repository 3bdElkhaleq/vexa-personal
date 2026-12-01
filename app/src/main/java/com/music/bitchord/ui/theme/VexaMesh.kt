package com.music.bitchord.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * Vexa's page floor: a warm gradient mesh in the brand palette, drawn where a
 * plain `background` colour used to sit. The frosted-glass surfaces sample it,
 * which is what gives the panels their colour. Dark is indigo with plum, wine
 * and rust glows; light is cream with soft amber and rust washes — never a
 * flat fill.
 *
 * One blob is (centre as a fraction of the canvas, radius as a fraction of the
 * long edge, colour, peak alpha).
 */
private data class Blob(val fx: Float, val fy: Float, val fr: Float, val color: Color, val alpha: Float)

private val DarkBase = VexaIndigo
private val DarkBlobs = listOf(
    Blob(0.15f, 0.05f, 0.75f, VexaPlum, 0.85f),
    Blob(0.95f, 0.28f, 0.60f, VexaWine, 0.55f),
    Blob(0.10f, 0.72f, 0.70f, VexaWine, 0.50f),
    Blob(0.75f, 0.95f, 0.75f, VexaRust, 0.42f),
    Blob(0.45f, 0.50f, 0.55f, VexaPlum, 0.35f),
)

private val LightBase = VexaCream
private val LightBlobs = listOf(
    Blob(0.85f, 0.02f, 0.70f, VexaAmber, 0.55f),
    Blob(0.05f, 0.25f, 0.60f, VexaAmber, 0.35f),
    Blob(0.90f, 0.60f, 0.65f, VexaRust, 0.22f),
    Blob(0.20f, 0.90f, 0.70f, VexaAmber, 0.40f),
    Blob(0.55f, 0.45f, 0.60f, Color(0xFFF2D3A2), 0.30f),
)

/** Paints the mesh into this scope. Brushes are rebuilt per call — callers should cache. */
fun DrawScope.drawVexaMesh(dark: Boolean) {
    drawRect(if (dark) DarkBase else LightBase)
    val longEdge = maxOf(size.width, size.height)
    for (b in (if (dark) DarkBlobs else LightBlobs)) {
        val r = b.fr * longEdge
        if (r <= 0f) continue
        drawCircle(
            brush = Brush.radialGradient(
                0f to b.color.copy(alpha = b.alpha),
                1f to b.color.copy(alpha = 0f),
                center = Offset(b.fx * size.width, b.fy * size.height),
                radius = r,
            ),
            radius = r,
            center = Offset(b.fx * size.width, b.fy * size.height),
        )
    }
}

/** Draws the Vexa mesh behind this element, recomputed only when size or theme changes. */
fun Modifier.vexaMeshBackground(dark: Boolean): Modifier = drawWithCache {
    onDrawBehind { drawVexaMesh(dark) }
}

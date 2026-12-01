package bitchord.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.hoverable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object C {
    val bg = Color(0xFF14152E)
    val panel = Color(0xFF1C1E3A)
    val panelHi = Color(0xFF262842)
    val border = Color(0x1FFFFFFF)
    val text = Color(0xFFF7E6C4)
    val muted = Color(0xFFC9B3AE)
    val faint = Color(0xFF9B8A95)
    val accent = Color(0xFFE89F6E)
    val accentSoft = Color(0x33E89F6E)
    val green = Color(0xFF58C27D)
}

enum class Ic { Play, Pause, Next, Prev, Search, Heart, HeartOn, Home, Library, Queue, Lyrics, Volume, Shuffle, Radio, Back, Plus, Arrow, Note }

@Composable
fun Icon(ic: Ic, tint: Color = C.text, size: Dp = 20.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val k = this.size.width / 24f
        fun p(x: Float, y: Float) = Offset(x * k, y * k)
        val st = Stroke(width = 2f * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun poly(vararg pts: Float, close: Boolean, fill: Boolean) {
            val path = Path()
            path.moveTo(pts[0] * k, pts[1] * k)
            var i = 2
            while (i < pts.size) { path.lineTo(pts[i] * k, pts[i + 1] * k); i += 2 }
            if (close) path.close()
            drawPath(path, tint, style = if (fill) Fill else st)
        }
        when (ic) {
            Ic.Play -> poly(8f, 5f, 19f, 12f, 8f, 19f, close = true, fill = true)
            Ic.Pause -> {
                drawRoundRect(tint, p(6f, 5f), Size(4f * k, 14f * k), CornerRadius(1f * k))
                drawRoundRect(tint, p(14f, 5f), Size(4f * k, 14f * k), CornerRadius(1f * k))
            }
            Ic.Next -> {
                poly(6f, 5f, 16f, 12f, 6f, 19f, close = true, fill = true)
                drawRect(tint, p(17f, 5f), Size(2.4f * k, 14f * k))
            }
            Ic.Prev -> {
                poly(18f, 5f, 8f, 12f, 18f, 19f, close = true, fill = true)
                drawRect(tint, p(4.6f, 5f), Size(2.4f * k, 14f * k))
            }
            Ic.Search -> {
                drawCircle(tint, 6f * k, p(10f, 10f), style = st)
                drawLine(tint, p(14.5f, 14.5f), p(20f, 20f), 2f * k, StrokeCap.Round)
            }
            Ic.Heart, Ic.HeartOn -> {
                val path = Path().apply {
                    moveTo(12f * k, 20.5f * k)
                    cubicTo(5f * k, 15f * k, 3f * k, 11f * k, 3f * k, 8f * k)
                    cubicTo(3f * k, 5.5f * k, 5f * k, 4f * k, 7.2f * k, 4f * k)
                    cubicTo(9.2f * k, 4f * k, 11f * k, 5f * k, 12f * k, 7f * k)
                    cubicTo(13f * k, 5f * k, 14.8f * k, 4f * k, 16.8f * k, 4f * k)
                    cubicTo(19f * k, 4f * k, 21f * k, 5.5f * k, 21f * k, 8f * k)
                    cubicTo(21f * k, 11f * k, 19f * k, 15f * k, 12f * k, 20.5f * k)
                    close()
                }
                drawPath(path, if (ic == Ic.HeartOn) C.accent else tint, style = if (ic == Ic.HeartOn) Fill else st)
            }
            Ic.Home -> poly(4f, 11f, 12f, 4f, 20f, 11f, 20f, 20f, 14f, 20f, 14f, 14f, 10f, 14f, 10f, 20f, 4f, 20f, close = true, fill = false)
            Ic.Library -> {
                drawRoundRect(tint, p(4f, 4f), Size(4f * k, 16f * k), CornerRadius(1f * k), style = st)
                drawRoundRect(tint, p(10f, 4f), Size(4f * k, 16f * k), CornerRadius(1f * k), style = st)
                drawLine(tint, p(17f, 5f), p(20.5f, 19f), 2f * k, StrokeCap.Round)
            }
            Ic.Queue -> {
                drawLine(tint, p(4f, 7f), p(20f, 7f), 2f * k, StrokeCap.Round)
                drawLine(tint, p(4f, 12f), p(20f, 12f), 2f * k, StrokeCap.Round)
                drawLine(tint, p(4f, 17f), p(13f, 17f), 2f * k, StrokeCap.Round)
            }
            Ic.Lyrics -> {
                drawRoundRect(tint, p(3f, 4f), Size(18f * k, 13f * k), CornerRadius(3f * k), style = st)
                poly(8f, 17f, 8f, 21f, 12f, 17f, close = false, fill = false)
            }
            Ic.Volume -> {
                poly(4f, 9f, 8f, 9f, 12f, 5f, 12f, 19f, 8f, 15f, 4f, 15f, close = true, fill = true)
                drawArc(tint, -45f, 90f, false, p(9f, 7f), Size(10f * k, 10f * k), style = st)
            }
            Ic.Shuffle -> {
                poly(4f, 7f, 9f, 7f, 15f, 17f, 20f, 17f, close = false, fill = false)
                poly(4f, 17f, 9f, 17f, 15f, 7f, 20f, 7f, close = false, fill = false)
            }
            Ic.Radio -> {
                drawCircle(tint, 2.2f * k, p(12f, 12f))
                drawCircle(tint, 6f * k, p(12f, 12f), style = st)
                drawCircle(tint, 10f * k, p(12f, 12f), style = Stroke(width = 1.5f * k))
            }
            Ic.Back -> poly(15f, 5f, 8f, 12f, 15f, 19f, close = false, fill = false)
            Ic.Plus -> {
                drawLine(tint, p(12f, 5f), p(12f, 19f), 2f * k, StrokeCap.Round)
                drawLine(tint, p(5f, 12f), p(19f, 12f), 2f * k, StrokeCap.Round)
            }
            Ic.Arrow -> poly(6f, 6f, 18f, 6f, 18f, 18f, close = false, fill = false).also {
                drawLine(tint, p(6f, 18f), p(18f, 6f), 2f * k, StrokeCap.Round)
            }
            Ic.Note -> {
                drawCircle(tint, 3f * k, p(8f, 17f))
                drawLine(tint, p(11f, 17f), p(11f, 5f), 2f * k, StrokeCap.Round)
                drawLine(tint, p(11f, 5f), p(18f, 7f), 2f * k, StrokeCap.Round)
            }
        }
    }
}

val PanelShape = RoundedCornerShape(18.dp)

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val k = Glass.opacity / 45f
    fun a(v: Float) = (v * k).coerceIn(0f, 1f)
    var m = modifier
        .clip(PanelShape)
        .background(Brush.verticalGradient(listOf(Color(1f, 1f, 1f, a(0.20f)), Color(1f, 1f, 1f, a(0.07f)))))
    if (Glass.border) m = m.border(BorderStroke(1.dp, Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color(0x14FFFFFF)))), PanelShape)
    Box(m) { content() }
}

/** Live glass look settings, shared by every panel. */
object Glass {
    var opacity by mutableStateOf(45)
    var border by mutableStateOf(true)
}

@Composable
fun Label(
    text: String,
    size: TextUnit = 13.sp,
    color: Color = C.text,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    Text(text, modifier, color = color, fontSize = size, fontWeight = weight, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Clickable(modifier: Modifier = Modifier, onClick: () -> Unit, content: @Composable (hovered: Boolean) -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    Box(modifier.hoverable(src).clickable(interactionSource = src, indication = null, onClick = onClick)) { content(hovered) }
}

@Composable
fun IconButton(ic: Ic, onClick: () -> Unit, tint: Color = C.text, size: Dp = 20.dp, box: Dp = 36.dp, modifier: Modifier = Modifier) {
    Clickable(modifier.size(box), onClick) { hov ->
        Box(
            Modifier.size(box).clip(CircleShape).background(if (hov) Color(0x1FFFFFFF) else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) { Icon(ic, tint, size) }
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Clickable(onClick = onClick) { hov ->
        Box(
            Modifier.clip(RoundedCornerShape(50))
                .background(if (selected) Color(0xFF322B52) else if (hov) Color(0x14FFFFFF) else Color.Transparent)
                .border(BorderStroke(1.dp, if (selected) Color(0x33FFFFFF) else C.border), RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 5.dp),
        ) { Label(text, 12.sp, if (selected) C.text else C.muted) }
    }
}

@Composable
fun PrimaryButton(text: String, ic: Ic? = null, onClick: () -> Unit, modifier: Modifier = Modifier, dark: Boolean = false) {
    Clickable(modifier, onClick) { hov ->
        Row(
            Modifier.clip(RoundedCornerShape(12.dp))
                .background(if (dark) (if (hov) Color(0xFF432F52) else Color(0xFF31264A)) else (if (hov) Color(0xFFFFFFFF) else Color(0xFFE89F6E)))
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (ic != null) Icon(ic, if (dark) C.text else Color(0xFF1C1E3A), 16.dp)
            Label(text, 13.sp, if (dark) C.text else Color(0xFF1C1E3A), FontWeight.SemiBold)
        }
    }
}

@Composable
fun SectionTitle(title: String, trailing: String? = null, onTrailing: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Label(title, 17.sp, C.text, FontWeight.SemiBold, Modifier.weight(1f, fill = true))
        if (trailing != null) {
            Clickable(onClick = { onTrailing?.invoke() }) { Label(trailing, 12.sp, C.muted) }
        }
    }
}

fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun ProgressBar(fraction: Float, onSeek: ((Float) -> Unit)?, modifier: Modifier = Modifier, height: Dp = 4.dp) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.height(16.dp), contentAlignment = Alignment.CenterStart) {
        val w = maxWidth
        val f = fraction.coerceIn(0f, 1f)
        Box(
            Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(50)).background(Color(0x26FFFFFF)),
        )
        Box(Modifier.width(w * f).height(height).clip(RoundedCornerShape(50)).background(C.accent))
        if (onSeek != null) {
            Box(
                Modifier.fillMaxWidth().height(16.dp).androidxPointerSeek(onSeek),
            )
        }
    }
}

private fun Modifier.androidxPointerSeek(onSeek: (Float) -> Unit): Modifier =
    this.then(
        Modifier.pointerInput(Unit) {
            detectTapGestures { off -> onSeek((off.x / size.width).coerceIn(0f, 1f)) }
        },
    ).then(
        Modifier.pointerInput(Unit) {
            detectHorizontalDragGestures { change, _ ->
                onSeek((change.position.x / size.width).coerceIn(0f, 1f))
            }
        },
    )

package com.zerotext.app.scene

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.zerotext.app.target.ScreenTarget
import com.zerotext.app.tracking.HandFrame
import com.zerotext.app.ui.Palette
import com.zerotext.app.ui.rememberWallClock
import kotlinx.coroutines.delay
import kotlin.math.sin

/**
 * Draws the annotation language over the camera image.
 *
 * Every mark is positioned through the screen homography, so it stays on its token as the camera
 * drifts. The patch is the only saturated colour on the display; everything else is ink, and the
 * quiet marks are quieter still.
 *
 * Each mark is drawn as light on glass rather than as a flat fill: a soft aura under the shape, a
 * short bloom when it arrives (it grows into place instead of popping), a slow breath while it is
 * held, and a fade when it leaves, so a correction moves across the screen instead of blinking.
 */
@Composable
fun AnnotationOverlay(
    annotations: List<Annotation>,
    target: ScreenTarget?,
    frame: HandFrame?,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val layoutCache = remember { mutableMapOf<String, TextLayoutResult>() }

    // Marks that have just left, kept for a moment so they can fade instead of vanishing.
    val ghosts = remember { mutableStateMapOf<String, Ghost>() }
    val seen = remember { mutableMapOf<String, Annotation>() }
    LaunchedEffect(annotations) {
        val now = System.currentTimeMillis()
        val live = annotations.map { it.id }.toHashSet()
        for ((id, mark) in seen.toMap()) {
            if (id !in live) ghosts[id] = Ghost(mark, now)
        }
        seen.clear()
        annotations.forEach { seen[it.id] = it }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(120L)
            if (ghosts.isNotEmpty()) {
                val now = System.currentTimeMillis()
                ghosts.entries.removeAll { now - it.value.leftAtMs > GHOST_MS }
            }
        }
    }

    // Marks are stamped with System.currentTimeMillis(), so their ages are measured on the wall
    // clock. This recomposes once per frame while anything is moving, and not at all when idle.
    val nowMs = rememberWallClock(annotations.isNotEmpty() || ghosts.isNotEmpty())

    Canvas(modifier = modifier) {
        if (annotations.isEmpty() && ghosts.isEmpty()) return@Canvas
        val imageWidth = frame?.imageWidth ?: target?.imageWidth ?: 0
        val imageHeight = frame?.imageHeight ?: target?.imageHeight ?: 0
        val geometry = ViewGeometry(size.width, size.height, imageWidth, imageHeight, false)
        if (!geometry.usable) return@Canvas

        val surfaceInk = if (target?.darkSurface == false) Palette.INK else Palette.PAPER

        // Live marks first, ghosts behind them, all in weight order so the patch ends up on top.
        val drawables = ArrayList<Pair<Annotation, Long?>>(annotations.size + ghosts.size)
        annotations.forEach { drawables.add(it to null) }
        ghosts.values.forEach { drawables.add(it.annotation to it.leftAtMs) }

        for ((annotation, leftAt) in drawables.sortedBy { it.first.kind.rank }) {
            val age = (nowMs - annotation.createdAtMs).toFloat()
            val enter = AnnotationTiming.enterFactor(age)
            val fade = if (leftAt == null) 1f
            else AnnotationTiming.fadeFactor((nowMs - leftAt).toFloat())
            if (enter <= 0.001f || fade <= 0.001f) continue
            when (annotation.kind) {
                MarkKind.PATCH -> drawPatch(annotation, frame, target, geometry, measurer, layoutCache, enter, fade, nowMs)
                MarkKind.POINTER -> drawPointer(annotation, frame, target, geometry, surfaceInk, enter, fade)
                MarkKind.RULE -> drawRule(annotation, frame, target, geometry, surfaceInk, enter, fade)
                MarkKind.BRACKET -> drawBracket(annotation, frame, target, geometry, surfaceInk, enter, fade)
                MarkKind.CONNECTOR -> drawConnector(annotation, frame, target, geometry, surfaceInk, enter, fade, nowMs)
            }
        }
    }
}

private const val GHOST_MS = AnnotationTiming.GHOST_MS
private const val ENTER_MS = AnnotationTiming.ENTER_MS

private data class Ghost(val annotation: Annotation, val leftAtMs: Long)

private fun DrawScope.drawPatch(
    annotation: Annotation,
    frame: HandFrame?,
    target: ScreenTarget?,
    geometry: ViewGeometry,
    measurer: TextMeasurer,
    cache: MutableMap<String, TextLayoutResult>,
    enter: Float,
    fade: Float,
    nowMs: Long
) {
    val v = annotation.anchor.v

    // How many pixels one unit of u is worth at this line, so the patch can be widened to fit a
    // long token instead of shrinking the token until it is unreadable.
    val screenLeft = AnchorResolver.resolve(AnchorRef.ScreenPlane(0f, v), frame, geometry, target) ?: return
    val screenRight = AnchorResolver.resolve(AnchorRef.ScreenPlane(1f, v), frame, geometry, target) ?: return
    val screenWidthPx = kotlin.math.abs(screenRight.x - screenLeft.x)
    if (screenWidthPx <= 0f) return

    val topProbe = AnchorResolver.resolve(AnchorRef.ScreenPlane(0.5f, v - annotation.heightV / 2f), frame, geometry, target) ?: return
    val bottomProbe = AnchorResolver.resolve(AnchorRef.ScreenPlane(0.5f, v + annotation.heightV / 2f), frame, geometry, target) ?: return
    val heightPx = kotlin.math.abs(bottomProbe.y - topProbe.y)
    if (heightPx <= 0f) return

    val token = annotation.token
    var widthU = annotation.widthU
    var fontSizePx = heightPx * 0.62f
    var layout: TextLayoutResult? = null

    if (!token.isNullOrBlank()) {
        layout = measureCached(measurer, cache, token, fontSizePx)
        val needed = layout.size.width / 0.9f
        widthU = (needed / screenWidthPx).coerceIn(annotation.widthU, MAX_PATCH_WIDTH_U)
        if (needed > screenWidthPx * widthU) {
            // Still too wide for the widest patch allowed: shrink, but not into illegibility.
            val scale = (screenWidthPx * widthU * 0.92f) / layout.size.width
            fontSizePx = (fontSizePx * scale).coerceAtLeast(heightPx * 0.45f)
            layout = measureCached(measurer, cache, token, fontSizePx)
        }
    }

    val halfU = widthU / 2f
    val halfV = annotation.heightV / 2f
    val u = annotation.anchor.u
    val topLeft = AnchorResolver.resolve(AnchorRef.ScreenPlane(u - halfU, v - halfV), frame, geometry, target) ?: return
    val topRight = AnchorResolver.resolve(AnchorRef.ScreenPlane(u + halfU, v - halfV), frame, geometry, target) ?: return
    val bottomRight = AnchorResolver.resolve(AnchorRef.ScreenPlane(u + halfU, v + halfV), frame, geometry, target) ?: return
    val bottomLeft = AnchorResolver.resolve(AnchorRef.ScreenPlane(u - halfU, v + halfV), frame, geometry, target) ?: return

    val path = Path().apply {
        moveTo(topLeft.x, topLeft.y)
        lineTo(topRight.x, topRight.y)
        lineTo(bottomRight.x, bottomRight.y)
        lineTo(bottomLeft.x, bottomLeft.y)
        close()
    }

    val centre = Offset(
        (topLeft.x + bottomRight.x) / 2f,
        (topLeft.y + bottomRight.y) / 2f
    )
    // Bloom in: the block grows into place, then breathes very slightly while it is held.
    val grow = 0.86f + 0.14f * enter
    val breath = 0.92f + 0.08f * sin(nowMs / 780f)

    // 1. The light it throws: two soft copies of the block, larger and dimmer.
    scale(1.16f * grow, centre) {
        drawPath(path, Palette.PATCH.copy(alpha = 0.12f * fade * enter * breath))
    }
    scale(1.06f * grow, centre) {
        drawPath(path, Palette.PATCH.copy(alpha = 0.20f * fade * enter))
    }
    // 2. The block itself.
    scale(grow, centre) {
        drawPath(path, Palette.PATCH.copy(alpha = 0.97f * fade * enter))
        // A lit edge, so the block reads as a surface catching light rather than a sticker.
        drawPath(
            path = path,
            color = Palette.PAPER.copy(alpha = 0.30f * fade * enter),
            style = Stroke(1.1.dp.toPx())
        )
    }

    // 3. The corrected token, the one piece of text the product allows.
    val text = layout ?: return
    val layoutSize = text.size
    drawText(
        textLayoutResult = text,
        topLeft = Offset(centre.x - layoutSize.width / 2f, centre.y - layoutSize.height / 2f),
        alpha = fade * enter
    )
}

private fun Density.measureCached(
    measurer: TextMeasurer,
    cache: MutableMap<String, TextLayoutResult>,
    token: String,
    fontSizePx: Float
): TextLayoutResult {
    val key = token + "@" + fontSizePx.toInt()
    return cache.getOrPut(key) {
        measurer.measure(
            AnnotatedString(token),
            style = TextStyle(
                color = Color.White,
                fontSize = fontSizePx.toSp(),
                fontFamily = FontFamily.Monospace
            )
        )
    }
}

private const val MAX_PATCH_WIDTH_U = 0.52f

/** A thin ink line entering from the nearest frame edge, ending in a small square head. */
private fun DrawScope.drawPointer(
    annotation: Annotation,
    frame: HandFrame?,
    target: ScreenTarget?,
    geometry: ViewGeometry,
    ink: Color,
    enter: Float,
    fade: Float
) {
    val resolved = AnchorResolver.resolve(annotation.anchor, frame, geometry, target) ?: return
    val end = Offset(resolved.x, resolved.y)
    val distances = listOf(
        end.x to Offset(0f, end.y),
        (size.width - end.x) to Offset(size.width, end.y),
        end.y to Offset(end.x, 0f),
        (size.height - end.y) to Offset(end.x, size.height)
    )
    val start = distances.minByOrNull { it.first }?.second ?: return
    // The line runs in from the edge rather than appearing along its whole length.
    val tip = Offset(
        start.x + (end.x - start.x) * enter,
        start.y + (end.y - start.y) * enter
    )
    // Light, not a line: a wide soft skirt, a tighter halo, then the core. The stroke fades at the
    // edge it comes in from and is brightest at the head.
    val fadeIn = Brush.linearGradient(
        colors = listOf(ink.copy(alpha = 0f), ink.copy(alpha = 0.9f * fade)),
        start = start,
        end = tip
    )
    drawLine(fadeIn, start, tip, strokeWidth = 9.dp.toPx(), cap = StrokeCap.Round, alpha = 0.10f * fade)
    drawLine(fadeIn, start, tip, strokeWidth = 4.5.dp.toPx(), cap = StrokeCap.Round, alpha = 0.22f * fade)
    drawLine(fadeIn, start, tip, strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
    val head = 4.dp.toPx() * enter
    drawRect(
        color = ink.copy(alpha = 0.95f * fade),
        topLeft = Offset(tip.x - head / 2f, tip.y - head / 2f),
        size = Size(head, head)
    )
}

/** A rule under the statement being pointed at. */
private fun DrawScope.drawRule(
    annotation: Annotation,
    frame: HandFrame?,
    target: ScreenTarget?,
    geometry: ViewGeometry,
    ink: Color,
    enter: Float,
    fade: Float
) {
    val start = AnchorResolver.resolve(annotation.anchor, frame, geometry, target) ?: return
    val end = AnchorResolver.resolve(
        AnchorRef.ScreenPlane(annotation.anchor.u + annotation.widthU, annotation.anchor.v),
        frame, geometry, target
    ) ?: return
    val tip = Offset(
        start.x + (end.x - start.x) * enter,
        start.y + (end.y - start.y) * enter
    )
    val a = Offset(start.x, start.y)
    // A rule of light: bright where it marks, gone at both ends, so it reads as a sweep rather
    // than a strikethrough.
    val sweep = Brush.horizontalGradient(
        colors = listOf(
            ink.copy(alpha = 0f),
            ink.copy(alpha = 0.92f * fade),
            ink.copy(alpha = 0.92f * fade),
            ink.copy(alpha = 0f)
        ),
        startX = a.x,
        endX = tip.x
    )
    drawLine(sweep, a, tip, strokeWidth = 8.dp.toPx(), cap = StrokeCap.Round, alpha = 0.12f * fade)
    drawLine(sweep, a, tip, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round, alpha = 0.20f * fade)
    drawLine(
        brush = sweep,
        start = a,
        end = tip,
        strokeWidth = Palette.RULE_DP.dp.toPx(),
        cap = StrokeCap.Butt
    )
}

/** A quiet L-corner in the line-number gutter, never on code. */
private fun DrawScope.drawBracket(
    annotation: Annotation,
    frame: HandFrame?,
    target: ScreenTarget?,
    geometry: ViewGeometry,
    ink: Color,
    enter: Float,
    fade: Float
) {
    val corner = AnchorResolver.resolve(annotation.anchor, frame, geometry, target) ?: return
    val top = AnchorResolver.resolve(
        AnchorRef.ScreenPlane(annotation.anchor.u, annotation.anchor.v - 0.009f),
        frame, geometry, target
    ) ?: return
    val right = AnchorResolver.resolve(
        AnchorRef.ScreenPlane(annotation.anchor.u + 0.012f, annotation.anchor.v),
        frame, geometry, target
    ) ?: return
    val stroke = ink.copy(alpha = 0.60f * fade * (0.55f + 0.45f * enter))
    val width = Palette.QUIET_STROKE_DP.dp.toPx()
    val c = Offset(corner.x, corner.y)
    drawLine(stroke, c, Offset(corner.x, corner.y + (top.y - corner.y) * enter), strokeWidth = width, cap = StrokeCap.Butt)
    drawLine(stroke, c, Offset(corner.x + (right.x - corner.x) * enter, corner.y), strokeWidth = width, cap = StrokeCap.Butt)
}

/** A dashed quiet line between two dependent places, routed through the gutter, never across text. */
private fun DrawScope.drawConnector(
    annotation: Annotation,
    frame: HandFrame?,
    target: ScreenTarget?,
    geometry: ViewGeometry,
    ink: Color,
    enter: Float,
    fade: Float,
    nowMs: Long
) {
    val other = annotation.to ?: return
    val from = AnchorResolver.resolve(annotation.anchor, frame, geometry, target) ?: return
    val to = AnchorResolver.resolve(other, frame, geometry, target) ?: return
    val gutterX = from.x
    val endY = from.y + (to.y - from.y) * enter
    val path = Path().apply {
        moveTo(from.x, from.y)
        lineTo(gutterX, from.y)
        lineTo(gutterX, endY)
        if (enter >= 0.999f) lineTo(to.x, to.y)
    }
    // The dashes travel, very slowly: the dependency is live, not a printed line.
    val phase = (nowMs / 40f) % 13f
    drawPath(
        path = path,
        color = ink.copy(alpha = 0.60f * fade),
        style = Stroke(
            width = Palette.QUIET_STROKE_DP.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f), phase)
        )
    )
}

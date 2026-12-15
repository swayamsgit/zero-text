package com.zerotext.app.scene

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.zerotext.app.target.ScreenTarget
import com.zerotext.app.tracking.HandFrame
import com.zerotext.app.ui.Palette

/**
 * Draws the annotation language over the camera image.
 *
 * Every mark is positioned through the screen homography, so it stays on its token as the camera
 * drifts. The patch is the only saturated colour on the display; everything else is ink, and the
 * quiet marks are quieter still.
 */
@Composable
fun AnnotationOverlay(
    annotations: List<Annotation>,
    target: ScreenTarget?,
    frame: HandFrame?,
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier = modifier) {
        if (annotations.isEmpty()) return@Canvas
        val imageWidth = frame?.imageWidth ?: target?.imageWidth ?: 0
        val imageHeight = frame?.imageHeight ?: target?.imageHeight ?: 0
        val geometry = ViewGeometry(size.width, size.height, imageWidth, imageHeight, false)
        if (!geometry.usable) return@Canvas

        val surfaceInk = if (target?.darkSurface == false) Palette.INK else Palette.PAPER
        // Draw in weight order so the patch always ends up on top.
        for (annotation in annotations.sortedBy { it.kind.rank }) {
            when (annotation.kind) {
                MarkKind.PATCH -> drawPatch(annotation, frame, target, geometry, measurer)
                MarkKind.POINTER -> drawPointer(annotation, frame, target, geometry, surfaceInk)
                MarkKind.RULE -> drawRule(annotation, frame, target, geometry, surfaceInk)
                MarkKind.BRACKET -> drawBracket(annotation, frame, target, geometry, surfaceInk)
                MarkKind.CONNECTOR -> drawConnector(annotation, frame, target, geometry, surfaceInk)
            }
        }
    }
}

private fun DrawScope.drawPatch(
    annotation: Annotation,
    frame: HandFrame?,
    target: ScreenTarget?,
    geometry: ViewGeometry,
    measurer: TextMeasurer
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
        layout = measurer.measure(
            AnnotatedString(token),
            style = TextStyle(color = Color.White, fontSize = fontSizePx.toSp(), fontFamily = FontFamily.Monospace)
        )
        val needed = layout.size.width / 0.9f
        widthU = (needed / screenWidthPx).coerceIn(annotation.widthU, MAX_PATCH_WIDTH_U)
        if (needed > screenWidthPx * widthU) {
            // Still too wide for the widest patch allowed: shrink, but not into illegibility.
            val scale = (screenWidthPx * widthU * 0.92f) / layout.size.width
            fontSizePx = (fontSizePx * scale).coerceAtLeast(heightPx * 0.45f)
            layout = measurer.measure(
                AnnotatedString(token),
                style = TextStyle(color = Color.White, fontSize = fontSizePx.toSp(), fontFamily = FontFamily.Monospace)
            )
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
    drawPath(path, Palette.PATCH)

    val text = layout ?: return
    val centreX = (topLeft.x + bottomRight.x) / 2f
    val centreY = (topLeft.y + bottomRight.y) / 2f
    drawText(
        textLayoutResult = text,
        topLeft = Offset(centreX - text.size.width / 2f, centreY - text.size.height / 2f)
    )
}

private const val MAX_PATCH_WIDTH_U = 0.52f

/** A thin ink line entering from the nearest frame edge, ending in a small square head. */
private fun DrawScope.drawPointer(
    annotation: Annotation,
    frame: HandFrame?,
    target: ScreenTarget?,
    geometry: ViewGeometry,
    ink: Color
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
    val stroke = ink
    drawLine(stroke, start, end, strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
    val head = 4.dp.toPx()
    drawRect(
        color = stroke,
        topLeft = Offset(end.x - head / 2f, end.y - head / 2f),
        size = androidx.compose.ui.geometry.Size(head, head)
    )
}

/** A rule under the statement being pointed at. */
private fun DrawScope.drawRule(
    annotation: Annotation,
    frame: HandFrame?,
    target: ScreenTarget?,
    geometry: ViewGeometry,
    ink: Color
) {
    val start = AnchorResolver.resolve(annotation.anchor, frame, geometry, target) ?: return
    val end = AnchorResolver.resolve(
        AnchorRef.ScreenPlane(annotation.anchor.u + annotation.widthU, annotation.anchor.v),
        frame, geometry, target
    ) ?: return
    drawLine(
        color = ink,
        start = Offset(start.x, start.y),
        end = Offset(end.x, end.y),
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
    ink: Color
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
    val stroke = ink.copy(alpha = 0.6f)
    val width = Palette.QUIET_STROKE_DP.dp.toPx()
    drawLine(stroke, Offset(corner.x, top.y), Offset(corner.x, corner.y), strokeWidth = width, cap = StrokeCap.Butt)
    drawLine(stroke, Offset(corner.x, corner.y), Offset(right.x, corner.y), strokeWidth = width, cap = StrokeCap.Butt)
}

/** A dashed quiet line between two dependent places, routed through the gutter, never across text. */
private fun DrawScope.drawConnector(
    annotation: Annotation,
    frame: HandFrame?,
    target: ScreenTarget?,
    geometry: ViewGeometry,
    ink: Color
) {
    val other = annotation.to ?: return
    val from = AnchorResolver.resolve(annotation.anchor, frame, geometry, target) ?: return
    val to = AnchorResolver.resolve(other, frame, geometry, target) ?: return
    val gutterX = from.x
    val path = Path().apply {
        moveTo(from.x, from.y)
        lineTo(gutterX, from.y)
        lineTo(gutterX, to.y)
        lineTo(to.x, to.y)
    }
    drawPath(
        path = path,
        color = ink.copy(alpha = 0.6f),
        style = Stroke(
            width = Palette.QUIET_STROKE_DP.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f))
        )
    )
}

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
import androidx.compose.ui.unit.dp
import com.zerotext.app.target.ScreenTarget
import com.zerotext.app.tracking.HandFrame

/**
 * Draws a scene graph over the camera preview. Every shape is resolved against the live
 * tracking frame (hand anchors) or the live screen target (screen-plane anchors), so the
 * drawing follows the thing it belongs to. Shapes whose anchor is not visible are skipped,
 * never drawn at a guess.
 */
@Composable
fun SceneOverlay(
    graph: SceneGraph?,
    frame: HandFrame?,
    target: ScreenTarget?,
    mirrored: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val scene = graph ?: return@Canvas
        val geometry = resolveGeometry(frame, target)
        if (!geometry.usable) return@Canvas

        for (shape in scene.shapes) {
            when (shape) {
                is SceneShape.Stroke -> drawStroke(shape, frame, target, geometry)
                is SceneShape.Arrow -> drawArrow(shape, frame, target, geometry)
                is SceneShape.Ring -> drawRing(shape, frame, target, geometry)
                is SceneShape.ToolLine -> drawToolLine(shape, frame, geometry)
            }
        }
    }
}

/**
 * The preview fills the view and crops the excess, so the mapping needs the image size the
 * coordinates came from. Hand frames carry it; a screen target uses the camera frame the
 * corners were reported in, which the caller passes through the target itself.
 */
private fun DrawScope.resolveGeometry(frame: HandFrame?, target: ScreenTarget?): ViewGeometry {
    val imageWidth = frame?.imageWidth ?: target?.imageWidth ?: 0
    val imageHeight = frame?.imageHeight ?: target?.imageHeight ?: 0
    return ViewGeometry(size.width, size.height, imageWidth, imageHeight, false)
}

private fun DrawScope.drawStroke(
    shape: SceneShape.Stroke,
    frame: HandFrame?,
    target: ScreenTarget?,
    geometry: ViewGeometry
) {
    val start = AnchorResolver.resolve(shape.from, frame, geometry, target) ?: return
    val end = AnchorResolver.resolve(shape.to, frame, geometry, target) ?: return
    val color = parseColor(shape.style.colorHex)
    val width = shape.style.widthDp.dp.toPx()
    val effect = pathEffectFor(shape.style)
    drawLine(color.copy(alpha = 0.20f), Offset(start.x, start.y), Offset(end.x, end.y), strokeWidth = width * 3.4f, cap = StrokeCap.Round)
    drawLine(color, Offset(start.x, start.y), Offset(end.x, end.y), strokeWidth = width, cap = StrokeCap.Round, pathEffect = effect)
    // A small tick at each end reads as a deliberate mark rather than a stray line.
    val direction = (end - start).normalized()
    if (direction.length() > 0.01f) {
        val tick = width * 2.4f
        val down = Vec(0f, tick)
        drawLine(color, Offset(end.x, end.y), Offset(end.x + down.x, end.y + down.y), strokeWidth = width, cap = StrokeCap.Round)
        drawLine(color, Offset(start.x, start.y), Offset(start.x + down.x, start.y + down.y), strokeWidth = width, cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawArrow(
    shape: SceneShape.Arrow,
    frame: HandFrame?,
    target: ScreenTarget?,
    geometry: ViewGeometry
) {
    val start = AnchorResolver.resolve(shape.from, frame, geometry, target) ?: return
    val end = AnchorResolver.resolve(shape.to, frame, geometry, target) ?: return
    val color = parseColor(shape.style.colorHex)
    val strokeWidth = shape.style.widthDp.dp.toPx()
    val effect = pathEffectFor(shape.style)

    val span = end - start
    val control = Vec(
        (start.x + end.x) / 2f - span.y * shape.bend,
        (start.y + end.y) / 2f + span.x * shape.bend
    )
    val path = Path().apply {
        moveTo(start.x, start.y)
        quadraticBezierTo(control.x, control.y, end.x, end.y)
    }
    drawPath(path, color.copy(alpha = 0.22f), style = Stroke(strokeWidth * 3.2f, cap = StrokeCap.Round))
    drawPath(path, color, style = Stroke(strokeWidth, pathEffect = effect, cap = StrokeCap.Round))

    val headDirection = (end - Vec(control.x, control.y)).normalized()
    if (headDirection.length() > 0.01f) {
        val headLength = strokeWidth * 3.4f
        val left = rotate(headDirection, 2.6f) * headLength
        val right = rotate(headDirection, -2.6f) * headLength
        val tip = Offset(end.x, end.y)
        drawLine(color, tip, Offset(end.x + left.x, end.y + left.y), strokeWidth = strokeWidth, cap = StrokeCap.Round)
        drawLine(color, tip, Offset(end.x + right.x, end.y + right.y), strokeWidth = strokeWidth, cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawRing(
    shape: SceneShape.Ring,
    frame: HandFrame?,
    target: ScreenTarget?,
    geometry: ViewGeometry
) {
    val center = AnchorResolver.resolve(shape.at, frame, geometry, target) ?: return
    val color = parseColor(shape.style.colorHex)
    val strokeWidth = shape.style.widthDp.dp.toPx()
    val radius = shape.radiusDp.dp.toPx()
    val effect = pathEffectFor(shape.style)
    drawCircle(
        color = color.copy(alpha = 0.18f),
        radius = radius + strokeWidth * 1.6f,
        center = Offset(center.x, center.y),
        style = Stroke(strokeWidth * 2.6f)
    )
    drawCircle(
        color = color,
        radius = radius,
        center = Offset(center.x, center.y),
        style = Stroke(strokeWidth, pathEffect = effect)
    )
}

private fun DrawScope.drawToolLine(shape: SceneShape.ToolLine, frame: HandFrame?, geometry: ViewGeometry) {
    val segment = AnchorResolver.toolSegment(shape.axis, frame, geometry) ?: return
    val color = parseColor(shape.style.colorHex)
    val strokeWidth = shape.style.widthDp.dp.toPx()
    drawLine(
        color = color.copy(alpha = 0.2f),
        start = Offset(segment.first.x, segment.first.y),
        end = Offset(segment.second.x, segment.second.y),
        strokeWidth = strokeWidth * 3.2f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = color,
        start = Offset(segment.first.x, segment.first.y),
        end = Offset(segment.second.x, segment.second.y),
        strokeWidth = strokeWidth,
        cap = StrokeCap.Round
    )
}

private fun pathEffectFor(style: ShapeStyle): PathEffect? =
    if (style.dashed) PathEffect.dashPathEffect(floatArrayOf(16f, 12f)) else null

private fun rotate(v: Vec, radians: Float): Vec {
    val c = kotlin.math.cos(radians)
    val s = kotlin.math.sin(radians)
    return Vec(v.x * c - v.y * s, v.x * s + v.y * c)
}

private fun parseColor(hex: String): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (t: Throwable) {
    Color(0xFF00E5FF)
}

package com.zerotext.app.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import com.zerotext.app.scene.Vec
import com.zerotext.app.scene.ViewGeometry
import com.zerotext.app.target.ScreenTarget
import com.zerotext.app.tracking.HandFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The film the camera image sits in.
 *
 * Three things, all of them light rather than interface:
 *
 *  - a grade: the shadows cool, a warm pool over the work, the corners rolling off;
 *  - grain: a fine, moving texture, so the frame reads as shot rather than as a sensor dump;
 *  - the lock: four corner brackets that fly in and snap onto the screen the moment the app has
 *    something to hold on to, trace its edge once, then settle to a slow breath.
 *
 * Nothing here is text and nothing here is chrome. All of it sits under the marks, so the
 * annotation language still owns the loudest thing on the display.
 */
object Film {
    /** Where the shadows are pulled: a cold, slightly blue black. */
    val SHADOW = Color(0xFF050C12)

    /** Where the light is: warm, low, the colour of a desk lamp rather than a screen. */
    val LIGHT = Color(0xFFFFE7C4)

    /** The reticle on a dark editor. On a light one it is ink, same as the marks. */
    val RETICLE = Color(0xFFF2F5F7)

    const val GRAIN_ALPHA = 0.055f
    const val VIGNETTE = 0.50f
}

/**
 * A frame clock for overlays that need per-frame motion. Returns milliseconds and updates once per
 * drawn frame while [active]; when nothing is moving the clock stops, so an idle surface is free.
 */
@Composable
fun rememberFrameClock(active: Boolean = true): Long {
    var now by remember { mutableLongStateOf(0L) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (true) {
            withFrameMillis { now = it }
        }
    }
    return now
}

/**
 * Wall-clock milliseconds, updated once per drawn frame. Marks are stamped with
 * [System.currentTimeMillis], so anything that measures their age has to be on the same clock;
 * the monotonic frame clock is not.
 */
@Composable
fun rememberWallClock(active: Boolean = true): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (true) {
            withFrameMillis { now = System.currentTimeMillis() }
        }
    }
    return now
}

@Composable
fun FilmSurface(
    frame: HandFrame?,
    target: ScreenTarget?,
    modifier: Modifier = Modifier,
    scanning: Boolean = false
) {
    val grain = remember { grainTexture() }
    var grainStep by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        // Twelve moves a second reads as grain; thirty reads as television snow.
        while (true) {
            delay(78L)
            grainStep++
        }
    }

    // The lock: 0 when there is nothing to hold on to, 1 when the screen is held.
    val lock = remember { Animatable(0f) }
    val trace = remember { Animatable(0f) }
    val held = target != null
    LaunchedEffect(held) {
        if (held) {
            lock.snapTo(0f)
            trace.snapTo(0f)
            launch { lock.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = 380f)) }
            launch { trace.animateTo(1f, tween(560, easing = FastOutSlowInEasing)) }
        } else {
            trace.snapTo(0f)
            lock.animateTo(0f, tween(420))
        }
    }

    // The clock only needs to run while there is a screen to hold; the grain has its own tick.
    val clock = rememberFrameClock(target != null)
    val t = (clock % 600_000L).toFloat()

    Box(modifier = modifier) {
        // The grade never changes, so it is its own canvas: it is drawn when the size changes,
        // not on every frame the grain moves.
        Canvas(Modifier.fillMaxSize()) { drawGrade() }
        Canvas(Modifier.fillMaxSize()) {
            drawGrain(grain, grainStep)
            drawLockOn(target, frame, t, lock.value, trace.value, scanning)
        }
    }
}

/** The grade. Plain alpha layers only: the preview is a TextureView beneath this canvas. */
private fun DrawScope.drawGrade() {
    // 1. Cool the whole frame a touch, so paper and highlights read warm against it.
    drawRect(Film.SHADOW.copy(alpha = 0.16f))

    // 2. A warm pool over the middle of the frame, where the work is.
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Film.LIGHT.copy(alpha = 0.075f), Color.Transparent),
            center = Offset(size.width * 0.5f, size.height * 0.46f),
            radius = size.maxDimension * 0.60f
        )
    )

    // 3. The corners roll off, the way a lens does.
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Color.Transparent, Color.Transparent, Film.SHADOW.copy(alpha = Film.VIGNETTE)),
            center = Offset(size.width * 0.5f, size.height * 0.5f),
            radius = size.maxDimension * 0.68f
        )
    )

    // 4. A hair of colour fringe at the sides. Almost nothing, which is the point: it is the
    //    edge of a lens rather than a filter over the picture.
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFF7FE9FF).copy(alpha = 0.05f), Color.Transparent),
            startX = 0f,
            endX = size.width * 0.10f
        ),
        size = Size(size.width * 0.10f, size.height)
    )
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, Color(0xFFFFB4D8).copy(alpha = 0.045f)),
            startX = size.width * 0.90f,
            endX = size.width
        ),
        topLeft = Offset(size.width * 0.90f, 0f),
        size = Size(size.width * 0.10f, size.height)
    )

    // 5. Top and bottom falloff, so the surface has an edge without drawing one.
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Film.SHADOW.copy(alpha = 0.34f), Color.Transparent),
            startY = 0f,
            endY = size.height * 0.17f
        )
    )
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, Film.SHADOW.copy(alpha = 0.30f)),
            startY = size.height * 0.85f,
            endY = size.height
        )
    )
}

private fun DrawScope.drawGrain(grain: ImageBitmap?, step: Long) {
    if (grain == null) return
    val brush = ShaderBrush(ImageShader(grain, TileMode.Repeated, TileMode.Repeated))
    // Deterministic per-step jitter: no allocation inside a draw.
    val dx = ((step * 73L) % 256L).toFloat()
    val dy = ((step * 151L) % 256L).toFloat()
    translate(dx, dy) {
        drawRect(
            brush = brush,
            topLeft = Offset(-256f, -256f),
            size = Size(size.width + 512f, size.height + 512f),
            alpha = Film.GRAIN_ALPHA
        )
    }
}

/**
 * The lock-on: four brackets, one per corner of the screen the app has found, a single trace of its
 * edge when the lock is new, and one ring that lands with it. While the screen is held the brackets
 * breathe very slightly, each corner a little out of phase, so the reticle feels held rather than
 * stamped. When the target is lost they retract instead of vanishing.
 */
private fun DrawScope.drawLockOn(
    target: ScreenTarget?,
    frame: HandFrame?,
    timeMs: Float,
    lock: Float,
    trace: Float,
    scanning: Boolean
) {
    val t = target ?: return
    if (!t.valid || lock <= 0.001f) return
    val imageWidth = frame?.imageWidth ?: t.imageWidth
    val imageHeight = frame?.imageHeight ?: t.imageHeight
    val geometry = ViewGeometry(size.width, size.height, imageWidth, imageHeight, false)
    if (!geometry.usable) return
    val corners = listOf(
        t.toView(0f, 0f, geometry),
        t.toView(1f, 0f, geometry),
        t.toView(1f, 1f, geometry),
        t.toView(0f, 1f, geometry)
    ).filterNotNull()
    if (corners.size != 4) return

    val ink = if (t.darkSurface) Film.RETICLE else Palette.INK
    val stroke = 1.4.dp.toPx()
    val centre = Vec(
        corners.map { it.x }.average().toFloat(),
        corners.map { it.y }.average().toFloat()
    )

    // The ring that lands with the lock, then leaves.
    val ringRadius = (10f + 74f * lock) * density
    drawCircle(
        color = ink.copy(alpha = 0.28f * (1f - lock)),
        radius = ringRadius,
        center = Offset(centre.x, centre.y),
        style = Stroke(width = 1.2.dp.toPx())
    )

    // The arms.
    for (i in 0 until 4) {
        val corner = corners[i]
        val next = corners[(i + 1) % 4]
        val prev = corners[(i + 3) % 4]
        val toNext = (next - corner).normalized()
        val toPrev = (prev - corner).normalized()
        val out = (corner - centre).normalized()

        // Off the screen and closing in while the lock lands.
        val approach = out * ((1f - lock) * 34f * density)
        // A breath of drift once it is held, out of phase per corner.
        val drift = out * (0.9.dp.toPx() * kotlin.math.sin(timeMs / 1200f + i * 1.7f))
        val origin = Offset(corner.x + approach.x + drift.x, corner.y + approach.y + drift.y)

        val lengthNext = (next - corner).length() * 0.17f * lock
        val lengthPrev = (prev - corner).length() * 0.17f * lock
        val a = Offset(origin.x + toNext.x * lengthNext, origin.y + toNext.y * lengthNext)
        val b = Offset(origin.x + toPrev.x * lengthPrev, origin.y + toPrev.y * lengthPrev)

        val glow = 0.10f * lock
        drawLine(ink.copy(alpha = glow), origin, a, strokeWidth = stroke * 4.5f, cap = StrokeCap.Round)
        drawLine(ink.copy(alpha = glow), origin, b, strokeWidth = stroke * 4.5f, cap = StrokeCap.Round)
        drawLine(ink.copy(alpha = 0.62f * lock), origin, a, strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(ink.copy(alpha = 0.62f * lock), origin, b, strokeWidth = stroke, cap = StrokeCap.Round)
        // The point that actually found the screen.
        drawCircle(ink.copy(alpha = 0.8f * lock), radius = 1.2.dp.toPx(), center = origin)
    }

    // While it is reading the screen, a band of light travels down it. A whisper of light, not a
    // scanner graphic: it says the app is looking at your code right now.
    if (scanning && lock > 0.4f) {
        val top = corners.minOf { it.y }
        val bottom = corners.maxOf { it.y }
        val phase = (timeMs % 2600f) / 2600f
        val y = top + (bottom - top) * phase
        val quad = Path().apply {
            moveTo(corners[0].x, corners[0].y)
            for (i in 1 until 4) lineTo(corners[i].x, corners[i].y)
            close()
        }
        clipPath(quad) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        ink.copy(alpha = 0.06f * lock),
                        ink.copy(alpha = 0.12f * lock),
                        ink.copy(alpha = 0.06f * lock),
                        Color.Transparent
                    ),
                    startY = y - 46.dp.toPx(),
                    endY = y + 46.dp.toPx()
                ),
                topLeft = Offset(0f, y - 46.dp.toPx()),
                size = Size(size.width, 92.dp.toPx())
            )
        }
    }

    // One trace of the edge, drawing itself on, then gone.
    if (trace > 0f && trace < 0.999f) {
        val path = Path().apply {
            moveTo(corners[0].x, corners[0].y)
            for (i in 1 until 4) lineTo(corners[i].x, corners[i].y)
            close()
        }
        val measure = PathMeasure()
        measure.setPath(path, false)
        val segment = Path()
        if (measure.getSegment(0f, measure.length * trace, segment, true)) {
            drawPath(segment, ink.copy(alpha = 0.85f * lock), style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

/** The grain: one small texture, tiled and moved every tick. Built once per process. */
private fun grainTexture(size: Int = 256): ImageBitmap? = runCatching {
    val pixels = IntArray(size * size)
    val random = java.util.Random(0x5EED)
    for (i in pixels.indices) {
        val v = random.nextInt(256)
        val alpha = kotlin.math.abs(v - 128) * 2
        val tone = if (v > 128) 0xFF else 0x00
        pixels[i] = (alpha shl 24) or (tone shl 16) or (tone shl 8) or tone
    }
    Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
}.getOrNull()

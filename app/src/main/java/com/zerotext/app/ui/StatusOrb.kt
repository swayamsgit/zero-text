package com.zerotext.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The whole status vocabulary: one light at the bottom centre, fixed to the phone, and nothing else
 * on screen changes between its states.
 *
 * It is drawn as light rather than as a glyph: a warm core with a halo around it, a contact shadow
 * under it so it sits on the glass with some weight, and a small ring that lands whenever the state
 * changes, so the surface moves through listening, thinking and answering instead of cutting.
 *
 *  - REST: an ember. Almost out, still breathing.
 *  - LISTENING: the core with two ticks flanking it, the halo on a slow breath.
 *  - THINKING: a quarter of light sweeping around the core with a tail behind it.
 *  - SPEAKING: the same sweep, faster and brighter, with rings leaving it on the voice's rhythm.
 *
 * There is no chrome, no frame, no label. The camera image is still the whole screen.
 */
enum class OrbState { REST, LISTENING, THINKING, SPEAKING }

private val CORE = Color(0xFFFFF7EC)
private val WARM = Color(0xFFFFD9A0)

@Composable
fun StatusOrb(state: OrbState, modifier: Modifier = Modifier) {
    val clock = rememberFrameClock()

    // One ring lands on every state change: the transition is a movement, not a cut.
    val arrival = remember { Animatable(0f) }
    LaunchedEffect(state) {
        arrival.snapTo(0f)
        arrival.animateTo(1f, tween(720, easing = FastOutSlowInEasing))
    }

    Canvas(modifier = modifier) {
        // Wrapped: a phone that has been up for days would lose the phase to float precision.
        val t = (clock % 600_000L).toFloat()
        val centre = Offset(size.width / 2f, size.height / 2f)
        val unit = size.minDimension / 96f

        // Slow breath, faster while it is speaking.
        val breathPeriod = when (state) {
            OrbState.SPEAKING -> 900f
            OrbState.THINKING -> 1500f
            OrbState.LISTENING -> 2800f
            OrbState.REST -> 5200f
        }
        val breath = 0.5f + 0.5f * sin(t / breathPeriod * 2f * PI.toFloat())

        // A drift of a fraction of a pixel: the light is alive, not a decal.
        val drift = Offset(0f, sin(t / 1900f) * 0.7f * unit)

        val energy = when (state) {
            OrbState.SPEAKING -> 1f
            OrbState.THINKING -> 0.8f
            OrbState.LISTENING -> 0.65f
            OrbState.REST -> 0.28f
        }

        val core = centre + drift

        // 1. Weight: a soft contact shadow, so the light sits on the glass instead of floating.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.Black.copy(alpha = 0.22f * (0.6f + 0.4f * energy)), Color.Transparent),
                center = Offset(core.x, core.y + 3f * unit),
                radius = 15f * unit
            ),
            radius = 15f * unit,
            center = Offset(core.x, core.y + 3f * unit)
        )

        // 2. Halo: the light the orb throws.
        val haloRadius = (17f + 7f * breath + 6f * energy) * unit
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    WARM.copy(alpha = 0.20f * energy * (0.75f + 0.25f * breath)),
                    WARM.copy(alpha = 0.07f * energy),
                    Color.Transparent
                ),
                center = core,
                radius = haloRadius
            ),
            radius = haloRadius,
            center = core
        )

        // 3. The sweep, for thinking and speaking.
        if (state == OrbState.THINKING || state == OrbState.SPEAKING) {
            val spin = (t / if (state == OrbState.SPEAKING) 720f else 1250f) * 360f % 360f
            val arcRadius = 15.5f * unit
            rotate(spin, core) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color.Transparent,
                            WARM.copy(alpha = 0.15f * energy),
                            WARM.copy(alpha = 0.85f * energy)
                        ),
                        center = core
                    ),
                    startAngle = 0f,
                    sweepAngle = 255f,
                    useCenter = false,
                    topLeft = Offset(core.x - arcRadius, core.y - arcRadius),
                    size = Size(arcRadius * 2f, arcRadius * 2f),
                    style = Stroke(1.7f * unit, cap = StrokeCap.Round)
                )
            }
            // The head of the sweep, where the light is brightest.
            val headAngle = ((spin + 255f) * PI.toFloat() / 180f)
            val head = Offset(
                core.x + arcRadius * cos(headAngle),
                core.y + arcRadius * sin(headAngle)
            )
            drawCircle(WARM.copy(alpha = 0.30f * energy), 5.5f * unit, head)
            drawCircle(CORE.copy(alpha = 0.95f * energy), 1.6f * unit, head)
        }

        // 4. Rings leaving it while it speaks, on the rhythm of the voice.
        if (state == OrbState.SPEAKING) {
            for (k in 0 until 2) {
                val phase = ((t / 950f) + k * 0.5f) % 1f
                val radius = (9f + 19f * phase) * unit
                val ring = WARM.copy(alpha = 0.45f * (1f - phase) * (1f - phase))
                // Two strokes, wide and dim then narrow and brighter: a pulse of light rather
                // than a drawn circle.
                drawCircle(ring.copy(alpha = ring.alpha * 0.45f), radius, core, style = Stroke(3.2f * unit))
                drawCircle(ring, radius, core, style = Stroke(1.1f * unit))
            }
        }

        // 5. Listening: a faint ring around the light, and the two ticks, breathing with the halo.
        if (state == OrbState.LISTENING) {
            val gap = 10f * unit
            val half = (3.6f + 1.4f * breath) * unit
            val alpha = 0.45f + 0.35f * breath
            for (sign in listOf(-1f, 1f)) {
                drawLine(
                    color = WARM.copy(alpha = alpha),
                    start = Offset(core.x + sign * gap, core.y - half),
                    end = Offset(core.x + sign * gap, core.y + half),
                    strokeWidth = 1.5f * unit,
                    cap = StrokeCap.Round
                )
            }
        }

        // 6. The core itself: a hot centre falling off to warm.
        val coreRadius = (5.2f + 0.9f * breath * energy) * unit
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    CORE.copy(alpha = 0.35f + 0.65f * energy),
                    CORE.copy(alpha = 0.85f * energy),
                    WARM.copy(alpha = 0.55f * energy),
                    Color.Transparent
                ),
                center = core,
                radius = coreRadius * 1.9f
            ),
            radius = coreRadius * 1.9f,
            center = core
        )

        // 7. A hot centre: the point the light comes from.
        drawCircle(CORE.copy(alpha = 0.55f + 0.45f * energy), radius = 1.9f * unit, center = core)

        // 8. The ring that lands on a state change.
        val p = arrival.value
        if (p < 0.999f) {
            drawCircle(
                color = CORE.copy(alpha = 0.40f * (1f - p) * (1f - p)),
                radius = (5f + 30f * p) * unit,
                center = core,
                style = Stroke(1.3f * unit)
            )
        }
    }
}

/** Kept for the debug surface: the same vocabulary, drawn flat, without motion. */
fun DrawScope.drawOrbGlyph(state: OrbState, centre: Offset, unit: Float) {
    drawCircle(CORE.copy(alpha = 0.9f), 3.2f * unit, centre)
    if (state == OrbState.THINKING || state == OrbState.SPEAKING) {
        drawCircle(
            color = WARM.copy(alpha = 0.8f),
            radius = 9f * unit,
            center = centre,
            style = Stroke(2f * unit, cap = StrokeCap.Round)
        )
    }
}

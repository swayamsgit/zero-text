package com.zerotext.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp

/**
 * The whole status vocabulary, per the approved design: one mark at the bottom centre, fixed to
 * the phone, and nothing else changes on screen between its states.
 *
 *  - REST: a 6px dot.
 *  - LISTENING: the dot with two 1.5px ticks flanking it.
 *  - THINKING: a 2px three-quarter arc rotating around the same centre.
 *
 * There is no chrome, no frame, no label. The camera image is the whole screen.
 */
enum class OrbState { REST, LISTENING, THINKING, SPEAKING }

@Composable
fun StatusOrb(state: OrbState, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "orb")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1_100, easing = LinearEasing), RepeatMode.Restart),
        label = "spin"
    )

    Canvas(modifier = modifier) {
        val centre = Offset(size.width / 2f, size.height / 2f)
        val dotRadius = 3.dp.toPx()
        val ink = Palette.INK

        when (state) {
            OrbState.REST -> drawCircle(ink, dotRadius, centre)

            OrbState.LISTENING -> {
                drawCircle(ink, dotRadius, centre)
                val gap = 7.dp.toPx()
                val tickHeight = 7.dp.toPx()
                val tick = 1.5.dp.toPx()
                drawLine(
                    color = ink,
                    start = Offset(centre.x - gap, centre.y - tickHeight / 2f),
                    end = Offset(centre.x - gap, centre.y + tickHeight / 2f),
                    strokeWidth = tick,
                    cap = StrokeCap.Square
                )
                drawLine(
                    color = ink,
                    start = Offset(centre.x + gap, centre.y - tickHeight / 2f),
                    end = Offset(centre.x + gap, centre.y + tickHeight / 2f),
                    strokeWidth = tick,
                    cap = StrokeCap.Square
                )
            }

            OrbState.THINKING, OrbState.SPEAKING -> {
                val radius = 9.dp.toPx()
                rotate(spin, centre) {
                    drawArc(
                        color = ink,
                        startAngle = 0f,
                        sweepAngle = 270f,
                        useCenter = false,
                        topLeft = Offset(centre.x - radius, centre.y - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }
    }
}

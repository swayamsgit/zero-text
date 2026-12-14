package com.zerotext.app.scene

import com.zerotext.app.tracking.Side

/** Tiny vector type so the geometry maths stays testable off device. */
data class Vec(val x: Float, val y: Float) {
    operator fun plus(other: Vec) = Vec(x + other.x, y + other.y)
    operator fun minus(other: Vec) = Vec(x - other.x, y - other.y)
    operator fun times(k: Float) = Vec(x * k, y * k)
    fun length(): Float = kotlin.math.sqrt(x * x + y * y)
    fun normalized(): Vec {
        val l = length()
        return if (l < 1e-5f) Vec(0f, 0f) else Vec(x / l, y / l)
    }
}

/**
 * Where a shape is pinned.
 *
 * [ScreenPlane] is the one that matters for the coding demo: coordinates in the rectified
 * plane of the laptop screen, so an underline sits on a code line and follows it as the
 * camera moves. [HandPoint] and [ToolAxis] follow MediaPipe landmarks and are used by the
 * plug procedure. [ScreenPoint] is raw view coordinates, for debugging only.
 */
sealed interface AnchorRef {
    data class ScreenPlane(val u: Float, val v: Float) : AnchorRef

    data class HandPoint(
        val side: Side = Side.EITHER,
        val landmark: Int,
        val dx: Float = 0f,
        val dy: Float = 0f
    ) : AnchorRef

    data class ScreenPoint(val nx: Float, val ny: Float) : AnchorRef

    data class ToolAxis(
        val side: Side = Side.EITHER,
        val from: Int = 4,
        val to: Int = 8,
        val extend: Float = 0f
    ) : AnchorRef
}

data class ShapeStyle(
    val colorHex: String = "#00E5FF",
    val widthDp: Float = 3f,
    val dashed: Boolean = false
)

/** Label-free by construction: there is no text field anywhere in this model. */
sealed interface SceneShape {
    val style: ShapeStyle

    /** A straight line between two anchors: the underline under a line of code. */
    data class Stroke(
        val from: AnchorRef,
        val to: AnchorRef,
        override val style: ShapeStyle = ShapeStyle()
    ) : SceneShape

    data class Arrow(
        val from: AnchorRef,
        val to: AnchorRef,
        override val style: ShapeStyle = ShapeStyle(),
        val bend: Float = 0.18f
    ) : SceneShape

    data class Ring(
        val at: AnchorRef,
        val radiusDp: Float = 34f,
        override val style: ShapeStyle = ShapeStyle()
    ) : SceneShape

    data class ToolLine(
        val axis: AnchorRef.ToolAxis,
        override val style: ShapeStyle = ShapeStyle()
    ) : SceneShape
}

data class SceneGraph(
    val shapes: List<SceneShape>,
    val ttlMillis: Long = 5_000L,
    val stepId: String? = null
) {
    val isEmpty: Boolean get() = shapes.isEmpty()
}

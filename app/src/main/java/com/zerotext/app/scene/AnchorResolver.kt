package com.zerotext.app.scene

import com.zerotext.app.target.ScreenTarget
import com.zerotext.app.tracking.HandFrame

/**
 * Resolves a scene-graph anchor to a view point.
 *
 * Returns null when the anchor cannot be resolved, so the renderer drops that shape instead
 * of drawing it in the wrong place. Screen-plane anchors need a live [ScreenTarget]; hand
 * anchors need a live [HandFrame].
 */
object AnchorResolver {

    fun resolve(
        anchor: AnchorRef,
        frame: HandFrame?,
        geometry: ViewGeometry,
        target: ScreenTarget? = null
    ): Vec? = when (anchor) {
        is AnchorRef.ScreenPoint -> {
            if (!geometry.usable) null
            else Vec(anchor.nx * geometry.viewWidth, anchor.ny * geometry.viewHeight)
        }
        is AnchorRef.ScreenPlane -> target?.toView(anchor.u, anchor.v, geometry)
        is AnchorRef.HandPoint -> {
            val hand = frame?.hand(anchor.side)
            val point = hand?.at(anchor.landmark)
            if (hand == null || point == null) null
            else geometry.imageToView(point.x + anchor.dx, point.y + anchor.dy)
        }
        is AnchorRef.ToolAxis -> toolSegment(anchor, frame, geometry)?.second
    }

    /**
     * The tool segment as (start, tip). The start is the first tracked point, the tip is the
     * second tracked point pushed out by [AnchorRef.ToolAxis.extend] grip lengths.
     */
    fun toolSegment(axis: AnchorRef.ToolAxis, frame: HandFrame?, geometry: ViewGeometry): Pair<Vec, Vec>? {
        val hand = frame?.hand(axis.side) ?: return null
        val from = hand.at(axis.from) ?: return null
        val to = hand.at(axis.to) ?: return null
        val start = geometry.imageToView(from.x, from.y)
        val end = geometry.imageToView(to.x, to.y)
        val direction = (end - start).normalized()
        val grip = (end - start).length()
        val tip = if (grip < 1e-4f) end else end + direction * (grip * axis.extend)
        return start to tip
    }
}

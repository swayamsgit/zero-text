package com.zerotext.app.scene

/**
 * The annotation language: four mark types, one hierarchy.
 *
 * | mark | weight | job |
 * | --- | --- | --- |
 * | PATCH | loudest, the only saturated colour | a solid block sitting exactly on the wrong token, with the corrected token inside |
 * | POINTER | medium | a thin ink line entering from the nearest frame edge to a small square head |
 * | RULE | medium | a rule under the statement being pointed at |
 * | BRACKET | quiet | an L-corner in the line-number gutter, never on code |
 * | CONNECTOR | quietest | a dashed line between two places that depend on each other, routed through the gutter |
 *
 * Everything is positioned in the screen's coordinate system, so a mark stays on its token as
 * the camera drifts.
 */
enum class MarkKind(val rank: Int) {
    PATCH(5),
    POINTER(4),
    RULE(3),
    BRACKET(2),
    CONNECTOR(1);

    /** Quiet marks are the ones that can be evicted when the screen gets busy. */
    val quiet: Boolean get() = rank <= RULE.rank
}

data class Annotation(
    val id: String,
    val kind: MarkKind,
    /** Where the mark attaches, in screen coordinates. */
    val anchor: AnchorRef.ScreenPlane,
    /** Second end, for connectors. */
    val to: AnchorRef.ScreenPlane? = null,
    /** PATCH only: the corrected token that sits inside the block. */
    val token: String? = null,
    /** Width of the mark along the line, as a fraction of screen width. */
    val widthU: Float = 0.24f,
    /** Height of the mark, as a fraction of screen height. */
    val heightV: Float = 0.028f,
    val createdAtMs: Long = 0L
)

/**
 * Composes the marks for one defect report. The model's job is to say what is wrong and on which
 * line; the shape of the correction is decided here, in one place, so the language stays
 * consistent across every frame and every defect.
 *
 * @param lineIndex zero-based line inside the visible code block.
 * @param token the corrected token for a patch, or null to skip the patch.
 * @param relatedLineIndex a second line this one depends on, for the connector.
 */
object AnnotationComposer {

    fun forDefect(
        target: ScreenTargetLike,
        lineIndex: Int,
        defectId: String,
        token: String?,
        relatedLineIndex: Int?,
        nowMs: Long,
        lineVOverride: Float? = null
    ): List<Annotation> {
        val marks = ArrayList<Annotation>(5)
        val lineV = lineVOverride ?: target.lineV(lineIndex)

        if (!token.isNullOrBlank()) {
            marks += Annotation(
                id = "patch:$lineIndex",
                kind = MarkKind.PATCH,
                anchor = AnchorRef.ScreenPlane(0.34f, lineV),
                token = token,
                widthU = 0.26f,
                heightV = 0.03f,
                createdAtMs = nowMs
            )
        }
        // The rule sits under the statement, clear of the patch, and the pointer aims at the
        // start of that rule rather than into the middle of the patch.
        val ruleV = lineV + 0.026f
        marks += Annotation(
            id = "pointer:$lineIndex",
            kind = MarkKind.POINTER,
            anchor = AnchorRef.ScreenPlane(0.06f, ruleV),
            createdAtMs = nowMs
        )
        marks += Annotation(
            id = "rule:$lineIndex",
            kind = MarkKind.RULE,
            anchor = AnchorRef.ScreenPlane(0.06f, ruleV),
            widthU = 0.86f,
            createdAtMs = nowMs
        )
        marks += Annotation(
            id = "bracket:$lineIndex",
            kind = MarkKind.BRACKET,
            anchor = AnchorRef.ScreenPlane(0.02f, lineV),
            createdAtMs = nowMs
        )
        if (relatedLineIndex != null && relatedLineIndex != lineIndex) {
            marks += Annotation(
                id = "connector:$lineIndex:$relatedLineIndex",
                kind = MarkKind.CONNECTOR,
                anchor = AnchorRef.ScreenPlane(GUTTER_U, lineV),
                to = AnchorRef.ScreenPlane(GUTTER_U, target.lineV(relatedLineIndex)),
                createdAtMs = nowMs
            )
        }
        return marks
    }

    const val GUTTER_U = 0.035f
}

/** The bit of a screen target the composer needs, so it can be tested without Android. */
interface ScreenTargetLike {
    fun lineV(lineIndex: Int): Float
}

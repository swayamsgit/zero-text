package com.zerotext.app.scene

import com.zerotext.app.tracking.Side
import org.json.JSONArray
import org.json.JSONObject

/**
 * Parses the scene graph the Live model sends back from its draw_diagram call.
 *
 * The parser is deliberately strict about one thing: the product renders no text, so any
 * textual field a model sneaks into a shape is counted and dropped rather than drawn.
 */
object SceneGraphParser {

    data class Result(
        val graph: SceneGraph?,
        val droppedTextFields: Int = 0,
        val droppedShapes: Int = 0,
        val error: String? = null
    )

    private val TEXT_KEYS = listOf("label", "text", "title", "caption", "annotation", "words", "name")
    private val COLOR_PATTERN = Regex("^#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")
    private const val MAX_SHAPES = 12
    private const val MAX_LANDMARK = 20

    fun parse(argsJson: String, stepId: String? = null): Result {
        val obj = try {
            JSONObject(argsJson)
        } catch (t: Throwable) {
            return Result(null, error = "not a JSON object: ${t.message}")
        }
        return parse(obj, stepId)
    }

    fun parse(obj: JSONObject, stepId: String? = null): Result {
        val shapesJson: JSONArray = obj.optJSONArray("shapes") ?: return Result(null, error = "no shapes array")
        val shapes = ArrayList<SceneShape>(shapesJson.length())
        var droppedText = 0
        var droppedShapes = 0

        for (i in 0 until shapesJson.length()) {
            if (shapes.size >= MAX_SHAPES) break
            val shapeJson = shapesJson.optJSONObject(i) ?: continue
            droppedText += countTextFields(shapeJson)
            val shape = parseShape(shapeJson)
            if (shape == null) droppedShapes++ else shapes += shape
        }

        val ttl = obj.optDouble("ttl_ms", 5_000.0).toLong().coerceIn(800L, 15_000L)
        if (shapes.isEmpty()) {
            return Result(null, droppedText, droppedShapes, "no drawable shapes")
        }
        return Result(SceneGraph(shapes, ttl, stepId), droppedText, droppedShapes, null)
    }

    private fun countTextFields(json: JSONObject): Int {
        var count = 0
        for (key in TEXT_KEYS) {
            val value = json.opt(key)
            if (value is String && value.isNotBlank()) count++
        }
        return count
    }

    private fun parseShape(json: JSONObject): SceneShape? {
        val style = parseStyle(json)
        return when (json.optString("kind").lowercase()) {
            "arrow" -> {
                val from = parseAnchor(json.optJSONObject("from")) ?: return null
                val to = parseAnchor(json.optJSONObject("to")) ?: return null
                val bend = json.optDouble("bend", 0.18).toFloat().coerceIn(-0.8f, 0.8f)
                SceneShape.Arrow(from, to, style, bend)
            }
            "ring", "circle" -> {
                val at = parseAnchor(json.optJSONObject("at")) ?: parseAnchor(json) ?: return null
                val radius = json.optDouble("radius_dp", 34.0).toFloat().coerceIn(8f, 220f)
                SceneShape.Ring(at, radius, style)
            }
            "stroke", "underline", "line" -> {
                // A model often sends one point and no length. A short underline from that point
                // still marks the line it meant, which is better than drawing nothing.
                val from = parseAnchor(json.optJSONObject("from")) ?: parseAnchor(json) ?: return null
                val to = parseAnchor(json.optJSONObject("to")) ?: offset(from, 0.18f, 0f)
                SceneShape.Stroke(from, to, style)
            }
            "tool_axis", "tool" -> {
                val fromAnchor = parseAnchor(json.optJSONObject("from"))
                val toAnchor = parseAnchor(json.optJSONObject("to"))
                val fromLandmark = (fromAnchor as? AnchorRef.HandPoint)?.landmark ?: 4
                val toLandmark = (toAnchor as? AnchorRef.HandPoint)?.landmark ?: 8
                val side = (fromAnchor as? AnchorRef.HandPoint)?.side ?: Side.EITHER
                val extend = json.optDouble("extend", 1.0).toFloat().coerceIn(0f, 4f)
                SceneShape.ToolLine(AnchorRef.ToolAxis(side, fromLandmark, toLandmark, extend), style)
            }
            else -> null
        }
    }

    private fun parseStyle(json: JSONObject): ShapeStyle {
        val rawColor = json.optString("color", "")
        val color = if (COLOR_PATTERN.matches(rawColor)) rawColor else "#00E5FF"
        val width = json.optDouble("width_dp", 3.0).toFloat().coerceIn(1f, 14f)
        val dashed = json.optBoolean("dashed", false)
        return ShapeStyle(color, width, dashed)
    }

    /** A second point a fixed distance from the first, kept inside the first one's own space. */
    private fun offset(anchor: AnchorRef, du: Float, dv: Float): AnchorRef = when (anchor) {
        is AnchorRef.ScreenPlane -> AnchorRef.ScreenPlane(
            (anchor.u + du).coerceIn(-0.1f, 1.1f),
            (anchor.v + dv).coerceIn(-0.1f, 1.1f)
        )
        is AnchorRef.ScreenPoint -> AnchorRef.ScreenPoint(
            (anchor.nx + du).coerceIn(0f, 1f),
            (anchor.ny + dv).coerceIn(0f, 1f)
        )
        is AnchorRef.HandPoint -> anchor.copy(
            dx = (anchor.dx + du).coerceIn(-0.5f, 0.5f),
            dy = (anchor.dy + dv).coerceIn(-0.5f, 0.5f)
        )
        is AnchorRef.ToolAxis -> anchor
    }

    private fun parseAnchor(json: JSONObject?): AnchorRef? {
        if (json == null) return null
        val hasLandmark = json.has("landmark")
        if (!hasLandmark) {
            if (json.has("u") && json.has("v")) {
                return AnchorRef.ScreenPlane(
                    json.optDouble("u").toFloat().coerceIn(-0.1f, 1.1f),
                    json.optDouble("v").toFloat().coerceIn(-0.1f, 1.1f)
                )
            }
            if (json.has("x") && json.has("y")) {
                val nx = json.optDouble("x").toFloat().coerceIn(0f, 1f)
                val ny = json.optDouble("y").toFloat().coerceIn(0f, 1f)
                return AnchorRef.ScreenPoint(nx, ny)
            }
            return null
        }
        val landmark = json.optInt("landmark", -1)
        if (landmark < 0 || landmark > MAX_LANDMARK) return null
        val side = when (json.optString("hand", "either").lowercase()) {
            "left" -> Side.LEFT
            "right" -> Side.RIGHT
            else -> Side.EITHER
        }
        val dx = json.optDouble("dx", 0.0).toFloat().coerceIn(-0.5f, 0.5f)
        val dy = json.optDouble("dy", 0.0).toFloat().coerceIn(-0.5f, 0.5f)
        return AnchorRef.HandPoint(side, landmark, dx, dy)
    }
}

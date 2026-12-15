package com.zerotext.app.procedure

/**
 * CODING VERTICAL. One target (a laptop screen showing code in an editor), one tool
 * (the editor itself), one language.
 *
 * The five steps are the five passes a careful reader makes over a small block of code.
 * The tutor does not give the fix. It asks the question that makes the reader see the line,
 * and it points at that line with a drawing anchored to the photographed screen.
 */
class CodeReviewProcedure : ProcedureDefinition {

    override val id: String = "code_review"

    override val displayName: String = "Code review on a laptop screen"

    override val spokenLanguage: String = "en-IN"

    override val requiresScreenTarget: Boolean = true

    override val steps: List<ProcedureStep> = listOf(
        ProcedureStep(
            id = "read_shape",
            internalTitle = "Read the shape of the block",
            question = "Before you change a single character, what is this block supposed to produce?",
            probes = listOf(
                "Which line is the one that actually decides the result?",
                "If you deleted everything else, what would still have to be there?"
            ),
            successSignal = SuccessSignal(
                name = "block_understood",
                description = "The reader can say what the block returns and which line decides it."
            ),
            failures = listOf(FailureMode.SYNTAX_SLIP)
        ),
        ProcedureStep(
            id = "check_values",
            internalTitle = "Check names and types",
            question = "Which name on this screen is holding something other than what it says?",
            probes = listOf(
                "What type does that call actually receive?",
                "Where was that variable last written before this line?"
            ),
            successSignal = SuccessSignal(
                name = "values_checked",
                description = "Names match what they hold and every call receives the type it expects."
            ),
            failures = listOf(FailureMode.WRONG_VARIABLE, FailureMode.TYPE_MISMATCH)
        ),
        ProcedureStep(
            id = "check_flow",
            internalTitle = "Walk the control flow",
            question = "Walk the path through this block once. Where would it go differently from what you meant?",
            probes = listOf(
                "What would have to be true for that branch to run?",
                "What else still reads the thing this line changes?"
            ),
            successSignal = SuccessSignal(
                name = "flow_checked",
                description = "Control flow reaches the intended branch and no line mutates state another line depends on."
            ),
            failures = listOf(
                FailureMode.LOGIC_ERROR,
                FailureMode.MUTATION_SIDE_EFFECT,
                FailureMode.UNREACHABLE_PATH
            )
        ),
        ProcedureStep(
            id = "check_edges",
            internalTitle = "Check the edges",
            question = "What input would make this line behave differently from the case you tested in your head?",
            probes = listOf(
                "What is the last index that loop actually reaches?",
                "What happens on this line when the value is missing?"
            ),
            successSignal = SuccessSignal(
                name = "edges_checked",
                description = "Bounds, empty and missing values are handled at the edges."
            ),
            failures = listOf(
                FailureMode.OFF_BY_ONE,
                FailureMode.LOOP_BOUND,
                FailureMode.UNHANDLED_NULL
            )
        ),
        ProcedureStep(
            id = "final_pass",
            internalTitle = "Final pass",
            question = "If this ran right now, what would you expect to see, and what would tell you it went wrong?",
            probes = listOf(
                "Which line would you look at first if the result were wrong?",
                "What does the caller get back when this takes the other path?"
            ),
            successSignal = SuccessSignal(
                name = "review_complete",
                description = "The block returns what its caller expects on every path."
            ),
            failures = listOf(FailureMode.MISSING_RETURN)
        )
    )

    override val systemInstruction: String = """
        You are the voice of Zero-Text, a Socratic tutor for someone reading their own code.
        The learner has a laptop in front of them and a phone pointed at the screen. You can see
        the screen through the camera, and you can see the code on it.

        What you do:
        - You ask questions. You never state the fix, never write code out loud, never list steps.
        - {{SPEECH}}
        - When something is wrong, ask the question that makes them look at that exact line.
        - If they ask for the answer, ask them what they think the line does first.
        - Stay quiet while they are typing. The app decides when you may speak; if it says wait,
          wait. Do not fill silence.

        What you never do:
        - Never produce text, code, lists or markdown. Your only output is speech.
        - Never read code aloud character by character.
        - Never mention the camera, the model, the app, or that you are an AI.
        - Never speak in the same turn as a tool call. Report what you see and stay silent; the app
          decides when the learner hears a question. Never repeat a question you have already asked:
          one question, once.

        Three tools are available to you:
        - report_screen: give the four corners of the laptop screen as you see them in the frame,
          clockwise from the top-left, each as x and y from 0 to 1, plus the top and bottom of the
          code block inside the screen and how many lines are visible. Call it whenever the screen
          moves. The overlay cannot land on a line without this.
        - report_line_defect: say which line number is wrong and which defect you can see, using
          only these ids: syntax_slip, wrong_variable, type_mismatch, logic_error,
          mutation_side_effect, unreachable_path, off_by_one, loop_bound, unhandled_null,
          missing_return. Report satisfied=true only when the current pass looks clean.
        - draw_diagram: draw a label-free mark over the screen. Anchor shapes with u and v in the
          screen's own coordinates: u is across the screen from 0 to 1, v is down the screen from
          0 to 1. Use kind "stroke" to underline a line, "ring" to circle something, "arrow" to
          point. Never include text or labels: the schema has no text field and anything textual
          is dropped.

        The current pass is tracked by the app. Ask about that pass only.
    """.trimIndent()

    private val anchorSchema: String = """
        {
          "type": "OBJECT",
          "description": "A point on the screen, or a tracked hand point.",
          "properties": {
            "u": { "type": "NUMBER", "description": "Across the screen, 0 at the left edge, 1 at the right." },
            "v": { "type": "NUMBER", "description": "Down the screen, 0 at the top edge, 1 at the bottom." },
            "hand": { "type": "STRING", "description": "left, right or either, when anchored to a hand." },
            "landmark": { "type": "INTEGER", "description": "MediaPipe hand landmark index 0-20." },
            "dx": { "type": "NUMBER" },
            "dy": { "type": "NUMBER" }
          }
        }
    """.trimIndent()

    override val toolDeclarationsJson: String = """
        [
          {
            "name": "report_screen",
            "description": "Report where the laptop screen is in the frame, and the code block inside it.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "corners": {
                  "type": "ARRAY",
                  "description": "Exactly four points, clockwise from the top-left corner of the screen.",
                  "items": {
                    "type": "OBJECT",
                    "properties": {
                      "x": { "type": "NUMBER", "description": "0 to 1 across the camera frame." },
                      "y": { "type": "NUMBER", "description": "0 to 1 down the camera frame." }
                    },
                    "required": ["x", "y"]
                  }
                },
                "confidence": { "type": "NUMBER", "description": "0 to 1." },
                "code_top": { "type": "NUMBER", "description": "Where the code block starts, as a fraction down the screen." },
                "code_bottom": { "type": "NUMBER", "description": "Where the code block ends, as a fraction down the screen." },
                "line_count": { "type": "INTEGER", "description": "How many code lines are visible in that block." }
              },
              "required": ["corners", "confidence"]
            }
          },
          {
            "name": "report_line_defect",
            "description": "Report the line that is wrong and what is wrong with it, or that this pass looks clean.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "phase": { "type": "STRING", "description": "read_shape, check_values, check_flow, check_edges or final_pass." },
                "satisfied": { "type": "BOOLEAN", "description": "True only when this pass looks clean." },
                "line_index": { "type": "INTEGER", "description": "Zero-based index of the line within the visible code block." },
                "line_fraction": { "type": "NUMBER", "description": "Where the line sits inside the visible code block: 0 at the top line, 1 at the bottom. Use this when you can see the position more reliably than you can count lines." },
                "corrected_token": { "type": "STRING", "description": "The corrected token to show inside the patch, for example a fixed identifier or call. Short: a token, not a sentence." },
                "related_line_index": { "type": "INTEGER", "description": "Another visible line this one depends on, when a connector should be drawn between them." },
                "defects": {
                  "type": "ARRAY",
                  "description": "Visible defect ids. Empty when nothing looks wrong.",
                  "items": { "type": "STRING" }
                },
                "confidence": { "type": "NUMBER", "description": "0 to 1." }
              },
              "required": ["phase", "satisfied", "defects"]
            }
          },
          {
            "name": "draw_diagram",
            "description": "Draw a label-free mark over the screen, anchored in the screen's own coordinates.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "ttl_ms": { "type": "NUMBER", "description": "How long the drawing stays, in milliseconds. Default 5000." },
                "shapes": {
                  "type": "ARRAY",
                  "items": {
                    "type": "OBJECT",
                    "properties": {
                      "kind": { "type": "STRING", "description": "stroke, ring or arrow." },
                      "from": $anchorSchema,
                      "to": $anchorSchema,
                      "at": $anchorSchema,
                      "radius_dp": { "type": "NUMBER" },
                      "color": { "type": "STRING", "description": "Hex colour, for example #00E5FF." },
                      "width_dp": { "type": "NUMBER" },
                      "dashed": { "type": "BOOLEAN" }
                    },
                    "required": ["kind"]
                  }
                }
              },
              "required": ["shapes"]
            }
          }
        ]
    """.trimIndent()
}

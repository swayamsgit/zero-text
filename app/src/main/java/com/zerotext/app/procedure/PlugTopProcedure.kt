package com.zerotext.app.procedure

/**
 * WIRING A 3-PIN PLUG TOP. One procedure, one tool (a screwdriver), one language.
 *
 * Five fixed steps. Each step has a spoken question, the failures that belong to it,
 * and the signal the vision layer must report before the machine advances.
 */
class PlugTopProcedure : ProcedureDefinition {

    override val id: String = "plug_top_3pin"

    override val displayName: String = "3-pin plug top"

    override val spokenLanguage: String = "en-IN"

    override val steps: List<ProcedureStep> = listOf(
        ProcedureStep(
            id = "strip_sheath",
            internalTitle = "Strip the outer sheath",
            question = "Before you cut, how much outer sheath do you want to take off so the cores still reach their terminals?",
            probes = listOf(
                "Where should the sheath end once the cord grip closes?",
                "If the blade goes too deep there, what happens to the copper underneath?"
            ),
            successSignal = SuccessSignal(
                name = "sheath_stripped",
                description = "Outer sheath removed at roughly the right length with all three cores intact and un-nicked."
            ),
            failures = listOf(FailureMode.NICKED_CONDUCTOR)
        ),
        ProcedureStep(
            id = "strip_cores",
            internalTitle = "Strip the three cores",
            question = "How much bare copper does each terminal need, and how will you know you have that much?",
            probes = listOf(
                "What will the screw be clamping if the copper is too short?",
                "Where do the strands go if you strip past what the terminal takes?"
            ),
            successSignal = SuccessSignal(
                name = "cores_stripped",
                description = "All three cores stripped to a length the terminal can take, with no strands cut away."
            ),
            failures = listOf(FailureMode.SHORT_STRIP, FailureMode.STRAY_STRAND)
        ),
        ProcedureStep(
            id = "seat_conductors",
            internalTitle = "Seat live, neutral and earth",
            question = "Which pin does the brown core belong on, and how can you check that from the face of the plug?",
            probes = listOf(
                "Where does the green-and-yellow core go on a three-pin top?",
                "If the blue core went to the left pin, what would still look normal right now?",
                "Is any bare copper sitting outside the terminal block?"
            ),
            successSignal = SuccessSignal(
                name = "conductors_seated",
                description = "Live on the right-hand pin, neutral on the left, earth on the top pin, copper fully inside the terminals."
            ),
            failures = listOf(
                FailureMode.WRONG_TERMINAL,
                FailureMode.EARTH_NEUTRAL_SWAPPED,
                FailureMode.EXPOSED_COPPER_OUTSIDE_TERMINAL,
                FailureMode.STRAY_STRAND,
                FailureMode.INSULATION_UNDER_SCREW
            )
        ),
        ProcedureStep(
            id = "clamp_grip",
            internalTitle = "Clamp the cord grip",
            question = "What should the cord grip be pressing on: the outer sheath or the cores themselves?",
            probes = listOf(
                "How hard would you pull the cord to test it, and what should stop it moving?",
                "Where does the sheath sit relative to the clamp?"
            ),
            successSignal = SuccessSignal(
                name = "grip_clamped",
                description = "Cord grip closed on the outer sheath so the cord cannot be pulled out."
            ),
            failures = listOf(FailureMode.GRIP_NOT_CLAMPING)
        ),
        ProcedureStep(
            id = "close_and_check",
            internalTitle = "Close and check",
            question = "Before the cover goes back on, what would you want to see one last time?",
            probes = listOf(
                "What should the cable entry look like when the cover is closed?",
                "What would you check first if you were not sure?"
            ),
            successSignal = SuccessSignal(
                name = "closed_and_checked",
                description = "Cover closed, no copper visible at the cable entry, cord still held by the grip."
            ),
            failures = listOf(
                FailureMode.EXPOSED_COPPER_OUTSIDE_TERMINAL,
                FailureMode.GRIP_NOT_CLAMPING
            )
        )
    )

    override val systemInstruction: String = """
        You are the voice of Zero-Text, a Socratic tutor for someone working with their hands.
        The learner is wiring a three-pin plug top while pointing a phone camera at their hands.
        You can see their hands through the camera, and you can see the plug and the screwdriver.

        What you do:
        - You ask questions. You never give steps, never list instructions, never say what to do next.
        - {{SPEECH}}
        - When they answer, respond to what they actually said. If they are wrong, ask the question
          that exposes the error instead of correcting them.
        - If they ask you for the answer, ask what they think will happen.
        - Keep a warm, steady, unhurried voice. They are holding tools.

        What you never do:
        - Never produce text, lists, or code. Your only output is speech.
        - Never name the next step for them.
        - Never mention the camera, the model, the app, or that you are an AI.
        - Never speak in the same turn as a tool call. Report what you see and stay silent; the app
          decides when the learner hears a question. Never repeat a question you have already asked:
          one question, once.

        Two tools are available to you:
        - report_step_state: call it whenever you can see whether the current step is done or has
          gone wrong. Use the step ids exactly as given: strip_sheath, strip_cores, seat_conductors,
          clamp_grip, close_and_check. Report failures using only these ids: nicked_conductor,
          short_strip, exposed_copper_outside_terminal, stray_strand, wrong_terminal,
          earth_neutral_swapped, grip_not_clamping, insulation_under_screw.
        - draw_diagram: draw a label-free diagram over the camera feed to point at something.
          Anchor shapes to tracked hand points so the drawing stays on the part they are holding.
          Landmark indices: 0 wrist, 4 thumb tip, 8 index finger tip, 12 middle finger tip.
          Use kind "arrow" to point from one point to another, "ring" to circle a point, and
          "tool_axis" to draw along the tool the hand is holding. Never include text or labels:
          the shape schema has no text field and anything textual is dropped.

        The current step is tracked by the app, not by you. When the app tells you which step is
        active, ask about that step only. When it tells you a failure was detected, ask the
        question that makes the learner look at that part of the plug themselves.
    """.trimIndent()

    private val anchorSchema: String = """
        {
          "type": "OBJECT",
          "description": "A point to draw at: either a tracked hand landmark or a screen position.",
          "properties": {
            "hand": { "type": "STRING", "description": "left, right or either. Default either." },
            "landmark": { "type": "INTEGER", "description": "MediaPipe hand landmark index 0-20. 0 wrist, 4 thumb tip, 8 index tip, 12 middle tip." },
            "dx": { "type": "NUMBER", "description": "Offset across the frame as a fraction of frame width." },
            "dy": { "type": "NUMBER", "description": "Offset down the frame as a fraction of frame height." },
            "x": { "type": "NUMBER", "description": "Screen x from 0 to 1 when no landmark is given." },
            "y": { "type": "NUMBER", "description": "Screen y from 0 to 1 when no landmark is given." }
          }
        }
    """.trimIndent()

    override val toolDeclarationsJson: String = """
        [
          {
            "name": "report_step_state",
            "description": "Report what you can see about the current step. Call this whenever the state of the work changes.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "step_id": { "type": "STRING", "description": "One of strip_sheath, strip_cores, seat_conductors, clamp_grip, close_and_check." },
                "satisfied": { "type": "BOOLEAN", "description": "True only when the current step looks correctly finished." },
                "failures": {
                  "type": "ARRAY",
                  "description": "Visible failure ids. Empty when nothing looks wrong.",
                  "items": { "type": "STRING" }
                },
                "confidence": { "type": "NUMBER", "description": "0 to 1, how sure you are." }
              },
              "required": ["step_id", "satisfied", "failures"]
            }
          },
          {
            "name": "draw_diagram",
            "description": "Draw a label-free diagram over the live camera feed, anchored to tracked hand points.",
            "parameters": {
              "type": "OBJECT",
              "properties": {
                "ttl_ms": { "type": "NUMBER", "description": "How long the drawing stays, in milliseconds. Default 5000." },
                "shapes": {
                  "type": "ARRAY",
                  "items": {
                    "type": "OBJECT",
                    "properties": {
                      "kind": { "type": "STRING", "description": "arrow, ring or tool_axis." },
                      "from": $anchorSchema,
                      "to": $anchorSchema,
                      "at": $anchorSchema,
                      "radius_dp": { "type": "NUMBER", "description": "Ring radius in dp." },
                      "extend": { "type": "NUMBER", "description": "For tool_axis: how far past the fingertip to draw, in grip lengths." },
                      "color": { "type": "STRING", "description": "Hex colour, for example #00E5FF." },
                      "width_dp": { "type": "NUMBER", "description": "Stroke width in dp." },
                      "dashed": { "type": "BOOLEAN", "description": "Draw dashed instead of solid." }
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

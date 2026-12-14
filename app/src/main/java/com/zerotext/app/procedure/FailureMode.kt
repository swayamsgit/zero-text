package com.zerotext.app.procedure

/**
 * The visible mistakes this procedure can produce. Each one carries the spoken
 * question that surfaces it, because nothing is ever written on screen.
 */
enum class FailureMode(
    val id: String,
    val stepIndex: Int,
    val question: String
) {
    NICKED_CONDUCTOR(
        id = "nicked_conductor",
        stepIndex = 0,
        question = "Look at the cut you just made. What do you see on the copper where the sheath came away?"
    ),
    SHORT_STRIP(
        id = "short_strip",
        stepIndex = 1,
        question = "How much bare copper is showing there, and what will the screw actually clamp?"
    ),
    EXPOSED_COPPER_OUTSIDE_TERMINAL(
        id = "exposed_copper_outside_terminal",
        stepIndex = 2,
        question = "Where does that bare copper end, and is any of it outside the terminal?"
    ),
    STRAY_STRAND(
        id = "stray_strand",
        stepIndex = 2,
        question = "Follow the strands from that terminal. Is any single strand reaching where the next core goes?"
    ),
    WRONG_TERMINAL(
        id = "wrong_terminal",
        stepIndex = 2,
        question = "Which pin is that core sitting on, and where does the plug face say it belongs?"
    ),
    EARTH_NEUTRAL_SWAPPED(
        id = "earth_neutral_swapped",
        stepIndex = 2,
        question = "If those two cores were the other way round, what would still look normal from here?"
    ),
    GRIP_NOT_CLAMPING(
        id = "grip_not_clamping",
        stepIndex = 3,
        question = "What is the grip pressing on right now, the outer sheath or the cores themselves?"
    ),
    INSULATION_UNDER_SCREW(
        id = "insulation_under_screw",
        stepIndex = 2,
        question = "What is under that screw, copper or insulation?"
    ),

    // --- coding vertical ---
    SYNTAX_SLIP(
        id = "syntax_slip",
        stepIndex = 0,
        question = "Look at the end of that line. What does the parser see there?"
    ),
    WRONG_VARIABLE(
        id = "wrong_variable",
        stepIndex = 1,
        question = "Which value does that name actually hold at this point, and which one did you mean?"
    ),
    TYPE_MISMATCH(
        id = "type_mismatch",
        stepIndex = 1,
        question = "What type arrives at that call, and what does the call expect?"
    ),
    LOGIC_ERROR(
        id = "logic_error",
        stepIndex = 2,
        question = "Walk that line once out loud. Where does it do something you did not mean?"
    ),
    MUTATION_SIDE_EFFECT(
        id = "mutation_side_effect",
        stepIndex = 2,
        question = "What else still reads the thing this line changes?"
    ),
    UNREACHABLE_PATH(
        id = "unreachable_path",
        stepIndex = 2,
        question = "What would have to be true for that branch to ever run?"
    ),
    OFF_BY_ONE(
        id = "off_by_one",
        stepIndex = 3,
        question = "What is the last index this loop actually reaches?"
    ),
    LOOP_BOUND(
        id = "loop_bound",
        stepIndex = 3,
        question = "How many times does that loop run, and how many times should it?"
    ),
    UNHANDLED_NULL(
        id = "unhandled_null",
        stepIndex = 3,
        question = "What happens on that line when the value is missing?"
    ),
    MISSING_RETURN(
        id = "missing_return",
        stepIndex = 4,
        question = "What does the caller get back on the path that skips the return?"
    );

    companion object {
        fun byId(id: String): FailureMode? = entries.firstOrNull { it.id == id }
    }
}

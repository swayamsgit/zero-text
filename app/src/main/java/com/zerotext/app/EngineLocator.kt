package com.zerotext.app

import com.zerotext.app.session.CoachEngine

/**
 * Debug builds need to reach the live engine from the debug screen. Release builds never
 * read this, and the debug screen itself is not compiled into them.
 */
object EngineLocator {
    @Volatile
    var engine: CoachEngine? = null
}

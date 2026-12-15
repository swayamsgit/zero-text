package com.zerotext.app.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import com.zerotext.app.session.CoachEngine

/**
 * Release variant: nothing to show, nothing to tap, and the debug screen does not exist
 * in this APK. This is what keeps the demo build free of every development affordance.
 */
@Composable
fun DebugSurface(engine: CoachEngine, modifier: Modifier = Modifier) {
    // The demo double tap stays: a judge or a camera should be able to see the language without a
    // key. Nothing else is here, and there is no route to a development screen.
    Box(
        modifier = modifier.pointerInput(Unit) {
            detectTapGestures(onDoubleTap = { engine.demoCorrection() })
        }
    )
}

package com.zerotext.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.zerotext.app.session.CoachEngine

/**
 * Release variant: nothing to show, nothing to tap, and the debug screen does not exist
 * in this APK. This is what keeps the demo build free of every development affordance.
 */
@Composable
fun DebugSurface(engine: CoachEngine, modifier: Modifier = Modifier) {
    Box(modifier = modifier)
}

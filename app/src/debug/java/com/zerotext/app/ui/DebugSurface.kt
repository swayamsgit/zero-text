package com.zerotext.app.ui

import android.content.Intent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.zerotext.app.debug.DebugActivity
import com.zerotext.app.session.CoachEngine

/**
 * Debug variant: a long press anywhere on the preview opens the development screen.
 * There is no visible affordance, so the debug build still shows a text-free surface.
 */
@Composable
fun DebugSurface(engine: CoachEngine, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Box(
        modifier = modifier.pointerInput(Unit) {
            detectTapGestures(
                onLongPress = {
                    context.startActivity(Intent(context, DebugActivity::class.java))
                },
                // The demo has to work in this build too: it is what a person with no key sees.
                onDoubleTap = { engine.demoCorrection() }
            )
        }
    )
}

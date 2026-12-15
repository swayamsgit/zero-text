package com.zerotext.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.zerotext.app.BuildConfig
import com.zerotext.app.scene.AnnotationOverlay
import com.zerotext.app.scene.SceneOverlay
import com.zerotext.app.session.CoachEngine
import com.zerotext.app.voice.VoiceSession

/**
 * The only screen the product has. A camera preview and, on top of it, diagrams.
 * No text is rendered here in any build: the debug tools live behind a long press in
 * debug builds and are not compiled into a release APK at all.
 */
@Composable
fun LiveScreen(
    engine: CoachEngine,
    permissionsGranted: Boolean,
    onPreviewCreated: (PreviewView) -> Unit,
    modifier: Modifier = Modifier
) {
    val frame by engine.hands.collectAsState()
    val scene by engine.scene.collectAsState()
    val target by engine.target.collectAsState()
    val annotations by engine.annotations.collectAsState()
    val voice by engine.voice.state.collectAsState()
    val verdict by engine.verdict.collectAsState()

    val orbState = when {
        engine.procedure.requiresScreenTarget && target == null -> OrbState.REST
        voice.mode == VoiceSession.Mode.FALLBACK -> OrbState.REST
        voice.mode == VoiceSession.Mode.CONNECTING -> OrbState.THINKING
        verdict != null && !verdict!!.shouldSpeak && scene != null -> OrbState.REST
        voice.mode == VoiceSession.Mode.LIVE && scene != null -> OrbState.SPEAKING
        voice.mode == VoiceSession.Mode.LIVE -> OrbState.LISTENING
        else -> OrbState.REST
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                PreviewView(context).also { view -> onPreviewCreated(view) }
            }
        )

        SceneOverlay(
            graph = scene,
            frame = frame,
            target = target,
            mirrored = false,
            modifier = Modifier.fillMaxSize()
        )

        AnnotationOverlay(
            annotations = annotations,
            target = target,
            frame = frame,
            modifier = Modifier.fillMaxSize()
        )

        StatusOrb(
            state = orbState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 26.dp)
                .size(26.dp)
        )

        if (!permissionsGranted) {
            // No words to explain, so the cue itself is the way out: tap it and the app's settings
            // page opens, where camera and microphone can be granted by hand.
            val context = LocalContext.current
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(160.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                                runCatching { context.startActivity(intent) }
                            }
                        )
                    }
            ) {
                PermissionCue(modifier = Modifier.fillMaxSize())
            }
        }

        // Invisible demo affordance, in both builds: a double tap runs the scripted correction so
        // the annotation language can be shown on a phone with no key and no laptop in front of it.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { engine.demoCorrection() })
                }
        )

        if (BuildConfig.DEV_TOOLS) {
            DebugSurface(engine = engine, modifier = Modifier.fillMaxSize())
        }
    }
}

/**
 * Waiting for camera and microphone permission without writing a word: a ring that
 * breathes in the accent colour the diagrams use.
 */
@Composable
private fun PermissionCue(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "permission-cue")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_400), RepeatMode.Reverse),
        label = "pulse"
    )
    Canvas(modifier = modifier) {
        val radius = size.minDimension * 0.12f
        val accent = Color(0xFF00E5FF)
        drawCircle(accent.copy(alpha = 0.10f * pulse), radius * 1.8f)
        drawCircle(accent.copy(alpha = 0.55f * pulse), radius, style = Stroke(width = 3.dp.toPx()))
        drawCircle(accent.copy(alpha = 0.9f), radius * 0.18f)
    }
}

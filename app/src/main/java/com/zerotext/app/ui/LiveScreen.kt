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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.zerotext.app.BuildConfig
import com.zerotext.app.config.AppConfig
import com.zerotext.app.scene.AnnotationOverlay
import com.zerotext.app.scene.SceneOverlay
import com.zerotext.app.session.CoachEngine
import com.zerotext.app.voice.VoiceSession
import kotlinx.coroutines.delay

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

        // The grade, the grain and the lock-on reticle sit between the camera and the marks, so
        // the frame reads as shot rather than captured, and the marks still own the top layer.
        FilmSurface(
            frame = frame,
            target = target,
            modifier = Modifier.fillMaxSize(),
            scanning = orbState == OrbState.THINKING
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

        // The orb draws as light with a halo and a contact shadow, so its canvas is bigger than
        // the light itself: 96dp of room for a core about 12dp across.
        StatusOrb(
            state = orbState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp)
                .size(96.dp)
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

        // With no key the live tutor cannot start, and a long press with no hint is a hunt.
        // A quiet cue in the corner, in the same visual language as everything else, is the whole
        // instruction: tap it and the key screen opens. Still not one word on screen.
        val context = LocalContext.current
        var needsKey by remember { mutableStateOf(AppConfig.resolveApiKey(context).isEmpty()) }
        LaunchedEffect(Unit) {
            while (true) {
                needsKey = AppConfig.resolveApiKey(context).isEmpty()
                delay(2_000)
            }
        }
        // One full-screen gesture layer, supplied by the variant. Two layers would swallow each
        // other's taps, and the demo double tap is the one affordance a person with no key has.
        DebugSurface(engine = engine, modifier = Modifier.fillMaxSize())

        if (needsKey && BuildConfig.DEV_TOOLS) {
            KeyCue(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(28.dp)
                    .size(64.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { openKeyEntry(context) })
                    }
            )
        }
    }
}

/**
 * No key yet: a small ring with a slot in it, the shape of a keyhole, pulsing for attention.
 * Tapping it opens the key screen. It carries no words, so the surface stays text-free.
 */
@Composable
private fun KeyCue(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "key-cue")
    val pulse by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_800), RepeatMode.Reverse),
        label = "key-pulse"
    )
    Canvas(modifier = modifier) {
        val accent = Color(0xFF00E5FF)
        val radius = size.minDimension * 0.34f
        drawCircle(accent.copy(alpha = 0.08f * pulse), radius * 1.6f)
        drawCircle(accent.copy(alpha = 0.75f), radius, style = Stroke(width = 2.5.dp.toPx()))
        // The slot: a short bar under a small dot, which reads as a keyhole at any size.
        val stroke = 3.dp.toPx()
        drawCircle(accent.copy(alpha = 0.9f), radius * 0.22f, center = center)
        drawLine(
            color = accent.copy(alpha = 0.9f),
            start = Offset(center.x, center.y + radius * 0.22f),
            end = Offset(center.x, center.y + radius * 0.62f),
            strokeWidth = stroke
        )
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

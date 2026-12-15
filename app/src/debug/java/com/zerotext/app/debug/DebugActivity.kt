package com.zerotext.app.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zerotext.app.EngineLocator
import com.zerotext.app.config.AppConfig
import com.zerotext.app.tracking.LandmarkChecks

/**
 * DEVELOPMENT ONLY. Text everywhere, because this is the one place text is allowed.
 * It is compiled into debug builds only: the release variant has no DebugSurface route
 * and no DebugActivity in its manifest.
 */
class DebugActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF101418))
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    DebugBody()
                }
            }
        }
    }
}

@Composable
private fun DebugBody() {
    val engine = EngineLocator.engine
    if (engine == null) {
        Text("engine not attached", color = Color(0xFFFF5252))
        return
    }

    val hands by engine.hands.collectAsState()
    val coach by engine.coach.collectAsState()
    val voice by engine.voice.state.collectAsState()
    val log by engine.log.collectAsState()
    val reports by engine.visionReports.collectAsState()
    val target by engine.target.collectAsState()
    val verdict by engine.verdict.collectAsState()
    val step = engine.procedure.stepAt(coach.stepIndex)
    val overall = engine.metrics.overall()

    Line("PROCEDURE", engine.procedure.displayName + " (" + engine.procedure.id + ")")
    Line("STEP", (coach.stepIndex + 1).toString() + "/" + engine.procedure.totalSteps +
        "  " + (step?.id ?: "-") + "  completed=" + coach.completed)
    Line("STEP TITLE", step?.internalTitle ?: "-")
    Line("STREAK", "satisfied=" + coach.consecutiveSatisfied + " warnings=" + coach.warningsIssued)
    Line("HANDS", "count=" + (hands?.handCount ?: 0) + "  " + LandmarkChecks.describe(hands))
    Line("LANDMARKS", landmarkSample(hands))
    Line("SCREEN", if (target == null) "not found" else "conf=" + "%.2f".format(target!!.confidence) +
        " lines=" + target!!.lineCount + " code=" + "%.2f".format(target!!.codeTop) + "-" + "%.2f".format(target!!.codeBottom))
    Line("SPEECH", (verdict?.decision?.name ?: "-") + "  " + (verdict?.reason ?: "-"))
    Line("VOICE", voice.mode.name + "  attempts=" + voice.attempts + "  mic=" + voice.micLive +
        "  resumable=" + voice.resumable)
    Line("VOICE DETAIL", voice.detail)
    Line("VISION REPORTS", reports.toString())
    Line("LATENCY", "audio p50=" + ms(engine.voice.roundTrip.p50()) +
        " p95=" + ms(engine.voice.roundTrip.p95()) +
        "   vision p50=" + ms(engine.visionLatency.p50()) +
        " p95=" + ms(engine.visionLatency.p95()))
    Line(
        "FALSE NEGATIVES",
        "labelled=" + overall.labelled + " caught=" + overall.caught + " missed=" + overall.missed +
            " falseAlarms=" + overall.falseAlarms + " FN=" + rate(overall.falseNegativeRate)
    )

    Spacer(Modifier.height(12.dp))
    KeyRow()
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { engine.demoCorrection() }) { Text("Demo correction") }
        Button(onClick = { engine.demoAdvance() }) { Text("Advance") }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { engine.demoReset() }) { Text("Reset") }
        Button(onClick = { engine.clearScene() }) { Text("Clear scene") }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { engine.labelCurrentFrame(true) }) { Text("Label: failure present") }
        Button(onClick = { engine.labelCurrentFrame(false) }) { Text("Label: no failure") }
    }

    Spacer(Modifier.height(12.dp))
    Text("LOG", color = Color(0xFF00E5FF), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
    log.asReversed().forEach { entry ->
        Text(entry, color = Color(0xFFB9C4CC), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
    }
}

/**
 * Paste a Gemini key at runtime: no rebuild, no file editing, and the key never reaches the repo.
 * Debug builds only, because this is a development affordance.
 */
@Composable
private fun KeyRow() {
    val context = LocalContext.current
    var draft by remember { mutableStateOf("") }
    val effective = AppConfig.resolveApiKey(context)
    val source = when {
        effective.isEmpty() -> "none"
        effective == AppConfig.apiKey -> "from build (local.properties)"
        else -> "set at runtime"
    }
    Column(Modifier.fillMaxWidth()) {
        Line("API KEY", source)
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text("paste Gemini key") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (draft.isNotBlank()) {
                    AppConfig.storeRuntimeApiKey(context, draft)
                    draft = ""
                }
            }) { Text("Save key") }
            Button(onClick = { AppConfig.clearRuntimeApiKey(context) }) { Text("Clear key") }
            Button(onClick = { AppConfig.resetIntroDemo(context) }) { Text("Reset first run") }
        }
        Text(
            "Saving a key takes effect on the next screen open, not this one.",
            color = Color(0xFF6B7B85),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            text = label.padEnd(16),
            color = Color(0xFF00E5FF),
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth(0.34f)
        )
        Text(
            text = value,
            color = Color(0xFFE6EDF3),
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp
        )
    }
}

private fun ms(value: Long?): String = if (value == null) "-" else value.toString() + "ms"

private fun rate(value: Float?): String = if (value == null) "no labels yet" else "%.1f%%".format(value * 100f)

private fun landmarkSample(frame: com.zerotext.app.tracking.HandFrame?): String {
    val hand = frame?.primary() ?: return "-"
    val tip = hand.at(8) ?: return "-"
    val thumb = hand.at(4) ?: return "-"
    return "index=(" + "%.2f".format(tip.x) + "," + "%.2f".format(tip.y) + ") " +
        "thumb=(" + "%.2f".format(thumb.x) + "," + "%.2f".format(thumb.y) + ") " +
        "hand=" + hand.handedness
}

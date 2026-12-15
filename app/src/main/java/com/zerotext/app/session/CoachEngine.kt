package com.zerotext.app.session

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.zerotext.app.config.AppConfig
import com.zerotext.app.metrics.DetectionMetrics
import com.zerotext.app.metrics.LatencyMeter
import com.zerotext.app.procedure.CoachEffect
import com.zerotext.app.procedure.CoachEvent
import com.zerotext.app.procedure.CoachState
import com.zerotext.app.procedure.CodeReviewProcedure
import com.zerotext.app.procedure.FailureMode
import com.zerotext.app.procedure.ProcedureDefinition
import com.zerotext.app.procedure.ProcedureStateMachine
import com.zerotext.app.scene.AnchorRef
import com.zerotext.app.scene.Annotation
import com.zerotext.app.scene.AnnotationComposer
import com.zerotext.app.scene.AnnotationSet
import com.zerotext.app.scene.SceneGraph
import com.zerotext.app.scene.SceneGraphParser
import com.zerotext.app.scene.SceneShape
import com.zerotext.app.scene.ShapeStyle
import com.zerotext.app.scene.Vec
import com.zerotext.app.target.FrameStability
import com.zerotext.app.target.ScreenTarget
import com.zerotext.app.target.CodeRegion
import com.zerotext.app.target.ScreenQuad
import com.zerotext.app.target.TargetTracker
import com.zerotext.app.tracking.Hand
import com.zerotext.app.tracking.HandFrame
import com.zerotext.app.tracking.HandTracker
import com.zerotext.app.tracking.Side
import com.zerotext.app.voice.LiveFunctionCall
import com.zerotext.app.voice.QuestionLedger
import com.zerotext.app.voice.VoiceSession
import com.zerotext.app.vision.FrameBridge
import com.zerotext.app.vision.LumaSampler
import com.zerotext.app.vision.QuadLuma
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Wires the engine together.
 *
 *   camera frame -> HandTracker  -> HandFrame  (optional hand anchors)
 *                -> LumaSampler  -> FrameStability (is the code still moving?)
 *                -> FrameBridge  -> VoiceSession -> Gemini Live
 *
 *   model tool calls -> ScreenTarget / line defect -> InterruptionPolicy -> question
 *                                                          |
 *                                            SceneGraph -> drawn on the photographed screen
 *
 * It owns no UI. Everything the screen needs is exposed as a StateFlow.
 */
class CoachEngine(
    private val context: Context,
    private val scope: CoroutineScope,
    val procedure: ProcedureDefinition = CodeReviewProcedure()
) {

    val machine = ProcedureStateMachine(procedure)
    val metrics = DetectionMetrics()
    val visionLatency = LatencyMeter(32)
    val voice: VoiceSession

    private val _hands = MutableStateFlow<HandFrame?>(null)
    val hands: StateFlow<HandFrame?> = _hands

    private val _target = MutableStateFlow<ScreenTarget?>(null)
    val target: StateFlow<ScreenTarget?> = _target

    private val _scene = MutableStateFlow<SceneGraph?>(null)
    val scene: StateFlow<SceneGraph?> = _scene

    private val _annotations = MutableStateFlow<List<Annotation>>(emptyList())
    val annotations: StateFlow<List<Annotation>> = _annotations

    private val _coach = MutableStateFlow(machine.state())
    val coach: StateFlow<CoachState> = _coach

    private val _verdict = MutableStateFlow<InterruptionPolicy.Verdict?>(null)
    val verdict: StateFlow<InterruptionPolicy.Verdict?> = _verdict

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log

    private val _visionReports = MutableStateFlow(0)
    val visionReports: StateFlow<Int> = _visionReports

    /**
     * Hand tracking is optional: the coding vertical anchors to a screen, not to hands. If MediaPipe
     * cannot start on this phone, the app still opens, still talks, still draws. A tracker that
     * cannot load must never be the reason nothing runs.
     */
    private val tracker: HandTracker? = runCatching {
        HandTracker(
            context = context,
            onFrame = { frame -> _hands.value = frame },
            onError = { message -> appendLog("tracker error: " + message) }
        )
    }.onFailure { appendLog("hand tracking unavailable: " + it.message) }.getOrNull()
    private val frameBridge = FrameBridge(
        maxEdgePx = AppConfig.VISION_MAX_EDGE_PX,
        quality = AppConfig.VISION_JPEG_QUALITY,
        intervalMs = AppConfig.VISION_FRAME_INTERVAL_MS
    )
    private val targetTracker = TargetTracker()
    private val annotationSet = AnnotationSet()
    private val stability = FrameStability()
    /** The same rule, watching only the code area, where a keystroke is actually visible. */
    private val regionStability = FrameStability()
    private val policy = InterruptionPolicy()

    private val started = AtomicBoolean(false)
    private var tickJob: Job? = null
    private var annotationJob: Job? = null
    private var lastReportAt = 0L
    private var lastFrameSentAt = 0L
    private var lastSpokeAt = 0L
    private var sceneExpiresAt = 0L
    private var defectLine: Int? = null
    private var lastScreenReportAt = 0L
    private var lastScreenRequestAt = 0L
    private var lastReviewRequestAt = 0L
    private var defectPresent = false
    private val pendingToolResults = ArrayList<Pair<LiveFunctionCall, String>>(4)
    private val questionLedger = QuestionLedger()
    /** A question that arrived inside the twelve second floor, waiting for the floor to pass. */
    private var pendingAsk: String? = null
    private var toolFlushJob: Job? = null
    @Volatile private var meanLuma = 0.3f
    @Volatile private var lastLuma: ByteArray = ByteArray(0)
    @Volatile private var frameWidth = 0
    @Volatile private var frameHeight = 0

    init {
        voice = VoiceSession(context, scope, procedure) { calls -> onToolCalls(calls) }
    }

    fun start() {
        if (!started.compareAndSet(false, true)) return
        val now = System.currentTimeMillis()
        stability.reset(now)
        regionStability.reset(now)
        lastReportAt = now
        voice.start()
        val step = procedure.stepAt(0)
        handleEffects(machine.start())
        if (step != null) voice.noteStep(step.id, step.successSignal.description)
        tickJob?.cancel()
        tickJob = scope.launch { tick() }
        annotationJob?.cancel()
        annotationJob = scope.launch {
            while (scope.isActive) {
                delay(ANNOTATION_TICK_MS)
                _annotations.value = annotationSet.tick(System.currentTimeMillis())
            }
        }
        appendLog("session started: " + procedure.displayName)

        // A person who clones this and runs it with no key should still see what the product is
        // within ten seconds, without reading anything. Once per install: the scripted correction
        // runs by itself a moment after the preview comes up.
        if (AppConfig.resolveApiKey(context).isEmpty() && !AppConfig.hasSeenIntroDemo(context)) {
            scope.launch {
                delay(INTRO_DELAY_MS)
                if (started.get() && _annotations.value.isEmpty()) {
                    AppConfig.markIntroDemoSeen(context)
                    demoCorrection()
                    appendLog("first run: showed the annotation language once")
                }
            }
        }
    }

    /** Pause when the activity leaves the foreground. The tracker stays open for the next resume. */
    fun stop() {
        tickJob?.cancel()
        tickJob = null
        annotationJob?.cancel()
        annotationJob = null
        voice.stop()
        started.set(false)
    }

    /** Tear everything down for good. */
    fun release() {
        stop()
        voice.release()
        runCatching { tracker?.close() }
    }

    /** One camera frame, already upright. */
    fun onFrame(bitmap: Bitmap, timestampMs: Long) {
        frameWidth = bitmap.width
        frameHeight = bitmap.height
        tracker?.submit(bitmap, timestampMs)
        val now = System.currentTimeMillis()
        val luma = LumaSampler.sample(bitmap)
        lastLuma = luma
        // Stillness is judged on the code area when the screen is locked, because a typed character
        // is far too small to see on a buffer that covers the whole room.
        val locked = targetTracker.current(now)
        val region = locked?.let { CodeRegion.rectFor(it.corners, bitmap.width, bitmap.height) }
        if (region != null) {
            regionStability.observe(
                LumaSampler.sampleRect(bitmap, region.left, region.top, region.right, region.bottom),
                now
            )
        }
        flushPendingAsk()
        var mean = 0L
        for (value in luma) mean += (value.toInt() and 0xFF)
        meanLuma = if (luma.isEmpty()) 0f else (mean.toFloat() / luma.size) / 255f
        val current = targetTracker.current(now)
        _target.value = current?.copy(darkSurface = surfaceIsDark(current.corners))
        if (voice.isLive) {
            val jpeg = frameBridge.maybeEncode(bitmap)
            if (jpeg != null) {
                lastFrameSentAt = now
                voice.sendFrame(jpeg)
            }
        }
    }

    /**
     * Dark paper or light paper?
     *
     * The whole-frame average answers the wrong question: a bright editor on a desk in a dark
     * room averages dark, so the overlay picks pale ink and draws white on white. Once the screen
     * has been found, the paper itself decides.
     */
    private fun surfaceIsDark(corners: List<Vec>?): Boolean {
        val inside = if (corners != null && corners.size == 4) {
            QuadLuma.meanInside(lastLuma, LumaSampler.WIDTH, LumaSampler.HEIGHT, corners)
        } else {
            QuadLuma.NO_SAMPLES
        }
        val basis = if (inside > QuadLuma.NO_SAMPLES) inside else meanLuma
        return basis < 0.45f
    }

    // ---------------------------------------------------------------- tool calls

    /**
     * The model asks for tools in bursts: three calls can arrive as three separate toolCall
     * messages a few tens of milliseconds apart, and answering each one as it lands makes the
     * model speak once per answer, so the learner hears the same question three times.
     *
     * Results are held for a short quiet gap and then answered in a single frame, so one burst
     * produces one spoken turn. A call that genuinely waits on the previous result is still
     * answered on its own, because the gap before it is longer than the window.
     */
    private fun onToolCalls(calls: List<LiveFunctionCall>) {
        val results = ArrayList<Pair<LiveFunctionCall, String>>(calls.size)
        for (call in calls) {
            val result = when (call.name) {
                "report_screen" -> handleScreen(call)
                "report_line_defect", "report_step_state" -> handleStepState(call)
                "draw_diagram" -> handleDiagram(call)
                else -> {
                    appendLog("unknown tool: " + call.name)
                    "{\"ok\":false,\"error\":\"unknown tool\"}"
                }
            }
            results += call to result
        }
        synchronized(pendingToolResults) { pendingToolResults += results }
        toolFlushJob?.cancel()
        toolFlushJob = scope.launch {
            delay(TOOL_BATCH_QUIET_MS)
            flushToolResults()
        }
    }

    private fun flushToolResults() {
        val batch: List<Pair<LiveFunctionCall, String>>
        synchronized(pendingToolResults) {
            if (pendingToolResults.isEmpty()) return
            batch = ArrayList(pendingToolResults)
            pendingToolResults.clear()
        }
        voice.answerToolCalls(batch)
        appendLog("answered " + batch.size + " tool call(s) in one frame")
    }

    private fun handleScreen(call: LiveFunctionCall): String {
        val args = runCatching { JSONObject(call.argsJson) }.getOrNull()
        val cornersJson = args?.optJSONArray("corners")
        if (args == null || cornersJson == null || cornersJson.length() < 4) {
            return "{\"ok\":false,\"error\":\"need four corners\"}"
        }
        val corners = ArrayList<Vec>(4)
        for (i in 0 until 4) {
            val point = cornersJson.optJSONObject(i) ?: continue
            corners += Vec(point.optDouble("x").toFloat(), point.optDouble("y").toFloat())
        }
        if (corners.size != 4) return "{\"ok\":false,\"error\":\"need four corners\"}"
        if (!ScreenQuad.isPlausible(corners)) {
            // A sliver, a bowtie or a quad outside the picture would break the overlay. Keeping the
            // last good screen and asking again beats adopting it.
            appendLog("screen report refused: corners are not a screen")
            return "{\"ok\":false,\"error\":\"those corners do not look like the screen, " +
                "send four corners around the whole screen, clockwise from the top left\"}"
        }
        val observation = ScreenTarget(
            corners = corners,
            confidence = args.optDouble("confidence", 0.5).toFloat(),
            codeTop = args.optDouble("code_top", 0.12).toFloat(),
            codeBottom = args.optDouble("code_bottom", 0.92).toFloat(),
            lineCount = args.optInt("line_count", 40),
            imageWidth = frameWidth,
            imageHeight = frameHeight,
            darkSurface = surfaceIsDark(corners),
            observedAtMs = System.currentTimeMillis()
        )
        val now = System.currentTimeMillis()
        lastScreenReportAt = now
        val blended = targetTracker.observe(observation, now)
        _target.value = blended
        appendLog("screen: confidence=" + observation.confidence + " lines=" + observation.lineCount)
        return "{\"ok\":true}"
    }

    private fun handleStepState(call: LiveFunctionCall): String {
        val args = runCatching { JSONObject(call.argsJson) }.getOrNull()
            ?: return "{\"ok\":false,\"error\":\"bad args\"}"
        val phase = if (args.has("phase")) args.optString("phase") else args.optString("step_id")
        val satisfied = args.optBoolean("satisfied", false)
        val confidence = args.optDouble("confidence", 0.0).toFloat()
        val lineIndex = if (args.has("line_index")) args.optInt("line_index", -1) else -1
        val correctedToken = args.optString("corrected_token", "").takeIf { it.isNotBlank() }
        val relatedLine = if (args.has("related_line_index")) args.optInt("related_line_index", -1) else -1
        val lineFraction = if (args.has("line_fraction")) args.optDouble("line_fraction", -1.0).toFloat() else -1f
        val failures = ArrayList<FailureMode>()
        val array = if (args.has("defects")) args.optJSONArray("defects") else args.optJSONArray("failures")
        array?.let {
            for (i in 0 until it.length()) {
                FailureMode.byId(it.optString(i))?.let { mode -> failures += mode }
            }
        }

        // A model that names its own pass is still telling us something true about the code. Defects
        // are re-attributed to the pass we are actually on; a "satisfied" claim is not, because that
        // is what would let a late report advance the wrong pass.
        val currentPhase = machine.state().stepId
        val effectivePhase = when {
            phase == currentPhase -> phase
            procedure.stepById(phase) != null && failures.isNotEmpty() -> {
                appendLog("phase mismatch: model said " + phase + ", counting it against " + currentPhase)
                currentPhase
            }
            else -> phase
        }

        if (lastFrameSentAt > 0L) visionLatency.record(System.currentTimeMillis() - lastFrameSentAt)
        lastReportAt = System.currentTimeMillis()
        _visionReports.value = _visionReports.value + 1
        metrics.observeFailure(phase, failures.isNotEmpty())

        defectPresent = failures.isNotEmpty()
        defectLine = if (lineIndex >= 0) lineIndex else null

        // He fixed the line. The marks that pointed at it have to go, or the tutor keeps pointing
        // at a problem that is no longer there and looks like it is not watching.
        if (failures.isEmpty() && satisfied &&
            (annotationSet.live().isNotEmpty() || annotationSet.pendingCount() > 0)
        ) {
            annotationSet.submit(emptyList(), System.currentTimeMillis())
            appendLog("marks cleared: that pass looks clean")
        }

        if (failures.isNotEmpty() && lineIndex >= 0) {
            val confident = confidence <= 0f || confidence >= MIN_DEFECT_CONFIDENCE
            if (confident) {
                composeAnnotations(
                    lineIndex = lineIndex,
                    defectId = failures.first().id,
                    token = correctedToken,
                    relatedLine = if (relatedLine >= 0) relatedLine else null,
                    lineFraction = if (lineFraction in 0f..1f) lineFraction else null
                )
            } else {
                appendLog("low confidence " + confidence + ", marks held back")
            }
        }
        appendLog("vision: " + phase + " line=" + lineIndex + " defects=" + failures.map { it.id })

        handleEffects(machine.onEvent(CoachEvent.VisionReport(effectivePhase, satisfied, failures, confidence)))

        val current = machine.state()
        return JSONObject()
            .put("ok", true)
            .put("current_step", current.stepId)
            .put("completed", current.completed)
            .put("spoken", _verdict.value?.shouldSpeak ?: false)
            .toString()
    }

    private fun handleDiagram(call: LiveFunctionCall): String {
        val parsed = SceneGraphParser.parse(call.argsJson, machine.state().stepId)
        if (parsed.graph == null) {
            appendLog("diagram rejected: " + parsed.error)
            return "{\"ok\":false,\"error\":\"no drawable shapes\",\"dropped_text_fields\":" + parsed.droppedTextFields + "}"
        }
        showScene(parsed.graph)
        appendLog("diagram: " + parsed.graph.shapes.size + " shapes, dropped text fields=" + parsed.droppedTextFields)
        return "{\"ok\":true,\"shapes\":" + parsed.graph.shapes.size +
            ",\"dropped_text_fields\":" + parsed.droppedTextFields + "}"
    }

    // ---------------------------------------------------------------- effects

    private fun handleEffects(effects: List<CoachEffect>) {
        for (effect in effects) {
            when (effect) {
                is CoachEffect.Ask -> {
                    // A step change is worth saying even if the code was moving a moment ago, but
                    // never inside the floor, so it is held rather than stacked or dropped.
                    askWithFloor(effect.text, "step " + effect.kind + " " + effect.stepId)
                }
                is CoachEffect.Warn -> {
                    val gate = gateSpeech(effect.mode)
                    val now = System.currentTimeMillis()
                    if (gate.shouldSpeak && !questionLedger.shouldSpeak(effect.text, now)) {
                        appendLog("held back " + effect.mode.id + ": same question just spoken")
                    } else if (gate.shouldSpeak) {
                        voice.ask(effect.text)
                        questionLedger.remember(effect.text, now)
                        lastSpokeAt = now
                        appendLog("speak " + effect.mode.id + ": " + gate.reason)
                        if (!voice.isLive) showScene(localCorrectionScene(effect.mode))
                    } else {
                        appendLog("held back " + effect.mode.id + ": " + gate.reason)
                    }
                }
                is CoachEffect.Advanced -> {
                    val step = procedure.stepById(effect.stepId)
                    appendLog("advance -> " + effect.stepId)
                    if (step != null) voice.noteStep(step.id, step.successSignal.description)
                }
                is CoachEffect.Completed -> {
                    appendLog("review complete")
                    askWithFloor(
                        "You are through the passes. What would you expect to see when this runs?",
                        "review complete"
                    )
                }
            }
        }
        _coach.value = machine.state()
    }

    /** Turns a defect report into annotation marks, in one place, so the language stays consistent. */
    private fun composeAnnotations(
        lineIndex: Int,
        defectId: String,
        token: String?,
        relatedLine: Int?,
        lineFraction: Float? = null
    ) {
        val target = _target.value
        if (target == null || !target.valid) {
            appendLog("no screen lock, marks held back")
            return
        }
        val now = System.currentTimeMillis()
        val override = lineFraction?.let { target.lineVFromFraction(it) }
        val marks = AnnotationComposer.forDefect(target, lineIndex, defectId, token, relatedLine, now, override)
        annotationSet.submit(marks, now)
        appendLog("marks: " + marks.joinToString(",") { it.kind.name })
    }

    /**
     * Speaks a question that matters regardless of what the code is doing, but never inside the
     * twelve second floor. If it lands too soon it is held and spoken the moment the floor passes,
     * so the tutor stays quiet without losing the question.
     */
    private fun askWithFloor(text: String, reason: String) {
        val now = System.currentTimeMillis()
        if (!questionLedger.shouldSpeak(text, now)) {
            appendLog("held " + reason + ": same question just spoken")
            return
        }
        val verdict = policy.cooldownHolds(now, lastSpokeAt)
        if (verdict.shouldSpeak) {
            pendingAsk = null
            voice.ask(text)
            questionLedger.remember(text, now)
            lastSpokeAt = now
            appendLog("ask " + reason + ": " + verdict.reason)
        } else {
            pendingAsk = text
            appendLog("held " + reason + ": " + verdict.reason)
        }
    }

    /** Speaks a held question once the floor allows it. Called every camera frame, which is cheap. */
    private fun flushPendingAsk() {
        val text = pendingAsk ?: return
        val now = System.currentTimeMillis()
        val verdict = policy.cooldownHolds(now, lastSpokeAt)
        if (!verdict.shouldSpeak) return
        pendingAsk = null
        voice.ask(text)
        questionLedger.remember(text, now)
        lastSpokeAt = now
        appendLog("held question spoken: " + verdict.reason)
    }

    /** The most recent movement either watcher saw: the whole frame, or the code inside the screen. */
    private fun lastMovementAtMs(): Long =
        maxOf(stability.lastChangeAtMs(), regionStability.lastChangeAtMs())

    /** Applies the interruption rule for procedures that watch a screen. */
    private fun gateSpeech(mode: FailureMode): InterruptionPolicy.Verdict {
        if (!procedure.requiresScreenTarget) {
            return InterruptionPolicy.Verdict(InterruptionPolicy.Decision.SPEAK, "procedure has no screen gate")
        }
        val now = System.currentTimeMillis()
        val verdict = policy.evaluate(
            InterruptionPolicy.Input(
                nowMs = now,
                lastCodeChangeAtMs = lastMovementAtMs(),
                defectPresent = defectPresent,
                targetPresent = targetTracker.current(now) != null,
                targetAgeMs = targetTracker.ageMs(now),
                lastSpokeAtMs = lastSpokeAt,
                sessionActive = started.get()
            )
        )
        _verdict.value = verdict
        return verdict
    }

    // ---------------------------------------------------------------- scene helpers

    private fun showScene(graph: SceneGraph) {
        _scene.value = graph
        sceneExpiresAt = System.currentTimeMillis() + graph.ttlMillis
    }

    /**
     * The local, model-free correction mark: an underline under the reported line, anchored in
     * the screen's own coordinates, so it stays on that line as the camera moves. Used by the
     * fallback path and by the demo trigger.
     */
    fun localCorrectionScene(mode: FailureMode, lineIndex: Int? = defectLine): SceneGraph {
        val accent = if (mode == FailureMode.SYNTAX_SLIP) "#FFB300" else "#FF5252"
        val line = lineIndex ?: 0
        val shapes = if (procedure.requiresScreenTarget) {
            listOf(
                SceneShape.Stroke(
                    from = AnchorRef.ScreenPlane(0.06f, lineV(line)),
                    to = AnchorRef.ScreenPlane(0.92f, lineV(line)),
                    style = ShapeStyle(accent, 3.5f)
                )
            )
        } else {
            listOf(
                SceneShape.Ring(
                    at = AnchorRef.HandPoint(Side.EITHER, Hand.INDEX_TIP),
                    radiusDp = 30f,
                    style = ShapeStyle(accent, 3.5f)
                ),
                SceneShape.Arrow(
                    from = AnchorRef.HandPoint(Side.EITHER, Hand.THUMB_TIP),
                    to = AnchorRef.HandPoint(Side.EITHER, Hand.INDEX_TIP),
                    style = ShapeStyle(accent, 3f),
                    bend = 0.14f
                )
            )
        }
        return SceneGraph(shapes, AppConfig.SCENE_DEFAULT_TTL_MS, machine.state().stepId)
    }

    /** Where a code line sits down the screen, using the live target if there is one. */
    fun lineV(lineIndex: Int): Float {
        val target = _target.value
        return if (target != null && target.valid) target.lineV(lineIndex) else 0.5f
    }

    // ---------------------------------------------------------------- debug / demo hooks

    /**
     * Drives the whole pipeline without the model: a defect report goes through the state
     * machine, the correction mark lands on a real line of the photographed screen, and the
     * question is spoken.
     */
    fun demoCorrection() {
        // With no model in the loop there are no corners, so the demo installs a stand-in screen
        // covering the middle of the frame. That is what makes the marks visible on a phone with
        // no key and no laptop in front of it.
        if (procedure.requiresScreenTarget && _target.value == null) {
            val width = if (frameWidth > 0) frameWidth else 1080
            val height = if (frameHeight > 0) frameHeight else 1920
            targetTracker.observe(
                ScreenTarget(
                    corners = listOf(
                        Vec(0.10f, 0.10f), Vec(0.90f, 0.10f),
                        Vec(0.90f, 0.90f), Vec(0.10f, 0.90f)
                    ),
                    confidence = 0.9f,
                    codeTop = 0.14f,
                    codeBottom = 0.86f,
                    lineCount = 40,
                    imageWidth = width,
                    imageHeight = height,
                    // Pale marks on a bright scene are invisible, so the demo reads the paper it is
                    // drawing on rather than assuming a dark editor.
                    darkSurface = surfaceIsDark(
                        listOf(
                            Vec(0.10f, 0.10f), Vec(0.90f, 0.10f),
                            Vec(0.90f, 0.90f), Vec(0.10f, 0.90f)
                        )
                    )
                ),
                System.currentTimeMillis()
            )
            _target.value = targetTracker.current(System.currentTimeMillis())
            appendLog("demo: stand-in screen installed")
        }
        val mode = if (procedure.requiresScreenTarget) FailureMode.LOGIC_ERROR else FailureMode.WRONG_TERMINAL
        val stepId = machine.state().stepId
        defectPresent = true
        defectLine = 12
        repeat(2) {
            metrics.observeFailure(stepId, true)
            handleEffects(machine.onEvent(CoachEvent.VisionReport(stepId, false, listOf(mode), 0.9f)))
        }
        showScene(localCorrectionScene(mode, 12))
        composeAnnotations(
            lineIndex = 12,
            defectId = mode.id,
            token = if (procedure.requiresScreenTarget) "digitValue" else null,
            relatedLine = if (procedure.requiresScreenTarget) 9 else null
        )
        if (_verdict.value?.shouldSpeak != true) {
            voice.ask(mode.question)
            lastSpokeAt = System.currentTimeMillis()
        }
        appendLog("demo: correction path")
    }

    fun demoAdvance() {
        handleEffects(machine.onEvent(CoachEvent.ManualAdvance("debug")))
    }

    fun demoReset() {
        handleEffects(machine.onEvent(CoachEvent.Reset))
        targetTracker.clear()
        _target.value = null
        annotationSet.clear()
        _annotations.value = emptyList()
        defectPresent = false
        defectLine = null
        val step = procedure.stepAt(0)
        if (step != null) voice.noteStep(step.id, step.successSignal.description)
    }

    fun labelCurrentFrame(failurePresent: Boolean) {
        metrics.labelFailure(machine.state().stepId, failurePresent)
        appendLog("labelled " + machine.state().stepId + " failure=" + failurePresent)
    }

    fun clearScene() {
        _scene.value = null
        sceneExpiresAt = 0L
    }

    fun appendLog(line: String) {
        val stamped = "%tH:%<tM:%<tS".format(System.currentTimeMillis()) + "  " + line
        _log.value = (_log.value + stamped).takeLast(120)
        Log.d(TAG, line)
    }

    private suspend fun tick() {
        while (scope.isActive) {
            delay(1_000L)
            if (!started.get()) break
            val now = System.currentTimeMillis()
            if (_scene.value != null && now > sceneExpiresAt) {
                _scene.value = null
            }
            _target.value = targetTracker.current(now)

            // Keep the lock alive and keep the model looking. A quiet model is the most likely
            // reason the overlay freezes, so the app asks rather than waits.
            if (voice.isLive && !voice.isSpeaking) {
                if (now - lastScreenReportAt > SCREEN_REQUEST_MS && now - lastScreenRequestAt > SCREEN_REQUEST_MS) {
                    lastScreenRequestAt = now
                    voice.requestScreenReading()
                    appendLog("asked for a screen reading")
                }
                // A review is only worth asking for once he has stopped typing: while the code is
                // moving the line numbers move with it, and marks that chase the caret look like the
                // app is confused rather than attentive.
                val stillFor = now - lastMovementAtMs()
                // A review needs something to review: asking before the screen is locked invites a
                // question about a line nobody can see.
                if (targetTracker.current(now) != null &&
                    now - lastReportAt > REVIEW_REQUEST_MS &&
                    now - lastReviewRequestAt > REVIEW_REQUEST_MS &&
                    stillFor > REVIEW_STILL_MS
                ) {
                    lastReviewRequestAt = now
                    voice.requestReview(machine.state().stepId)
                    appendLog("asked for a review, still for " + stillFor + "ms")
                }
            }

            val state = machine.state()
            val somethingInView = _hands.value?.hasHands == true || _target.value != null
            if (!state.completed && now - lastReportAt > NUDGE_AFTER_MS && somethingInView) {
                lastReportAt = now
                handleEffects(machine.onEvent(CoachEvent.Nudge))
            }
            _coach.value = machine.state()
        }
    }

    companion object {
        private const val TAG = "CoachEngine"
        private const val NUDGE_AFTER_MS = 25_000L
        private const val ANNOTATION_TICK_MS = 120L
        private const val SCREEN_REQUEST_MS = 2_500L
        private const val REVIEW_REQUEST_MS = 6_000L
        /** The code has to have been still this long before a review is worth asking for. */
        private const val REVIEW_STILL_MS = 1_200L
        private const val MIN_DEFECT_CONFIDENCE = 0.45f
        /** How long to wait for more calls before answering a burst, so one burst is one reply. */
        private const val TOOL_BATCH_QUIET_MS = 320L
        private const val INTRO_DELAY_MS = 2_500L
    }
}

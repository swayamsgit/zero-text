import com.zerotext.app.procedure.CoachEffect;
import com.zerotext.app.procedure.CoachEvent;
import com.zerotext.app.procedure.CodeReviewProcedure;
import com.zerotext.app.procedure.FailureMode;
import com.zerotext.app.procedure.ProcedureStateMachine;
import com.zerotext.app.scene.Annotation;
import com.zerotext.app.scene.AnnotationComposer;
import com.zerotext.app.scene.SceneGraph;
import com.zerotext.app.scene.SceneGraphParser;
import com.zerotext.app.scene.Vec;
import com.zerotext.app.target.ScreenTarget;
import com.zerotext.app.voice.LiveEvent;
import com.zerotext.app.voice.LiveFunctionCall;
import com.zerotext.app.voice.LiveProtocol;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class LiveSessionCheck {

    static final CountDownLatch done = new CountDownLatch(1);
    static final AtomicInteger audioFrames = new AtomicInteger();
    static final AtomicInteger audioBytes = new AtomicInteger();
    static final List<String> transcript = new ArrayList<>();
    static final ProcedureStateMachine machine = new ProcedureStateMachine(new CodeReviewProcedure());
    static ScreenTarget target;
    static String resumptionHandle;
    static volatile boolean sawSetup = false;
    static volatile boolean reconnected = false;
    static int attempts = 0;

    public static void main(String[] args) throws Exception {
        CodeReviewProcedure procedure = new CodeReviewProcedure();
        String instruction = procedure.resolvedSystemInstruction();
        System.out.println("instruction mentions Hindi: " + instruction.contains("Hindi and English"));
        System.out.println("instruction still says plain spoken English: " + instruction.contains("plain spoken English"));

        machine.start();
        connect(null);

        if (!done.await(9, TimeUnit.SECONDS)) {
            System.out.println("(session still open, closing on the timer)");
        }

        System.out.println("---- results ----");
        System.out.println("setupComplete received: " + sawSetup);
        System.out.println("audio frames received: " + audioFrames.get() + " (" + audioBytes.get() + " bytes decoded)");
        System.out.println("screen target locked: " + (target != null && target.getValid()));
        System.out.println("state machine reports seen: " + machine.state().getReportsSeen());
        System.out.println("state machine current pass: " + machine.state().getStepId());
        System.out.println("reconnected on goAway: " + reconnected + " (handle=" + resumptionHandle + ")");
        System.out.println("transcript:");
        for (String line : transcript) System.out.println("  " + line);
        System.exit(0);
    }

    static void connect(String handle) {
        OkHttpClient client = new OkHttpClient.Builder()
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(15, TimeUnit.SECONDS)
                .build();
        Request request = new Request.Builder()
                .url("ws://127.0.0.1:8787/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=test")
                .build();
        attempts++;
        client.newWebSocket(request, new WebSocketListener() {
            @Override public void onOpen(WebSocket ws, Response response) {
                CodeReviewProcedure procedure = new CodeReviewProcedure();
                ws.send(LiveProtocol.INSTANCE.setupFrame(
                        "gemini-4-live",
                        procedure.resolvedSystemInstruction(),
                        procedure.getToolDeclarationsJson(),
                        procedure.getLiveSpeechLanguage(),
                        "Aoede",
                        handle));
            }

            @Override public void onMessage(WebSocket ws, String text) {
                for (LiveEvent event : LiveProtocol.INSTANCE.parse(text)) {
                    handle(ws, event);
                }
            }

            @Override public void onFailure(WebSocket ws, Throwable t, Response response) {
                System.out.println("socket failure: " + t.getMessage());
                done.countDown();
            }
        });
    }

    static void handle(WebSocket ws, LiveEvent event) {
        if (event instanceof LiveEvent.SetupComplete) {
            sawSetup = true;
            transcript.add("setupComplete on attempt " + attempts);
            for (int i = 0; i < 3; i++) {
                byte[] pcm = new byte[3200];
                for (int b = 0; b < pcm.length; b++) pcm[b] = (byte) (b % 127);
                ws.send(LiveProtocol.INSTANCE.audioChunk(pcm));
            }
            byte[] jpeg = new byte[]{ (byte) 0xFF, (byte) 0xD8, 1, 2, 3, (byte) 0xFF, (byte) 0xD9 };
            ws.send(LiveProtocol.INSTANCE.imageChunk(jpeg));
            ws.send(LiveProtocol.INSTANCE.textTurn(
                    "Report the screen corners now with report_screen, and the code block bounds and line count."));
            return;
        }
        if (event instanceof LiveEvent.Audio) {
            audioFrames.incrementAndGet();
            audioBytes.addAndGet(((LiveEvent.Audio) event).getPcm().length);
            return;
        }
        if (event instanceof LiveEvent.ResumptionHandle) {
            resumptionHandle = ((LiveEvent.ResumptionHandle) event).getHandle();
            return;
        }
        if (event instanceof LiveEvent.GoAway) {
            transcript.add("goAway -> reconnecting with handle " + resumptionHandle);
            ws.close(1000, "reconnect");
            reconnected = true;
            connect(resumptionHandle);
            return;
        }
        if (event instanceof LiveEvent.ToolCall) {
            for (LiveFunctionCall call : ((LiveEvent.ToolCall) event).getCalls()) {
                handleCall(ws, call);
            }
        }
    }

    static void handleCall(WebSocket ws, LiveFunctionCall call) {
        try {
            JSONObject args = new JSONObject(call.getArgsJson());
            switch (call.getName()) {
                case "report_screen": {
                    JSONArray corners = args.getJSONArray("corners");
                    List<Vec> points = new ArrayList<>();
                    for (int i = 0; i < 4; i++) {
                        JSONObject p = corners.getJSONObject(i);
                        points.add(new Vec((float) p.getDouble("x"), (float) p.getDouble("y")));
                    }
                    target = new ScreenTarget(points, (float) args.optDouble("confidence", 0.5),
                            (float) args.optDouble("code_top", 0.12), (float) args.optDouble("code_bottom", 0.92),
                            args.optInt("line_count", 40), 1080, 1920, true, 0L);
                    transcript.add("report_screen -> target valid=" + target.getValid()
                            + " line12 v=" + String.format("%.3f", target.lineV(12)));
                    ws.send(LiveProtocol.INSTANCE.toolResponse(call.getId(), call.getName(), "{\"ok\":true}"));
                    return;
                }
                case "report_line_defect": {
                    String phase = args.optString("phase");
                    boolean satisfied = args.optBoolean("satisfied", false);
                    List<FailureMode> failures = new ArrayList<>();
                    JSONArray defects = args.optJSONArray("defects");
                    if (defects != null) {
                        for (int i = 0; i < defects.length(); i++) {
                            FailureMode mode = FailureMode.Companion.byId(defects.optString(i));
                            if (mode != null) failures.add(mode);
                        }
                    }
                    List<CoachEffect> effects = machine.onEvent(
                            new CoachEvent.VisionReport(phase, satisfied, failures, 0.81f));
                    for (CoachEffect effect : effects) {
                        transcript.add("effect: " + effect.getClass().getSimpleName());
                    }
                    String token = args.has("corrected_token") ? args.optString("corrected_token") : null;
                    if (target != null && target.getValid()) {
                        String defectId = failures.isEmpty() ? "logic_error" : failures.get(0).getId();
                        List<Annotation> marks = AnnotationComposer.INSTANCE.forDefect(
                                target, args.optInt("line_index", 0), defectId, token,
                                args.has("related_line_index") ? Integer.valueOf(args.optInt("related_line_index")) : null,
                                1000L, (Float) null);
                        transcript.add("composer -> " + marks.size() + " marks: " + describe(marks));
                    }
                    ws.send(LiveProtocol.INSTANCE.toolResponse(call.getId(), call.getName(),
                            "{\"ok\":true,\"current_step\":\"" + machine.state().getStepId() + "\"}"));
                    return;
                }
                case "draw_diagram": {
                    SceneGraphParser.Result parsed = SceneGraphParser.INSTANCE.parse(call.getArgsJson(), machine.state().getStepId());
                    SceneGraph graph = parsed.getGraph();
                    transcript.add("draw_diagram -> shapes=" + (graph == null ? 0 : graph.getShapes().size())
                            + " droppedTextFields=" + parsed.getDroppedTextFields());
                    ws.send(LiveProtocol.INSTANCE.toolResponse(call.getId(), call.getName(), "{\"ok\":true}"));
                    return;
                }
                default:
                    ws.send(LiveProtocol.INSTANCE.toolResponse(call.getId(), call.getName(), "{\"ok\":false}"));
            }
        } catch (Exception e) {
            System.out.println("call handling failed: " + e);
            done.countDown();
        }
    }

    static String describe(List<Annotation> marks) {
        StringBuilder sb = new StringBuilder();
        for (Annotation a : marks) {
            if (sb.length() > 0) sb.append(",");
            sb.append(a.getKind());
        }
        return sb.toString();
    }
}

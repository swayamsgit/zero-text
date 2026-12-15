# Zero-Text

A Socratic visual tutor with no text on screen.

You point a phone at your laptop while you work on code. Zero-Text watches the screen, stays
quiet while you are typing, and when something is about to break it asks you a question about
that exact line and draws a mark on the photographed screen, under the line, following it as the
camera moves. It never tells you the fix out loud: the question is spoken, and the only word
that ever appears on screen is the corrected token inside the patch.

One engine, one demo tonight. The same engine is meant for circuits on a breadboard and for
marking answer scripts against a model answer; those are roadmap, not built.

**Vertical:** coding, on a laptop screen.
**Language:** English (India) speech, questions in plain spoken English.
**Cost:** free tiers only. No card, no paid plan.

---

## What it needs

- Android Studio Ladybug or newer (AGP 8.5.2 / Gradle 8.7)
- JDK 17 (the one Android Studio ships is fine)
- An Android phone, Android 8.0 (API 26) or newer, with a camera. A real phone: the camera and
  the screen detection need real frames.
- Optionally a free Google AI Studio key for the live voice loop
  (https://aistudio.google.com/apikey, no card). Without any key the app still runs: the
  questions are spoken by the phone's own TTS engine and nothing is drawn from a model.

## Open, build, run

```
git clone https://github.com/swayamsgit/zero-text.git
```

Open the folder in Android Studio (`File > Open`, pick the folder with `settings.gradle.kts`),
let the Gradle sync finish, plug in the phone with USB debugging on, press Run.

Keys go in `local.properties`, which is git-ignored and created by Android Studio on first sync:

```properties
sdk.dir=/your/sdk/path
GEMINI_API_KEY=AIza...
# optional, see docs/MODEL_ROUTING.md
GNANI_API_KEY=
FEATHERLESS_API_KEY=
```

Command line:

```
./gradlew assembleDebug          # debug APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease        # demo APK: no debug tools inside
./gradlew installDebug           # build and install on the connected phone
./gradlew testDebugUnitTest      # the unit tests, no device needed
```

## Two variants

| Variant | Debug screen | Use |
| --- | --- | --- |
| `debug` | Long-press anywhere on the preview | Development: screen lock, line mapping, speech decisions, latency, false negatives. Double tap runs the demo. |
| `release` | Not in the APK | Anything a judge or a camera sees. Double tap still runs the demo. |

The split is structural. `DebugSurface` has two implementations, one per source set, and
`DebugActivity` is declared only in the debug manifest. A release build cannot open the debug
screen because the code that would open it was never compiled. Release is signed with the debug
key so it installs without keystore setup; replace that signing config before shipping anywhere.

## The first five minutes, in order

1. Clone, open in Android Studio, press Run. It asks for camera and microphone. Grant both. (If you
   refuse, the ring in the middle of the screen is a button: tap it and the app's settings page
   opens.)
2. You get the camera preview, the ink orb at the bottom, and nothing else. No words, by design.
   With no key there is also a small keyhole ring in the bottom-left corner, which is the way into
   the key screen.
3. **About two seconds in, on a phone with no key, it shows you the language once:** a patch on a
   line with the corrected token inside it, a pointer from the nearest edge, a rule under the
   statement, a bracket in the gutter, a connector between two lines, and one question spoken out
   loud. That is the product in ten seconds, without a README and without a key.
4. Point it at your editor. With a key, brackets no longer matter: the marks come from the model,
   placed on your own lines. Without a key, double tap anywhere repeats the demo.
5. To add a key without rebuilding: tap the pulsing keyhole ring in the bottom-left corner (it
   appears only while the app has no key), paste it, press Save, then come back to the app. It
   reconnects on return; you do not need to restart it. The long press on the preview opens the
   same screen.
6. What you should hear with a key: a real voice, Hindi and English mixed. Without one: two tones,
   then the phone's voice. If you hear the two tones, the live session is not up, and the debug
   screen says why.

## The no-text rule, and how it is checked

The live screen draws exactly one piece of text: the corrected token inside the patch, which is
the design decision this product makes on purpose. Everything else is marks. If you add a
`Text(...)` or a `drawText(...)` anywhere, the promise is broken, so check it the way it was
checked here:

```
grep -rn "drawText\|drawString\|nativeCanvas\|Text(" app/src/main/java/com/zerotext/app/ui app/src/main/java/com/zerotext/app/scene
```

Expected: two lines, the `drawText` import and the single `drawText` call in
`scene/AnnotationRenderer.kt` that draws the patch token. Debug text
lives in `app/src/debug` only and is not compiled into a release APK.

## What happens on screen

Nothing but the camera feed, a set of corner brackets, one small orb, and diagrams.

The frame is treated as film rather than as a sensor dump: the shadows are cooled, a warm pool sits
over the work, the corners roll off, and a fine grain moves over the whole image (`ui/Film.kt`).
It is plain alpha over the preview, so it costs one pass and changes nothing the app reads.

- **Corner brackets** are the lock. When the app first finds the screen, four brackets fly in from
  outside the frame and snap onto the corners it actually tracked, one line of light traces the edge
  once, then they settle to a slow breath, each corner a little out of phase. They dim and retract
  when the target is lost. They are drawn from the same tracked quad the marks use, so what they
  bracket is exactly what the overlay is holding on to.
- **While it reads the screen** a band of light travels down the locked area once every 2.6 seconds.
  It only appears while the session is thinking, and it is the only sign that a frame is being
  looked at.
- **The orb** is the entire status vocabulary, drawn as light rather than as a glyph: a warm core
  with a hot centre, a halo it throws, and a contact shadow under it so it sits on the glass with
  some weight. A slow breath (listening), a quarter of light sweeping around the core with a tail
  behind it (thinking), the same sweep faster and brighter with rings leaving it on the voice's
  rhythm (speaking), an ember (it has something to say and is waiting for you to stop typing, or the
  screen is not in frame). Every state change lands with a ring, so the surface moves between them
  instead of cutting.
- **The annotation language** is the interface. Four mark types, one hierarchy, all placed in the
  screen's own coordinates so they stay on their token as the camera drifts. Every mark is drawn as
  light on glass: a soft aura under the shape, a short bloom when it arrives (it grows into place
  instead of popping), a slow breath while it is held, and a fade when it leaves. The pointer and the
  rule fade out at the ends and are brightest where they point, and the patch throws its own colour.

  | Mark | Weight | What it is |
  | --- | --- | --- |
  | PATCH | loudest, the only saturated colour on the display | a solid block sitting exactly on the wrong token, with the corrected token inside it. One per screen, ever. |
  | POINTER | medium | a thin ink line entering from the nearest frame edge to a small square head |
  | RULE | medium | a rule under the statement being pointed at |
  | BRACKET | quiet | an L-corner in the line-number gutter, never on code |
  | CONNECTOR | quietest | a dashed line between two places that depend on each other, routed through the gutter, never across text |

  Coexistence: four marks live at once. When a fifth thing matters, the oldest quiet mark leaves;
  a patch never leaves to make room for something quieter, it is only replaced by a new patch.
  Marks enter one at a time, loudest first (patch, pointer, rule, bracket, connector), and leave in
  the reverse order, so the patch is always the last thing to go. The bracket owns the gutter
  column and connectors route through it, which is why nothing ever crosses a line of code.

No interface text: no labels, no buttons, no captions, no step counter, no onboarding. The one
place code text appears is inside a patch, which is a replacement of the content being looked at
rather than the app talking about itself. If a model tries to put a label into a diagram, the
parser counts it and drops it.

**Telling the offline voice apart:** whenever the live session is not up, a two-tone cue plays
before each question. That is deliberate: the fallback should be unmistakable in the first second,
not something you mistake for a bad connection to the good voice.

**First run, no key, no reading:** the first time the app opens on a phone with no key, it shows the
annotation language by itself about two seconds after the preview appears: a stand-in screen, a patch,
a pointer, a rule, a bracket, a connector, and one question spoken out loud. Once per install. That is
what a person who clones this actually sees first.

**Dropping a key in without a rebuild:** open the debug screen (long press), paste the key into the
field, press Save. It is stored on the phone, never in the repository, and it takes effect the next
time the screen opens. Clear it with the same screen.

**Showing the language without a key:** double-tap anywhere on the preview. That runs the scripted
correction (a stand-in screen, a patch on a line, a pointer, a rule, a bracket, a connector, and the
question spoken out loud), which is the fastest way to see the marks on the glass before any key
exists. It works in both builds and leaves no chrome behind.

## The engine

```
camera frame (CameraX, RGBA_8888 analysis)
   |
   +--> HandTracker (MediaPipe, optional hand anchors) --> HandFrame
   +--> LumaSampler (64x36 greyscale) --> FrameStability  "is the code still moving?"
   +--> FrameBridge (1 fps, JPEG <=768px) --> VoiceSession --> Gemini Live
                                                                  |
                            tool calls: report_screen, report_line_defect, draw_diagram
                                                                  |
                            ScreenTarget (4 corners + code block) --> Homography
                                                                  |
                            ProcedureStateMachine --> InterruptionPolicy --> spoken question
                                                                  |
                                                 SceneGraph --> drawn on the photographed screen
```

| Path | What it does |
| --- | --- |
| `camera/` | CameraX preview and the analysis stream |
| `target/` | Screen target, homography, target tracker, frame stability |
| `scene/` | Scene graph model, strict JSON parser, anchor resolver, Compose renderer |
| `procedure/` | **The seam.** Procedure definition, the two procedures, the five-step machine |
| `session/` | `CoachEngine` (wiring) and `InterruptionPolicy` |
| `voice/` | Gemini Live client, capture, playback, on-device TTS, reconnect and fallback |
| `vision/` | Frame throttling, JPEG encoding, luma sampling |
| `metrics/` | Latency windows, false-negative accounting |
| `ui/` | The one screen: preview, viewfinder, orb, overlay |

### Registration: how a mark stays on a line

The model reports the four corners of the laptop screen as it sees them in the frame, clockwise
from the top-left, plus where the code block starts and ends inside that screen and how many lines
are visible. From those corners the app builds a projective map from the unit square to the
photographed quad (`target/Homography.kt`). A code line is addressed as a position in that unit
square: `v = codeTop + (lineIndex + 0.5) / lineCount * (codeBottom - codeTop)`, or straight from
`line_fraction` when the model can point at the line more reliably than it can count lines. A
reported position is clamped to the code block, and a defect reported with confidence below 0.45
draws no marks and is logged instead, so a guess never lands on the wrong line. So a mark is
expressed as `(u, v)` in screen coordinates, and it lands on the line no matter where the phone is.

Corner observations arrive far more slowly than camera frames, so `TargetTracker` blends each new
observation into the last one and keeps using the blend in between. A target older than three
seconds is treated as gone: the overlay stops drawing rather than drawing in the wrong place.

**Known limit, stated plainly:** this holds while the screen is roughly in frame and the camera
moves slowly. It is not a full SLAM-style tracker, so a fast pan will make the mark lag until the
next corner report. The demo is built for a phone propped up or held still-ish, and the README says
so rather than pretending otherwise.

### The interruption rule

`session/InterruptionPolicy.kt`. All four must be true before a question is spoken:

1. a defect is present in what the model can see,
2. the screen is in frame and its reading is recent (two screen reports, six seconds),
3. the code has been visually still for 2.5 seconds (typing counts as movement),
4. at least 12 seconds have passed since the last thing it said.

Each refusal has a reason string, and the debug screen shows it. A step change is spoken even if
the code was moving a moment ago, because a pass finishing is worth a sentence, but it still waits
for the twelve second floor: a question that arrives too soon is held and spoken as soon as the
floor passes, never stacked and never dropped. The same question is never said twice in a row
inside 45 seconds.

### The five passes

| Step id | Pass | Typical defects it looks for |
| --- | --- | --- |
| `read_shape` | What is this block supposed to produce? | `syntax_slip` |
| `check_values` | Names and types | `wrong_variable`, `type_mismatch` |
| `check_flow` | Walk the control flow | `logic_error`, `mutation_side_effect`, `unreachable_path` |
| `check_edges` | Bounds, empty, missing | `off_by_one`, `loop_bound`, `unhandled_null` |
| `final_pass` | Would this run? | `missing_return` |

A pass advances only after three consecutive reports agree, so one lucky frame cannot skip it.
A defect must be reported twice in a row before the learner hears about it, and the same defect is
not re-warned more than three times per pass.

### The seams

**1. Procedure** (`procedure/ProcedureDefinition.kt`). Ordered steps, the spoken question for each,
its probes, the success signal, and the failures that belong to it. `CodeReviewProcedure` is the
demo; `PlugTopProcedure` (wiring a 3-pin plug top) is still in the repo as a second implementation,
which is the proof the seam is real. `CoachEngine(context, scope, procedure)` takes any
implementation.

**2. Target** (`target/`). Anything with four corners and a plane. The coding vertical uses a
laptop screen; the plug vertical used hand landmarks instead, which is why `AnchorRef` supports
both `ScreenPlane` and `HandPoint`/`ToolAxis`.

**3. Vision to state** (`report_screen`, `report_line_defect`). The model reports, the machine
decides. Reports for a pass other than the current one are ignored.

**4. Scene graph to pixels** (`draw_diagram`). Anchors are `u`/`v` on the screen; shapes are
`stroke`, `ring`, `arrow`, `tool_axis`. There is no text field in the schema and textual keys are
counted and dropped.

**5. Voice** (`voice/`). Gemini Live is wired: 16 kHz PCM in, 24 kHz PCM out, `setup` then
`setupComplete`, tool calls answered with `toolResponse`, `interrupted` flushes playback, `goAway`
triggers a pre-emptive reconnect, resumption handles continue the conversation, five failed
attempts drop to on-device TTS. Provider choice and keys: see `docs/MODEL_ROUTING.md`.

## Measuring the false-negative rate

The expensive error is a false negative: a mistake is on screen and the app says nothing. The
plumbing is `metrics/DetectionMetrics.kt`; the number is on the debug screen.

1. Open the debug screen (long press on the preview in a debug build).
2. For a frame you care about, press **Label: failure present** or **Label: no failure**. That is
   the human ground truth for the current pass.
3. Let the detector report on that pass. The pair is classified as caught, missed, false alarm or
   correct silence.
4. `FN` shows `missed / (missed + caught)`. Before any labels exist it shows `no labels yet`, not
   `0%`, because an unmeasured detector is not a perfect one.

Suggested run: five repeats of each defect type plus five clean passes, same phone, same light,
screen propped up. Report per defect, not one blended number: some defects are far more visible
than others.

## What works, what is unproven

**Verified by running it here**

- `./gradlew assembleDebug` produces an installable APK; `assembleRelease` compiles and packages.
- The unit tests pass: the five-step machine, the scene-graph parser, the anchor resolver, the
  homography (axis-aligned, parallelogram, perspective trapezoid, degenerate quads rejected),
  the screen target line mapping, the target tracker's smoothing and staleness, the interruption
  policy, frame stability, the annotation set (enter order, the four-mark ceiling, quiet-mark
  eviction, patch replacement), the annotation composer, the metrics and the latency meter.
- The debug screen is provably absent from the release manifest.
- No key in the repo, and the no-key path works: on-device TTS, the scripted correction drawn
  once, and no words on screen beyond the corrected token in the patch.
- A real Gemini Live session, opened against the live endpoint with a real key: `setupComplete`
  arrived, the model called `report_screen`, `report_line_defect` and `draw_diagram`, the replies
  were answered in one frame, and the spoken answer came back in Hindi with a transcript. An
  invalid key is refused by the server with a close reason that names the key, which is what the
  fast fallback in `VoiceSession` keys off.
- A burst of three tool calls arriving 45 to 85 ms apart used to produce three spoken turns and
  10.2 s of audio; with the hold-and-answer-once change the same prompt produces one reply frame
  and 4.4 s.

**Unproven, needs his phone**

- Live camera, screen detection, and how steady the registration feels in the hand.
- The live session with his own key on his own network, and how the voice sounds on his phone.
- Echo cancellation on a real speaker: the code asks for the voice communication source and turns
  the platform's canceller on when the phone has one, but only a phone can show whether the tutor
  stops hearing itself.
- On-device hand tracking (only used by the plug procedure now).

**Not built, deliberately**

- Circuits and answer-script marking: roadmap slides.
- The web front door: after the app, per his sequencing.

## Troubleshooting

| Symptom | Cause |
| --- | --- |
| The pulsing keyhole ring is in the corner and the tutor stays quiet | No key yet. Tap the ring, paste one, come back: it reconnects on return. |
| One spoken line says the voice link is gone | A live session was lost and the app fell back to the phone's voice. The debug screen says why. |
| Black screen, pulsing ring | Camera or microphone permission denied. Grant both, or reinstall. |
| Brackets stay dim | No screen corners reported: the model has not seen a screen yet, or the session is down. |
| A mark lags when you pan fast | Expected: corner reports arrive about once a second. Prop the phone or move slowly. |
| `SDK location not found` | Open the folder in Android Studio once, or set `sdk.dir` in `local.properties`. |

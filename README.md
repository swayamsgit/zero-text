# Zero-Text

A Socratic visual tutor with no text on screen.

You point a phone at your laptop while you work on code. Zero-Text watches the screen, stays
quiet while you are typing, and when something is about to break it asks you a question about
that exact line and draws a mark on the photographed screen, under the line, following it as the
camera moves. It never gives you the fix and it never writes a word on screen.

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
./gradlew testDebugUnitTest      # 71 unit tests, no device needed
```

## Two variants

| Variant | Debug screen | Use |
| --- | --- | --- |
| `debug` | Long-press anywhere on the preview | Development: screen lock, line mapping, speech decisions, latency, false negatives |
| `release` | Not in the APK | Anything a judge or a camera sees |

The split is structural. `DebugSurface` has two implementations, one per source set, and
`DebugActivity` is declared only in the debug manifest. A release build cannot open the debug
screen because the code that would open it was never compiled. Release is signed with the debug
key so it installs without keystore setup; replace that signing config before shipping anywhere.

## What happens on screen

Nothing but the camera feed, a set of corner brackets, one small orb, and diagrams.

- **Corner brackets** brighten when a laptop screen is locked. That is the only indication that
  the overlay has something to hold on to.
- **The orb** is the entire status vocabulary: a slow breath (listening), a sweeping arc
  (thinking), a faster brighter arc (speaking), a dim still ring (it has something to say and is
  waiting for you to stop typing, or the screen is not in frame).
- **The annotation language** is the interface. Four mark types, one hierarchy, all placed in the
  screen's own coordinates so they stay on their token as the camera drifts:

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
2. the screen is in frame and its reading is less than 3 seconds old,
3. the code has been visually still for 2.5 seconds (typing counts as movement),
4. at least 12 seconds have passed since the last thing it said.

Each refusal has a reason string, and the debug screen shows it. A step change is always spoken,
because a pass finishing is worth a sentence.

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
- 71 unit tests pass: the five-step machine, the scene-graph parser, the anchor resolver, the
  homography (axis-aligned, parallelogram, perspective trapezoid, degenerate quads rejected),
  the screen target line mapping, the target tracker's smoothing and staleness, the interruption
  policy, frame stability, the annotation set (enter order, the four-mark ceiling, quiet-mark
  eviction, patch replacement), the annotation composer, the metrics and the latency meter.
- The debug screen is provably absent from the release manifest.
- No key in the repo, and the no-key path works: on-device TTS, zero text on screen.

**Unproven, needs his phone**

- Live camera, screen detection, and how steady the registration feels in the hand.
- A real Gemini Live session. The message shapes follow the published contract, but no session has
  been opened: there is no key in this build.
- On-device hand tracking (only used by the plug procedure now).

**Not built, deliberately**

- Circuits and answer-script marking: roadmap slides.
- The web front door: after the app, per his sequencing.

## Troubleshooting

| Symptom | Cause |
| --- | --- |
| Voice never connects, one spoken line says the voice link is gone | No key, or the key is not in `local.properties`. The fallback is deliberate. |
| Black screen, pulsing ring | Camera or microphone permission denied. Grant both, or reinstall. |
| Brackets stay dim | No screen corners reported: the model has not seen a screen yet, or the session is down. |
| A mark lags when you pan fast | Expected: corner reports arrive about once a second. Prop the phone or move slowly. |
| `SDK location not found` | Open the folder in Android Studio once, or set `sdk.dir` in `local.properties`. |

# Model routing

The app is built so a vendor can be swapped without touching the feature code. Keys are read at
build time from `local.properties` (git-ignored) into `BuildConfig`; nothing else in the codebase
knows a key exists.

```properties
# local.properties
GEMINI_API_KEY=
GNANI_API_KEY=
FEATHERLESS_API_KEY=
```

Any key left empty simply means that provider is unavailable. With all three empty the app still
runs: the state machine's own questions are spoken by Android's on-device TTS and nothing is
rendered as text. That path is the one that must keep working, and it is the path the demo falls
back to if a network drops mid-talk.

## Slots

| Slot | What it does | Latency budget | First choice | Then | Then |
| --- | --- | --- | --- | --- | --- |
| `vision_small` | Per-frame look at the screen: is a line wrong, where is the screen | ~1 s, 1 frame/s | Gemini Live (`gemini-4-live`, images inline in the same session) | Featherless hosted VLM, one call per frame | no vision: only the local correction mark and the questions |
| `vision_large` | Second opinion when `vision_small` is unsure | a few seconds, rare | Gemini Live, asked again with a narrower question | Featherless larger model | none: report low confidence and stay quiet |
| `speech_live` | The duplex voice loop: it listens and talks back | under ~1 s | Gemini Live (`gemini-4-live`) | Gnani Voice (Hindi, `indic-auto`) once a client is written | on-device TTS, one-way |
| `speech_tts` | Speaking the state machine's questions when the live loop is down | none | Gnani Timbre (Hindi) | Android `TextToSpeech` (`en-IN` or `hi-IN`) | Android `TextToSpeech` |

## What is actually wired today

- **Gemini Live**: wired end to end in `voice/GeminiLiveClient.kt` and `voice/VoiceSession.kt`
  (16 kHz PCM up, 24 kHz PCM down, tool calls, resumption handles, `goAway` handling, capped
  backoff). Not yet run against the live API, because no key exists in this build.
- **On-device TTS**: wired in `voice/TtsFallback.kt` and used whenever the live loop is not up.
  This is the path that runs today with no keys at all.
- **Gnani Voice**: not wired. Their STT/TTS are REST plus WebSocket and their docs are public
  (docs.gnani.ai); the client would sit behind the same `VoiceSession` seam. It needs a key.
- **Featherless**: not wired. It would be a second `vision_large` opinion behind the same tool
  interface (`report_line_defect`), so nothing above it changes.

## Verified limits (from the vendors' own docs, December 2026)

- **Gemini Live** (`gemini-4-live`): free usage tier, 65,000 input tokens per minute, no billing
  account required. Images are capped at 1 frame per second by the API.
  Source: https://ai.google.dev/gemini-api/docs/rate-limits and https://ai.google.dev/gemini-api/docs/live
- **Gnani**: Free plan, 1 request/second and 20 concurrent WebSocket sessions; STT billed at
  Rs 20 per hour of audio on paid tiers. Ten languages: Bengali, English, Gujarati, Hindi, Kannada,
  Malayalam, Marathi, Punjabi, Tamil, Telugu, plus `indic-auto` detection on Prisma v3.0.
  **Odia is not supported**, which is why the demo is Hindi.
  Source: https://docs.gnani.ai/api/STT/languages and https://docs.gnani.ai/resources/limits-and-billing
- **Featherless**: pay-as-you-go credit plans, no model-size cap, 100 concurrent units, 256K
  context. The sponsor credit is what would fund the build's inference.
  Source: https://featherless.ai/docs/plans

## Fallback chain, as a single sentence

If the live speech session cannot be held, the questions still get asked by on-device TTS; if the
vision model cannot see the screen, the app draws nothing and says nothing rather than pointing at
a guess; if the screen leaves the frame, the overlay stops drawing and the orb goes dim until the
screen is back.

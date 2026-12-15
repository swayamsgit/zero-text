# Live session check

A protocol-faithful stand-in for the Gemini Live endpoint, plus a harness that drives the app's real
client code against it. It exists because a live session needs a key, and a key is the one thing the
build does not have.

What it proves, without a key:

- the setup frame the app sends (model, responseModalities AUDIO, speechConfig.languageCode, voice,
  tool declarations, system instruction, resumption handle) is well formed and accepted;
- audio chunks, image frames and text turns go out in the documented shapes;
- setupComplete, serverContent audio, toolCall, sessionResumptionUpdate and goAway are all parsed, and
  the decoded audio reaches the playback path;
- tool calls flow into the real ProcedureStateMachine, ScreenTarget and AnnotationComposer, so a defect
  report really does produce a spoken warning and the annotation marks;
- goAway triggers a reconnect that carries the resumption handle.

What it cannot prove: that Google accepts a valid key. That is one run with a key, nothing else.

## Running it

    cd tools/live-check
    npm install ws
    node mock.mjs &
    # with the app's debug classes on the classpath, plus kotlin-stdlib, okhttp, okio, org.json:
    javac -cp "$CP" -d . LiveSessionCheck.java && java -cp "$CP:." LiveSessionCheck

The endpoint itself is verified separately: a socket to the real
wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent
opens, and with a deliberately invalid key the server closes it with code 1007 and
"API key not valid. Please pass a valid API key." That confirms the URL, the version and the
transport; only the key is missing.

import { WebSocketServer } from 'ws';

const PORT = 8787;
const log = (...a) => console.log('[mock]', ...a);

function pcm24kTone(ms) {
  const rate = 24000, samples = Math.floor(rate * ms / 1000);
  const buf = Buffer.alloc(samples * 2);
  for (let i = 0; i < samples; i++) {
    const v = Math.round(Math.sin(2 * Math.PI * 440 * i / rate) * 0.2 * 32767);
    buf.writeInt16LE(v, i * 2);
  }
  return buf.toString('base64');
}

function audioFrame() {
  return JSON.stringify({
    serverContent: {
      modelTurn: { parts: [{ inlineData: { mimeType: 'audio/pcm;rate=24000', data: pcm24kTone(120) } }] },
      turnComplete: true
    }
  });
}

const wss = new WebSocketServer({ port: PORT });
log('listening on', PORT);

wss.on('connection', (ws, req) => {
  log('connection, key param present:', /[?&]key=/.test(req.url));
  let sawSetup = false, audioChunks = 0, images = 0, texts = 0, toolResponses = 0, sentGoAway = false;

  ws.on('message', (raw) => {
    let msg;
    try { msg = JSON.parse(raw.toString()); } catch { log('unparseable frame'); return; }

    if (msg.setup) {
      sawSetup = true;
      const s = msg.setup;
      const instruction = s.systemInstruction?.parts?.[0]?.text || '';
      log('setup model=', s.model,
          '| language=', s.generationConfig?.speechConfig?.languageCode,
          '| modalities=', JSON.stringify(s.generationConfig?.responseModalities),
          '| voice=', s.generationConfig?.speechConfig?.voiceConfig?.prebuiltVoiceConfig?.voiceName,
          '| tools=', (s.tools?.[0]?.functionDeclarations || []).map(d => d.name).join('+'),
          '| instructionChars=', instruction.length,
          '| resumptionHandle=', s.sessionResumption?.handle ?? '(none)',
          '| mentionsHindi=', /Hindi and English/.test(instruction),
          '| stillSaysPlainEnglish=', /plain spoken English/.test(instruction));
      ws.send(JSON.stringify({ setupComplete: {} }));
      ws.send(JSON.stringify({ sessionResumptionUpdate: { newHandle: 'handle-abc123', resumable: true } }));
      return;
    }

    if (msg.realtimeInput) {
      const chunk = msg.realtimeInput.mediaChunks?.[0] || {};
      if ((chunk.mimeType || '').startsWith('audio/')) audioChunks++;
      if ((chunk.mimeType || '').startsWith('image/')) images++;
      if (audioChunks === 3) {
        ws.send(JSON.stringify({
          toolCall: {
            functionCalls: [
              { id: 'call-screen', name: 'report_screen', args: {
                  corners: [{x:0.12,y:0.10},{x:0.88,y:0.09},{x:0.90,y:0.88},{x:0.10,y:0.89}],
                  confidence: 0.87, code_top: 0.14, code_bottom: 0.86, line_count: 40 } },
              { id: 'call-defect', name: 'report_line_defect', args: {
                  phase: 'check_flow', satisfied: false, line_index: 12,
                  line_fraction: 0.31, defects: ['logic_error'],
                  corrected_token: 'digitValue', related_line_index: 9, confidence: 0.81 } },
              { id: 'call-defect-2', name: 'report_line_defect', args: {
                  phase: 'read_shape', satisfied: false, line_index: 12,
                  line_fraction: 0.31, defects: ['syntax_slip'],
                  corrected_token: 'digitValue', confidence: 0.83 } }
            ]
          }
        }));
      }
      return;
    }

    if (msg.clientContent) {
      texts++;
      log('text turn:', (msg.clientContent.turns?.[0]?.parts?.[0]?.text || '').slice(0, 70));
      ws.send(JSON.stringify({
        toolCall: {
          functionCalls: [
            { id: 'call-draw', name: 'draw_diagram', args: {
                ttl_ms: 4000,
                shapes: [
                  { kind: 'stroke', from: {u:0.06,v:0.31}, to: {u:0.92,v:0.31} },
                  { kind: 'ring', at: {u:0.4,v:0.31}, radius_dp: 30 }
                ] } }
          ]
        }
      }));
      ws.send(audioFrame());
      return;
    }

    if (msg.toolResponse) {
      toolResponses++;
      const responses = msg.toolResponse.functionResponses || [];
      log('toolResponse:', responses.map(r => r.name + ' -> ' + JSON.stringify(r.response)).join(' | '));
      ws.send(audioFrame());
      if (toolResponses >= 2 && !sentGoAway) {
        sentGoAway = true;
        log('sending goAway to exercise reconnect');
        ws.send(JSON.stringify({ goAway: { timeLeft: '2s' } }));
      }
      return;
    }
  });

  ws.on('close', (code) => log('closed code=', code, '| setupSeen=', sawSetup, '| audio=', audioChunks, '| images=', images, '| texts=', texts, '| toolResponses=', toolResponses));
});

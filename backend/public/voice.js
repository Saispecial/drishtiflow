const OUTPUT_RATE = 16000;
const RECORDING_MS = 9500;

function wavBase64(chunks, inputRate) {
  const input = new Float32Array(chunks.reduce((length, chunk) => length + chunk.length, 0));
  let offset = 0;
  for (const chunk of chunks) {
    input.set(chunk, offset);
    offset += chunk.length;
  }
  const count = Math.min(OUTPUT_RATE * 9.5, Math.floor(input.length * OUTPUT_RATE / inputRate));
  if (count < OUTPUT_RATE / 4) throw new Error("That recording was too short. Try speaking again.");
  const bytes = new Uint8Array(44 + count * 2);
  const view = new DataView(bytes.buffer);
  function mark(position, word) {
    for (let index = 0; index < word.length; index++) bytes[position + index] = word.charCodeAt(index);
  }
  mark(0, "RIFF"); view.setUint32(4, bytes.length - 8, true); mark(8, "WAVE");
  mark(12, "fmt "); view.setUint32(16, 16, true); view.setUint16(20, 1, true); view.setUint16(22, 1, true);
  view.setUint32(24, OUTPUT_RATE, true); view.setUint32(28, OUTPUT_RATE * 2, true);
  view.setUint16(32, 2, true); view.setUint16(34, 16, true);
  mark(36, "data"); view.setUint32(40, count * 2, true);
  for (let index = 0; index < count; index++) {
    const source = index * inputRate / OUTPUT_RATE;
    const before = Math.floor(source);
    const sample = input[before] + ((input[before + 1] ?? input[before]) - input[before]) * (source - before);
    view.setInt16(index * 2 + 44, Math.round(Math.max(-1, Math.min(1, sample)) * 32767), true);
  }
  let binary = "";
  for (let start = 0; start < bytes.length; start += 8192) {
    binary += String.fromCharCode(...bytes.subarray(start, start + 8192));
  }
  return btoa(binary);
}

export async function recordVoice(signal, onReady) {
  if (!window.AudioContext || !window.AudioWorkletNode || !navigator.mediaDevices?.getUserMedia) {
    throw new Error("Voice recording is unavailable in this browser. Type your question instead.");
  }
  const context = new AudioContext();
  let stream;
  let timeout;
  let failSafe;
  const abort = () => stream?.getTracks().forEach(track => track.stop());
  signal.addEventListener("abort", abort, { once: true });
  try {
    await context.resume();
    await context.audioWorklet.addModule("/pcm-worklet.js");
    stream = await navigator.mediaDevices.getUserMedia({ audio: { channelCount: 1, echoCancellation: true }, video: false });
    signal.throwIfAborted();
    const audio = context.createMediaStreamSource(stream);
    const worklet = new AudioWorkletNode(context, "drishti-voice-buffer");
    const silent = context.createGain();
    silent.gain.value = 0;
    const chunks = await new Promise((resolve, reject) => {
      const parts = [];
      let stopping = false;
      const stop = () => {
        if (stopping) return;
        stopping = true;
        worklet.port.postMessage("stop");
        failSafe = setTimeout(() => reject(new Error("Couldn't finish recording. Try again.")), 1500);
      };
      signal.addEventListener("abort", () => reject(signal.reason), { once: true });
      worklet.port.onmessage = ({ data }) => {
        if (data.end) resolve(parts);
        else if (data.samples) parts.push(data.samples);
      };
      audio.connect(worklet).connect(silent).connect(context.destination);
      onReady(stop);
      timeout = setTimeout(stop, RECORDING_MS);
    });
    return wavBase64(chunks, context.sampleRate);
  } finally {
    clearTimeout(timeout);
    clearTimeout(failSafe);
    signal.removeEventListener("abort", abort);
    abort();
    await context.close();
  }
}

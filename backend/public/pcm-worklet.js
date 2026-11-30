class VoiceBuffer extends AudioWorkletProcessor {
  constructor() {
    super();
    this.chunk = new Float32Array(2048);
    this.offset = 0;
    this.stopped = false;
    this.port.onmessage = () => {
      this.stopped = true;
      this.sendChunk();
      this.port.postMessage({ end: true });
    };
  }
  sendChunk() {
    if (this.offset === 0) return;
    const samples = this.chunk.slice(0, this.offset);
    this.port.postMessage({ samples }, [samples.buffer]);
    this.offset = 0;
  }
  process(inputs) {
    if (this.stopped) return false;
    const channel = inputs[0]?.[0];
    if (channel) {
      for (const sample of channel) {
        this.chunk[this.offset++] = sample;
        if (this.offset === this.chunk.length) this.sendChunk();
      }
    }
    return true;
  }
}

registerProcessor("drishti-voice-buffer", VoiceBuffer);

// Locally synthesized celebration sounds (no files, no internet) —
// same set as Android 4.4: applause, balloon pop, sparkle, fireworks,
// hearts, confetti horn, trophy fanfare, medal, whistle.
(function () {
  'use strict';
  let ctx = null, master = null;
  function ac() {
    if (!ctx) {
      ctx = new (window.AudioContext || window.webkitAudioContext)();
      master = ctx.createGain(); master.gain.value = 0.9;
      const comp = ctx.createDynamicsCompressor();
      master.connect(comp); comp.connect(ctx.destination);
    }
    if (ctx.state === 'suspended') ctx.resume();
    return ctx;
  }
  function noiseBuf(dur) {
    const c = ac(), b = c.createBuffer(1, Math.ceil(c.sampleRate * dur), c.sampleRate);
    const d = b.getChannelData(0);
    for (let i = 0; i < d.length; i++) d[i] = Math.random() * 2 - 1;
    return b;
  }
  function noise(dur, filterType, freq, gain, when, q) {
    const c = ac(), t = c.currentTime + (when || 0);
    const src = c.createBufferSource(); src.buffer = noiseBuf(dur + 0.05);
    const f = c.createBiquadFilter(); f.type = filterType; f.frequency.value = freq; f.Q.value = q || 0.8;
    const g = c.createGain();
    g.gain.setValueAtTime(gain, t);
    g.gain.exponentialRampToValueAtTime(0.001, t + dur);
    src.connect(f); f.connect(g); g.connect(master);
    src.start(t); src.stop(t + dur + 0.05);
  }
  function tone(freq, dur, type, gain, when, slideTo) {
    const c = ac(), t = c.currentTime + (when || 0);
    const o = c.createOscillator(), g = c.createGain();
    o.type = type || 'sine'; o.frequency.setValueAtTime(freq, t);
    if (slideTo) o.frequency.exponentialRampToValueAtTime(slideTo, t + dur);
    g.gain.setValueAtTime(0.0001, t);
    g.gain.exponentialRampToValueAtTime(gain, t + 0.02);
    g.gain.exponentialRampToValueAtTime(0.001, t + dur);
    o.connect(g); g.connect(master); o.start(t); o.stop(t + dur + 0.05);
  }
  const S = {
    pop() { // balloon burst: shock + rubber membrane + air
      noise(0.16, 'highpass', 900, 0.9, 0);
      tone(220, 0.14, 'triangle', 0.5, 0, 55);
      noise(0.3, 'bandpass', 2400, 0.25, 0.02, 2);
    },
    applause(dur) {
      dur = dur || 2.6;
      for (let i = 0; i < 90; i++) {
        const w = Math.random() * dur;
        noise(0.07, 'bandpass', 1200 + Math.random() * 1600, 0.16 + Math.random() * 0.2, w, 1.4);
      }
      // crowd cheer swell
      noise(dur, 'bandpass', 700, 0.05, 0, 0.6);
      [523, 659, 784].forEach((f, i) => tone(f, 0.5, 'triangle', 0.08, 0.15 + i * 0.13));
    },
    sparkle() { [1568, 2093, 2637, 3136].forEach((f, i) => tone(f, 0.35, 'sine', 0.16, i * 0.09)); },
    fireworks() {
      tone(300, 0.7, 'sine', 0.12, 0, 1400);
      noise(0.5, 'lowpass', 500, 0.8, 0.72);
      for (let i = 0; i < 26; i++) noise(0.08, 'highpass', 3000, 0.12, 0.8 + Math.random() * 0.9);
      S.sparkle();
    },
    hearts() { [659, 784, 988, 1319].forEach((f, i) => tone(f, 0.45, 'triangle', 0.2, i * 0.14)); },
    confetti() {
      tone(392, 0.32, 'square', 0.07, 0); tone(523, 0.32, 'square', 0.07, 0.05);
      noise(0.5, 'highpass', 2500, 0.18, 0.08);
      [784, 988, 1175].forEach((f, i) => tone(f, 0.4, 'triangle', 0.14, 0.18 + i * 0.1));
    },
    trophy() { [523, 659, 784, 1047, 784, 1047].forEach((f, i) => tone(f, 0.55, 'triangle', 0.22, i * 0.16)); S.applause(1.8); },
    medal() { tone(2093, 0.9, 'sine', 0.22, 0); tone(2637, 0.9, 'sine', 0.14, 0.06); tone(1568, 0.7, 'sine', 0.12, 0.12); },
    whistle() { tone(2200, 0.5, 'sine', 0.18, 0, 2900); tone(2900, 0.35, 'sine', 0.14, 0.45, 2400); },
    boing() { tone(180, 0.35, 'sine', 0.25, 0, 520); },
    ding() { tone(1319, 0.6, 'sine', 0.2, 0); tone(1976, 0.5, 'sine', 0.1, 0.03); },
    whoosh() { noise(0.45, 'bandpass', 900, 0.3, 0, 1.2); },
    rocket() { noise(0.9, 'lowpass', 900, 0.4, 0); tone(200, 0.9, 'sawtooth', 0.05, 0, 900); },
    fire() { noise(0.8, 'lowpass', 600, 0.35, 0); },
    idea() { tone(988, 0.3, 'sine', 0.18, 0); tone(1568, 0.45, 'sine', 0.18, 0.14); },
    timerDone() { [0, 0.35, 0.7].forEach(w => tone(1568, 0.3, 'square', 0.1, w)); }
  };
  window.LawhSounds = S;
})();

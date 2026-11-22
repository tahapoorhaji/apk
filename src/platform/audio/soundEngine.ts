class SoundEngine {
  private ctx: AudioContext | null = null;

  private getContext(): AudioContext | null {
    if (typeof window === 'undefined') return null;
    const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
    if (!AudioCtx) return null;
    if (!this.ctx) this.ctx = new AudioCtx();
    if (this.ctx.state === 'suspended') {
      void this.ctx.resume();
    }
    return this.ctx;
  }

  private playTone(
    freq: number,
    duration: number,
    type: OscillatorType = 'sine',
    delay = 0,
    volume = 0.09
  ): void {
    const c = this.getContext();
    if (!c) return;
    try {
      const osc = c.createOscillator();
      const gain = c.createGain();
      osc.type = type;
      osc.frequency.setValueAtTime(freq, c.currentTime + delay);
      gain.gain.setValueAtTime(volume, c.currentTime + delay);
      gain.gain.exponentialRampToValueAtTime(0.0008, c.currentTime + delay + duration);
      osc.connect(gain);
      gain.connect(c.destination);
      osc.start(c.currentTime + delay);
      osc.stop(c.currentTime + delay + duration);
    } catch {
      // Ignore audio errors
    }
  }

  tap(): void {
    this.playTone(540, 0.06, 'sine', 0, 0.06);
  }

  complete(): void {
    this.playTone(523.25, 0.14, 'triangle', 0, 0.1);
    this.playTone(659.25, 0.16, 'triangle', 0.065, 0.1);
    this.playTone(783.99, 0.26, 'sine', 0.13, 0.12);
  }

  levelUp(): void {
    [523.25, 659.25, 783.99, 1046.5].forEach((freq, i) => {
      this.playTone(freq, 0.24, 'triangle', i * 0.075, 0.12);
    });
  }

  waiting(): void {
    this.playTone(410, 0.12, 'sine', 0, 0.08);
    this.playTone(340, 0.18, 'sine', 0.07, 0.06);
  }
}

export const soundEngine = new SoundEngine();
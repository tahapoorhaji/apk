import { useEffect, useRef } from 'react';

const BAR_COUNT = 12;

export function InlineVoiceWaveform() {
  const barsRef = useRef<Array<HTMLSpanElement | null>>([]);

  useEffect(() => {
    let raf = 0;
    const start = performance.now();

    const tick = (now: number) => {
      const t = (now - start) / 140;
      for (let i = 0; i < BAR_COUNT; i++) {
        const el = barsRef.current[i];
        if (!el) continue;
        const scale = 0.25 + Math.abs(Math.sin(t + i * 0.72)) * 0.75;
        el.style.transform = `scaleY(${scale.toFixed(2)})`;
      }
      raf = requestAnimationFrame(tick);
    };

    raf = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(raf);
  }, []);

  return (
    <div style={{ display: 'flex', alignItems: 'center', gap: 3, height: 24 }}>
      {Array.from({ length: BAR_COUNT }, (_, idx) => (
        <span
          key={idx}
          ref={(el) => {
            barsRef.current[idx] = el;
          }}
          className="nova-wave-bar"
        />
      ))}
    </div>
  );
}

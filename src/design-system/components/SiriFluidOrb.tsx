import { useEffect, useRef } from 'react';

interface SiriFluidOrbProps {
  active: boolean;
  size?: number;
  energy?: number; // 0..1
}

export function SiriFluidOrb({ active, size = 44, energy = 0.6 }: SiriFluidOrbProps) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    canvas.width = Math.round(size * dpr);
    canvas.height = Math.round(size * dpr);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

    const cx = size / 2;
    const cy = size / 2;
    const baseR = size * 0.34;

    const drawFrame = (t: number) => {
      ctx.clearRect(0, 0, size, size);
      ctx.globalCompositeOperation = 'lighter';

      const ribbons = [
        { color: 'rgba(16, 185, 129, 0.72)', speed: 1.0, phase: 0 },
        { color: 'rgba(56, 189, 248, 0.62)', speed: 1.35, phase: 2.1 },
        { color: 'rgba(212, 175, 55, 0.45)', speed: 0.85, phase: 4.2 },
      ];

      for (const r of ribbons) {
        const amp = active ? baseR * (0.14 + energy * 0.18) : baseR * 0.05;
        const ox = Math.cos(t * r.speed + r.phase) * amp;
        const oy = Math.sin(t * r.speed * 1.15 + r.phase) * amp;
        const radius = baseR + Math.sin(t * r.speed * 0.9 + r.phase) * (amp * 0.65);

        const grad = ctx.createRadialGradient(cx + ox, cy + oy, 1, cx + ox, cy + oy, radius * 1.3);
        grad.addColorStop(0, r.color);
        grad.addColorStop(1, 'rgba(0, 0, 0, 0)');
        ctx.fillStyle = grad;
        ctx.beginPath();
        ctx.arc(cx + ox, cy + oy, radius * 1.3, 0, Math.PI * 2);
        ctx.fill();
      }
      ctx.globalCompositeOperation = 'source-over';
    };

    if (!active) {
      drawFrame(0);
      return;
    }

    let raf = 0;
    const start = performance.now();
    const loop = (now: number) => {
      drawFrame((now - start) / 420);
      raf = requestAnimationFrame(loop);
    };
    raf = requestAnimationFrame(loop);
    return () => cancelAnimationFrame(raf);
  }, [active, size, energy]);

  return (
    <canvas
      ref={canvasRef}
      aria-hidden="true"
      style={{
        width: size,
        height: size,
        borderRadius: 9999,
        display: 'block',
        flexShrink: 0,
      }}
    />
  );
}

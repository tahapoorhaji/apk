import { useEffect, useRef } from 'react';

export function NovaGlassBackdrop() {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    let timer: number | null = null;

    const paint = () => {
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const w = Math.max(320, window.innerWidth);
      const h = Math.max(480, window.innerHeight);
      canvas.width = Math.round(w * dpr);
      canvas.height = Math.round(h * dpr);
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

      // Base Deep Obsidian gradient
      const base = ctx.createLinearGradient(0, 0, w * 0.4, h);
      base.addColorStop(0, '#05070B');
      base.addColorStop(0.5, '#0B0F16');
      base.addColorStop(1, '#071915');
      ctx.fillStyle = base;
      ctx.fillRect(0, 0, w, h);

      // Emerald upper-right / upper-left organic orb
      const emerald = ctx.createRadialGradient(w * 0.22, h * 0.18, 10, w * 0.22, h * 0.18, Math.max(w, h) * 0.55);
      emerald.addColorStop(0, 'rgba(16, 185, 129, 0.34)');
      emerald.addColorStop(0.45, 'rgba(16, 185, 129, 0.12)');
      emerald.addColorStop(1, 'rgba(16, 185, 129, 0)');
      ctx.fillStyle = emerald;
      ctx.fillRect(0, 0, w, h);

      // Metallic Gold lower-right orb
      const gold = ctx.createRadialGradient(w * 0.84, h * 0.78, 8, w * 0.84, h * 0.78, Math.max(w, h) * 0.46);
      gold.addColorStop(0, 'rgba(212, 175, 55, 0.22)');
      gold.addColorStop(0.5, 'rgba(212, 175, 55, 0.06)');
      gold.addColorStop(1, 'rgba(212, 175, 55, 0)');
      ctx.fillStyle = gold;
      ctx.fillRect(0, 0, w, h);

      // Subtle slate-teal mid-band for crisp Glisse edge dispersion
      const mid = ctx.createRadialGradient(w * 0.72, h * 0.26, 6, w * 0.72, h * 0.26, w * 0.42);
      mid.addColorStop(0, 'rgba(56, 189, 248, 0.14)');
      mid.addColorStop(1, 'rgba(56, 189, 248, 0)');
      ctx.fillStyle = mid;
      ctx.fillRect(0, 0, w, h);

      // Fine luminous horizon arc for visible refraction
      ctx.strokeStyle = 'rgba(255, 255, 255, 0.045)';
      ctx.lineWidth = 1.25;
      ctx.beginPath();
      ctx.ellipse(w * 0.5, h * 0.32, w * 0.65, h * 0.16, -0.18, 0, Math.PI * 2);
      ctx.stroke();
    };

    paint();
    const onResize = () => {
      if (timer !== null) window.clearTimeout(timer);
      timer = window.setTimeout(paint, 140);
    };
    window.addEventListener('resize', onResize);
    return () => {
      window.removeEventListener('resize', onResize);
      if (timer !== null) window.clearTimeout(timer);
    };
  }, []);

  return (
    <canvas
      ref={canvasRef}
      data-glisse-backdrop=""
      aria-hidden="true"
      style={{
        position: 'fixed',
        inset: 0,
        width: '100%',
        height: '100%',
        pointerEvents: 'none',
        zIndex: 0,
      }}
    />
  );
}

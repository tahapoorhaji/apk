import React, { useEffect, useRef } from 'react';
import { motion } from 'motion/react';
import { islandSpring } from '../motion';

export type VoiceOrbState =
  | 'idle'
  | 'arming'
  | 'listening'
  | 'processing'
  | 'speaking'
  | 'error';

interface UnifiedVoiceOrbProps {
  state: VoiceOrbState;
  rms?: number;
  size?: number;
  onPress?: () => void;
  disabled?: boolean;
  ariaLabel?: string;
  className?: string;
}

const STATE_PALETTES: Record<VoiceOrbState, [string, string, string]> = {
  idle: ['#3b82f6', '#6366f1', '#22d3ee'],
  arming: ['#fbbf24', '#f59e0b', '#38bdf8'],
  listening: ['#34d399', '#22d3ee', '#3b82f6'],
  processing: ['#a855f7', '#6366f1', '#ec4899'],
  speaking: ['#38bdf8', '#818cf8', '#2dd4bf'],
  error: ['#ef4444', '#f97316', '#f43f5e'],
};

export const UnifiedVoiceOrb: React.FC<UnifiedVoiceOrbProps> = ({
  state,
  rms = 0,
  size = 56,
  onPress,
  disabled = false,
  ariaLabel = 'دستیار صوتی نوا',
  className = '',
}) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const stateRef = useRef<VoiceOrbState>(state);
  const rmsRef = useRef<number>(rms);
  const smoothRmsRef = useRef<number>(0);

  stateRef.current = state;
  rmsRef.current = rms;

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    canvas.width = size * dpr;
    canvas.height = size * dpr;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

    let rafId = 0;
    let phase = 0;
    let visible = true;

    const drawFrame = () => {
      const currentState = stateRef.current;
      const targetRms =
        currentState === 'listening'
          ? Math.max(0.14, rmsRef.current)
          : currentState === 'speaking'
            ? 0.42
            : currentState === 'processing'
              ? 0.28
              : currentState === 'arming'
                ? 0.16
                : 0.05;

      smoothRmsRef.current += (targetRms - smoothRmsRef.current) * 0.18;
      const energy = smoothRmsRef.current;
      const speed =
        currentState === 'processing'
          ? 0.075
          : currentState === 'listening' || currentState === 'speaking'
            ? 0.045 + energy * 0.05
            : 0.018;
      phase += speed;

      const cx = size / 2;
      const cy = size / 2;
      const baseR = size * 0.34;
      const [c1, c2, c3] = STATE_PALETTES[currentState];

      ctx.clearRect(0, 0, size, size);

      // Ambient outer aura
      const auraGrad = ctx.createRadialGradient(cx, cy, baseR * 0.3, cx, cy, size * 0.49);
      auraGrad.addColorStop(0, `${c1}66`);
      auraGrad.addColorStop(0.65, `${c2}2a`);
      auraGrad.addColorStop(1, 'transparent');
      ctx.fillStyle = auraGrad;
      ctx.beginPath();
      ctx.arc(cx, cy, size * 0.49, 0, Math.PI * 2);
      ctx.fill();

      // 3 fluid layered organic ribbons
      const colors = [c1, c2, c3];
      for (let layer = 0; layer < 3; layer++) {
        ctx.beginPath();
        const points = 32;
        const amp = (size * 0.065) * (0.35 + energy * 1.45);
        for (let i = 0; i <= points; i++) {
          const theta = (i / points) * Math.PI * 2;
          const wave =
            Math.sin(theta * (3 + layer) + phase * (layer % 2 === 0 ? 1 : -1.25) + layer * 1.7) * amp +
            Math.cos(theta * 2 - phase * 0.8 + layer) * (amp * 0.45);
          const r = baseR * (0.9 + layer * 0.05) + wave;
          const x = cx + Math.cos(theta) * r;
          const y = cy + Math.sin(theta) * r;
          if (i === 0) ctx.moveTo(x, y);
          else ctx.lineTo(x, y);
        }
        ctx.closePath();
        ctx.fillStyle = `${colors[layer]}${layer === 0 ? 'b8' : layer === 1 ? '85' : '66'}`;
        ctx.fill();
      }

      // Specular glass core highlight
      const coreGrad = ctx.createRadialGradient(
        cx - baseR * 0.25,
        cy - baseR * 0.25,
        1,
        cx,
        cy,
        baseR * 0.72
      );
      coreGrad.addColorStop(0, 'rgba(255,255,255,0.68)');
      coreGrad.addColorStop(0.45, 'rgba(255,255,255,0.12)');
      coreGrad.addColorStop(1, 'rgba(255,255,255,0)');
      ctx.fillStyle = coreGrad;
      ctx.beginPath();
      ctx.arc(cx, cy, baseR * 0.72, 0, Math.PI * 2);
      ctx.fill();
    };

    const render = () => {
      drawFrame();
      if (stateRef.current !== 'idle' && visible && document.visibilityState !== 'hidden') {
        rafId = requestAnimationFrame(render);
      } else {
        rafId = 0;
      }
    };

    let io: IntersectionObserver | null = null;
    if (typeof IntersectionObserver !== 'undefined') {
      io = new IntersectionObserver((entries) => {
        visible = entries[0]?.isIntersecting ?? true;
        if (visible && stateRef.current !== 'idle' && !rafId) {
          rafId = requestAnimationFrame(render);
        }
      });
      io.observe(canvas);
    }

    drawFrame();
    if (state !== 'idle') {
      rafId = requestAnimationFrame(render);
    }
    return () => {
      if (rafId) cancelAnimationFrame(rafId);
      io?.disconnect();
    };
  }, [size, state]);

  const scale =
    state === 'listening'
      ? 1 + Math.min(0.14, rms * 0.16)
      : state === 'arming'
        ? 0.94
        : state === 'error'
          ? 0.96
          : 1;

  return (
    <motion.button
      type="button"
      layoutId="nova-voice-orb"
      transition={islandSpring}
      animate={{ scale }}
      whileTap={{ scale: 0.91 }}
      onClick={onPress}
      disabled={disabled}
      aria-label={ariaLabel}
      data-voice-state={state}
      className={`nova-voice-orb-btn ${className}`.trim()}
      style={{
        width: size,
        height: size,
        borderRadius: '999px',
        padding: 0,
        border: '1px solid rgba(255,255,255,0.22)',
        background: 'rgba(18, 22, 34, 0.55)',
        backdropFilter: 'blur(14px)',
        WebkitBackdropFilter: 'blur(14px)',
        display: 'inline-flex',
        alignItems: 'center',
        justifyContent: 'center',
        cursor: disabled ? 'not-allowed' : 'pointer',
        position: 'relative',
        overflow: 'hidden',
        flexShrink: 0,
        boxShadow:
          state === 'listening'
            ? '0 0 24px rgba(52, 211, 153, 0.42)'
            : state === 'error'
              ? '0 0 20px rgba(239, 68, 68, 0.4)'
              : '0 4px 16px rgba(0, 0, 0, 0.28)',
      }}
    >
      <canvas
        ref={canvasRef}
        style={{ width: size, height: size, display: 'block', pointerEvents: 'none' }}
      />
    </motion.button>
  );
};

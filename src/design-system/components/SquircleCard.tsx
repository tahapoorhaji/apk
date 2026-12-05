import { useEffect, useMemo, useRef, useState, type CSSProperties, type ReactNode } from 'react';
import { getSvgPath } from 'figma-squircle';

interface SquircleCardProps {
  children: ReactNode;
  cornerRadius?: number;
  cornerSmoothing?: number;
  gold?: boolean;
  danger?: boolean;
  className?: string;
  style?: CSSProperties;
  onClick?: () => void;
}

export function SquircleCard({
  children,
  cornerRadius = 18,
  cornerSmoothing = 0.6,
  gold = false,
  danger = false,
  className = '',
  style,
  onClick,
}: SquircleCardProps) {
  const ref = useRef<HTMLDivElement | null>(null);
  const [size, setSize] = useState<{ w: number; h: number }>({ w: 0, h: 0 });

  useEffect(() => {
    const el = ref.current;
    if (!el) return;

    const measure = () => {
      const rect = el.getBoundingClientRect();
      const w = Math.round(rect.width);
      const h = Math.round(rect.height);
      setSize((prev) => (prev.w === w && prev.h === h ? prev : { w, h }));
    };

    measure();
    const ro = new ResizeObserver((entries) => {
      const entry = entries[0];
      if (!entry) return;
      const borderSize = entry.borderBoxSize?.[0];
      const w = Math.round(borderSize ? borderSize.inlineSize : entry.contentRect.width);
      const h = Math.round(borderSize ? borderSize.blockSize : entry.contentRect.height);
      setSize((prev) => (prev.w === w && prev.h === h ? prev : { w, h }));
    });
    ro.observe(el);

    let cancelled = false;
    if (typeof document !== 'undefined' && document.fonts?.ready) {
      void document.fonts.ready.then(() => {
        if (!cancelled) measure();
      });
    }
    window.addEventListener('resize', measure);

    return () => {
      cancelled = true;
      ro.disconnect();
      window.removeEventListener('resize', measure);
    };
  }, []);

  const paths = useMemo(() => {
    if (size.w < 10 || size.h < 10) return null;
    const r = Math.min(cornerRadius, Math.floor(Math.min(size.w, size.h) / 2));
    const outer = getSvgPath({
      width: size.w,
      height: size.h,
      cornerRadius: r,
      cornerSmoothing,
    });
    const inner = getSvgPath({
      width: Math.max(2, size.w - 2),
      height: Math.max(2, size.h - 2),
      cornerRadius: Math.max(2, r - 1),
      cornerSmoothing,
    });
    return { outer, inner };
  }, [size.w, size.h, cornerRadius, cornerSmoothing]);

  const borderColor = danger
    ? 'rgba(239, 68, 68, 0.36)'
    : gold
      ? 'rgba(212, 175, 55, 0.38)'
      : 'rgba(255, 255, 255, 0.085)';

  const fillColor = danger
    ? 'rgba(24, 15, 20, 0.88)'
    : gold
      ? 'rgba(15, 20, 30, 0.92)'
      : 'rgba(17, 23, 34, 0.86)';

  return (
    <div
      ref={ref}
      className={`squircle-card ${className}`.trim()}
      onClick={onClick}
      style={{
        position: 'relative',
        display: 'block',
        width: '100%',
        maxWidth: '100%',
        minWidth: 0,
        boxSizing: 'border-box',
        borderRadius: cornerRadius,
        background: paths ? 'transparent' : fillColor,
        border: paths ? 'none' : `1px solid ${borderColor}`,
        cursor: onClick ? 'pointer' : undefined,
        ...style,
      }}
    >
      {paths && (
        <svg
          aria-hidden="true"
          width={size.w}
          height={size.h}
          viewBox={`0 0 ${size.w} ${size.h}`}
          style={{
            position: 'absolute',
            inset: 0,
            width: '100%',
            height: '100%',
            pointerEvents: 'none',
            zIndex: 0,
          }}
        >
          <path d={paths.outer} fill={borderColor} />
          <path d={paths.inner} fill={fillColor} transform="translate(1, 1)" />
        </svg>
      )}
      <div style={{ position: 'relative', zIndex: 1, minWidth: 0, width: '100%' }}>{children}</div>
    </div>
  );
}

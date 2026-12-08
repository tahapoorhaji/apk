import { useEffect, useId, useMemo, useRef, useState, type CSSProperties, type ReactNode } from 'react';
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
  'data-qa'?: string;
}

const pathCache = new Map<string, { outer: string; inner: string }>();

function getCachedG2Paths(w: number, h: number, r: number, smoothing: number) {
  const key = `${w}x${h}x${r}`;
  const hit = pathCache.get(key);
  if (hit) return hit;

  const outer = getSvgPath({
    width: w,
    height: h,
    cornerRadius: r,
    cornerSmoothing: smoothing,
    preserveSmoothing: true,
  });
  const inner = getSvgPath({
    width: Math.max(2, w - 2),
    height: Math.max(2, h - 2),
    cornerRadius: Math.max(2, r - 1),
    cornerSmoothing: smoothing,
    preserveSmoothing: true,
  });
  const entry = { outer, inner };
  if (pathCache.size > 200) pathCache.clear();
  pathCache.set(key, entry);
  return entry;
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
  'data-qa': dataQa,
}: SquircleCardProps) {
  const ref = useRef<HTMLDivElement | null>(null);
  const maskId = useId();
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
    return getCachedG2Paths(size.w, size.h, r, cornerSmoothing);
  }, [size.w, size.h, cornerRadius, cornerSmoothing]);

  const borderColor = danger
    ? 'rgba(239, 68, 68, 0.36)'
    : gold
      ? 'rgba(212, 175, 55, 0.38)'
      : 'rgba(255, 255, 255, 0.09)';

  const fillColor = danger
    ? 'rgba(24, 15, 20, 0.88)'
    : gold
      ? 'rgba(15, 20, 30, 0.92)'
      : 'rgba(17, 23, 34, 0.86)';

  // Offset inner ring by (1, 1) cleanly via SVG path string concatenation for evenodd ring
  return (
    <div
      ref={ref}
      className={`squircle-card ${className}`.trim()}
      data-qa={dataQa}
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
          <defs>
            <mask id={maskId}>
              <path d={paths.outer} fill="#ffffff" />
              <path d={paths.inner} fill="#000000" transform="translate(1, 1)" />
            </mask>
          </defs>
          <path d={paths.inner} fill={fillColor} transform="translate(1, 1)" />
          <path d={paths.outer} fill={borderColor} mask={`url(#${maskId})`} />
        </svg>
      )}
      <div style={{ position: 'relative', zIndex: 1, minWidth: 0, width: '100%', height: '100%' }}>{children}</div>
    </div>
  );
}

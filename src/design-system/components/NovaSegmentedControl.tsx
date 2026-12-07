import { useEffect, useMemo, useRef, useState, type CSSProperties, type ReactNode } from 'react';
import { SegmentedControl } from 'glisse';

export interface NovaSegmentItem {
  value: string;
  label: ReactNode;
}

interface NovaSegmentedControlProps {
  items: NovaSegmentItem[];
  value?: string | null;
  defaultValue?: string | null;
  onValueChange?: (value: string) => void;
  size?: 'sm' | 'md' | 'lg';
  'aria-label': string;
  style?: CSSProperties;
}

/**
 * Source-exact RTL wrapper around untouched Glisse SegmentedControl.
 * Measures the bar's exact inner pixel width with ResizeObserver and sets
 * --lg-tab-width in exact pixels so .lg-tab-labels and .lg-tab-lensed align 1:1
 * at rest and during drag.
 */
export function NovaSegmentedControl({
  items,
  value,
  defaultValue,
  onValueChange,
  size = 'lg',
  'aria-label': ariaLabel,
  style,
}: NovaSegmentedControlProps) {
  const wrapRef = useRef<HTMLDivElement | null>(null);
  const count = Math.max(1, items.length);
  const [slotPx, setSlotPx] = useState<number>(Math.floor(320 / count));

  useEffect(() => {
    const el = wrapRef.current;
    if (!el) return;

    const updateWidth = () => {
      const bar = el.querySelector('.lg-segmented') as HTMLElement | null;
      const hostWidth = el.clientWidth || 320;
      let insetTotal = 8; // default 4px * 2 (--lg-tab-inset)
      if (bar) {
        const cs = window.getComputedStyle(bar);
        const pl = parseFloat(cs.paddingLeft) || 0;
        const pr = parseFloat(cs.paddingRight) || 0;
        insetTotal = pl + pr;
      }
      const inner = Math.max(120, hostWidth - insetTotal);
      setSlotPx(Math.floor(inner / count));
    };

    updateWidth();
    const ro = new ResizeObserver(updateWidth);
    ro.observe(el);
    return () => ro.disconnect();
  }, [count]);

  const rtlItems = useMemo(
    () =>
      [...items].reverse().map((item) => ({
        value: item.value,
        label: (
          <span dir="rtl" className="segment-fa">
            {item.label}
          </span>
        ),
      })),
    [items]
  );

  return (
    <div
      ref={wrapRef}
      dir="ltr"
      data-qa="segmented-control"
      style={{ width: '100%', maxWidth: '100%', minWidth: 0, ...style }}
    >
      <SegmentedControl
        aria-label={ariaLabel}
        size={size}
        value={value}
        defaultValue={defaultValue}
        onValueChange={onValueChange}
        items={rtlItems}
        className="persian-segments"
        style={
          {
            '--lg-tab-width': `${slotPx}px`,
            '--lg-tab-height': '38px',
            maxWidth: '100%',
          } as CSSProperties
        }
      />
    </div>
  );
}

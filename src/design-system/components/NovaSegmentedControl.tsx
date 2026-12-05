import { useMemo, type CSSProperties, type ReactNode } from 'react';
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
 * Sets --lg-tab-width to calc(100% / items.length) and reverses items in data
 * so item 0 sits visually on the right while Glisse's native LTR lens physics
 * and live WebGL2 refraction align pixel-for-pixel under the user's finger.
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

  const count = Math.max(1, items.length);

  return (
    <div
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
            '--lg-tab-width': `calc(100% / ${count})`,
            width: '100%',
            maxWidth: '100%',
          } as CSSProperties
        }
      />
    </div>
  );
}

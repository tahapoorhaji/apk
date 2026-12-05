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
 * RTL-safe wrapper around Glisse SegmentedControl.
 * Renders Glisse's track in physical LTR with items reversed when in RTL so
 * item 0 sits visually on the right and Glisse's live WebGL2 lens & refraction
 * align 100% pixel-for-pixel under the user's finger.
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
          <span
            dir="rtl"
            style={{
              display: 'block',
              whiteSpace: 'nowrap',
              overflow: 'hidden',
              textOverflow: 'ellipsis',
              maxWidth: '100%',
            }}
          >
            {item.label}
          </span>
        ),
      })),
    [items]
  );

  return (
    <div dir="ltr" style={{ width: '100%', maxWidth: '100%', minWidth: 0, ...style }}>
      <SegmentedControl
        aria-label={ariaLabel}
        size={size}
        value={value}
        defaultValue={defaultValue}
        onValueChange={onValueChange}
        items={rtlItems}
        style={{ width: '100%', maxWidth: '100%' }}
      />
    </div>
  );
}

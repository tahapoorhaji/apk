import type { ReactNode } from 'react';
import { Menu } from 'glisse';
import { Check, ChevronDown } from 'lucide-react';
import { hapticService } from '../../platform/haptics/hapticService';

export interface NovaMenuOption {
  value: string;
  label: string;
  icon?: ReactNode;
}

interface NovaMenuSelectProps {
  items: NovaMenuOption[];
  value: string;
  onValueChange: (value: string) => void;
  'aria-label': string;
}

/**
 * Liquid Glass dropdown selector using Glisse <Menu> instead of native Android <select>.
 */
export function NovaMenuSelect({
  items,
  value,
  onValueChange,
  'aria-label': ariaLabel,
}: NovaMenuSelectProps) {
  const active = items.find((i) => i.value === value) ?? items[0];

  return (
    <div
      className="nova-stack-owner"
      style={{
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'space-between',
        gap: 10,
        padding: '8px 12px',
        borderRadius: 14,
        background: 'rgba(255, 255, 255, 0.05)',
        border: '1px solid rgba(255, 255, 255, 0.1)',
      }}
    >
      <div style={{ display: 'flex', alignItems: 'center', gap: 8, minWidth: 0 }}>
        {active?.icon}
        <span style={{ fontSize: '0.86rem', fontWeight: 700, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
          {active?.label ?? 'انتخاب'}
        </span>
      </div>
      <Menu
        aria-label={ariaLabel}
        align="end"
        icon={<ChevronDown size={16} strokeWidth={1.5} />}
        items={items.map((opt) => ({
          label: opt.label,
          icon: opt.value === value ? <Check size={14} strokeWidth={1.5} color="var(--accent-primary)" /> : opt.icon,
          onSelect: () => {
            hapticService.trigger('selection');
            onValueChange(opt.value);
          },
        }))}
      />
    </div>
  );
}

import { useEffect, useLayoutEffect, useRef, useState, type ReactNode } from 'react';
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
 * Liquid Glass dropdown selector using Glisse <Menu> with viewport-safe align calculation.
 * In Glisse Menu (styles.css + index.js):
 *   RTL: align="start" -> data-held="end" (right: 0, expands LEFTWARD to r.right - 200)
 *        align="end"   -> data-held="start" (left: 0, expands RIGHTWARD to r.left + 200)
 *   LTR: align="start" -> data-held="start" (expands RIGHTWARD)
 *        align="end"   -> data-held="end" (expands LEFTWARD)
 */
export function NovaMenuSelect({
  items,
  value,
  onValueChange,
  'aria-label': ariaLabel,
}: NovaMenuSelectProps) {
  const hostRef = useRef<HTMLDivElement | null>(null);
  const [menuAlign, setMenuAlign] = useState<'start' | 'end'>('end');
  const [menuOpen, setMenuOpen] = useState(false);
  const active = items.find((i) => i.value === value) ?? items[0];

  const computeSafeAlign = () => {
    const host = hostRef.current;
    if (!host || typeof window === 'undefined') return;
    const triggerEl = (host.querySelector('.lg-menu') as HTMLElement | null) ?? host;
    const r = triggerEl.getBoundingClientRect();
    const vw = window.innerWidth;
    const isRtl = window.getComputedStyle(host).direction === 'rtl';
    const MENU_W = 204;

    const canExpandLeft = r.right >= MENU_W;
    const canExpandRight = r.left + MENU_W <= vw - 2;

    // Pick whichever physical direction keeps [left >= 2, right <= vw - 2]
    const wantExpandRight = canExpandRight && (!canExpandLeft || r.left < 204);
    if (isRtl) {
      setMenuAlign(wantExpandRight ? 'end' : 'start');
    } else {
      setMenuAlign(wantExpandRight ? 'start' : 'end');
    }
  };

  useLayoutEffect(() => {
    computeSafeAlign();
  }, [value, items.length]);

  useEffect(() => {
    const host = hostRef.current;
    if (!host || typeof MutationObserver === 'undefined') return;
    const syncOpen = () => {
      const card = host.querySelector('.lg-menu-card');
      const phase = card?.getAttribute('data-phase');
      const open = phase === 'open' || phase === 'leaving';
      setMenuOpen(open);
      const cardAncestor = host.closest('.squircle-card');
      if (cardAncestor) {
        if (open) cardAncestor.setAttribute('data-menu-open', 'true');
        else cardAncestor.removeAttribute('data-menu-open');
      }
    };
    const obs = new MutationObserver(syncOpen);
    obs.observe(host, { subtree: true, childList: true, attributes: true, attributeFilter: ['data-phase'] });
    syncOpen();
    return () => obs.disconnect();
  }, []);

  return (
    <div
      ref={hostRef}
      className="nova-stack-owner"
      data-menu-open={menuOpen ? 'true' : undefined}
      onPointerDownCapture={computeSafeAlign}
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
        align={menuAlign}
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

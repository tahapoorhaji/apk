import { useRef, type ReactNode } from 'react';
import { Button, Glass } from 'glisse';
import { Menu, MessageSquare } from 'lucide-react';
import type { NovaPage } from '../../app/store';
import { haptics } from '../../platform/haptics/haptics';

interface AppShellProps {
  activePage: NovaPage;
  title: string;
  onOpenDrawer: () => void;
  onBackToHub: () => void;
  children: ReactNode;
}

export function AppShell({
  activePage,
  title,
  onOpenDrawer,
  onBackToHub,
  children,
}: AppShellProps) {
  const isHub = activePage === 'HUB';
  const swipeStartRef = useRef<{ x: number; y: number } | null>(null);

  return (
    <div
      data-qa-screen={activePage}
      style={{ display: 'flex', flexDirection: 'column', minHeight: '100dvh', position: 'relative', zIndex: 1 }}
      onPointerDown={(e) => {
        // Right-edge swipe trigger in RTL (within 28px of right viewport edge)
        if (window.innerWidth - e.clientX <= 28) {
          swipeStartRef.current = { x: e.clientX, y: e.clientY };
        } else {
          swipeStartRef.current = null;
        }
      }}
      onPointerUp={(e) => {
        const start = swipeStartRef.current;
        swipeStartRef.current = null;
        if (!start) return;
        const dx = start.x - e.clientX;
        const dy = Math.abs(e.clientY - start.y);
        if (dx > 48 && dy < 40) {
          void haptics.light();
          onOpenDrawer();
        }
      }}
    >
      <header
        style={{
          position: 'sticky',
          top: 0,
          zIndex: 'var(--z-sticky-header, 20)' as unknown as number,
          paddingTop: 'calc(max(var(--safe-top), var(--nova-cutout-top, 0px)) + 8px)',
          paddingBottom: 8,
          paddingLeft: 14,
          paddingRight: 14,
        }}
      >
        <Glass
          variant="regular"
          className="nova-legible-glass"
          style={{
            borderRadius: 24,
            padding: '6px 10px',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            minHeight: 52,
          }}
        >
          <Button
            variant="glass"
            size="lg"
            icon={<Menu size={18} strokeWidth={1.5} />}
            aria-label="منو"
            onClick={() => {
              void haptics.light();
              onOpenDrawer();
            }}
          />

          <span
            style={{
              fontWeight: 800,
              fontSize: '0.96rem',
              color: 'var(--text-primary)',
              letterSpacing: 0,
            }}
          >
            {title}
          </span>

          {!isHub ? (
            <Button
              variant="glass"
              size="lg"
              icon={<MessageSquare size={18} strokeWidth={1.5} />}
              aria-label="چت نوا"
              onClick={() => {
                void haptics.light();
                onBackToHub();
              }}
            />
          ) : (
            <div style={{ width: 40, height: 40 }} aria-hidden="true" />
          )}
        </Glass>
      </header>

      <main style={{ flex: 1, position: 'relative' }}>{children}</main>
    </div>
  );
}

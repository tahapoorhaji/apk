import type { ReactNode } from 'react';
import { Button, Glass } from 'glisse';
import { Menu, MessageSquare } from 'lucide-react';
import type { NovaPage } from '../../app/store';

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

  return (
    <div style={{ display: 'flex', flexDirection: 'column', minHeight: '100dvh', position: 'relative', zIndex: 1 }}>
      <header
        style={{
          position: 'sticky',
          top: 0,
          zIndex: 40,
          paddingTop: 'calc(var(--safe-top) + 8px)',
          paddingBottom: 8,
          paddingLeft: 14,
          paddingRight: 14,
        }}
      >
        <Glass
          variant="regular"
          style={{
            borderRadius: 24,
            padding: '6px 10px',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            minHeight: 52,
          }}
        >
          {/* Start (Right in RTL): Circular Glisse Menu Button */}
          <Button
            variant="glass"
            size="lg"
            icon={<Menu size={18} strokeWidth={1.5} />}
            aria-label="منو"
            onClick={onOpenDrawer}
          />

          {/* Center: Crisp Page Title */}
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

          {/* End (Left in RTL): On sub-pages ONLY, matching circular Chat return button */}
          {!isHub ? (
            <Button
              variant="glass"
              size="lg"
              icon={<MessageSquare size={18} strokeWidth={1.5} />}
              aria-label="بازگشت به چت"
              onClick={onBackToHub}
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

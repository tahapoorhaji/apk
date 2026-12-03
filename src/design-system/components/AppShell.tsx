import type { ReactNode } from 'react';
import { ArrowLeft, Menu, Sparkles } from 'lucide-react';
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
  const showBackToHub = activePage !== 'HUB';

  return (
    <div style={{ display: 'flex', flexDirection: 'column', minHeight: '100%' }}>
      {showBackToHub && (
        <header
          className="liquid-glass-refract"
          style={{
            position: 'sticky',
            top: 0,
            zIndex: 40,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            gap: 10,
            padding: '10px 14px',
            borderRadius: 0,
            borderTop: 'none',
            borderLeft: 'none',
            borderRight: 'none',
            borderBottom: '1px solid rgba(255,255,255,0.08)',
            backdropFilter: 'blur(20px)',
          }}
        >
          <button
            type="button"
            className="icon-btn"
            onClick={onOpenDrawer}
            aria-label="منوی ناوبری"
          >
            <Menu size={18} />
          </button>

          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <Sparkles size={15} color="var(--emerald-primary)" />
            <span style={{ fontWeight: 800, fontSize: '0.92rem' }}>{title}</span>
          </div>

          <button
            type="button"
            className="btn-glass"
            onClick={onBackToHub}
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: 6,
              padding: '6px 10px',
              fontSize: '0.78rem',
              fontWeight: 700,
              color: 'var(--emerald-primary)',
            }}
          >
            <span>بازگشت به چت NOVA</span>
            <ArrowLeft size={14} />
          </button>
        </header>
      )}
      <div style={{ flex: 1 }}>{children}</div>
    </div>
  );
}

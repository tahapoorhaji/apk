import { useEffect, useState } from 'react';
import { MotionConfig } from 'motion/react';
import { Toaster } from 'sonner';
import { useNovaStore, type NovaPage } from './store';
import { AppShell } from '../design-system/components/AppShell';
import { NovaDrawer } from '../design-system/components/NovaDrawer';
import { NovaAssistantIsland } from '../features/assistant/components/NovaAssistantIsland';
import { NovaHubPage } from '../features/hub/pages/NovaHubPage';
import { CapabilitiesPage } from '../features/capabilities/pages/CapabilitiesPage';
import { DashboardPage } from '../features/dashboard/pages/DashboardPage';
import { FocusPage } from '../features/focus/pages/FocusPage';
import { ProjectsPage } from '../features/projects/pages/ProjectsPage';
import { CalendarPage } from '../features/calendar/pages/CalendarPage';
import { PhonePage } from '../features/comms/pages/PhonePage';
import { MessagesPage } from '../features/comms/pages/MessagesPage';
import { SosPage } from '../features/sos/pages/SosPage';
import { SettingsPage } from '../features/settings/pages/SettingsPage';
import { novaNative } from '../platform/android/novaNative';
import { getUserSettings, subscribeUserSettings } from '../platform/settings/userSettings';
import '../design-system/dashboard.css';

const ALL_PAGES: NovaPage[] = [
  'HUB',
  'DASHBOARD',
  'FOCUS',
  'PROJECTS',
  'CALENDAR',
  'COMMS',
  'MESSAGES',
  'SOS',
  'CAPABILITIES',
  'MODELS',
  'SETTINGS',
];

const PAGE_TITLES: Record<NovaPage, string> = {
  HUB: 'نوا',
  DASHBOARD: 'ماموریت‌ها',
  FOCUS: 'اتاق فوکوس',
  PROJECTS: 'پروژه‌ها',
  CALENDAR: 'تقویم شمسی',
  COMMS: 'تلفن و مخاطبین',
  MESSAGES: 'پیام‌ها',
  SOS: 'اضطراری',
  CAPABILITIES: 'قابلیت‌ها',
  MODELS: 'مدل‌های آفلاین',
  SETTINGS: 'تنظیمات',
};

export function App() {
  const { isReady, isLoading, error, activePage, setActivePage, init } = useNovaStore();
  const [assistantOpen, setAssistantOpen] = useState(false);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [externalCommand, setExternalCommand] = useState<{ id: number; text: string } | null>(null);
  const [mountedPages, setMountedPages] = useState<Set<NovaPage>>(() => new Set(['HUB']));
  const [reducedAnimations, setReducedAnimations] = useState<boolean>(
    () => getUserSettings().reducedAnimations
  );
  const [isOverlayMode, setIsOverlayMode] = useState<boolean>(() =>
    typeof window !== 'undefined' && window.location.search.includes('mode=assist')
  );

  useEffect(() => {
    void init();
  }, [init]);

  useEffect(() => {
    const syncSettings = (s: ReturnType<typeof getUserSettings>) => {
      setReducedAnimations(s.reducedAnimations);
      document.documentElement.dataset.glisseRefraction = s.liquidGlassRefraction ? 'on' : 'off';
    };
    syncSettings(getUserSettings());
    return subscribeUserSettings(syncSettings);
  }, []);

  useEffect(() => {
    setMountedPages((prev) => {
      if (prev.has(activePage)) return prev;
      const next = new Set(prev);
      next.add(activePage);
      return next;
    });
  }, [activePage]);

  useEffect(() => {
    void novaNative.isAssistMode().then((isAssist) => {
      if (isAssist) {
        setIsOverlayMode(true);
        setAssistantOpen(true);
      }
    });
    const onAssist = () => {
      setIsOverlayMode(true);
      setAssistantOpen(true);
    };
    window.addEventListener('novaAssistMode', onAssist);
    return () => window.removeEventListener('novaAssistMode', onAssist);
  }, []);

  useEffect(() => {
    if (isOverlayMode) {
      document.documentElement.style.background = 'transparent';
      document.body.style.background = 'transparent';
      setAssistantOpen(true);
    } else {
      document.documentElement.style.background = '';
      document.body.style.background = '';
    }
  }, [isOverlayMode]);

  const motionMode = reducedAnimations ? 'always' : 'user';

  if (isOverlayMode) {
    return (
      <MotionConfig
        reducedMotion={motionMode}
        transition={{ type: 'spring', stiffness: 400, damping: 30, mass: 0.8 }}
      >
        <NovaAssistantIsland
          isOpen={assistantOpen}
          isOverlayMode
          onClose={() => {
            setAssistantOpen(false);
            setIsOverlayMode(false);
            void novaNative.closeAssistOverlay();
          }}
        />
      </MotionConfig>
    );
  }

  if (isLoading && !isReady) {
    return (
      <main style={{ minHeight: '100vh', display: 'grid', placeItems: 'center' }}>
        <span style={{ color: 'var(--text-secondary)', fontSize: '0.9rem' }}>
          در حال راه‌اندازی NOVA...
        </span>
      </main>
    );
  }

  if (error && !isReady) {
    return (
      <main style={{ minHeight: '100vh', display: 'grid', placeItems: 'center', padding: 24 }}>
        <div style={{ color: 'var(--danger)', textAlign: 'center' }}>
          خطا در راه‌اندازی: {error}
        </div>
      </main>
    );
  }

  const dispatchCommand = (text: string) => {
    setActivePage('HUB');
    setExternalCommand({ id: Date.now(), text });
  };

  return (
    <MotionConfig
      reducedMotion={motionMode}
      transition={{ type: 'spring', stiffness: 400, damping: 30, mass: 0.8 }}
    >
      <div className="nova-ambient-backdrop" data-glisse-backdrop="" />
      <Toaster
        position="top-center"
        theme="dark"
        toastOptions={{
          style: {
            background: 'rgba(17, 23, 34, 0.92)',
            backdropFilter: 'blur(16px)',
            border: '1px solid rgba(255,255,255,0.12)',
            color: '#F3F6FA',
            fontFamily: 'var(--font-sans)',
          },
        }}
      />

      {/* Dynamic Island strictly for live music pill / external overlay triggers */}
      <NovaAssistantIsland
        isOpen={assistantOpen}
        externalCommand={externalCommand}
        onClose={() => setAssistantOpen(false)}
      />

      <NovaDrawer
        isOpen={drawerOpen}
        activePage={activePage}
        onClose={() => setDrawerOpen(false)}
        onNavigate={setActivePage}
      />

      {ALL_PAGES.map((page) => {
        if (!mountedPages.has(page)) return null;
        const isActive = activePage === page;
        return (
          <div
            key={page}
            className={`tab-layer ${isActive ? 'active' : 'inactive'}`}
            aria-hidden={!isActive}
          >
            <AppShell
              activePage={page}
              title={PAGE_TITLES[page]}
              onOpenDrawer={() => setDrawerOpen(true)}
              onBackToHub={() => setActivePage('HUB')}
            >
              {page === 'HUB' && (
                <NovaHubPage
                  onOpenDrawer={() => setDrawerOpen(true)}
                  onRunCommand={dispatchCommand}
                  onOpenVoice={() => setAssistantOpen(true)}
                />
              )}
              {page === 'DASHBOARD' && <DashboardPage />}
              {page === 'FOCUS' && <FocusPage />}
              {page === 'PROJECTS' && <ProjectsPage />}
              {page === 'CALENDAR' && <CalendarPage />}
              {page === 'COMMS' && <PhonePage />}
              {page === 'MESSAGES' && <MessagesPage />}
              {page === 'SOS' && <SosPage />}
              {page === 'CAPABILITIES' && (
                <CapabilitiesPage
                  onOpenDrawer={() => setDrawerOpen(true)}
                  onTestCommand={dispatchCommand}
                />
              )}
              {page === 'MODELS' && <SettingsPage initialSection="models" />}
              {page === 'SETTINGS' && <SettingsPage initialSection="general" />}
            </AppShell>
          </div>
        );
      })}
    </MotionConfig>
  );
}

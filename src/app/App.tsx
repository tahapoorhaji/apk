import { useEffect, useState } from 'react';
import { AnimatePresence, MotionConfig } from 'motion/react';
import { useNovaStore, type NovaPage } from './store';
import { LiquidBottomNav } from '../design-system/components/LiquidBottomNav';
import { AppShell } from '../design-system/components/AppShell';
import { NovaDrawer } from '../design-system/components/NovaDrawer';
import { NovaAssistantIsland } from '../features/assistant/components/NovaAssistantIsland';
import { NovaHubPage } from '../features/hub/pages/NovaHubPage';
import { CapabilitiesPage } from '../features/capabilities/pages/CapabilitiesPage';
import { ModelManagerPage } from '../features/models/pages/ModelManagerPage';
import { DashboardPage } from '../features/dashboard/pages/DashboardPage';
import { FocusPage } from '../features/focus/pages/FocusPage';
import { ProjectsPage } from '../features/projects/pages/ProjectsPage';
import { CalendarPage } from '../features/calendar/pages/CalendarPage';
import { QuickCommsDrawer } from '../features/comms/components/QuickCommsDrawer';
import { SettingsModal } from '../features/dashboard/components/SettingsModal';
import { novaNative } from '../platform/android/novaNative';
import { getUserSettings, subscribeUserSettings } from '../platform/settings/userSettings';
import '../design-system/dashboard.css';

const ALL_PAGES: NovaPage[] = ['HUB', 'DASHBOARD', 'FOCUS', 'PROJECTS', 'CALENDAR', 'CAPABILITIES', 'MODELS'];

const PAGE_TITLES: Record<NovaPage, string> = {
  HUB: 'مرکز فرماندهی NOVA',
  DASHBOARD: 'تسک‌ها و ماموریت‌ها',
  FOCUS: 'اتاق فوکوس',
  PROJECTS: 'پروژه‌ها',
  CALENDAR: 'تقویم شمسی',
  COMMS: 'تلفن و پیام‌رسان‌ها',
  CAPABILITIES: 'قابلیت‌ها و MCP',
  MODELS: 'مدیریت مدل‌های آفلاین',
  SETTINGS: 'تنظیمات',
};

export function App() {
  const { isReady, isLoading, error, activePage, setActivePage, init } = useNovaStore();
  const [assistantOpen, setAssistantOpen] = useState(false);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [commsOpen, setCommsOpen] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);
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
    return subscribeUserSettings((s) => setReducedAnimations(s.reducedAnimations));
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

  // رندر فوری در فریم اول برای حالت Overlay (بدون معطلی برای SQLite)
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
          در حال راه‌اندازی NOVA OS...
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

  const showBottomNav =
    activePage === 'DASHBOARD' ||
    activePage === 'FOCUS' ||
    activePage === 'PROJECTS' ||
    activePage === 'CALENDAR';

  return (
    <MotionConfig
      reducedMotion={motionMode}
      transition={{ type: 'spring', stiffness: 400, damping: 30, mass: 0.8 }}
    >
      <div className="ambient-stage" />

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
        onOpenComms={() => setCommsOpen(true)}
        onOpenSettings={() => setSettingsOpen(true)}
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
            {page === 'HUB' ? (
              <NovaHubPage
                onOpenDrawer={() => setDrawerOpen(true)}
                onRunCommand={dispatchCommand}
                onOpenVoice={() => setAssistantOpen(true)}
              />
            ) : (
              <AppShell
                activePage={page}
                title={PAGE_TITLES[page]}
                onOpenDrawer={() => setDrawerOpen(true)}
                onBackToHub={() => setActivePage('HUB')}
              >
                {page === 'DASHBOARD' && <DashboardPage />}
                {page === 'FOCUS' && <FocusPage />}
                {page === 'PROJECTS' && <ProjectsPage />}
                {page === 'CALENDAR' && <CalendarPage />}
                {page === 'CAPABILITIES' && (
                  <CapabilitiesPage
                    onOpenDrawer={() => setDrawerOpen(true)}
                    onTestCommand={dispatchCommand}
                  />
                )}
                {page === 'MODELS' && <ModelManagerPage />}
              </AppShell>
            )}
          </div>
        );
      })}

      {showBottomNav && <LiquidBottomNav onOpenAssistant={() => setAssistantOpen(true)} />}

      <AnimatePresence>
        {commsOpen && <QuickCommsDrawer onClose={() => setCommsOpen(false)} />}
        {settingsOpen && <SettingsModal onClose={() => setSettingsOpen(false)} />}
      </AnimatePresence>
    </MotionConfig>
  );
}

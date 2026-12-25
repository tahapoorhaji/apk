import { useEffect, useState } from 'react';
import { App as CapApp } from '@capacitor/app';
import { AnimatePresence, MotionConfig, motion } from 'motion/react';
import { Toaster } from 'sonner';
import { useNovaStore, type NovaPage } from './store';
import { AppShell } from '../design-system/components/AppShell';
import { NovaDrawer } from '../design-system/components/NovaDrawer';
import { NovaGlassBackdrop } from '../design-system/components/NovaGlassBackdrop';
import { NovaAssistantIsland } from '../features/assistant/components/NovaAssistantIsland';
import { NovaHubPage } from '../features/hub/pages/NovaHubPage';
import { CapabilitiesPage } from '../features/capabilities/pages/CapabilitiesPage';
import { DashboardPage } from '../features/dashboard/pages/DashboardPage';
import { ProjectsFocusPage } from '../features/projects/pages/ProjectsFocusPage';
import { CalendarPage } from '../features/calendar/pages/CalendarPage';
import { useFinanceStore } from '../features/finance/financeStore';
import { SosPage } from '../features/sos/pages/SosPage';
import { SettingsPage } from '../features/settings/pages/SettingsPage';
import { novaNative } from '../platform/android/novaNative';
import {
  applyGlassOpticsToRoot,
  applyThemeToRoot,
  getUserSettings,
  subscribeUserSettings,
} from '../platform/settings/userSettings';
import { pageSpring } from '../design-system/motion';
import { motionPresets } from '../design-system/motion/presets';

const PAGE_TITLES: Record<NovaPage, string> = {
  HUB: 'نوا',
  DASHBOARD: 'ماموریت‌ها',
  CALENDAR: 'تقویم شمسی',
  PROJECTS_FOCUS: 'پروژه‌ها و تمرکز',
  SOS: 'اضطراری',
  CAPABILITIES: 'قابلیت‌ها',
  SETTINGS: 'تنظیمات',
};

export function App() {
  const { isReady, isLoading, error, activePage, setActivePage, init } = useNovaStore();
  const [assistantOpen, setAssistantOpen] = useState(false);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [externalCommand, setExternalCommand] = useState<{ id: number; text: string } | null>(null);
  const [reducedAnimations, setReducedAnimations] = useState<boolean>(
    () => getUserSettings().reducedAnimations
  );
  const [isOverlayMode, setIsOverlayMode] = useState<boolean>(() =>
    typeof window !== 'undefined' && window.location.search.includes('mode=assist')
  );

  useEffect(() => {
    void init();
    if (novaNative.isAvailable()) {
      const release = novaNative.bindFastSpeechHandlers({
        onPartial: () => {},
        onResult: () => {},
        onError: () => {},
      });
      release();
    }
  }, [init]);

  useEffect(() => {
    if (!novaNative.isAvailable()) return;
    return novaNative.addSmsReceivedListener((ev) => {
      void useFinanceStore.getState().importSmsList([ev]);
    });
  }, []);

  useEffect(() => {
    const syncSettings = (s: ReturnType<typeof getUserSettings>) => {
      setReducedAnimations(s.reducedAnimations);
      applyThemeToRoot(s.themeMode);
      applyGlassOpticsToRoot(s.glassOptics, s.liquidGlassRefraction);
    };
    syncSettings(getUserSettings());
    const unsub = subscribeUserSettings(syncSettings);
    const mq = typeof window !== 'undefined' && window.matchMedia
      ? window.matchMedia('(prefers-color-scheme: light)')
      : null;
    const onSchemeChange = () => {
      const s = getUserSettings();
      if (s.themeMode === 'system') applyThemeToRoot('system');
    };
    mq?.addEventListener?.('change', onSchemeChange);
    return () => {
      unsub();
      mq?.removeEventListener?.('change', onSchemeChange);
    };
  }, []);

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

  useEffect(() => {
    if (!novaNative.isAvailable()) return;
    let active = true;
    let handle: { remove: () => Promise<void> } | null = null;
    void CapApp.addListener('backButton', () => {
      if (drawerOpen) {
        setDrawerOpen(false);
        return;
      }
      if (assistantOpen) {
        setAssistantOpen(false);
        return;
      }
      if (activePage !== 'HUB') {
        setActivePage('HUB');
        return;
      }
      void CapApp.exitApp();
    }).then((h) => {
      if (active) handle = h;
      else void h.remove();
    });
    return () => {
      active = false;
      void handle?.remove();
    };
  }, [drawerOpen, assistantOpen, activePage, setActivePage]);

  if (isOverlayMode) {
    return (
      <MotionConfig reducedMotion={motionMode} transition={pageSpring}>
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
          در حال راه‌اندازی نوا...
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

  const renderActivePage = () => {
    switch (activePage) {
      case 'HUB':
        return <NovaHubPage onRunCommand={dispatchCommand} />;
      case 'DASHBOARD':
        return <DashboardPage />;
      case 'CALENDAR':
        return <CalendarPage />;
      case 'PROJECTS_FOCUS':
        return <ProjectsFocusPage />;
      case 'SOS':
        return <SosPage />;
      case 'CAPABILITIES':
        return <CapabilitiesPage onOpenDrawer={() => setDrawerOpen(true)} onTestCommand={dispatchCommand} />;
      case 'SETTINGS':
        return <SettingsPage initialSection="general" />;
    }
  };

  return (
    <MotionConfig reducedMotion="user" transition={motionPresets.iosSpring}>
      <NovaGlassBackdrop />
      <Toaster
        position="top-center"
        theme="dark"
        toastOptions={{
          style: {
            background: 'rgba(17, 23, 34, 0.94)',
            border: '1px solid rgba(255,255,255,0.12)',
            color: '#F3F6FA',
            fontFamily: 'var(--font-sans)',
          },
        }}
      />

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

      <AppShell
        activePage={activePage}
        title={PAGE_TITLES[activePage]}
        onOpenDrawer={() => setDrawerOpen(true)}
        onBackToHub={() => setActivePage('HUB')}
      >
        <AnimatePresence mode="wait" initial={false}>
          <motion.div
            key={activePage}
            initial={{ opacity: 0, y: 6 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: -4 }}
            transition={pageSpring}
          >
            {renderActivePage()}
          </motion.div>
        </AnimatePresence>
      </AppShell>
    </MotionConfig>
  );
}

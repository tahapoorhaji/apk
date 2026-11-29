import { useEffect, useState } from 'react';
import { MotionConfig } from 'motion/react';
import { useNovaStore, type NovaPage } from './store';
import { LiquidBottomNav } from '../design-system/components/LiquidBottomNav';
import { NovaAssistantIsland } from '../features/assistant/components/NovaAssistantIsland';
import { DashboardPage } from '../features/dashboard/pages/DashboardPage';
import { FocusPage } from '../features/focus/pages/FocusPage';
import { ProjectsPage } from '../features/projects/pages/ProjectsPage';
import { CalendarPage } from '../features/calendar/pages/CalendarPage';
import { novaNative } from '../platform/android/novaNative';
import { getUserSettings, subscribeUserSettings } from '../platform/settings/userSettings';
import '../design-system/dashboard.css';

const ALL_PAGES: NovaPage[] = ['DASHBOARD', 'FOCUS', 'PROJECTS', 'CALENDAR'];

export function App() {
  const { isReady, isLoading, error, activePage, init } = useNovaStore();
  const [assistantOpen, setAssistantOpen] = useState(false);
  const [assistantAutoListen, setAssistantAutoListen] = useState(false);
  const [mountedPages, setMountedPages] = useState<Set<NovaPage>>(() => new Set(['DASHBOARD']));
  const [reducedAnimations, setReducedAnimations] = useState<boolean>(
    () => getUserSettings().reducedAnimations
  );
  const [wakeWordEnabled, setWakeWordEnabled] = useState<boolean>(
    () => getUserSettings().wakeWordEnabled
  );
  const [isOverlayMode, setIsOverlayMode] = useState<boolean>(() =>
    typeof window !== 'undefined' && window.location.search.includes('mode=assist')
  );

  useEffect(() => {
    void init();
  }, [init]);

  useEffect(() => {
    return subscribeUserSettings((s) => {
      setReducedAnimations(s.reducedAnimations);
      setWakeWordEnabled(s.wakeWordEnabled);
    });
  }, []);

  // بیدارباش صوتی آفلاین («هی نوا»)
  useEffect(() => {
    if (!wakeWordEnabled || isOverlayMode || assistantOpen) {
      void novaNative.stopWakeWord();
      return;
    }
    void novaNative.startWakeWord();
    const unsub = novaNative.addWakeWordListener(() => {
      setAssistantAutoListen(true);
      setAssistantOpen(true);
    });
    return () => {
      unsub();
      void novaNative.stopWakeWord();
    };
  }, [wakeWordEnabled, isOverlayMode, assistantOpen]);

  // Lazy-mount each tab once on first visit, then keep alive for 60fps switching
  useEffect(() => {
    setMountedPages((prev) => {
      if (prev.has(activePage)) return prev;
      const next = new Set(prev);
      next.add(activePage);
      return next;
    });
  }, [activePage]);

  // گوش دادن به رویداد احضار از بیرون (دکمه پاور / دستیار پیش‌فرض اندروید)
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

  // شفاف کردن پس‌زمینه صفحه در حالت Overlay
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

  if (isLoading && !isReady) {
    return isOverlayMode ? null : (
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

  const motionMode = reducedAnimations ? 'always' : 'user';

  // حالت Overlay شفاف روی بقیه اپ‌ها (فقط کپسول Dynamic Island نمایش داده می‌شود)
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

  return (
    <MotionConfig
      reducedMotion={motionMode}
      transition={{ type: 'spring', stiffness: 400, damping: 30, mass: 0.8 }}
    >
      <div className="ambient-stage" />

      <NovaAssistantIsland
        isOpen={assistantOpen}
        autoListen={assistantAutoListen}
        onClose={() => {
          setAssistantOpen(false);
          setAssistantAutoListen(false);
        }}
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
            {page === 'DASHBOARD' && <DashboardPage />}
            {page === 'FOCUS' && <FocusPage />}
            {page === 'PROJECTS' && <ProjectsPage />}
            {page === 'CALENDAR' && <CalendarPage />}
          </div>
        );
      })}

      <LiquidBottomNav onOpenAssistant={() => setAssistantOpen(true)} />
    </MotionConfig>
  );
}

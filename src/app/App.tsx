import { useEffect, useState } from 'react';
import { AnimatePresence, MotionConfig, motion } from 'motion/react';
import { useNovaStore } from './store';
import { LiquidBottomNav } from '../design-system/components/LiquidBottomNav';
import { NovaAssistantIsland } from '../features/assistant/components/NovaAssistantIsland';
import { DashboardPage } from '../features/dashboard/pages/DashboardPage';
import { FocusPage } from '../features/focus/pages/FocusPage';
import { ProjectsPage } from '../features/projects/pages/ProjectsPage';
import { CalendarPage } from '../features/calendar/pages/CalendarPage';
import { novaNative } from '../platform/android/novaNative';
import '../design-system/dashboard.css';

export function App() {
  const { isReady, isLoading, error, activePage, init } = useNovaStore();
  const [assistantOpen, setAssistantOpen] = useState(false);
  const [isOverlayMode, setIsOverlayMode] = useState<boolean>(() =>
    typeof window !== 'undefined' && window.location.search.includes('mode=assist')
  );

  useEffect(() => {
    void init();
  }, [init]);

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

  // حالت Overlay شفاف روی بقیه اپ‌ها (فقط کپسول Dynamic Island نمایش داده می‌شود)
  if (isOverlayMode) {
    return (
      <MotionConfig
        reducedMotion="user"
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
      reducedMotion="user"
      transition={{ type: 'spring', stiffness: 400, damping: 30, mass: 0.8 }}
    >
      <div className="ambient-stage" />

      <NovaAssistantIsland
        isOpen={assistantOpen}
        onClose={() => setAssistantOpen(false)}
      />

      <AnimatePresence mode="wait">
        <motion.div
          key={activePage}
          initial={{ opacity: 0, scale: 0.94, y: 18 }}
          animate={{ opacity: 1, scale: 1, y: 0 }}
          exit={{ opacity: 0, scale: 0.96, y: -12 }}
          transition={{ type: 'spring', stiffness: 360, damping: 26 }}
        >
          {activePage === 'DASHBOARD' && <DashboardPage />}
          {activePage === 'FOCUS' && <FocusPage />}
          {activePage === 'PROJECTS' && <ProjectsPage />}
          {activePage === 'CALENDAR' && <CalendarPage />}
        </motion.div>
      </AnimatePresence>

      <LiquidBottomNav onOpenAssistant={() => setAssistantOpen(true)} />
    </MotionConfig>
  );
}
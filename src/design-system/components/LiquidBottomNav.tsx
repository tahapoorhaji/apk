import { motion } from 'motion/react';
import { CalendarDays, FolderKanban, LayoutGrid, Mic, Timer } from 'lucide-react';
import { useNovaStore, type NovaPage } from '../../app/store';

interface LiquidBottomNavProps {
  onOpenAssistant: () => void;
}

const LEFT_ITEMS: { id: NovaPage; label: string; icon: typeof LayoutGrid }[] = [
  { id: 'DASHBOARD', label: 'امروز', icon: LayoutGrid },
  { id: 'FOCUS', label: 'فوکوس', icon: Timer },
];

const RIGHT_ITEMS: { id: NovaPage; label: string; icon: typeof LayoutGrid }[] = [
  { id: 'PROJECTS', label: 'پروژه‌ها', icon: FolderKanban },
  { id: 'CALENDAR', label: 'تقویم', icon: CalendarDays },
];

export function LiquidBottomNav({ onOpenAssistant }: LiquidBottomNavProps) {
  const { activePage, setActivePage } = useNovaStore();

  const renderBtn = (item: { id: NovaPage; label: string; icon: typeof LayoutGrid }) => {
    const Icon = item.icon;
    const isActive = activePage === item.id;
    return (
      <motion.button
        key={item.id}
        whileTap={{ scale: 0.88 }}
        className={`bottom-nav-item ${isActive ? 'active' : ''}`}
        onClick={() => setActivePage(item.id)}
      >
        {isActive && (
          <motion.span
            layoutId="nova-bottom-nav-pill"
            className="bottom-nav-pill"
            transition={{ type: 'spring', stiffness: 460, damping: 32 }}
          />
        )}
        <Icon size={19} strokeWidth={isActive ? 2.4 : 1.9} />
        <span>{item.label}</span>
      </motion.button>
    );
  };

  return (
    <div className="bottom-nav-wrap">
      <nav className="liquid-glass-refract bottom-nav bottom-nav-5">
        {LEFT_ITEMS.map(renderBtn)}

        <motion.button
          whileTap={{ scale: 0.85 }}
          className="nav-voice-center"
          onClick={onOpenAssistant}
          title="دستیار صوتی NOVA"
        >
          <Mic size={20} />
        </motion.button>

        {RIGHT_ITEMS.map(renderBtn)}
      </nav>
    </div>
  );
}
import { AnimatePresence, motion } from 'motion/react';
import {
  BookOpen,
  CalendarDays,
  CheckSquare,
  Cpu,
  FolderKanban,
  MessageSquare,
  Phone,
  Settings,
  ShieldAlert,
  Sparkles,
  Timer,
  X,
} from 'lucide-react';
import type { NovaPage } from '../../app/store';

interface NovaDrawerProps {
  isOpen: boolean;
  activePage: NovaPage;
  onClose: () => void;
  onNavigate: (page: NovaPage) => void;
  onOpenComms: () => void;
  onOpenSettings: () => void;
}

const NAV_ITEMS: { id: NovaPage; label: string; subtitle: string; icon: typeof Sparkles }[] = [
  { id: 'HUB', label: 'مرکز فرماندهی NOVA', subtitle: 'چت، دستیار صوتی و هوش مصنوعی', icon: Sparkles },
  { id: 'DASHBOARD', label: 'تسک‌ها و ماموریت‌ها', subtitle: 'مدیریت تسک‌ها و Next Action', icon: CheckSquare },
  { id: 'FOCUS', label: 'اتاق فوکوس', subtitle: 'پومودورو و تمرکز عمیق', icon: Timer },
  { id: 'PROJECTS', label: 'پروژه‌ها', subtitle: 'اهداف بزرگ و پیشرفت', icon: FolderKanban },
  { id: 'CALENDAR', label: 'تقویم شمسی', subtitle: 'برنامه‌ریزی روزانه', icon: CalendarDays },
  { id: 'CAPABILITIES', label: 'قابلیت‌ها و MCP', subtitle: 'همه فرمان‌های صوتی و تست زنده', icon: BookOpen },
  { id: 'MODELS', label: 'مدیریت مدل‌های آفلاین', subtitle: 'تغییر فوری STT و صداهای TTS', icon: Cpu },
];

export function NovaDrawer({
  isOpen,
  activePage,
  onClose,
  onNavigate,
  onOpenComms,
  onOpenSettings,
}: NovaDrawerProps) {
  return (
    <AnimatePresence>
      {isOpen && (
        <motion.div
          className="drawer-scrim"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          onClick={onClose}
        >
          <motion.aside
            className="nova-drawer liquid-glass-refract"
            initial={{ x: '100%' }}
            animate={{ x: 0 }}
            exit={{ x: '100%' }}
            transition={{ type: 'spring', stiffness: 400, damping: 34 }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="modal-header" style={{ paddingBottom: 8, borderBottom: '1px solid rgba(255,255,255,0.08)' }}>
              <div className="nova-brand-row">
                <Sparkles size={18} color="var(--gold-metallic)" />
                <span style={{ fontWeight: 800, fontSize: '1rem' }}>NOVA OS v9.0</span>
              </div>
              <button className="icon-btn" onClick={onClose}>
                <X size={16} />
              </button>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 6, flex: 1, overflowY: 'auto' }}>
              {NAV_ITEMS.map((item) => {
                const Icon = item.icon;
                const active = activePage === item.id;
                return (
                  <button
                    key={item.id}
                    className={`drawer-item ${active ? 'active' : ''}`}
                    onClick={() => {
                      onNavigate(item.id);
                      onClose();
                    }}
                  >
                    <Icon size={18} color={active ? 'var(--emerald-primary)' : 'var(--text-secondary)'} />
                    <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'flex-start', gap: 2 }}>
                      <span style={{ fontSize: '0.88rem', fontWeight: 700 }}>{item.label}</span>
                      <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>{item.subtitle}</span>
                    </div>
                  </button>
                );
              })}

              <div style={{ height: 1, background: 'rgba(255,255,255,0.08)', margin: '6px 0' }} />

              <button
                className="drawer-item"
                onClick={() => {
                  onClose();
                  onOpenComms();
                }}
              >
                <Phone size={18} color="var(--emerald-primary)" />
                <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'flex-start', gap: 2 }}>
                  <span style={{ fontSize: '0.88rem', fontWeight: 700 }}>تلفن، مخاطبین و پیامک</span>
                  <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>شماره‌گیر، دفترچه کامل و SOS</span>
                </div>
              </button>

              <button
                className="drawer-item"
                onClick={() => {
                  onClose();
                  onOpenComms();
                }}
              >
                <MessageSquare size={18} color="var(--gold-metallic)" />
                <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'flex-start', gap: 2 }}>
                  <span style={{ fontSize: '0.88rem', fontWeight: 700 }}>پیام‌رسان‌ها و SOS</span>
                  <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>بله، ایتا، روبیکا، تلگرام، واتساپ</span>
                </div>
              </button>

              <button
                className="drawer-item"
                onClick={() => {
                  onClose();
                  onOpenSettings();
                }}
              >
                <Settings size={18} color="var(--gold-metallic)" />
                <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'flex-start', gap: 2 }}>
                  <span style={{ fontSize: '0.88rem', fontWeight: 700 }}>مغز هوش مصنوعی و تنظیمات</span>
                  <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>مدل‌های آفلاین، AI Brain و مجوزها</span>
                </div>
              </button>
            </div>

            <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)', display: 'flex', alignItems: 'center', gap: 6 }}>
              <ShieldAlert size={13} color="var(--emerald-primary)" />
              <span>Offline-First Android MCP OS</span>
            </div>
          </motion.aside>
        </motion.div>
      )}
    </AnimatePresence>
  );
}

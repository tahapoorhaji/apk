import { AnimatePresence, motion } from 'motion/react';
import { Button, Glass } from 'glisse';
import {
  BookOpen,
  CalendarDays,
  CheckSquare,
  FolderKanban,
  Settings,
  ShieldAlert,
  Sparkles,
  X,
} from 'lucide-react';
import type { NovaPage } from '../../app/store';
import { sheetSpring } from '../motion';
import { haptics } from '../../platform/haptics/haptics';

interface NovaDrawerProps {
  isOpen: boolean;
  activePage: NovaPage;
  onClose: () => void;
  onNavigate: (page: NovaPage) => void;
}

interface DrawerSection {
  title: string;
  items: Array<{
    id: NovaPage;
    label: string;
    subtitle: string;
    icon: typeof Sparkles;
    accent?: string;
  }>;
}

const SECTIONS: DrawerSection[] = [
  {
    title: 'اصلی',
    items: [
      { id: 'HUB', label: 'دستیار نوا', subtitle: 'گفت‌وگوی هوشمند و اجرای فوری', icon: Sparkles },
    ],
  },
  {
    title: 'برنامه‌ریزی',
    items: [
      { id: 'DASHBOARD', label: 'ماموریت‌ها', subtitle: 'تسک‌ها، اولویت و Next Action', icon: CheckSquare },
      { id: 'CALENDAR', label: 'تقویم شمسی', subtitle: 'برنامه‌ریزی و تشخیص تداخل', icon: CalendarDays },
      { id: 'PROJECTS_FOCUS', label: 'پروژه‌ها و تمرکز', subtitle: 'اهداف، پیشرفت و اتاق پومودورو', icon: FolderKanban },
    ],
  },
  {
    title: 'ایمنی و سیستم',
    items: [
      { id: 'CAPABILITIES', label: 'قابلیت‌ها', subtitle: 'فرمان‌های صوتی و تست زنده', icon: BookOpen },
      { id: 'SOS', label: 'اضطراری (SOS)', subtitle: 'مخاطب و پیامک اضطراری فوری', icon: ShieldAlert, accent: 'var(--danger)' },
      { id: 'SETTINGS', label: 'تنظیمات', subtitle: 'صدا، تم، مجوزها و مدل‌های آفلاین', icon: Settings },
    ],
  },
];

export function NovaDrawer({ isOpen, activePage, onClose, onNavigate }: NovaDrawerProps) {
  return (
    <AnimatePresence>
      {isOpen && (
        <motion.div
          style={{
            position: 'fixed',
            inset: 0,
            zIndex: 'var(--z-drawer, 80)' as unknown as number,
            background: 'rgba(5, 7, 11, 0.56)',
            display: 'flex',
            justifyContent: 'flex-start',
          }}
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          onClick={onClose}
        >
          <motion.aside
            data-qa="overlay"
            style={{
              width: 'min(84vw, 330px)',
              height: '100%',
              paddingTop: 'calc(var(--safe-top) + 10px)',
              paddingBottom: 'calc(var(--safe-bottom) + 10px)',
              paddingLeft: 10,
              paddingRight: 10,
            }}
            initial={{ x: '100%' }}
            animate={{ x: 0 }}
            exit={{ x: '100%' }}
            transition={sheetSpring}
            onClick={(e) => e.stopPropagation()}
          >
            <Glass
              variant="regular"
              style={{
                height: '100%',
                borderRadius: 28,
                padding: 16,
                display: 'flex',
                flexDirection: 'column',
                gap: 12,
              }}
            >
              <div
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  paddingBottom: 10,
                  borderBottom: '1px solid var(--border-subtle)',
                }}
              >
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <Sparkles size={18} strokeWidth={1.5} color="var(--luxury-gold)" />
                  <span style={{ fontWeight: 800, fontSize: '1rem' }}>نوا · Nava</span>
                </div>
                <Button
                  variant="glass"
                  size="sm"
                  icon={<X size={15} strokeWidth={1.5} />}
                  aria-label="بستن منو"
                  onClick={onClose}
                />
              </div>

              <div className="nova-pan-y" style={{ flex: 1, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 14 }}>
                {SECTIONS.map((sec) => (
                  <div key={sec.title} style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                    <span
                      style={{
                        fontSize: '0.72rem',
                        fontWeight: 700,
                        color: 'var(--text-muted)',
                        paddingInline: 8,
                      }}
                    >
                      {sec.title}
                    </span>
                    {sec.items.map((item) => {
                      const Icon = item.icon;
                      const active = activePage === item.id;
                      return (
                        <button
                          key={item.id}
                          type="button"
                          data-qa-nav={item.id}
                          onClick={() => {
                            void haptics.light();
                            onNavigate(item.id);
                            onClose();
                          }}
                          style={{
                            width: '100%',
                            minHeight: 48,
                            padding: '10px 12px',
                            borderRadius: 14,
                            display: 'flex',
                            alignItems: 'center',
                            gap: 10,
                            textAlign: 'right',
                            cursor: 'pointer',
                            background: active ? 'var(--accent-primary-muted)' : 'rgba(255,255,255,0.03)',
                            border: active
                              ? '1px solid rgba(16,185,129,0.42)'
                              : '1px solid var(--border-subtle)',
                          }}
                        >
                          <Icon
                            size={18}
                            strokeWidth={1.5}
                            color={item.accent || (active ? 'var(--accent-primary)' : 'var(--text-secondary)')}
                          />
                          <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'flex-start', gap: 1 }}>
                            <span style={{ fontSize: '0.86rem', fontWeight: 700 }}>{item.label}</span>
                            <span style={{ fontSize: '0.7rem', color: 'var(--text-muted)' }}>{item.subtitle}</span>
                          </div>
                        </button>
                      );
                    })}
                  </div>
                ))}
              </div>
            </Glass>
          </motion.aside>
        </motion.div>
      )}
    </AnimatePresence>
  );
}

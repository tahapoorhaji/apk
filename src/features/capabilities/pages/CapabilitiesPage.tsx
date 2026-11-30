import { motion } from 'motion/react';
import { BookOpen, Brain, Calendar, Globe, Menu, Phone, Play, Sliders } from 'lucide-react';

interface CapabilitiesPageProps {
  onOpenDrawer: () => void;
  onTestCommand: (cmd: string) => void;
}

const CAPABILITY_GROUPS = [
  {
    title: 'تماس، پیامک و پیام‌رسان‌ها',
    icon: Phone,
    items: [
      { label: 'تماس با مخاطب', cmd: 'زنگ بزن به علی' },
      { label: 'پیامک مستقیم', cmd: 'به مریم پیامک بده که رسیدم' },
      { label: 'پیام‌رسان‌های ایرانی و جهانی', cmd: 'تو بله به رضا پیام بده سلام' },
      { label: 'ذخیره مخاطب جدید', cmd: 'شماره ۰۹۱۲۳۴۵۶۷۸۹ رو به اسم رضا ذخیره کن' },
      { label: 'حالت اضطراری SOS', cmd: 'حالت اضطراری' },
    ],
  },
  {
    title: 'کنترل گوشی، مدیا و دسترسی‌پذیری',
    icon: Sliders,
    items: [
      { label: 'پخش موزیک و کنترل پلیر', cmd: 'موزیک پلی کن' },
      { label: 'کنترل مستقیم صدا', cmd: 'صدا رو بذار روی ۷۰ درصد' },
      { label: 'بلوتوث و وای‌فای خودکار', cmd: 'بلوتوث رو روشن کن' },
      { label: 'اسکرین‌شات و قفل صفحه', cmd: 'اسکرین‌شات بگیر' },
      { label: 'آلارم و چراغ قوه', cmd: 'ساعت ۷ صبح آلارم بذار' },
    ],
  },
  {
    title: 'دانش، آب‌وهوا و وب',
    icon: Globe,
    items: [
      { label: 'خلاصه ویکی‌پدیای فارسی', cmd: 'ابوعلی سینا کی بود؟' },
      { label: 'آب‌وهوای زنده', cmd: 'آب و هوا چطوره؟' },
      { label: 'ماشین‌حساب پیشرفته', cmd: 'بیست و پنج به توان دو' },
      { label: 'باز کردن هر اپلیکیشن', cmd: 'دولینگو رو باز کن' },
    ],
  },
  {
    title: 'کارها، فوکوس و تقویم',
    icon: Calendar,
    items: [
      { label: 'ثبت یادآور هوشمند', cmd: 'فردا ساعت ۱۰ صبح یادم بنداز تماس بگیرم' },
      { label: 'تایمر فوکوس', cmd: 'تایمر ۲۵ دقیقه بذار' },
      { label: 'گزارش امروز', cmd: 'برنامه امروز چیه؟' },
    ],
  },
  {
    title: 'حافظه شخصی، روتین‌ها و هوش مصنوعی',
    icon: Brain,
    items: [
      { label: 'ذخیره در حافظه', cmd: 'یادت بمونه رمز وای‌فای خونه ۱۲۳۴ هست' },
      { label: 'روتین شب بخیر', cmd: 'حالت شب بخیر' },
      { label: 'روتین مطالعه', cmd: 'حالت مطالعه' },
    ],
  },
];

export function CapabilitiesPage({ onOpenDrawer, onTestCommand }: CapabilitiesPageProps) {
  return (
    <div className="nova-shell">
      <header className="hub-topbar" style={{ marginBottom: 4 }}>
        <button className="icon-btn" onClick={onOpenDrawer} title="منو">
          <Menu size={18} />
        </button>
        <div className="nova-brand-row">
          <BookOpen size={18} color="var(--gold-metallic)" />
          <h1 className="page-heading" style={{ fontSize: '1.05rem' }}>کتابچه قابلیت‌های NOVA</h1>
        </div>
      </header>

      {CAPABILITY_GROUPS.map((group, gIdx) => {
        const Icon = group.icon;
        return (
          <motion.section
            key={group.title}
            initial={{ opacity: 0, y: 12 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ delay: gIdx * 0.04 }}
            className="surface-card"
          >
            <div className="nova-brand-row">
              <Icon size={16} color="var(--emerald-primary)" />
              <strong style={{ fontSize: '0.9rem' }}>{group.title}</strong>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              {group.items.map((item) => (
                <div
                  key={item.cmd}
                  className="subtask-row"
                  style={{ justifyContent: 'space-between', padding: '10px 12px' }}
                >
                  <div style={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
                    <span style={{ fontSize: '0.82rem', fontWeight: 700 }}>{item.label}</span>
                    <span style={{ fontSize: '0.75rem', color: 'var(--text-secondary)' }}>«{item.cmd}»</span>
                  </div>
                  <button
                    className="prio-pill active"
                    style={{ display: 'inline-flex', alignItems: 'center', gap: 4, flexShrink: 0 }}
                    onClick={() => onTestCommand(item.cmd)}
                  >
                    <Play size={11} />
                    <span>تست کن</span>
                  </button>
                </div>
              ))}
            </div>
          </motion.section>
        );
      })}
    </div>
  );
}

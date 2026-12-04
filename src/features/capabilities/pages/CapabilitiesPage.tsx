import { useMemo, useState } from 'react';
import { Button, SearchField, SegmentedControl } from 'glisse';
import { Brain, Calendar, Globe, Phone, Play, Sliders, Sparkles } from 'lucide-react';
import { SquircleCard } from '../../../design-system/components/SquircleCard';

interface CapabilitiesPageProps {
  onOpenDrawer?: () => void;
  onTestCommand: (cmd: string) => void;
}

type CapCategory = 'all' | 'comms' | 'device' | 'web' | 'life';

const CAPABILITY_GROUPS: Array<{
  category: Exclude<CapCategory, 'all'>;
  title: string;
  icon: typeof Phone;
  items: Array<{ label: string; cmd: string }>;
}> = [
  {
    category: 'comms',
    title: 'تماس، پیامک و پیام‌رسان‌ها',
    icon: Phone,
    items: [
      { label: 'تماس با مخاطب', cmd: 'زنگ بزن متین' },
      { label: 'پیامک مستقیم', cmd: 'به مریم پیامک بده که رسیدم' },
      { label: 'پیام‌رسان‌های ایرانی و جهانی', cmd: 'تو بله به رضا پیام بده سلام' },
      { label: 'ذخیره مخاطب جدید', cmd: 'شماره ۰۹۱۲۳۴۵۶۷۸۹ رو به اسم رضا ذخیره کن' },
      { label: 'حالت اضطراری SOS', cmd: 'حالت اضطراری' },
    ],
  },
  {
    category: 'device',
    title: 'کنترل گوشی، مدیا و ماکروهای اپ',
    icon: Sliders,
    items: [
      { label: 'پخش موزیک و کنترل پلیر', cmd: 'موزیک پلی کن' },
      { label: 'کنترل مستقیم صدا', cmd: 'صدا رو کم کن' },
      { label: 'بلوتوث و وای‌فای خودکار', cmd: 'بلوتوث رو روشن کن' },
      { label: 'اسکرین‌شات و قفل صفحه', cmd: 'اسکرین‌شات بگیر' },
      { label: 'ماکروی پرسش از ChatGPT', cmd: 'تو ChatGPT بپرس بهترین کتاب پایتون چیه' },
      { label: 'ماکروی تمرین Duolingo', cmd: 'تمرین دولینگو رو شروع کن' },
    ],
  },
  {
    category: 'web',
    title: 'بازارها، مسیریابی، قیمت و دانش',
    icon: Globe,
    items: [
      { label: 'جستجو در دیوار', cmd: 'تو دیوار دنبال آیفون ۱۳ بگرد' },
      { label: 'مقایسه قیمت در ترب و دیجیکالا', cmd: 'قیمت گوشی در ترب' },
      { label: 'مسیریابی گوگل مپس', cmd: 'مسیر به میدان آزادی با گوگل مپس' },
      { label: 'قیمت لحظه‌ای کریپتو و طلا', cmd: 'قیمت بیت کوین چنده' },
      { label: 'خلاصه ویکی‌پدیای فارسی', cmd: 'ابوعلی سینا کی بود؟' },
      { label: 'آب‌وهوای زنده', cmd: 'آب و هوا چطوره؟' },
    ],
  },
  {
    category: 'life',
    title: 'کارها، فوکوس، تقویم و حافظه',
    icon: Calendar,
    items: [
      { label: 'ثبت یادآور هوشمند', cmd: 'فردا ساعت ۱۰ صبح زنگ بزنم به بانک یادم بنداز' },
      { label: 'تایمر فوکوس', cmd: 'تایمر ۲۵ دقیقه بذار' },
      { label: 'گزارش امروز', cmd: 'برنامه امروز چیه؟' },
      { label: 'ذخیره در حافظه شخصی', cmd: 'یادت بمونه رمز وای‌فای خونه ۱۲۳۴ هست' },
      { label: 'روتین شب بخیر / مطالعه', cmd: 'حالت مطالعه' },
    ],
  },
];

export function CapabilitiesPage({ onTestCommand }: CapabilitiesPageProps) {
  const [search, setSearch] = useState('');
  const [category, setCategory] = useState<CapCategory>('all');

  const filteredGroups = useMemo(() => {
    const q = search.trim().toLowerCase();
    return CAPABILITY_GROUPS.filter((g) => category === 'all' || g.category === category)
      .map((g) => ({
        ...g,
        items: q
          ? g.items.filter((i) => i.label.toLowerCase().includes(q) || i.cmd.toLowerCase().includes(q))
          : g.items,
      }))
      .filter((g) => g.items.length > 0);
  }, [search, category]);

  return (
    <div className="nova-page-shell nova-pan-y">
      <SearchField
        aria-label="جستجو در قابلیت‌ها"
        size="lg"
        placeholder="جستجوی فرمان صوتی یا قابلیت..."
        value={search}
        onValueChange={setSearch}
      />

      <SegmentedControl
        aria-label="دسته‌بندی قابلیت‌ها"
        size="md"
        value={category}
        onValueChange={(v) => setCategory(v as CapCategory)}
        items={[
          { value: 'all', label: 'همه' },
          { value: 'comms', label: 'ارتباط' },
          { value: 'device', label: 'گوشی' },
          { value: 'web', label: 'وب و بازار' },
          { value: 'life', label: 'برنامه' },
        ]}
      />

      {filteredGroups.length === 0 ? (
        <SquircleCard style={{ padding: 20 }}>
          <div style={{ textAlign: 'center', color: 'var(--text-muted)', fontSize: '0.84rem' }}>
            <Sparkles size={16} style={{ verticalAlign: 'middle', marginLeft: 6 }} />
            موردی پیدا نشد.
          </div>
        </SquircleCard>
      ) : (
        filteredGroups.map((group) => {
          const Icon = group.icon;
          return (
            <SquircleCard key={group.title} style={{ padding: 14 }}>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <Icon size={16} strokeWidth={1.5} color="var(--accent-primary)" />
                  <strong style={{ fontSize: '0.9rem' }}>{group.title}</strong>
                </div>

                <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                  {group.items.map((item) => (
                    <div
                      key={item.cmd}
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        gap: 10,
                        padding: '10px 12px',
                        borderRadius: 12,
                        background: 'rgba(255,255,255,0.03)',
                        border: '1px solid var(--border-subtle)',
                      }}
                    >
                      <div style={{ display: 'flex', flexDirection: 'column', gap: 2, minWidth: 0 }}>
                        <span style={{ fontSize: '0.84rem', fontWeight: 700 }}>{item.label}</span>
                        <span style={{ fontSize: '0.74rem', color: 'var(--text-secondary)' }}>«{item.cmd}»</span>
                      </div>
                      <Button
                        variant="glass"
                        size="sm"
                        icon={<Play size={12} strokeWidth={1.5} />}
                        onClick={() => onTestCommand(item.cmd)}
                      >
                        امتحان کن
                      </Button>
                    </div>
                  ))}
                </div>
              </div>
            </SquircleCard>
          );
        })
      )}

      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 6, color: 'var(--text-muted)', fontSize: '0.74rem' }}>
        <Brain size={14} strokeWidth={1.5} />
        <span>تمام دستورات هم به صورت صوتی و هم متنی در چت نوا قابل اجرا هستند.</span>
      </div>
    </div>
  );
}

import { useCallback, useEffect, useMemo, useState } from 'react';
import { Button, SearchField } from 'glisse';
import { Brain, Cpu, Globe, Phone, Play, RefreshCw, Sliders, Sparkles } from 'lucide-react';
import { toast } from 'sonner';
import { SquircleCard } from '../../../design-system/components/SquircleCard';
import { NovaSegmentedControl } from '../../../design-system/components/NovaSegmentedControl';
import { novaNative, type DiscoveredCapabilities } from '../../../platform/android/novaNative';

interface CapabilitiesPageProps {
  onOpenDrawer?: () => void;
  onTestCommand: (cmd: string) => void;
}

type CapCategory = 'all' | 'comms' | 'device' | 'ai';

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
    title: 'کنترل گوشی، مدیا و ماکروها',
    icon: Sliders,
    items: [
      { label: 'پخش موزیک و کنترل پلیر', cmd: 'موزیک پلی کن' },
      { label: 'کنترل مستقیم صدا', cmd: 'صدا رو کم کن' },
      { label: 'بلوتوث و وای‌فای خودکار', cmd: 'بلوتوث رو روشن کن' },
      { label: 'اسکرین‌شات و قفل صفحه', cmd: 'اسکرین‌شات بگیر' },
      { label: 'ماکروی تمرین Duolingo', cmd: 'تمرین دولینگو رو شروع کن' },
    ],
  },
  {
    category: 'ai',
    title: 'هوش، بازارها، مسیریابی و برنامه',
    icon: Globe,
    items: [
      { label: 'پرسش مستقیم از ChatGPT', cmd: 'تو ChatGPT بپرس بهترین کتاب پایتون چیه' },
      { label: 'جستجو در دیوار و ترب', cmd: 'تو دیوار دنبال آیفون ۱۳ بگرد' },
      { label: 'مسیریابی گوگل مپس', cmd: 'مسیر به میدان آزادی با گوگل مپس' },
      { label: 'قیمت لحظه‌ای کریپتو و طلا', cmd: 'قیمت بیت کوین چنده' },
      { label: 'خلاصه ویکی‌پدیای فارسی', cmd: 'ابوعلی سینا کی بود؟' },
      { label: 'ثبت یادآور و فوکوس', cmd: 'فردا ساعت ۱۰ صبح زنگ بزنم به بانک یادم بنداز' },
    ],
  },
];

export function CapabilitiesPage({ onTestCommand }: CapabilitiesPageProps) {
  const [search, setSearch] = useState('');
  const [category, setCategory] = useState<CapCategory>('all');
  const [caps, setCaps] = useState<DiscoveredCapabilities | null>(null);
  const [scanning, setScanning] = useState(false);

  const runScan = useCallback(async (force = false) => {
    setScanning(true);
    try {
      const res = await novaNative.discoverDeviceCapabilities(force);
      setCaps(res);
      if (force) toast.success('اسکن قابلیت‌های گوشی انجام شد.');
    } finally {
      setScanning(false);
    }
  }, []);

  useEffect(() => {
    void runScan(false);
  }, [runScan]);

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
      {/* Auto-Discovered Device Capabilities */}
      <SquircleCard gold style={{ padding: 14 }}>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8, minWidth: 0 }}>
              <Cpu size={16} strokeWidth={1.5} color="var(--luxury-gold)" />
              <strong style={{ fontSize: '0.88rem', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                قابلیت‌های کشف‌شدهٔ این گوشی
              </strong>
            </div>
            <Button
              variant="glass"
              size="sm"
              loading={scanning}
              icon={<RefreshCw size={13} strokeWidth={1.5} />}
              style={{ flexShrink: 0 }}
              onClick={() => void runScan(true)}
            >
              اسکن
            </Button>
          </div>

          <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
            <span className="nova-badge">
              پیام‌رسان: {caps?.messengers.length ?? 0}
            </span>
            <span className="nova-badge gold">
              اپ هوشمند: {caps?.aiApps.length ?? 0}
            </span>
            <span className="nova-badge">
              میانبر: {caps?.shortcuts.length ?? 0}
            </span>
            <span className="nova-badge">
              سرویس مدیا: {caps?.mediaServices.length ?? 0}
            </span>
          </div>

          {caps && caps.messengers.length > 0 && (
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 5 }}>
              {caps.messengers.map((m) => (
                <span key={m.packageName} className="nova-badge" style={{ fontSize: '0.7rem' }}>
                  {m.label}
                </span>
              ))}
            </div>
          )}
        </div>
      </SquircleCard>

      <SearchField
        aria-label="جستجو در قابلیت‌ها"
        size="lg"
        placeholder="جستجوی فرمان صوتی یا قابلیت..."
        value={search}
        onValueChange={setSearch}
      />

      <NovaSegmentedControl
        aria-label="دسته‌بندی قابلیت‌ها"
        size="md"
        value={category}
        onValueChange={(v) => setCategory(v as CapCategory)}
        items={[
          { value: 'all', label: 'همه' },
          { value: 'comms', label: 'ارتباط' },
          { value: 'device', label: 'دستگاه' },
          { value: 'ai', label: 'هوش' },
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
                      <div style={{ display: 'flex', flexDirection: 'column', gap: 2, minWidth: 0, flex: 1 }}>
                        <span style={{ fontSize: '0.84rem', fontWeight: 700, overflowWrap: 'anywhere' }}>{item.label}</span>
                        <span style={{ fontSize: '0.74rem', color: 'var(--text-secondary)', overflowWrap: 'anywhere' }}>«{item.cmd}»</span>
                      </div>
                      <Button
                        variant="glass"
                        size="sm"
                        icon={<Play size={12} strokeWidth={1.5} />}
                        onClick={() => onTestCommand(item.cmd)}
                        style={{ flexShrink: 0 }}
                      >
                        تست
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
        <span>تمام دستورات به صورت صوتی و متنی در چت نوا قابل اجرا هستند.</span>
      </div>
    </div>
  );
}

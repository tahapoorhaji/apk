import { useRef, useState } from 'react';
import { Button, Glass, Input, Switch } from 'glisse';
import { MapPin, Phone, ShieldAlert } from 'lucide-react';
import { toast } from 'sonner';
import { getUserSettings, updateUserSettings } from '../../../platform/settings/userSettings';
import { executeSosCallTool } from '../../../platform/mcp/novaMcpRegistry';
import { novaNative } from '../../../platform/android/novaNative';

const SOS_GPS_KEY = 'nova_sos_include_gps_v1';

function loadIncludeGps(): boolean {
  if (typeof window === 'undefined') return true;
  return window.localStorage.getItem(SOS_GPS_KEY) !== 'false';
}

export function SosPage() {
  const initial = getUserSettings();
  const [name, setName] = useState(initial.emergencyPrimary?.name || '');
  const [number, setNumber] = useState(initial.emergencyPrimary?.number || '');
  const [sosMessage, setSosMessage] = useState(initial.sosMessage);
  const [includeLocation, setIncludeLocation] = useState<boolean>(loadIncludeGps);
  const [holding, setHolding] = useState(false);
  const holdTimerRef = useRef<number | null>(null);

  const handleToggleLocation = (checked: boolean) => {
    setIncludeLocation(checked);
    if (typeof window !== 'undefined') {
      window.localStorage.setItem(SOS_GPS_KEY, String(checked));
    }
  };

  const saveConfig = () => {
    const cleanNum = number.trim();
    const cleanName = name.trim() || 'مخاطب اضطراری';
    const primary = cleanNum ? { name: cleanName, number: cleanNum } : null;
    const currentList = getUserSettings().emergencyContacts;
    const nextList =
      primary && !currentList.some((c) => c.number === primary.number)
        ? [primary, ...currentList]
        : currentList;

    updateUserSettings({
      emergencyPrimary: primary,
      emergencyContacts: nextList,
      sosMessage: sosMessage.trim() || 'وضعیت اضطراری! لطفاً فوری با من تماس بگیرید.',
    });
    if (typeof window !== 'undefined') {
      window.localStorage.setItem(SOS_GPS_KEY, String(includeLocation));
    }
    toast.success('تنظیمات پروتکل اضطراری ذخیره شد.');
  };

  const triggerSosNow = async () => {
    setHolding(false);
    const settings = getUserSettings();
    const targets = settings.emergencyContacts.length > 0
      ? settings.emergencyContacts
      : settings.emergencyPrimary
        ? [settings.emergencyPrimary]
        : [];

    if (targets.length === 0) {
      toast.error('ابتدا یک مخاطب اضطراری ثبت کن.');
      return;
    }

    let body = sosMessage.trim() || settings.sosMessage;
    if (includeLocation && novaNative.isAvailable()) {
      try {
        const loc = await novaNative.getLocation();
        if (loc.available && loc.lat !== undefined && loc.lng !== undefined) {
          body += `\nموقعیت من: https://maps.google.com/?q=${loc.lat},${loc.lng}`;
        }
      } catch {
        // Proceed without GPS if unavailable
      }
    }

    if (novaNative.isAvailable()) {
      for (const target of targets) {
        await novaNative.sendSms(target.name, body, { number: target.number, sendDirect: true });
      }
      toast.error(`پیامک SOS${includeLocation ? ' به همراه GPS' : ''} برای ${targets.length} مخاطب ارسال شد.`);
    } else {
      toast('ارسال SOS فقط روی نسخه اندروید فعال است.');
    }
  };

  const startHold = () => {
    setHolding(true);
    holdTimerRef.current = window.setTimeout(() => {
      void triggerSosNow();
    }, 1200);
  };

  const cancelHold = () => {
    setHolding(false);
    if (holdTimerRef.current !== null) {
      window.clearTimeout(holdTimerRef.current);
      holdTimerRef.current = null;
    }
  };

  return (
    <div className="nova-page-shell nova-pan-y">
      <Glass
        variant="regular"
        tint="#EF4444"
        style={{
          borderRadius: 24,
          padding: 20,
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          gap: 12,
          textAlign: 'center',
        }}
      >
        <ShieldAlert size={36} strokeWidth={1.5} color="#EF4444" />
        <h2 style={{ fontSize: '1.05rem', fontWeight: 800 }}>پروتکل اضطراری فوری (SOS)</h2>
        <p style={{ fontSize: '0.82rem', color: 'var(--text-secondary)' }}>
          برای ارسال پیامک اضطراری{includeLocation ? ' + موقعیت GPS' : ''} و برقراری تماس فوری، دکمه زیر را ۱.۲ ثانیه نگه دار.
        </p>

        <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', justifyContent: 'center' }}>
          <Button
            variant="filled"
            destructive
            size="lg"
            onPointerDown={startHold}
            onPointerUp={cancelHold}
            onPointerLeave={cancelHold}
          >
            {holding ? 'نگه دار...' : 'نگه‌داشتن برای ارسال SOS'}
          </Button>
          <Button
            variant="glass"
            size="lg"
            icon={<Phone size={16} strokeWidth={1.5} />}
            onClick={() => void executeSosCallTool().then((r) => toast(r.reply))}
          >
            تماس فوری
          </Button>
        </div>
      </Glass>

      <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 12 }}>
        <span style={{ fontWeight: 800, fontSize: '0.94rem' }}>مخاطب اضطراری اصلی</span>
        <Input size="lg" placeholder="نام مخاطب (مثلاً پدر)" value={name} onValueChange={setName} />
        <Input size="lg" placeholder="شماره تلفن (مثلاً 0912...)" value={number} onValueChange={setNumber} />

        <span style={{ fontWeight: 800, fontSize: '0.94rem', marginTop: 4 }}>متن پیامک اضطراری</span>
        <textarea
          className="nova-glass-textarea"
          rows={3}
          value={sosMessage}
          onChange={(e) => setSosMessage(e.target.value)}
        />

        <div className="setting-row" style={{ padding: '6px 0' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <MapPin size={16} strokeWidth={1.5} color="var(--accent-primary)" />
            <span style={{ fontSize: '0.86rem', fontWeight: 600 }}>پیوست خودکار لینک موقعیت GPS</span>
          </div>
          <div className="setting-row-switch">
            <Switch aria-label="پیوست موقعیت GPS" checked={includeLocation} onCheckedChange={handleToggleLocation} />
          </div>
        </div>

        <Button variant="filled" size="lg" onClick={saveConfig}>
          ذخیره تنظیمات اضطراری
        </Button>
      </Glass>
    </div>
  );
}

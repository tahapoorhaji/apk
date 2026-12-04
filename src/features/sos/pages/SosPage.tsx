import { useRef, useState } from 'react';
import { Button, Glass, Input, Switch } from 'glisse';
import { MapPin, Phone, ShieldAlert } from 'lucide-react';
import { toast } from 'sonner';
import { getUserSettings, updateUserSettings } from '../../../platform/settings/userSettings';
import { executeSosAlertTool, executeSosCallTool } from '../../../platform/mcp/novaMcpRegistry';

export function SosPage() {
  const initial = getUserSettings();
  const [name, setName] = useState(initial.emergencyPrimary?.name || '');
  const [number, setNumber] = useState(initial.emergencyPrimary?.number || '');
  const [sosMessage, setSosMessage] = useState(initial.sosMessage);
  const [includeLocation, setIncludeLocation] = useState(true);
  const [holding, setHolding] = useState(false);
  const holdTimerRef = useRef<number | null>(null);

  const saveConfig = () => {
    const cleanNum = number.trim();
    const cleanName = name.trim() || 'مخاطب اضطراری';
    const primary = cleanNum ? { name: cleanName, number: cleanNum } : null;
    const currentList = getUserSettings().emergencyContacts;
    const nextList = primary && !currentList.some((c) => c.number === primary.number)
      ? [primary, ...currentList]
      : currentList;

    updateUserSettings({
      emergencyPrimary: primary,
      emergencyContacts: nextList,
      sosMessage: sosMessage.trim() || 'وضعیت اضطراری! لطفاً فوری با من تماس بگیرید.',
    });
    toast.success('تنظیمات پروتکل اضطراری ذخیره شد.');
  };

  const triggerSosNow = async () => {
    setHolding(false);
    const res = await executeSosAlertTool();
    toast.error(res.reply);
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
    <div style={{ maxWidth: 640, margin: '0 auto', padding: '10px 14px 32px', display: 'flex', flexDirection: 'column', gap: 14 }}>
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
          برای ارسال پیامک اضطراری + موقعیت GPS و برقراری تماس فوری، دکمه زیر را ۱.۲ ثانیه نگه دار.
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
          rows={3}
          value={sosMessage}
          onChange={(e) => setSosMessage(e.target.value)}
          style={{
            width: '100%',
            padding: 12,
            borderRadius: 16,
            background: 'var(--surface-2)',
            border: '1px solid var(--border-subtle)',
            fontSize: '0.88rem',
          }}
        />

        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '6px 0' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <MapPin size={16} strokeWidth={1.5} color="var(--accent-primary)" />
            <span style={{ fontSize: '0.86rem', fontWeight: 600 }}>پیوست خودکار لینک موقعیت GPS</span>
          </div>
          <Switch aria-label="پیوست موقعیت GPS" checked={includeLocation} onCheckedChange={setIncludeLocation} />
        </div>

        <Button variant="filled" size="lg" onClick={saveConfig}>
          ذخیره تنظیمات اضطراری
        </Button>
      </Glass>
    </div>
  );
}

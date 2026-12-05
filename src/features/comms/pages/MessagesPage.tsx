import { useEffect, useMemo, useState } from 'react';
import { Button, Glass, Input } from 'glisse';
import { Send } from 'lucide-react';
import { toast } from 'sonner';
import { novaNative, type DiscoveredMessenger, type SocialAppType } from '../../../platform/android/novaNative';
import { useNovaStore } from '../../../app/store';
import { NovaSegmentedControl } from '../../../design-system/components/NovaSegmentedControl';
import { NovaMenuSelect } from '../../../design-system/components/NovaMenuSelect';

const FALLBACK_MESSENGERS: Array<{ value: SocialAppType; label: string }> = [
  { value: 'telegram', label: 'تلگرام' },
  { value: 'whatsapp', label: 'واتساپ' },
  { value: 'eitaa', label: 'ایتا' },
  { value: 'bale', label: 'بله' },
  { value: 'soroush', label: 'سروش‌پلاس' },
  { value: 'rubika', label: 'روبیکا' },
  { value: 'shad', label: 'شاد' },
  { value: 'gap', label: 'گپ' },
  { value: 'igap', label: 'آی‌گپ' },
  { value: 'instagram', label: 'اینستاگرام' },
];

export function MessagesPage() {
  const { draftMessageRecipient, setDraftMessageRecipient } = useNovaStore();
  const [channel, setChannel] = useState<'sms' | 'app'>('sms');
  const [discovered, setDiscovered] = useState<DiscoveredMessenger[]>([]);
  const [app, setApp] = useState<SocialAppType>('telegram');
  const [recipient, setRecipient] = useState('');
  const [body, setBody] = useState('');
  const [sending, setSending] = useState(false);

  useEffect(() => {
    if (draftMessageRecipient) {
      setRecipient(draftMessageRecipient.number || draftMessageRecipient.name || '');
      setDraftMessageRecipient(null);
    }
  }, [draftMessageRecipient, setDraftMessageRecipient]);

  useEffect(() => {
    if (!novaNative.isAvailable()) return;
    void novaNative.discoverDeviceCapabilities().then((caps) => {
      if (caps.messengers && caps.messengers.length > 0) {
        setDiscovered(caps.messengers);
        setApp(caps.messengers[0].id as SocialAppType);
      }
    });
  }, []);

  const messengerOptions = useMemo(() => {
    if (discovered.length > 0) {
      return discovered.map((m) => ({ value: m.id, label: m.label }));
    }
    return FALLBACK_MESSENGERS;
  }, [discovered]);

  const handleSend = async () => {
    if (!body.trim()) {
      toast.error('متن پیام را وارد کن.');
      return;
    }
    setSending(true);
    try {
      if (channel === 'sms') {
        if (!recipient.trim()) {
          toast.error('شماره یا نام مخاطب را وارد کن.');
          return;
        }
        if (novaNative.isAvailable()) {
          const isNum = /^\+?\d[\d\s-]{5,}$/.test(recipient.trim());
          const res = await novaNative.sendSms(recipient.trim(), body.trim(), {
            number: isNum ? recipient.trim() : undefined,
            sendDirect: true,
          });
          toast.success(res.sentDirect ? 'پیامک مستقیم ارسال شد.' : 'اپ پیامک با متن آماده باز شد.');
          if (res.sentDirect) setBody('');
        } else {
          window.location.href = `sms:${recipient.trim()}?body=${encodeURIComponent(body.trim())}`;
        }
      } else {
        if (novaNative.isAvailable()) {
          await novaNative.sendAppMessage(app, recipient.trim(), body.trim());
          toast.success(`پیام در ${messengerOptions.find((m) => m.value === app)?.label ?? app} آماده شد.`);
        } else {
          toast('ارسال پیام از طریق پیام‌رسان‌ها فقط در نسخه اندروید فعال است.');
        }
      }
    } finally {
      setSending(false);
    }
  };

  return (
    <div className="nova-page-shell nova-pan-y">
      <NovaSegmentedControl
        aria-label="کانال ارسال پیام"
        size="lg"
        value={channel}
        onValueChange={(v) => setChannel(v as 'sms' | 'app')}
        items={[
          { value: 'sms', label: 'پیامک' },
          { value: 'app', label: 'پیام‌رسان' },
        ]}
      />

      <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 12 }}>
        {channel === 'app' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
            <span style={{ fontSize: '0.82rem', fontWeight: 700, color: 'var(--text-secondary)' }}>
              {discovered.length > 0 ? `پیام‌رسان‌های نصب‌شده (${discovered.length})` : 'انتخاب پیام‌رسان'}
            </span>
            <NovaMenuSelect
              aria-label="انتخاب پیام‌رسان"
              value={app}
              onValueChange={(v) => setApp(v as SocialAppType)}
              items={messengerOptions}
            />
          </div>
        )}

        <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
          <span style={{ fontSize: '0.82rem', fontWeight: 700, color: 'var(--text-secondary)' }}>
            {channel === 'sms' ? 'گیرنده (نام مخاطب یا شماره)' : 'نام یا شماره گیرنده (اختیاری)'}
          </span>
          <Input
            size="lg"
            placeholder={channel === 'sms' ? 'مثلاً 0912... یا علی' : 'مثلاً 0912...'}
            value={recipient}
            onValueChange={setRecipient}
          />
        </div>

        <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
          <span style={{ fontSize: '0.82rem', fontWeight: 700, color: 'var(--text-secondary)' }}>متن پیام</span>
          <textarea
            className="nova-glass-textarea"
            rows={4}
            placeholder="پیامت رو اینجا بنویس..."
            value={body}
            onChange={(e) => setBody(e.target.value)}
          />
        </div>

        <Button
          variant="filled"
          size="lg"
          loading={sending}
          icon={<Send size={16} strokeWidth={1.5} className="rtl-mirror" />}
          onClick={() => void handleSend()}
        >
          ارسال پیام
        </Button>
      </Glass>
    </div>
  );
}

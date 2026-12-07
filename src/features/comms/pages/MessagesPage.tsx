import { useEffect, useMemo, useRef, useState } from 'react';
import { Button, Glass } from 'glisse';
import { Mic, X } from 'lucide-react';
import { LivingSendIcon } from '../../../design-system/icons/LivingIcons';
import { toast } from 'sonner';
import {
  novaNative,
  type ContactEntry,
  type DiscoveredMessenger,
  type SocialAppType,
} from '../../../platform/android/novaNative';
import { useNovaStore } from '../../../app/store';
import { SquircleCard } from '../../../design-system/components/SquircleCard';
import { voiceSessionManager } from '../../../platform/speech/voiceSessionManager';
import { soundEngine } from '../../../platform/audio/soundEngine';

const FALLBACK_MESSENGERS: Array<{ id: string; label: string }> = [
  { id: 'telegram', label: 'تلگرام' },
  { id: 'whatsapp', label: 'واتساپ' },
  { id: 'eitaa', label: 'ایتا' },
  { id: 'bale', label: 'بله' },
  { id: 'rubika', label: 'روبیکا' },
  { id: 'instagram', label: 'اینستاگرام' },
];

const QUICK_REPLIES = [
  'الان می‌رسم',
  'در حال رانندگی هستم، بعداً تماس می‌گیرم',
  'باشه، حتماً',
  'لطفاً لوکیشن بفرست',
];

interface SentMessageEntry {
  id: string;
  recipient: string;
  channelLabel: string;
  body: string;
  sentAt: number;
}

const SENT_MESSAGES_KEY = 'nova_sent_messages_v1';
const LOCAL_CONTACTS_KEY = 'nova_local_contacts_v1';

function loadLocalContacts(): ContactEntry[] {
  try {
    const raw = window.localStorage.getItem(LOCAL_CONTACTS_KEY);
    return raw ? (JSON.parse(raw) as ContactEntry[]) : [];
  } catch {
    return [];
  }
}

function loadSentMessages(): SentMessageEntry[] {
  try {
    const raw = window.localStorage.getItem(SENT_MESSAGES_KEY);
    return raw ? (JSON.parse(raw) as SentMessageEntry[]) : [];
  } catch {
    return [];
  }
}

function saveSentMessage(entry: SentMessageEntry): SentMessageEntry[] {
  const next = [entry, ...loadSentMessages()].slice(0, 24);
  try {
    window.localStorage.setItem(SENT_MESSAGES_KEY, JSON.stringify(next));
  } catch {
    // Ignore
  }
  return next;
}

export function MessagesPage() {
  const { draftMessageRecipient, setDraftMessageRecipient } = useNovaStore();
  const [channel, setChannel] = useState<string>('sms');
  const [discovered, setDiscovered] = useState<DiscoveredMessenger[]>([]);
  const [contacts, setContacts] = useState<ContactEntry[]>(() => loadLocalContacts());
  const [recipients, setRecipients] = useState<Array<{ name: string; number: string }>>([]);
  const [recipientInput, setRecipientInput] = useState('');
  const [debouncedQuery, setDebouncedQuery] = useState('');
  const [body, setBody] = useState('');
  const [sending, setSending] = useState(false);
  const [isDictating, setIsDictating] = useState(false);
  const [keyboardOffset, setKeyboardOffset] = useState(0);
  const [history, setHistory] = useState<SentMessageEntry[]>(() => loadSentMessages());
  const textareaRef = useRef<HTMLTextAreaElement | null>(null);

  useEffect(() => {
    if (draftMessageRecipient) {
      const label = draftMessageRecipient.name || draftMessageRecipient.number;
      setRecipients([{ name: label, number: draftMessageRecipient.number || label }]);
      setDraftMessageRecipient(null);
    }
  }, [draftMessageRecipient, setDraftMessageRecipient]);

  useEffect(() => {
    if (!novaNative.isAvailable()) return;
    void novaNative.discoverDeviceCapabilities().then((caps) => {
      if (caps.messengers?.length) setDiscovered(caps.messengers);
    });
    void novaNative.getContacts().then(setContacts);
  }, []);

  useEffect(() => {
    const t = window.setTimeout(() => setDebouncedQuery(recipientInput.trim().toLowerCase()), 150);
    return () => window.clearTimeout(t);
  }, [recipientInput]);

  useEffect(() => {
    const vv = window.visualViewport;
    if (!vv) return;
    const update = () => {
      const off = Math.max(0, Math.round(window.innerHeight - vv.height - vv.offsetTop));
      setKeyboardOffset(off > 80 ? off : 0);
    };
    vv.addEventListener('resize', update);
    vv.addEventListener('scroll', update);
    return () => {
      vv.removeEventListener('resize', update);
      vv.removeEventListener('scroll', update);
    };
  }, []);

  const channels = useMemo(() => {
    const apps =
      discovered.length > 0
        ? discovered.map((m) => ({ id: m.id, label: m.label }))
        : FALLBACK_MESSENGERS;
    return [{ id: 'sms', label: 'پیامک' }, ...apps];
  }, [discovered]);

  const suggestions = useMemo(() => {
    if (!debouncedQuery) return [];
    return contacts
      .filter(
        (c) =>
          c.name.toLowerCase().includes(debouncedQuery) || c.number.includes(debouncedQuery)
      )
      .slice(0, 4);
  }, [contacts, debouncedQuery]);

  const addRecipientChip = (name: string, number: string) => {
    setRecipients((prev) =>
      prev.some((r) => r.number === number) ? prev : [...prev, { name, number }]
    );
    setRecipientInput('');
  };

  const activeTarget = recipients[0]?.number || recipientInput.trim();
  const activeChannelLabel = channels.find((c) => c.id === channel)?.label ?? channel;

  const toggleDictation = () => {
    if (isDictating) {
      voiceSessionManager.stop('CHAT_INLINE');
      setIsDictating(false);
      return;
    }
    soundEngine.tap();
    setIsDictating(true);
    voiceSessionManager.start('CHAT_INLINE', {
      onInterim: (txt) => setBody(txt),
      onFinal: (txt) => {
        setIsDictating(false);
        if (txt.trim()) setBody(txt.trim());
      },
      onError: (msg) => {
        setIsDictating(false);
        if (msg) toast.error(msg);
      },
      onEnd: () => setIsDictating(false),
    });
  };

  const handleSend = async () => {
    if (!body.trim()) {
      toast.error('متن پیام را وارد کن.');
      return;
    }
    if (!activeTarget) {
      toast.error('گیرنده را انتخاب یا شماره را وارد کن.');
      return;
    }

    setSending(true);
    try {
      const targets =
        recipients.length > 0 ? recipients : [{ name: activeTarget, number: activeTarget }];

      for (const target of targets) {
        if (channel === 'sms') {
          if (novaNative.isAvailable()) {
            const isNum = /^\+?\d[\d\s-]{5,}$/.test(target.number);
            await novaNative.sendSms(target.number, body.trim(), {
              number: isNum ? target.number : undefined,
              sendDirect: true,
            });
          } else {
            window.location.href = `sms:${target.number}?body=${encodeURIComponent(body.trim())}`;
          }
        } else if (novaNative.isAvailable()) {
          await novaNative.sendAppMessage(channel as SocialAppType, target.number, body.trim());
        }
      }

      setHistory(
        saveSentMessage({
          id: `${Date.now()}`,
          recipient: targets.map((t) => t.name).join('، '),
          channelLabel: activeChannelLabel,
          body: body.trim(),
          sentAt: Date.now(),
        })
      );
      toast.success(`پیام از طریق ${activeChannelLabel} آماده/ارسال شد.`);
      setBody('');
      if (textareaRef.current) textareaRef.current.style.height = 'auto';
    } finally {
      setSending(false);
    }
  };

  return (
    <div
      className="nova-page-shell nova-pan-y"
      style={{
        display: 'flex',
        flexDirection: 'column',
        gap: 12,
        paddingBottom: 148,
        width: '100%',
        maxWidth: '100%',
        minWidth: 0,
        overflowX: 'hidden',
        boxSizing: 'border-box',
      }}
    >
      {/* نوار گیرنده با چیپ‌های توکنی */}
      <Glass variant="regular" style={{ borderRadius: 22, padding: 12, display: 'flex', flexDirection: 'column', gap: 8, width: '100%', maxWidth: '100%', boxSizing: 'border-box', minWidth: 0 }}>
        <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 6, minWidth: 0, width: '100%' }}>
          <span style={{ fontSize: '0.78rem', color: 'var(--text-muted)', flexShrink: 0 }}>به:</span>
          {recipients.map((r) => (
            <span
              key={r.number}
              style={{
                display: 'inline-flex',
                alignItems: 'center',
                gap: 4,
                padding: '4px 10px',
                borderRadius: 999,
                background: 'rgba(59, 130, 246, 0.22)',
                border: '1px solid rgba(59, 130, 246, 0.38)',
                fontSize: '0.76rem',
                fontWeight: 600,
                maxWidth: '100%',
                minWidth: 0,
                boxSizing: 'border-box',
              }}
            >
              <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap', minWidth: 0 }}>
                {r.name}
              </span>
              <button
                type="button"
                aria-label={`حذف ${r.name}`}
                onClick={() => setRecipients((prev) => prev.filter((x) => x.number !== r.number))}
                style={{ background: 'none', border: 'none', color: 'inherit', cursor: 'pointer', padding: 0, display: 'flex', flexShrink: 0 }}
              >
                <X size={13} />
              </button>
            </span>
          ))}
          <input
            value={recipientInput}
            onChange={(e) => setRecipientInput(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter' && recipientInput.trim()) {
                e.preventDefault();
                addRecipientChip(recipientInput.trim(), recipientInput.trim());
              }
            }}
            placeholder="نام مخاطب یا شماره..."
            style={{
              flex: 1,
              minWidth: 120,
              background: 'transparent',
              border: 'none',
              outline: 'none',
              color: 'inherit',
              fontSize: '0.86rem',
            }}
          />
        </div>

        {suggestions.length > 0 && (
          <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', minWidth: 0, width: '100%' }}>
            {suggestions.map((c) => (
              <Button
                key={`${c.name}-${c.number}`}
                variant="glass"
                size="sm"
                style={{ maxWidth: '100%' }}
                onClick={() => addRecipientChip(c.name, c.number)}
              >
                <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap', maxWidth: 210, display: 'inline-block' }}>
                  {c.name} ({c.number})
                </span>
              </Button>
            ))}
          </div>
        )}
      </Glass>

      {/* ریل افقی کانال‌های نصب‌شده */}
      <div
        data-qa-overflow-ok="true"
        style={{
          display: 'flex',
          gap: 8,
          overflowX: 'auto',
          paddingBottom: 4,
          WebkitOverflowScrolling: 'touch',
        }}
      >
        {channels.map((ch) => {
          const active = channel === ch.id;
          return (
            <Button
              key={ch.id}
              variant={active ? 'filled' : 'glass'}
              size="sm"
              onClick={() => setChannel(ch.id)}
              style={{ flexShrink: 0 }}
            >
              {ch.label}
            </Button>
          );
        })}
      </div>

      {/* پاسخ‌های سریع */}
      <div
        data-qa-overflow-ok="true"
        style={{ display: 'flex', gap: 6, overflowX: 'auto', paddingBottom: 2 }}
      >
        {QUICK_REPLIES.map((qr) => (
          <Button
            key={qr}
            variant="glass"
            size="sm"
            onClick={() => setBody(qr)}
            style={{ flexShrink: 0 }}
          >
            {qr}
          </Button>
        ))}
      </div>

      {/* تاریخچه ۲ ستونه پیام‌های ارسالی */}
      <div
        style={{
          display: 'grid',
          gridTemplateColumns: 'repeat(auto-fill, minmax(150px, 1fr))',
          gap: 10,
          width: '100%',
          minWidth: 0,
        }}
      >
        {history.map((item) => (
          <SquircleCard
            key={item.id}
            onClick={() => {
              setRecipients([{ name: item.recipient, number: item.recipient }]);
              setBody(item.body);
            }}
            style={{ padding: 12, display: 'flex', flexDirection: 'column', gap: 6, minWidth: 0, overflow: 'hidden' }}
          >
            <div style={{ display: 'grid', gridTemplateColumns: 'minmax(0, 1fr) auto', alignItems: 'center', gap: 6, fontSize: '0.72rem', minWidth: 0 }}>
              <span style={{ fontWeight: 700, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap', minWidth: 0 }}>
                {item.recipient}
              </span>
              <span style={{ color: 'var(--accent-primary)', whiteSpace: 'nowrap' }}>{item.channelLabel}</span>
            </div>
            <div style={{ fontSize: '0.78rem', color: 'var(--text-secondary)', lineHeight: 1.5, overflowWrap: 'anywhere', wordBreak: 'break-word' }}>
              {item.body}
            </div>
          </SquircleCard>
        ))}
      </div>

      {/* نوار نوشتن و ارسال چسبیده به پایین با همگام‌سازی کیبورد */}
      <div
        style={{
          position: 'fixed',
          left: 12,
          right: 12,
          bottom: keyboardOffset > 0 ? keyboardOffset + 8 : 82,
          zIndex: 40,
          maxWidth: 'calc(100vw - 24px)',
          boxSizing: 'border-box',
        }}
      >
        <Glass
          variant="regular"
          style={{
            borderRadius: 26,
            padding: '8px 10px',
            display: 'flex',
            alignItems: 'flex-end',
            gap: 8,
            width: '100%',
            maxWidth: '100%',
            boxSizing: 'border-box',
          }}
        >
          <Button
            type="button"
            variant={isDictating ? 'filled' : 'glass'}
            tint={isDictating ? '#EF4444' : undefined}
            size="md"
            className="nova-circle-action"
            icon={<Mic size={17} strokeWidth={1.5} />}
            aria-label={isDictating ? 'توقف دیکته صوتی' : 'دیکته صوتی پیام'}
            onClick={toggleDictation}
          />
          <textarea
            ref={textareaRef}
            rows={1}
            value={body}
            onChange={(e) => {
              setBody(e.target.value);
              e.target.style.height = 'auto';
              e.target.style.height = `${Math.min(110, e.target.scrollHeight)}px`;
            }}
            placeholder={`پیام در ${activeChannelLabel}...`}
            style={{
              flex: 1,
              minWidth: 0,
              background: 'transparent',
              border: 'none',
              outline: 'none',
              resize: 'none',
              color: 'inherit',
              fontSize: '0.9rem',
              lineHeight: 1.5,
              padding: '6px 4px',
              maxHeight: 110,
            }}
          />
          <Button
            type="button"
            variant="filled"
            size="md"
            className="nova-circle-action"
            disabled={sending}
            icon={<LivingSendIcon active={sending} size={16} />}
            aria-label="ارسال پیام"
            onClick={() => void handleSend()}
          />
        </Glass>
      </div>
    </div>
  );
}

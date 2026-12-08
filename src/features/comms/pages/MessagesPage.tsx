import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useVirtualizer } from '@tanstack/react-virtual';
import { toJalaali } from 'jalaali-js';
import { Button, Glass, Menu, SearchField, Sheet } from 'glisse';
import {
  ArrowRight,
  Copy,
  Mic,
  Phone,
  Plus,
  ShieldAlert,
  ShieldCheck,
  Smartphone,
  X,
} from 'lucide-react';
import { toast } from 'sonner';
import {
  novaNative,
  type ActiveSimInfo,
  type ContactEntry,
  type DiscoveredMessenger,
  type SmsMessageItem,
  type SmsPermissionState,
  type SmsThreadItem,
  type SocialAppType,
} from '../../../platform/android/novaNative';
import { useNovaStore } from '../../../app/store';
import { SquircleCard } from '../../../design-system/components/SquircleCard';
import { NovaSegmentedControl } from '../../../design-system/components/NovaSegmentedControl';
import { voiceSessionManager } from '../../../platform/speech/voiceSessionManager';
import { soundEngine } from '../../../platform/audio/soundEngine';
import { LivingSendIcon } from '../../../design-system/icons/LivingIcons';
import { sanitizeUntrustedText } from '../../../security/sanitize';

const JALALI_MONTHS = [
  'فروردین', 'اردیبهشت', 'خرداد', 'تیر', 'مرداد', 'شهریور',
  'مهر', 'آبان', 'آذر', 'دی', 'بهمن', 'اسفند',
];

const FALLBACK_MESSENGERS: Array<{ id: string; label: string }> = [
  { id: 'telegram', label: 'تلگرام' },
  { id: 'whatsapp', label: 'واتساپ' },
  { id: 'eitaa', label: 'ایتا' },
  { id: 'bale', label: 'بله' },
  { id: 'rubika', label: 'روبیکا' },
  { id: 'instagram', label: 'اینستاگرام' },
];

const LOCAL_CONTACTS_KEY = 'nova_local_contacts_v1';
const MOCK_THREADS_KEY = 'nova_mock_sms_threads_v1';
const MOCK_MESSAGES_KEY = 'nova_mock_sms_messages_v1';
const MOCK_SIMS_KEY = 'nova_mock_sims_v1';
const READ_THREADS_KEY = 'nova_sms_read_threads_v1';
const THREAD_SIM_KEY = 'nova_thread_sim_map_v1';

function loadLocalContacts(): ContactEntry[] {
  try {
    const raw = window.localStorage.getItem(LOCAL_CONTACTS_KEY);
    return raw ? (JSON.parse(raw) as ContactEntry[]) : [];
  } catch {
    return [];
  }
}

function loadMockThreads(): SmsThreadItem[] {
  try {
    const raw = window.localStorage.getItem(MOCK_THREADS_KEY);
    return raw ? (JSON.parse(raw) as SmsThreadItem[]) : [];
  } catch {
    return [];
  }
}

function loadMockMessages(threadId: string): SmsMessageItem[] {
  try {
    const raw = window.localStorage.getItem(MOCK_MESSAGES_KEY);
    if (!raw) return [];
    const map = JSON.parse(raw) as Record<string, SmsMessageItem[]>;
    return map[threadId] ?? [];
  } catch {
    return [];
  }
}

function loadMockSims(): ActiveSimInfo[] {
  try {
    const raw = window.localStorage.getItem(MOCK_SIMS_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as ActiveSimInfo[];
      if (parsed.length > 0) return parsed;
    }
  } catch {
    // Ignore
  }
  return [
    { subId: 1, subscriptionId: 1, slotIndex: 1, displayLabel: 'SIM 1', displayName: 'SIM 1', carrierName: 'همراه اول' },
  ];
}

function loadReadThreadIds(): Set<string> {
  try {
    const raw = window.localStorage.getItem(READ_THREADS_KEY);
    return raw ? new Set(JSON.parse(raw) as string[]) : new Set();
  } catch {
    return new Set();
  }
}

function markThreadReadLocal(threadId: string): Set<string> {
  const set = loadReadThreadIds();
  set.add(threadId);
  try {
    window.localStorage.setItem(READ_THREADS_KEY, JSON.stringify(Array.from(set)));
  } catch {
    // Ignore
  }
  return set;
}

function loadThreadSimMap(): Record<string, number> {
  try {
    const raw = window.localStorage.getItem(THREAD_SIM_KEY);
    return raw ? (JSON.parse(raw) as Record<string, number>) : {};
  } catch {
    return {};
  }
}

function saveThreadSimChoice(threadId: string, subId: number): void {
  const map = loadThreadSimMap();
  map[threadId] = subId;
  try {
    window.localStorage.setItem(THREAD_SIM_KEY, JSON.stringify(map));
  } catch {
    // Ignore
  }
}

function formatClockTime(ts: number): string {
  const d = new Date(ts);
  if (Number.isNaN(d.getTime())) return '';
  return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
}

function isSameDay(a: Date, b: Date): boolean {
  return (
    a.getFullYear() === b.getFullYear() &&
    a.getMonth() === b.getMonth() &&
    a.getDate() === b.getDate()
  );
}

function formatJalaliDateLabel(ts: number): string {
  const d = new Date(ts);
  const now = new Date();
  if (isSameDay(d, now)) return 'امروز';
  const yest = new Date(now);
  yest.setDate(now.getDate() - 1);
  if (isSameDay(d, yest)) return 'دیروز';
  const j = toJalaali(d);
  return `${j.jd} ${JALALI_MONTHS[j.jm - 1]} ${j.jy}`;
}

function formatThreadTimeLabel(ts: number): string {
  const d = new Date(ts);
  const now = new Date();
  if (isSameDay(d, now)) return formatClockTime(ts);
  const yest = new Date(now);
  yest.setDate(now.getDate() - 1);
  if (isSameDay(d, yest)) return 'دیروز';
  const j = toJalaali(d);
  return `${j.jd} ${JALALI_MONTHS[j.jm - 1]}`;
}

function extractOtpCode(body: string): string | null {
  if (!/(کد|رمز|تایید|تأیید|otp|code|verification|پویا)/i.test(body)) return null;
  const normalized = body
    .replace(/[۰-۹]/g, (d) => String('۰۱۲۳۴۵۶۷۸۹'.indexOf(d)))
    .replace(/[٠-٩]/g, (d) => String('٠١٢٣٤٥٦٧٨٩'.indexOf(d)));
  const m = normalized.match(/\b(\d{4,8})\b/);
  return m ? m[1] : null;
}

function isBankSms(snippetOrBody: string, address: string): boolean {
  return /(بانک|واریز|برداشت|مانده|موجودی|حساب|کارت|بلو|ملت|ملی|پاسارگاد|تجارت|صادرات|سپه|آینده|blubank|mellat)/i.test(
    `${snippetOrBody} ${address}`
  );
}

function isSuspiciousIranianPhishingSms(address: string, body: string): string | null {
  const cleanAddr = address.replace(/[\s-]/g, '');
  const isPersonalMobile = /^(?:\+?989|09)\d{9}$/.test(cleanAddr);
  const hasUrl = /(https?:\/\/|bit\.ly|tinyurl|b2n\.ir|yun\.ir|\.xyz|\.top|\.tk|adliran)/i.test(body);
  const hasBait = /(ثنا|ابلاغیه|قوه قضائیه|یارانه|سهام عدالت|مسدود|کارت بانکی|جریمه)/i.test(body);

  if (isPersonalMobile && (hasUrl || hasBait)) {
    return 'هشدار فیشینگ: ارسال پیامک قضایی/بانکی از شماره شخصی +989!';
  }
  if (hasUrl && /(bit\.ly|tinyurl|b2n\.ir|yun\.ir|\.xyz|\.top|\.tk)/i.test(body)) {
    return 'هشدار لینک کوتاه‌شده ناشناس';
  }
  return null;
}

export function MessagesPage() {
  const { draftMessageRecipient, setDraftMessageRecipient } = useNovaStore();
  const [tab, setTab] = useState<'ALL' | 'UNREAD' | 'BANK'>('ALL');
  const [search, setSearch] = useState('');
  const [composeOpen, setComposeOpen] = useState(false);

  const [permState, setPermState] = useState<SmsPermissionState>({
    readSms: !novaNative.isAvailable(),
    sendSms: !novaNative.isAvailable(),
    receiveSms: false,
    roleSms: false,
  });
  const [sims, setSims] = useState<ActiveSimInfo[]>(() => loadMockSims());
  const [selectedSimId, setSelectedSimId] = useState<number>(() => loadMockSims()[0]?.subId ?? 1);
  const [threads, setThreads] = useState<SmsThreadItem[]>(() => loadMockThreads());
  const [readIds, setReadIds] = useState<Set<string>>(() => loadReadThreadIds());
  const [activeThread, setActiveThread] = useState<SmsThreadItem | null>(null);
  const [threadMessages, setThreadMessages] = useState<SmsMessageItem[]>([]);
  const [chatInput, setChatInput] = useState('');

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

  const threadsScrollRef = useRef<HTMLDivElement | null>(null);
  const chatEndRef = useRef<HTMLDivElement | null>(null);
  const chatTextareaRef = useRef<HTMLTextAreaElement | null>(null);

  const loadNativeSms = useCallback(async () => {
    if (!novaNative.isAvailable()) return;
    const p = await novaNative.getSmsPermissionState();
    setPermState(p);
    const activeSims = await novaNative.getActiveSims();
    if (activeSims.length > 0) {
      setSims(activeSims);
      setSelectedSimId(activeSims[0].subId ?? activeSims[0].subscriptionId);
    }
    if (p.readSms) {
      const list = await novaNative.getSmsThreads(50, 0);
      setThreads(list);
    }
  }, []);

  useEffect(() => {
    if (draftMessageRecipient) {
      const label = draftMessageRecipient.name || draftMessageRecipient.number;
      setRecipients([{ name: label, number: draftMessageRecipient.number || label }]);
      setComposeOpen(true);
      setDraftMessageRecipient(null);
    }
  }, [draftMessageRecipient, setDraftMessageRecipient]);

  useEffect(() => {
    if (!novaNative.isAvailable()) return;
    void loadNativeSms();
    void novaNative.discoverDeviceCapabilities().then((caps) => {
      if (caps.messengers?.length) setDiscovered(caps.messengers);
    });
    void novaNative.getContacts().then(setContacts);

    const unsub = novaNative.addSmsReceivedListener((ev) => {
      toast.info(`پیامک جدید از ${ev.address}`);
      void loadNativeSms();
      if (activeThread && ev.address.includes(activeThread.address)) {
        setThreadMessages((prev) => [
          ...prev,
          {
            id: `rx-${ev.date}`,
            address: ev.address,
            body: ev.body,
            date: ev.date,
            type: 1,
            outgoing: false,
            subscriptionId: selectedSimId,
            channel: 'sms',
          },
        ]);
      }
    });
    return unsub;
  }, [loadNativeSms, activeThread, selectedSimId]);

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

  useEffect(() => {
    if (activeThread) {
      chatEndRef.current?.scrollIntoView({ behavior: 'smooth' });
    }
  }, [activeThread, threadMessages.length]);

  const openThread = async (t: SmsThreadItem) => {
    setActiveThread(t);
    setReadIds(markThreadReadLocal(t.threadId));
    const savedSim = loadThreadSimMap()[t.threadId];
    if (savedSim !== undefined) {
      setSelectedSimId(savedSim);
    } else if (t.subId !== undefined || t.subscriptionId !== undefined) {
      setSelectedSimId(t.subId ?? t.subscriptionId);
    }

    if (novaNative.isAvailable()) {
      const msgs = await novaNative.getThreadMessages(t.threadId, 0, 60);
      setThreadMessages([...msgs].sort((a, b) => a.date - b.date));
    } else {
      const msgs = loadMockMessages(t.threadId);
      setThreadMessages([...msgs].sort((a, b) => a.date - b.date));
    }
  };

  const filteredThreads = useMemo(() => {
    const q = search.trim().toLowerCase();
    return threads.filter((t) => {
      const isUnread = t.unread && !readIds.has(t.threadId);
      if (tab === 'UNREAD' && !isUnread) return false;
      if (tab === 'BANK' && !isBankSms(t.snippet, t.address)) return false;
      if (!q) return true;
      return (
        t.displayName.toLowerCase().includes(q) ||
        t.address.includes(q) ||
        t.snippet.toLowerCase().includes(q)
      );
    });
  }, [threads, tab, search, readIds]);

  const threadVirtualizer = useVirtualizer({
    count: filteredThreads.length,
    getScrollElement: () => threadsScrollRef.current,
    estimateSize: () => 86,
    overscan: 6,
  });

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
  const activeSimObj = sims.find((s) => (s.subId ?? s.subscriptionId) === selectedSimId) ?? sims[0];

  const toggleDictation = () => {
    if (isDictating) {
      voiceSessionManager.stop('CHAT_INLINE');
      setIsDictating(false);
      return;
    }
    soundEngine.tap();
    setIsDictating(true);
    voiceSessionManager.start('CHAT_INLINE', {
      onInterim: (txt) => (activeThread ? setChatInput(txt) : setBody(txt)),
      onFinal: (txt) => {
        setIsDictating(false);
        if (txt.trim()) {
          if (activeThread) setChatInput(txt.trim());
          else setBody(txt.trim());
        }
      },
      onError: (msg) => {
        setIsDictating(false);
        if (msg) toast.error(msg);
      },
      onEnd: () => setIsDictating(false),
    });
  };

  const handleSendInThread = async () => {
    if (!activeThread || !chatInput.trim()) return;
    const text = sanitizeUntrustedText(chatInput);
    if (!text) return;
    setSending(true);
    try {
      let appended: SmsMessageItem = {
        id: `local-${Date.now()}`,
        address: activeThread.address,
        body: text,
        date: Date.now(),
        type: 2,
        status: 0,
        outgoing: true,
        subId: selectedSimId,
        subscriptionId: selectedSimId,
        channel: activeThread.channel,
      };
      if (novaNative.isAvailable()) {
        const res = await novaNative.sendSmsWithSim(selectedSimId, activeThread.address, text);
        if (res.message) appended = res.message;
        toast.success(res.sentDirect ? 'پیامک ارسال شد.' : 'اپ پیامک آماده شد.');
      }
      setThreadMessages((prev) => [...prev, appended]);
      setChatInput('');
      if (chatTextareaRef.current) chatTextareaRef.current.style.height = 'auto';
    } finally {
      setSending(false);
    }
  };

  const handleComposeSend = async () => {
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
            await novaNative.sendSmsWithSim(selectedSimId, target.number, body.trim());
          } else {
            window.location.href = `sms:${target.number}?body=${encodeURIComponent(body.trim())}`;
          }
        } else if (novaNative.isAvailable()) {
          await novaNative.sendAppMessage(channel as SocialAppType, target.number, body.trim());
        }
      }
      toast.success(`پیام از طریق ${activeChannelLabel} ارسال/آماده شد.`);
      setBody('');
      setComposeOpen(false);
    } finally {
      setSending(false);
    }
  };

  // ================= CONVERSATION DETAIL VIEW (TRUE iMESSAGE) =================
  if (activeThread) {
    const ordered = [...threadMessages].sort((a, b) => a.date - b.date);

    return (
      <div
        className="nova-page-shell"
        data-qa="messages-thread-shell"
        style={{
          display: 'flex',
          flexDirection: 'column',
          gap: 8,
          height: 'calc(100dvh - 64px)',
          overflow: 'hidden',
          paddingBottom: 0,
          width: '100%',
          maxWidth: '100%',
          minWidth: 0,
          boxSizing: 'border-box',
        }}
      >
        {/* Permanently Pinned Conversation Header */}
        <Glass
          variant="regular"
          data-qa="messages-pinned-header"
          style={{
            flexShrink: 0,
            zIndex: 20,
            borderRadius: 22,
            padding: '10px 12px',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            gap: 10,
          }}
        >
          <Button
            variant="glass"
            size="sm"
            className="nova-circle-action"
            icon={<ArrowRight size={16} />}
            aria-label="بازگشت به پیام‌ها"
            onClick={() => setActiveThread(null)}
          />
          <div
            style={{
              width: 34,
              height: 34,
              borderRadius: '50%',
              background:
                activeThread.channel === 'nova'
                  ? 'rgba(10, 132, 255, 0.32)'
                  : 'rgba(16, 185, 129, 0.28)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              fontWeight: 800,
              fontSize: '0.84rem',
              flexShrink: 0,
            }}
          >
            {activeThread.displayName.slice(0, 1)}
          </div>
          <div style={{ flex: 1, minWidth: 0 }}>
            <div style={{ fontWeight: 800, fontSize: '0.9rem', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
              {sanitizeUntrustedText(activeThread.displayName)}
            </div>
            <div style={{ fontSize: '0.7rem', color: 'var(--text-muted)', direction: 'ltr', textAlign: 'right' }}>
              {activeThread.address}
            </div>
          </div>
          <Button
            variant="glass"
            size="sm"
            className="nova-circle-action"
            icon={<Phone size={15} />}
            aria-label="تماس سریع"
            onClick={() => {
              if (novaNative.isAvailable()) {
                void novaNative.callContact(activeThread.displayName, activeThread.address);
              } else {
                window.location.href = `tel:${activeThread.address}`;
              }
            }}
          />
        </Glass>

        {/* Chronological Message Stream with Date Pills & Burst Grouping */}
        <div
          className="nova-pan-y"
          data-qa="messages-scroll-stream"
          style={{
            flex: 1,
            minHeight: 0,
            overflowY: 'auto',
            overflowX: 'hidden',
            display: 'flex',
            flexDirection: 'column',
            minWidth: 0,
            paddingInline: 4,
            paddingBottom: 8,
            WebkitOverflowScrolling: 'touch',
          }}
        >
          {ordered.map((m, idx) => {
            const prev = idx > 0 ? ordered[idx - 1] : null;
            const next = idx < ordered.length - 1 ? ordered[idx + 1] : null;
            const isOut = m.type !== undefined ? m.type !== 1 : m.outgoing;
            const prevOut = prev ? (prev.type !== undefined ? prev.type !== 1 : prev.outgoing) : null;
            const nextOut = next ? (next.type !== undefined ? next.type !== 1 : next.outgoing) : null;

            const showDateHeader =
              !prev || !isSameDay(new Date(prev.date), new Date(m.date));
            const samePrevBurst =
              Boolean(prev) &&
              !showDateHeader &&
              prevOut === isOut &&
              Math.abs(m.date - (prev?.date ?? 0)) <= 180_000;
            const sameNextBurst =
              Boolean(next) &&
              isSameDay(new Date(m.date), new Date(next!.date)) &&
              nextOut === isOut &&
              Math.abs((next?.date ?? 0) - m.date) <= 180_000;

            const cleanBody = sanitizeUntrustedText(m.body);
            const phishingWarn = !isOut ? isSuspiciousIranianPhishingSms(m.address, cleanBody) : null;
            const otpCode = !isOut ? extractOtpCode(cleanBody) : null;
            const msgSim = sims.find((s) => (s.subId ?? s.subscriptionId) === (m.subId ?? m.subscriptionId));

            const bubbleBg = !isOut
              ? 'rgba(26, 31, 42, 0.90)'
              : m.channel === 'nova'
                ? 'rgba(10, 132, 255, 0.22)'
                : 'rgba(16, 185, 129, 0.22)';

            const bubbleBorder = !isOut
              ? '1px solid rgba(255, 255, 255, 0.08)'
              : m.channel === 'nova'
                ? '1px solid rgba(10, 132, 255, 0.36)'
                : '1px solid rgba(16, 185, 129, 0.36)';

            const bubbleRadius: Record<string, string | number> = {
              borderRadius: 18,
              borderEndEndRadius: !sameNextBurst && isOut ? 8 : 18,
              borderEndStartRadius: !sameNextBurst && !isOut ? 8 : 18,
            };

            const statusGlyph =
              m.type === 5 ? '!' : m.type === 4 ? '…' : m.status === 0 ? '✓✓' : '✓';

            return (
              <div key={m.id}>
                {showDateHeader && (
                  <div
                    data-qa="chat-date-pill"
                    style={{
                      display: 'flex',
                      justifyContent: 'center',
                      marginBlock: 10,
                    }}
                  >
                    <Glass
                      variant="regular"
                      style={{
                        borderRadius: 999,
                        padding: '3px 12px',
                        fontSize: '0.72rem',
                        fontWeight: 700,
                        color: 'var(--text-secondary)',
                      }}
                    >
                      {formatJalaliDateLabel(m.date)}
                    </Glass>
                  </div>
                )}

                <div
                  data-qa="chat-bubble"
                  style={{
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: isOut ? 'flex-start' : 'flex-end',
                    marginTop: samePrevBurst ? 3 : 10,
                    maxWidth: '100%',
                  }}
                >
                  <div
                    style={{
                      maxWidth: '84%',
                      ...bubbleRadius,
                      background: bubbleBg,
                      border: bubbleBorder,
                      boxShadow: 'inset 0 1px 0 rgba(255, 255, 255, 0.08)',
                      padding: '9px 13px',
                      display: 'flex',
                      flexDirection: 'column',
                      gap: 5,
                      minWidth: 0,
                    }}
                  >
                    <div style={{ fontSize: '0.86rem', lineHeight: 1.55, overflowWrap: 'anywhere', wordBreak: 'break-word' }}>
                      {cleanBody}
                    </div>

                    {phishingWarn && (
                      <div
                        style={{
                          display: 'inline-flex',
                          alignItems: 'center',
                          gap: 5,
                          padding: '4px 8px',
                          borderRadius: 10,
                          background: 'rgba(239, 68, 68, 0.22)',
                          border: '1px solid rgba(239, 68, 68, 0.45)',
                          color: '#FCA5A5',
                          fontSize: '0.72rem',
                          fontWeight: 700,
                        }}
                      >
                        <ShieldAlert size={14} style={{ flexShrink: 0 }} />
                        <span>{phishingWarn}</span>
                      </div>
                    )}

                    <div
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'flex-end',
                        gap: 6,
                        fontSize: '11px',
                        color: 'rgba(255,255,255,0.68)',
                      }}
                    >
                      {msgSim && sims.length > 1 && (
                        <span style={{ opacity: 0.78 }}>{msgSim.displayLabel}</span>
                      )}
                      <span dir="ltr" data-qa="bubble-time">
                        {formatClockTime(m.date)}
                      </span>
                      {isOut && (
                        <span style={{ color: m.type === 5 ? '#FCA5A5' : '#A7F3D0', fontWeight: 700 }}>
                          {statusGlyph}
                        </span>
                      )}
                    </div>
                  </div>

                  {otpCode && (
                    <div style={{ marginTop: 4 }}>
                      <Button
                        variant="glass"
                        size="sm"
                        style={{ paddingInline: 14, minWidth: 144 }}
                        icon={<Copy size={13} />}
                        onClick={async () => {
                          try {
                            await navigator.clipboard.writeText(otpCode);
                            toast.success(`کد ${otpCode} کپی شد`);
                          } catch {
                            toast.info(`کد: ${otpCode}`);
                          }
                        }}
                      >
                        کپی کد {otpCode}
                      </Button>
                    </div>
                  )}
                </div>
              </div>
            );
          })}
          <div ref={chatEndRef} />
        </div>

        {/* Dual-SIM Composer Dock (Flex-pinned, no QUICK_REPLIES rail) */}
        <div
          data-qa="messages-composer-dock"
          style={{
            flexShrink: 0,
            paddingTop: 4,
            paddingBottom: keyboardOffset > 0 ? keyboardOffset + 6 : 10,
            zIndex: 40,
            width: '100%',
            boxSizing: 'border-box',
          }}
        >
          <Glass
            variant="regular"
            style={{
              borderRadius: 26,
              padding: '7px 10px',
              display: 'flex',
              alignItems: 'flex-end',
              gap: 8,
              width: '100%',
              boxSizing: 'border-box',
            }}
          >
            <div className="nova-stack-owner" style={{ flexShrink: 0 }}>
              <Menu
                aria-label="انتخاب سیم‌کارت"
                align="start"
                icon={
                  <span style={{ fontSize: '0.72rem', fontWeight: 800, paddingInline: 4, whiteSpace: 'nowrap' }}>
                    {activeSimObj?.displayLabel || 'SIM 1'}
                  </span>
                }
                items={sims.map((s) => {
                  const id = s.subId ?? s.subscriptionId;
                  return {
                    label: `${s.displayLabel}${s.carrierName ? ` · ${s.carrierName}` : ''}`,
                    onSelect: () => {
                      setSelectedSimId(id);
                      saveThreadSimChoice(activeThread.threadId, id);
                    },
                  };
                })}
              />
            </div>

            <Button
              type="button"
              variant={isDictating ? 'filled' : 'glass'}
              tint={isDictating ? '#EF4444' : undefined}
              size="md"
              className="nova-circle-action"
              icon={<Mic size={17} strokeWidth={1.5} />}
              aria-label="دیکته صوتی"
              onClick={toggleDictation}
            />

            <textarea
              ref={chatTextareaRef}
              rows={1}
              value={chatInput}
              onChange={(e) => {
                setChatInput(e.target.value);
                e.target.style.height = 'auto';
                e.target.style.height = `${Math.min(96, e.target.scrollHeight)}px`;
              }}
              placeholder="پیامک..."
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
                padding: '6px 2px',
                maxHeight: 96,
              }}
            />

            <Button
              type="button"
              variant="filled"
              tint="#10B981"
              size="md"
              className="nova-circle-action"
              disabled={sending}
              icon={<LivingSendIcon active={sending} size={16} />}
              aria-label="ارسال پاسخ"
              onClick={() => void handleSendInThread()}
            />
          </Glass>
        </div>
      </div>
    );
  }

  // ================= THREAD LIST VIEW =================
  return (
    <div
      className="nova-page-shell nova-pan-y"
      style={{
        display: 'flex',
        flexDirection: 'column',
        gap: 12,
        paddingBottom: 24,
        width: '100%',
        maxWidth: '100%',
        minWidth: 0,
        overflowX: 'hidden',
        boxSizing: 'border-box',
      }}
    >
      <div style={{ display: 'flex', alignItems: 'center', gap: 8, width: '100%', minWidth: 0 }}>
        <div style={{ flex: 1, minWidth: 0 }}>
          <NovaSegmentedControl
            aria-label="بخش‌های پیام"
            items={[
              { value: 'ALL', label: 'همه' },
              { value: 'UNREAD', label: 'خوانده‌نشده' },
              { value: 'BANK', label: 'بانکی' },
            ]}
            value={tab}
            onValueChange={(v) => setTab(v as 'ALL' | 'UNREAD' | 'BANK')}
          />
        </div>
        <Button
          variant="filled"
          size="md"
          className="nova-circle-action"
          icon={<Plus size={18} strokeWidth={1.75} />}
          aria-label="پیام جدید"
          onClick={() => setComposeOpen(true)}
        />
      </div>

      <SearchField
        aria-label="جستجو در پیام‌ها"
        placeholder="جستجو در گفتگوها..."
        value={search}
        onValueChange={setSearch}
      />

      {novaNative.isAvailable() && !permState.readSms && (
        <SquircleCard style={{ padding: 14, display: 'flex', flexDirection: 'column', gap: 10 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <Smartphone size={18} color="var(--luxury-gold)" />
            <span style={{ fontWeight: 800, fontSize: '0.9rem' }}>فعال‌سازی خواندن پیامک‌های اندروید</span>
          </div>
          <div style={{ fontSize: '0.78rem', color: 'var(--text-secondary)', lineHeight: 1.55 }}>
            در اندروید ۱۳ تا ۱۵، پس از نصب مستقیم APK مسیر زیر را فعال کنید:
            <br />
            تنظیمات ← برنامه‌ها ← NOVA ← منوی سه‌نقطه بالا ← Allow restricted settings
          </div>
          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
            <Button
              variant="filled"
              size="sm"
              onClick={() => void novaNative.requestSmsPermissions().then(setPermState)}
            >
              درخواست مجوز پیامک
            </Button>
            <Button
              variant="glass"
              size="sm"
              onClick={() => void novaNative.openSystemPanel('settings')}
            >
              باز کردن تنظیمات
            </Button>
          </div>
        </SquircleCard>
      )}

      <div
        ref={threadsScrollRef}
        style={{
          height: 'calc(100dvh - 255px)',
          minHeight: 280,
          overflowY: 'auto',
          position: 'relative',
        }}
      >
        {filteredThreads.length === 0 ? (
          <Glass variant="regular" style={{ borderRadius: 22, padding: 20, textAlign: 'center', color: 'var(--text-secondary)' }}>
            گفتگویی یافت نشد. با دکمه + پیام جدید بساز.
          </Glass>
        ) : (
          <div style={{ height: `${threadVirtualizer.getTotalSize()}px`, position: 'relative', width: '100%' }}>
            {threadVirtualizer.getVirtualItems().map((vRow) => {
              const t = filteredThreads[vRow.index];
              if (!t) return null;
              const isUnread = t.unread && !readIds.has(t.threadId);
              const suspicious = isSuspiciousIranianPhishingSms(t.address, t.snippet);
              const threadSim = sims.find((s) => (s.subId ?? s.subscriptionId) === (t.subId ?? t.subscriptionId));

              return (
                <div
                  key={t.threadId}
                  ref={threadVirtualizer.measureElement}
                  data-index={vRow.index}
                  data-qa="sms-thread-row"
                  style={{
                    position: 'absolute',
                    top: 0,
                    left: 0,
                    right: 0,
                    height: 86,
                    paddingBottom: 8,
                    boxSizing: 'border-box',
                    transform: `translateY(${vRow.start}px)`,
                  }}
                >
                  <SquircleCard
                    onClick={() => void openThread(t)}
                    style={{ height: 78, boxSizing: 'border-box', padding: '0 14px', overflow: 'hidden' }}
                  >
                    <div
                      style={{
                        height: '100%',
                        width: '100%',
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        gap: 10,
                      }}
                    >
                      <div
                        style={{
                          width: 42,
                          height: 42,
                          borderRadius: '50%',
                          background:
                            t.channel === 'nova'
                              ? 'rgba(10, 132, 255, 0.28)'
                              : 'rgba(16, 185, 129, 0.26)',
                          display: 'flex',
                          alignItems: 'center',
                          justifyContent: 'center',
                          fontWeight: 800,
                          flex: '0 0 auto',
                        }}
                      >
                        {t.displayName.slice(0, 1)}
                      </div>

                      <div style={{ flex: 1, minWidth: 0 }}>
                        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 6 }}>
                          <div style={{ display: 'flex', alignItems: 'center', gap: 5, minWidth: 0 }}>
                            <span
                              dir={/^[+\d]/.test(t.displayName) ? 'ltr' : 'rtl'}
                              style={{
                                fontWeight: isUnread ? 800 : 700,
                                fontSize: '0.88rem',
                                overflow: 'hidden',
                                textOverflow: 'ellipsis',
                                whiteSpace: 'nowrap',
                              }}
                            >
                              {sanitizeUntrustedText(t.displayName)}
                            </span>
                            {suspicious ? (
                              <ShieldAlert size={13} color="#EF4444" style={{ flexShrink: 0 }} />
                            ) : (
                              <ShieldCheck size={12} color="#10B981" style={{ flexShrink: 0, opacity: 0.7 }} />
                            )}
                          </div>
                          <span style={{ fontSize: '0.7rem', color: 'var(--text-muted)', flexShrink: 0 }}>
                            {formatThreadTimeLabel(t.date)}
                          </span>
                        </div>

                        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 6, marginTop: 2 }}>
                          <span
                            style={{
                              fontSize: '0.76rem',
                              color: isUnread ? 'var(--text-primary)' : 'var(--text-muted)',
                              overflow: 'hidden',
                              textOverflow: 'ellipsis',
                              whiteSpace: 'nowrap',
                              minWidth: 0,
                            }}
                          >
                            {sanitizeUntrustedText(t.snippet)}
                          </span>
                          <div style={{ display: 'flex', alignItems: 'center', gap: 4, flexShrink: 0 }}>
                            {sims.length > 1 && threadSim && (
                              <span style={{ fontSize: '0.64rem', color: 'var(--text-muted)' }}>
                                {threadSim.displayLabel}
                              </span>
                            )}
                            {isUnread && (
                              <span
                                style={{
                                  minWidth: 16,
                                  height: 16,
                                  paddingInline: 4,
                                  borderRadius: 999,
                                  background: '#10B981',
                                  color: '#052e16',
                                  fontSize: '0.66rem',
                                  fontWeight: 800,
                                  display: 'inline-flex',
                                  alignItems: 'center',
                                  justifyContent: 'center',
                                }}
                              >
                                {t.unreadCount && t.unreadCount > 1 ? t.unreadCount : ''}
                              </span>
                            )}
                          </div>
                        </div>
                      </div>
                    </div>
                  </SquircleCard>
                </div>
              );
            })}
          </div>
        )}
      </div>

      {/* New Message / Quick Messenger Sheet */}
      <Sheet open={composeOpen} onOpenChange={setComposeOpen} title="پیام جدید">
        <div data-qa="overlay" style={{ display: 'flex', flexDirection: 'column', gap: 12, padding: '6px 4px 18px' }}>
          <Glass variant="regular" style={{ borderRadius: 18, padding: 10, display: 'flex', flexDirection: 'column', gap: 8 }}>
            <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 6 }}>
              <span style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>به:</span>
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
                  }}
                >
                  <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{r.name}</span>
                  <button
                    type="button"
                    aria-label={`حذف ${r.name}`}
                    onClick={() => setRecipients((prev) => prev.filter((x) => x.number !== r.number))}
                    style={{ background: 'none', border: 'none', color: 'inherit', cursor: 'pointer', padding: 0, display: 'flex' }}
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
              <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                {suggestions.map((c) => (
                  <Button key={`${c.name}-${c.number}`} variant="glass" size="sm" onClick={() => addRecipientChip(c.name, c.number)}>
                    {c.name}
                  </Button>
                ))}
              </div>
            )}
          </Glass>

          <div data-qa-overflow-ok="true" className="nova-scroll-fade" style={{ display: 'flex', gap: 8 }}>
            {channels.map((ch) => (
              <Button
                key={ch.id}
                variant={channel === ch.id ? 'filled' : 'glass'}
                size="sm"
                onClick={() => setChannel(ch.id)}
              >
                {ch.label}
              </Button>
            ))}
          </div>

          <textarea
            rows={3}
            value={body}
            onChange={(e) => setBody(e.target.value)}
            placeholder={`متن پیام در ${activeChannelLabel}...`}
            className="nova-glass-textarea"
          />

          <Button
            variant="filled"
            tint="#10B981"
            size="lg"
            disabled={sending}
            icon={<LivingSendIcon active={sending} size={16} />}
            onClick={() => void handleComposeSend()}
          >
            ارسال پیام
          </Button>
        </div>
      </Sheet>
    </div>
  );
}

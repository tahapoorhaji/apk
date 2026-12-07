import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useVirtualizer } from '@tanstack/react-virtual';
import { Button, Glass, SearchField } from 'glisse';
import { ArrowRight, Mic, ShieldAlert, ShieldCheck, Smartphone, X } from 'lucide-react';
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
const MOCK_THREADS_KEY = 'nova_mock_sms_threads_v1';
const MOCK_MESSAGES_KEY = 'nova_mock_sms_messages_v1';
const READ_THREADS_KEY = 'nova_sms_read_threads_v1';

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
  const [tab, setTab] = useState<'ALL' | 'UNREAD' | 'COMPOSE'>('ALL');
  const [search, setSearch] = useState('');
  const [permState, setPermState] = useState<SmsPermissionState>({
    readSms: !novaNative.isAvailable(),
    sendSms: !novaNative.isAvailable(),
    receiveSms: false,
    roleSms: false,
  });
  const [sims, setSims] = useState<ActiveSimInfo[]>([
    { subscriptionId: 1, slotIndex: 1, displayName: 'SIM 1', carrierName: 'همراه اول' },
  ]);
  const [selectedSimId, setSelectedSimId] = useState<number>(1);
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
  const [history, setHistory] = useState<SentMessageEntry[]>(() => loadSentMessages());
  const textareaRef = useRef<HTMLTextAreaElement | null>(null);
  const threadsScrollRef = useRef<HTMLDivElement | null>(null);

  const loadNativeSms = useCallback(async () => {
    if (!novaNative.isAvailable()) return;
    const p = await novaNative.getSmsPermissionState();
    setPermState(p);
    const activeSims = await novaNative.getActiveSims();
    if (activeSims.length > 0) {
      setSims(activeSims);
      setSelectedSimId(activeSims[0].subscriptionId);
    }
    if (p.readSms) {
      const list = await novaNative.getSmsThreads(40, 0);
      setThreads(list);
    }
  }, []);

  useEffect(() => {
    if (draftMessageRecipient) {
      const label = draftMessageRecipient.name || draftMessageRecipient.number;
      setRecipients([{ name: label, number: draftMessageRecipient.number || label }]);
      setTab('COMPOSE');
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
    });
    return unsub;
  }, [loadNativeSms]);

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

  const openThread = async (t: SmsThreadItem) => {
    setActiveThread(t);
    setReadIds(markThreadReadLocal(t.threadId));
    if (novaNative.isAvailable()) {
      const msgs = await novaNative.getThreadMessages(t.threadId, 0, 50);
      setThreadMessages([...msgs].reverse());
    } else {
      const msgs = loadMockMessages(t.threadId);
      setThreadMessages(msgs);
    }
  };

  const filteredThreads = useMemo(() => {
    const q = search.trim().toLowerCase();
    return threads.filter((t) => {
      const isUnread = t.unread && !readIds.has(t.threadId);
      if (tab === 'UNREAD' && !isUnread) return false;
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
    estimateSize: () => 84,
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
      if (novaNative.isAvailable()) {
        const res = await novaNative.sendSmsWithSim(selectedSimId, activeThread.address, text);
        toast.success(res.sentDirect ? 'پیامک ارسال شد.' : 'اپ پیامک آماده شد.');
      }
      setThreadMessages((prev) => [
        ...prev,
        {
          id: `local-${Date.now()}`,
          address: activeThread.address,
          body: text,
          date: Date.now(),
          outgoing: true,
          subscriptionId: selectedSimId,
          channel: activeThread.channel,
        },
      ]);
      setChatInput('');
    } finally {
      setSending(false);
    }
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
            await novaNative.sendSmsWithSim(selectedSimId, target.number, body.trim());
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

  if (activeThread) {
    return (
      <div
        className="nova-page-shell nova-pan-y"
        style={{
          display: 'flex',
          flexDirection: 'column',
          gap: 10,
          paddingBottom: 92,
          width: '100%',
          maxWidth: '100%',
          minWidth: 0,
          overflowX: 'hidden',
          boxSizing: 'border-box',
        }}
      >
        <Glass
          variant="regular"
          style={{
            borderRadius: 20,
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
          <div style={{ flex: 1, minWidth: 0 }}>
            <div style={{ fontWeight: 800, fontSize: '0.92rem', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
              {sanitizeUntrustedText(activeThread.displayName)}
            </div>
            <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)', direction: 'ltr', textAlign: 'right' }}>
              {activeThread.address}
            </div>
          </div>
          <Button
            variant="glass"
            size="sm"
            onClick={() => {
              if (sims.length > 1) {
                const idx = sims.findIndex((s) => s.subscriptionId === selectedSimId);
                setSelectedSimId(sims[(idx + 1) % sims.length].subscriptionId);
              }
            }}
          >
            {sims.find((s) => s.subscriptionId === selectedSimId)?.displayName || 'SIM 1'}
          </Button>
        </Glass>

        <div style={{ display: 'flex', flexDirection: 'column', gap: 10, minWidth: 0 }}>
          {threadMessages.map((m) => {
            const cleanBody = sanitizeUntrustedText(m.body);
            const phishingWarn = !m.outgoing ? isSuspiciousIranianPhishingSms(m.address, cleanBody) : null;
            const bubbleTint =
              m.channel === 'nova'
                ? 'rgba(10, 132, 255, 0.42)'
                : m.outgoing
                  ? 'rgba(16, 185, 129, 0.38)'
                  : undefined;

            return (
              <div
                key={m.id}
                style={{
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: m.outgoing ? 'flex-start' : 'flex-end',
                  maxWidth: '100%',
                }}
              >
                <Glass
                  variant="regular"
                  tint={bubbleTint}
                  style={{
                    maxWidth: '85%',
                    borderRadius: 20,
                    padding: '10px 14px',
                    display: 'flex',
                    flexDirection: 'column',
                    gap: 6,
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
                </Glass>
              </div>
            );
          })}
        </div>

        <div
          style={{
            position: 'fixed',
            left: 12,
            right: 12,
            bottom: keyboardOffset > 0 ? keyboardOffset + 8 : 16,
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
              alignItems: 'center',
              gap: 8,
              width: '100%',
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
              aria-label="دیکته صوتی"
              onClick={toggleDictation}
            />
            <input
              value={chatInput}
              onChange={(e) => setChatInput(e.target.value)}
              placeholder="پاسخ پیامک..."
              style={{
                flex: 1,
                minWidth: 0,
                background: 'transparent',
                border: 'none',
                outline: 'none',
                color: 'inherit',
                fontSize: '0.9rem',
              }}
            />
            <Button
              type="button"
              variant="filled"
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

  return (
    <div
      className="nova-page-shell nova-pan-y"
      style={{
        display: 'flex',
        flexDirection: 'column',
        gap: 12,
        paddingBottom: tab === 'COMPOSE' ? 148 : 24,
        width: '100%',
        maxWidth: '100%',
        minWidth: 0,
        overflowX: 'hidden',
        boxSizing: 'border-box',
      }}
    >
      <NovaSegmentedControl
        aria-label="بخش‌های پیام"
        items={[
          { value: 'ALL', label: 'همه' },
          { value: 'UNREAD', label: 'خوانده‌نشده' },
          { value: 'COMPOSE', label: 'ارسال سریع' },
        ]}
        value={tab}
        onValueChange={(v) => setTab(v as 'ALL' | 'UNREAD' | 'COMPOSE')}
      />

      {tab !== 'COMPOSE' && (
        <>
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
              height: 'calc(100dvh - 270px)',
              minHeight: 280,
              overflowY: 'auto',
              position: 'relative',
            }}
          >
            {filteredThreads.length === 0 ? (
              <Glass variant="regular" style={{ borderRadius: 22, padding: 20, textAlign: 'center', color: 'var(--text-secondary)' }}>
                گفتگویی یافت نشد. از تب «ارسال سریع» پیام جدید بفرست.
              </Glass>
            ) : (
              <div style={{ height: `${threadVirtualizer.getTotalSize()}px`, position: 'relative', width: '100%' }}>
                {threadVirtualizer.getVirtualItems().map((vRow) => {
                  const t = filteredThreads[vRow.index];
                  if (!t) return null;
                  const isUnread = t.unread && !readIds.has(t.threadId);
                  const suspicious = isSuspiciousIranianPhishingSms(t.address, t.snippet);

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
                        height: 84,
                        paddingBottom: 8,
                        boxSizing: 'border-box',
                        transform: `translateY(${vRow.start}px)`,
                      }}
                    >
                      <SquircleCard
                        onClick={() => void openThread(t)}
                        style={{ height: 76, boxSizing: 'border-box', padding: '0 14px', overflow: 'hidden' }}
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
                              width: 40,
                              height: 40,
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
                            <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                              <span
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
                                <ShieldAlert size={14} color="#EF4444" style={{ flexShrink: 0 }} />
                              ) : (
                                <ShieldCheck size={13} color="#10B981" style={{ flexShrink: 0, opacity: 0.7 }} />
                              )}
                            </div>
                            <div
                              style={{
                                fontSize: '0.76rem',
                                color: isUnread ? 'var(--text-primary)' : 'var(--text-muted)',
                                overflow: 'hidden',
                                textOverflow: 'ellipsis',
                                whiteSpace: 'nowrap',
                              }}
                            >
                              {sanitizeUntrustedText(t.snippet)}
                            </div>
                          </div>
                          {isUnread && (
                            <span
                              style={{
                                width: 9,
                                height: 9,
                                borderRadius: '50%',
                                background: '#0A84FF',
                                flexShrink: 0,
                              }}
                            />
                          )}
                        </div>
                      </SquircleCard>
                    </div>
                  );
                })}
              </div>
            )}
          </div>
        </>
      )}

      {tab === 'COMPOSE' && (
        <>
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
        </>
      )}
    </div>
  );
}

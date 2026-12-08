import { useEffect, useMemo, useRef, useState } from 'react';
import { motion } from 'motion/react';
import { useVirtualizer } from '@tanstack/react-virtual';
import { Button, Glass, SearchField } from 'glisse';
import { Clock, Delete, MessageSquare, Phone, UserPlus } from 'lucide-react';
import { toast } from 'sonner';
import { novaNative, type ContactEntry } from '../../../platform/android/novaNative';
import { getUserSettings, updateUserSettings } from '../../../platform/settings/userSettings';
import { useNovaStore } from '../../../app/store';
import { SquircleCard } from '../../../design-system/components/SquircleCard';
import { NovaSegmentedControl } from '../../../design-system/components/NovaSegmentedControl';
import { hapticService } from '../../../platform/haptics/hapticService';
import { ContactDetailSheet } from '../components/ContactDetailSheet';
import { ContactFormSheet } from '../components/ContactFormSheet';

const KEYPAD_KEYS: Array<{ digit: string; sub: string }> = [
  { digit: '1', sub: '' },
  { digit: '2', sub: 'ABC' },
  { digit: '3', sub: 'DEF' },
  { digit: '4', sub: 'GHI' },
  { digit: '5', sub: 'JKL' },
  { digit: '6', sub: 'MNO' },
  { digit: '7', sub: 'PQRS' },
  { digit: '8', sub: 'TUV' },
  { digit: '9', sub: 'WXYZ' },
  { digit: '*', sub: '' },
  { digit: '0', sub: '+' },
  { digit: '#', sub: '' },
];

const T9_MAP: Record<string, string> = {
  a: '2', b: '2', c: '2',
  d: '3', e: '3', f: '3',
  g: '4', h: '4', i: '4',
  j: '5', k: '5', l: '5',
  m: '6', n: '6', o: '6',
  p: '7', q: '7', r: '7', s: '7',
  t: '8', u: '8', v: '8',
  w: '9', x: '9', y: '9', z: '9',
};

function toT9Digits(text: string): string {
  return text
    .toLowerCase()
    .split('')
    .map((ch) => T9_MAP[ch] ?? '')
    .join('');
}

interface RecentCallEntry {
  id: string;
  name: string;
  number: string;
  timestamp: number;
}

const RECENT_CALLS_KEY = 'nova_recent_calls_v1';
const LOCAL_CONTACTS_KEY = 'nova_local_contacts_v1';

function loadRecentCalls(): RecentCallEntry[] {
  try {
    const raw = window.localStorage.getItem(RECENT_CALLS_KEY);
    return raw ? (JSON.parse(raw) as RecentCallEntry[]) : [];
  } catch {
    return [];
  }
}

function saveRecentCall(name: string, number: string): RecentCallEntry[] {
  const next: RecentCallEntry[] = [
    { id: `${Date.now()}`, name: name || number, number, timestamp: Date.now() },
    ...loadRecentCalls().filter((r) => r.number !== number),
  ].slice(0, 30);
  try {
    window.localStorage.setItem(RECENT_CALLS_KEY, JSON.stringify(next));
  } catch {
    // Ignore
  }
  return next;
}

function loadLocalContacts(): ContactEntry[] {
  try {
    const raw = window.localStorage.getItem(LOCAL_CONTACTS_KEY);
    return raw ? (JSON.parse(raw) as ContactEntry[]) : [];
  } catch {
    return [];
  }
}

function saveLocalContacts(list: ContactEntry[]): void {
  try {
    window.localStorage.setItem(LOCAL_CONTACTS_KEY, JSON.stringify(list));
  } catch {
    // Ignore
  }
}

const faCollator = new Intl.Collator('fa', { sensitivity: 'base' });

export function PhonePage() {
  const { setActivePage, setDraftMessageRecipient } = useNovaStore();
  const [tab, setTab] = useState<'KEYPAD' | 'CONTACTS' | 'RECENTS'>('KEYPAD');
  const [contacts, setContacts] = useState<ContactEntry[]>(() => loadLocalContacts());
  const [recentCalls, setRecentCalls] = useState<RecentCallEntry[]>(() => loadRecentCalls());
  const [search, setSearch] = useState('');
  const [dialNumber, setDialNumber] = useState('');
  const [emergencyPrimary, setEmergencyPrimary] = useState(() => getUserSettings().emergencyPrimary);
  const [selectedContact, setSelectedContact] = useState<ContactEntry | null>(null);
  const [contactVideoHint, setContactVideoHint] = useState<string | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [editingContact, setEditingContact] = useState<ContactEntry | null>(null);
  const parentRef = useRef<HTMLDivElement | null>(null);

  const loadContacts = () => {
    const local = loadLocalContacts();
    if (!novaNative.isAvailable()) {
      setContacts(local);
      return;
    }
    void novaNative.getContacts().then((nativeList) => {
      const merged = new Map<string, ContactEntry>();
      for (const c of [...local, ...nativeList]) {
        merged.set(c.number.replace(/[\s-]/g, ''), c);
      }
      setContacts(Array.from(merged.values()));
    });
  };

  useEffect(() => {
    loadContacts();
  }, []);

  useEffect(() => {
    if (!selectedContact || !novaNative.isAvailable()) {
      setContactVideoHint(null);
      return;
    }
    void novaNative
      .findContactAppActions(selectedContact.name, selectedContact.number)
      .then((res) => setContactVideoHint(res.videoApp || null))
      .catch(() => setContactVideoHint(null));
  }, [selectedContact]);

  const sortedContacts = useMemo(
    () => [...contacts].sort((a, b) => faCollator.compare(a.name, b.name)),
    [contacts]
  );

  const filteredContacts = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return sortedContacts;
    return sortedContacts.filter((c) => c.name.toLowerCase().includes(q) || c.number.includes(q));
  }, [sortedContacts, search]);

  type ContactListRow =
    | { type: 'header'; id: string; letter: string }
    | { type: 'contact'; id: string; contact: ContactEntry };

  const contactRows = useMemo<ContactListRow[]>(() => {
    const rows: ContactListRow[] = [];
    let currentLetter = '';
    for (const c of filteredContacts) {
      const first = (c.name.trim()[0] || '#').toUpperCase();
      if (first !== currentLetter) {
        currentLetter = first;
        rows.push({ type: 'header', id: `hdr-${first}-${rows.length}`, letter: first });
      }
      rows.push({ type: 'contact', id: `${c.name}-${c.number}-${rows.length}`, contact: c });
    }
    return rows;
  }, [filteredContacts]);

  const dialMatches = useMemo(() => {
    const q = dialNumber.replace(/\s+/g, '');
    if (q.length < 2) return [];
    return sortedContacts
      .filter((c) => {
        const cleanNum = c.number.replace(/[\s-]/g, '');
        return cleanNum.includes(q) || toT9Digits(c.name).includes(q);
      })
      .slice(0, 2);
  }, [sortedContacts, dialNumber]);

  const rowVirtualizer = useVirtualizer({
    count: contactRows.length,
    getScrollElement: () => parentRef.current,
    estimateSize: (index) => (contactRows[index]?.type === 'header' ? 36 : 80),
    overscan: 8,
  });

  const handleDial = async (number: string, name?: string) => {
    const clean = number.trim();
    if (!clean) return;
    hapticService.trigger('medium');
    setRecentCalls(saveRecentCall(name || clean, clean));
    if (novaNative.isAvailable()) {
      const res = await novaNative.callContact(name || clean, clean);
      if (!res.matched) {
        toast.error('شماره‌گیری انجام نشد.');
      }
    } else {
      window.location.href = `tel:${clean}`;
    }
  };

  const handleSaveContact = async (name: string, number: string) => {
    if (novaNative.isAvailable()) {
      const res = await novaNative.saveContact(name, number);
      if (!res.saved) {
        toast.error(res.permissionDenied ? 'مجوز ذخیره مخاطب داده نشده است.' : 'ذخیره مخاطب انجام نشد.');
      }
    }
    const local = loadLocalContacts().filter(
      (c) => c.number.replace(/[\s-]/g, '') !== (editingContact?.number || number).replace(/[\s-]/g, '')
    );
    const updated = [{ name, number }, ...local];
    saveLocalContacts(updated);
    setEditingContact(null);
    loadContacts();
    toast.success(`«${name}» ذخیره شد.`);
  };

  const handleDeleteContact = (contact: ContactEntry) => {
    const updated = loadLocalContacts().filter(
      (c) => c.number.replace(/[\s-]/g, '') !== contact.number.replace(/[\s-]/g, '')
    );
    saveLocalContacts(updated);
    setContacts((prev) =>
      prev.filter((c) => c.number.replace(/[\s-]/g, '') !== contact.number.replace(/[\s-]/g, ''))
    );
    setSelectedContact(null);
    toast.success(`«${contact.name}» از لیست محلی حذف شد.`);
  };

  const dialFontSize =
    dialNumber.length > 14 ? '1.45rem' : dialNumber.length > 10 ? '1.85rem' : '2.25rem';

  const holdTimerRef = useRef<number | null>(null);
  const holdFiredRef = useRef(false);

  const cancelHoldTimer = () => {
    if (holdTimerRef.current !== null) {
      window.clearTimeout(holdTimerRef.current);
      holdTimerRef.current = null;
    }
  };

  const copyDialNumber = async () => {
    if (!dialNumber.trim()) return;
    try {
      if (navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(dialNumber);
      }
    } catch {
      // Ignore clipboard sandbox restrictions
    }
    hapticService.trigger('light');
    toast.success('کپی شد');
  };

  return (
    <div className="nova-page-shell nova-pan-y" style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
      <NovaSegmentedControl
        aria-label="بخش‌های تلفن"
        items={[
          { value: 'KEYPAD', label: 'شماره‌گیر' },
          { value: 'CONTACTS', label: 'مخاطبین' },
          { value: 'RECENTS', label: 'اخیر' },
        ]}
        value={tab}
        onValueChange={(v) => {
          hapticService.trigger('selection');
          setTab(v as 'KEYPAD' | 'CONTACTS' | 'RECENTS');
        }}
      />

      {tab === 'KEYPAD' && (
        <div
          style={{
            display: 'flex',
            flexDirection: 'column',
            justifyContent: 'space-between',
            minHeight: 'calc(100dvh - 220px)',
            gap: 10,
          }}
        >
          <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 8, paddingTop: 6 }}>
            <div
              data-qa="phone-dial-display"
              onClick={() => {
                if (dialNumber.trim()) void copyDialNumber();
              }}
              style={{
                minHeight: 48,
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                fontSize: dialFontSize,
                fontWeight: 700,
                letterSpacing: '0.03em',
                fontVariantNumeric: 'tabular-nums',
                direction: 'ltr',
                maxWidth: '100%',
                overflow: 'hidden',
                textOverflow: 'ellipsis',
                whiteSpace: 'nowrap',
                cursor: dialNumber.trim() ? 'pointer' : 'default',
              }}
            >
              {dialNumber || ' '}
            </div>

            {dialMatches.length > 0 && (
              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', justifyContent: 'center' }}>
                {dialMatches.map((m) => (
                  <Button
                    key={`${m.name}-${m.number}`}
                    variant="glass"
                    size="sm"
                    onClick={() => setDialNumber(m.number)}
                  >
                    {m.name}
                  </Button>
                ))}
              </div>
            )}
          </div>

          <div
            style={{
              display: 'grid',
              gridTemplateColumns: 'repeat(3, clamp(66px, 18vw, 72px))',
              justifyContent: 'center',
              gap: '10px 16px',
              direction: 'ltr',
              paddingBottom: 6,
            }}
          >
            {KEYPAD_KEYS.map((k) => (
              <motion.button
                key={k.digit}
                type="button"
                aria-label={k.digit}
                whileTap={{ scale: 0.88 }}
                transition={{ type: 'spring', stiffness: 520, damping: 24, mass: 0.6 }}
                onPointerDown={
                  k.digit === '0'
                    ? () => {
                        holdFiredRef.current = false;
                        cancelHoldTimer();
                        holdTimerRef.current = window.setTimeout(() => {
                          holdFiredRef.current = true;
                          hapticService.trigger('medium');
                          setDialNumber((prev) => (prev + '+').slice(0, 20));
                        }, 500);
                      }
                    : undefined
                }
                onPointerUp={k.digit === '0' ? cancelHoldTimer : undefined}
                onPointerLeave={k.digit === '0' ? cancelHoldTimer : undefined}
                onPointerCancel={k.digit === '0' ? cancelHoldTimer : undefined}
                onClick={() => {
                  if (k.digit === '0' && holdFiredRef.current) {
                    holdFiredRef.current = false;
                    return;
                  }
                  hapticService.trigger('selection');
                  setDialNumber((prev) => (prev + k.digit).slice(0, 20));
                }}
                style={{
                  width: 'clamp(66px, 18vw, 72px)',
                  height: 'clamp(66px, 18vw, 72px)',
                  borderRadius: 9999,
                  padding: 0,
                  border: 'none',
                  background: 'transparent',
                  color: 'inherit',
                  cursor: 'pointer',
                  display: 'block',
                }}
              >
                <Glass
                  variant="regular"
                  interactive
                  style={{
                    width: '100%',
                    height: '100%',
                    borderRadius: 9999,
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: 'center',
                    justifyContent: 'center',
                  }}
                >
                  <span style={{ fontSize: '1.75rem', fontWeight: 500, lineHeight: 1.05 }}>{k.digit}</span>
                  {k.sub && (
                    <span style={{ fontSize: '0.56rem', letterSpacing: '0.1em', color: 'var(--text-muted)', marginTop: 2, lineHeight: 1 }}>
                      {k.sub}
                    </span>
                  )}
                </Glass>
              </motion.button>
            ))}

            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <Button
                variant="glass"
                size="lg"
                className="nova-circle-action"
                icon={<UserPlus size={18} strokeWidth={1.5} />}
                aria-label="افزودن شماره به مخاطبین"
                disabled={!dialNumber}
                onClick={() => {
                  setEditingContact(null);
                  setFormOpen(true);
                }}
              />
            </div>

            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
              <motion.button
                type="button"
                aria-label="تماس"
                whileTap={{ scale: 0.9 }}
                transition={{ type: 'spring', stiffness: 520, damping: 24, mass: 0.6 }}
                onClick={() => void handleDial(dialNumber)}
                style={{
                  width: 'clamp(66px, 18vw, 72px)',
                  height: 'clamp(66px, 18vw, 72px)',
                  borderRadius: '50%',
                  border: 'none',
                  background: '#22C55E',
                  color: '#fff',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  cursor: 'pointer',
                  boxShadow: '0 8px 24px rgba(34, 197, 94, 0.38)',
                }}
              >
                <Phone size={26} strokeWidth={1.75} />
              </motion.button>
            </div>

            <div
              style={{ display: 'flex', alignItems: 'center', justifyContent: 'center' }}
              onPointerDown={() => {
                if (!dialNumber) return;
                holdFiredRef.current = false;
                cancelHoldTimer();
                holdTimerRef.current = window.setTimeout(() => {
                  holdFiredRef.current = true;
                  hapticService.trigger('medium');
                  setDialNumber('');
                }, 800);
              }}
              onPointerUp={cancelHoldTimer}
              onPointerLeave={cancelHoldTimer}
              onPointerCancel={cancelHoldTimer}
            >
              <Button
                variant="glass"
                size="lg"
                className="nova-circle-action"
                icon={<Delete size={18} strokeWidth={1.5} />}
                aria-label="پاک کردن رقم"
                disabled={!dialNumber}
                onClick={() => {
                  if (holdFiredRef.current) {
                    holdFiredRef.current = false;
                    return;
                  }
                  hapticService.trigger('selection');
                  setDialNumber((prev) => prev.slice(0, -1));
                }}
              />
            </div>
          </div>
        </div>
      )}

      {tab === 'CONTACTS' && (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <div style={{ flex: 1 }}>
              <SearchField placeholder="جستجو در مخاطبین..." value={search} onValueChange={setSearch} />
            </div>
            <Button
              variant="filled"
              size="md"
              className="nova-circle-action"
              icon={<UserPlus size={18} strokeWidth={1.5} />}
              aria-label="مخاطب جدید"
              onClick={() => {
                setEditingContact(null);
                setFormOpen(true);
              }}
            />
          </div>

          <div
            ref={parentRef}
            style={{
              height: 'calc(100dvh - 290px)',
              minHeight: 280,
              overflowY: 'auto',
              position: 'relative',
            }}
          >
            {contactRows.length === 0 ? (
              <Glass variant="regular" style={{ borderRadius: 22, padding: 20, textAlign: 'center', color: 'var(--text-secondary)' }}>
                مخاطبی یافت نشد. با دکمه + مخاطب جدید بساز.
              </Glass>
            ) : (
              <div style={{ height: `${rowVirtualizer.getTotalSize()}px`, position: 'relative', width: '100%' }}>
                {rowVirtualizer.getVirtualItems().map((vRow) => {
                  const row = contactRows[vRow.index];
                  if (!row) return null;

                  if (row.type === 'header') {
                    return (
                      <div
                        key={row.id}
                        ref={rowVirtualizer.measureElement}
                        data-index={vRow.index}
                        data-qa="contact-header"
                        style={{
                          position: 'absolute',
                          top: 0,
                          left: 0,
                          right: 0,
                          height: 36,
                          paddingBottom: 4,
                          boxSizing: 'border-box',
                          transform: `translateY(${vRow.start}px)`,
                        }}
                      >
                        <div
                          style={{
                            height: 32,
                            boxSizing: 'border-box',
                            overflow: 'hidden',
                            display: 'flex',
                            alignItems: 'center',
                            paddingInline: 8,
                            fontSize: '0.78rem',
                            fontWeight: 800,
                            color: 'var(--accent-primary)',
                            lineHeight: 1.2,
                          }}
                        >
                          {row.letter}
                        </div>
                      </div>
                    );
                  }

                  const c = row.contact;
                  return (
                    <div
                      key={row.id}
                      ref={rowVirtualizer.measureElement}
                      data-index={vRow.index}
                      data-qa="contact-row"
                      style={{
                        position: 'absolute',
                        top: 0,
                        left: 0,
                        right: 0,
                        height: 80,
                        paddingBottom: 8,
                        boxSizing: 'border-box',
                        transform: `translateY(${vRow.start}px)`,
                      }}
                    >
                      <SquircleCard
                        onClick={() => setSelectedContact(c)}
                        style={{
                          height: 72,
                          boxSizing: 'border-box',
                          padding: '0 14px',
                          overflow: 'hidden',
                        }}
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
                              width: 38,
                              height: 38,
                              borderRadius: '50%',
                              background: 'rgba(59, 130, 246, 0.24)',
                              display: 'flex',
                              alignItems: 'center',
                              justifyContent: 'center',
                              fontWeight: 700,
                              flex: '0 0 auto',
                            }}
                          >
                            {c.name.slice(0, 1)}
                          </div>
                          <div style={{ flex: 1, minWidth: 0 }}>
                            <div
                              style={{
                                fontWeight: 700,
                                fontSize: '0.88rem',
                                lineHeight: 1.25,
                                overflow: 'hidden',
                                textOverflow: 'ellipsis',
                                whiteSpace: 'nowrap',
                              }}
                            >
                              {c.name}
                            </div>
                            <div
                              style={{
                                fontSize: '0.76rem',
                                lineHeight: 1.25,
                                color: 'var(--text-muted)',
                                direction: 'ltr',
                                textAlign: 'right',
                                overflow: 'hidden',
                                textOverflow: 'ellipsis',
                                whiteSpace: 'nowrap',
                              }}
                            >
                              {c.number}
                            </div>
                          </div>
                          <div style={{ flex: '0 0 auto' }}>
                            <Button
                              variant="glass"
                              size="sm"
                              className="nova-circle-action"
                              icon={<Phone size={15} strokeWidth={1.5} />}
                              aria-label={`تماس با ${c.name}`}
                              onClick={(e) => {
                                e.stopPropagation();
                                void handleDial(c.number, c.name);
                              }}
                            />
                          </div>
                        </div>
                      </SquircleCard>
                    </div>
                  );
                })}
              </div>
            )}
          </div>
        </div>
      )}

      {tab === 'RECENTS' && (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
          {recentCalls.length === 0 ? (
            <Glass variant="regular" style={{ borderRadius: 22, padding: 20, textAlign: 'center', color: 'var(--text-secondary)' }}>
              هنوز تماسی ثبت نشده است.
            </Glass>
          ) : (
            recentCalls.map((item) => (
              <SquircleCard
                key={item.id}
                style={{ padding: '12px 14px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}
              >
                <div style={{ display: 'flex', alignItems: 'center', gap: 10, minWidth: 0 }}>
                  <Clock size={16} strokeWidth={1.5} color="var(--text-muted)" />
                  <div style={{ minWidth: 0 }}>
                    <div style={{ fontWeight: 700, fontSize: '0.88rem' }}>{item.name}</div>
                    <div style={{ fontSize: '0.75rem', color: 'var(--text-muted)', direction: 'ltr', textAlign: 'right' }}>
                      {item.number}
                    </div>
                  </div>
                </div>
                <div style={{ display: 'flex', gap: 6 }}>
                  <Button
                    variant="glass"
                    size="sm"
                    className="nova-circle-action"
                    icon={<MessageSquare size={15} strokeWidth={1.5} />}
                    aria-label={`پیام به ${item.name}`}
                    onClick={() => {
                      setDraftMessageRecipient({ name: item.name, number: item.number });
                      setActivePage('MESSAGES');
                    }}
                  />
                  <Button
                    variant="filled"
                    tint="#22C55E"
                    size="sm"
                    className="nova-circle-action"
                    icon={<Phone size={15} strokeWidth={1.5} />}
                    aria-label={`تماس مجدد با ${item.name}`}
                    onClick={() => void handleDial(item.number, item.name)}
                  />
                </div>
              </SquircleCard>
            ))
          )}
        </div>
      )}

      <ContactDetailSheet
        contact={selectedContact}
        videoHint={contactVideoHint}
        isEmergencyPrimary={Boolean(
          selectedContact && emergencyPrimary && selectedContact.number === emergencyPrimary.number
        )}
        onClose={() => setSelectedContact(null)}
        onCall={(c) => void handleDial(c.number, c.name)}
        onMessage={(c) => {
          setSelectedContact(null);
          setDraftMessageRecipient({ name: c.name, number: c.number });
          setActivePage('MESSAGES');
        }}
        onEdit={(c) => {
          setSelectedContact(null);
          setEditingContact(c);
          setFormOpen(true);
        }}
        onDelete={handleDeleteContact}
        onSetEmergency={(c) => {
          const next = { name: c.name, number: c.number };
          updateUserSettings({ emergencyPrimary: next });
          setEmergencyPrimary(next);
          toast.success(`«${c.name}» به عنوان مخاطب اضطراری ذخیره شد.`);
        }}
      />

      <ContactFormSheet
        open={formOpen}
        title={editingContact ? 'ویرایش مخاطب' : 'مخاطب جدید'}
        initialName={editingContact?.name ?? ''}
        initialNumber={editingContact?.number ?? dialNumber}
        onOpenChange={setFormOpen}
        onSubmit={handleSaveContact}
      />
    </div>
  );
}

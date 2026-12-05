import { useEffect, useMemo, useRef, useState } from 'react';
import { useVirtualizer } from '@tanstack/react-virtual';
import { Button, Glass, Input, SearchField, Sheet } from 'glisse';
import {
  Copy,
  Delete,
  MessageSquare,
  Phone,
  Send,
  ShieldAlert,
  UserPlus,
  Video,
} from 'lucide-react';
import { toast } from 'sonner';
import { novaNative, type ContactEntry } from '../../../platform/android/novaNative';
import { getUserSettings, updateUserSettings } from '../../../platform/settings/userSettings';
import { useNovaStore } from '../../../app/store';
import { SquircleCard } from '../../../design-system/components/SquircleCard';
import { NovaSegmentedControl } from '../../../design-system/components/NovaSegmentedControl';
import { hapticService } from '../../../platform/haptics/hapticService';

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

export function PhonePage() {
  const { setActivePage, setDraftMessageRecipient } = useNovaStore();
  const [tab, setTab] = useState<'KEYPAD' | 'CONTACTS'>('KEYPAD');
  const [contacts, setContacts] = useState<ContactEntry[]>([]);
  const [search, setSearch] = useState('');
  const [dialNumber, setDialNumber] = useState('');
  const [emergencyPrimary, setEmergencyPrimary] = useState(() => getUserSettings().emergencyPrimary);
  const [selectedContact, setSelectedContact] = useState<ContactEntry | null>(null);
  const [contactVideoHint, setContactVideoHint] = useState<string | null>(null);
  const [addSheetOpen, setAddSheetOpen] = useState(false);
  const [newName, setNewName] = useState('');
  const [newNumber, setNewNumber] = useState('');
  const parentRef = useRef<HTMLDivElement | null>(null);

  const loadContacts = () => {
    if (!novaNative.isAvailable()) return;
    void novaNative.getContacts().then(setContacts);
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
      .then((res) => {
        setContactVideoHint(res.videoApp || null);
      })
      .catch(() => setContactVideoHint(null));
  }, [selectedContact]);

  const filteredContacts = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return contacts;
    return contacts.filter((c) => c.name.toLowerCase().includes(q) || c.number.includes(q));
  }, [contacts, search]);

  const dialMatches = useMemo(() => {
    const q = dialNumber.replace(/\s+/g, '');
    if (q.length < 2) return [];
    return contacts.filter((c) => c.number.replace(/[\s-]/g, '').includes(q)).slice(0, 3);
  }, [contacts, dialNumber]);

  const rowVirtualizer = useVirtualizer({
    count: filteredContacts.length,
    getScrollElement: () => parentRef.current,
    estimateSize: () => 68,
    overscan: 10,
  });

  const handleCall = async (name: string, number: string) => {
    if (!number.trim()) return;
    hapticService.trigger('medium');
    if (novaNative.isAvailable()) {
      await novaNative.callContact(name, number);
      toast.success(`در حال تماس با ${name || number}...`);
    } else {
      window.location.href = `tel:${number}`;
    }
  };

  const toggleEmergency = (c: ContactEntry) => {
    hapticService.trigger('selection');
    const current = getUserSettings().emergencyContacts;
    const isPrimary = emergencyPrimary?.number === c.number;
    if (isPrimary) {
      updateUserSettings({ emergencyPrimary: null });
      setEmergencyPrimary(null);
      toast(`«${c.name}» از مخاطب اضطراری حذف شد.`);
    } else {
      const nextList = current.some((x) => x.number === c.number) ? current : [...current, c];
      updateUserSettings({ emergencyPrimary: c, emergencyContacts: nextList });
      setEmergencyPrimary(c);
      toast.success(`«${c.name}» به عنوان مخاطب اضطراری (SOS) تنظیم شد.`);
    }
  };

  const handleSaveNewContact = async () => {
    if (!newName.trim() || !newNumber.trim()) {
      toast.error('نام و شماره تلفن را وارد کن.');
      return;
    }
    if (novaNative.isAvailable()) {
      await novaNative.saveContact(newName.trim(), newNumber.trim());
      toast.success(`مخاطب «${newName.trim()}» ذخیره شد.`);
      loadContacts();
    } else {
      toast('ذخیره مخاطب فقط در نسخه اندروید فعال است.');
    }
    setAddSheetOpen(false);
    setNewName('');
    setNewNumber('');
  };

  return (
    <div className="nova-page-shell nova-pan-y">
      <NovaSegmentedControl
        aria-label="حالت تلفن"
        size="lg"
        value={tab}
        onValueChange={(v) => {
          hapticService.trigger('selection');
          setTab(v as 'KEYPAD' | 'CONTACTS');
        }}
        items={[
          { value: 'KEYPAD', label: 'شماره‌گیر' },
          { value: 'CONTACTS', label: `مخاطبین (${contacts.length})` },
        ]}
      />

      {tab === 'KEYPAD' ? (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
          {/* Smart Contact Match Strip */}
          {dialMatches.length > 0 && (
            <div style={{ display: 'flex', gap: 6, overflowX: 'auto', paddingBottom: 2 }}>
              {dialMatches.map((m) => (
                <Button
                  key={`${m.name}_${m.number}`}
                  variant="glass"
                  size="sm"
                  icon={<Phone size={12} strokeWidth={1.5} />}
                  onClick={() => void handleCall(m.name, m.number)}
                  style={{ whiteSpace: 'nowrap', flexShrink: 0 }}
                >
                  {m.name}
                </Button>
              ))}
            </div>
          )}

          {/* Dialed Number Display */}
          <SquircleCard style={{ padding: '14px 16px' }}>
            <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 6 }}>
              <span
                style={{
                  fontSize: '1.7rem',
                  fontWeight: 800,
                  direction: 'ltr',
                  fontVariantNumeric: 'tabular-nums',
                  minHeight: 38,
                  color: dialNumber ? 'var(--text-primary)' : 'var(--text-muted)',
                }}
              >
                {dialNumber || 'شماره را وارد کن'}
              </span>
              {dialNumber.length >= 4 && dialMatches.length === 0 && (
                <Button
                  variant="glass"
                  size="sm"
                  icon={<UserPlus size={13} strokeWidth={1.5} />}
                  onClick={() => {
                    setNewNumber(dialNumber);
                    setAddSheetOpen(true);
                  }}
                >
                  افزودن مخاطب
                </Button>
              )}
            </div>
          </SquircleCard>

          {/* Classic iOS 3x4 Circular Dialpad */}
          <Glass variant="regular" style={{ borderRadius: 28, padding: 18, display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div
              style={{
                display: 'grid',
                gridTemplateColumns: 'repeat(3, minmax(0, 1fr))',
                gap: 12,
                direction: 'ltr',
                justifyItems: 'center',
              }}
            >
              {KEYPAD_KEYS.map((k) => (
                <Button
                  key={k.digit}
                  variant="glass"
                  size="lg"
                  onClick={() => {
                    hapticService.trigger('light');
                    setDialNumber((p) => p + k.digit);
                  }}
                  style={{
                    width: 68,
                    height: 68,
                    borderRadius: 9999,
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: 'center',
                    justifyContent: 'center',
                    lineHeight: 1.1,
                  }}
                >
                  <span style={{ fontSize: '1.35rem', fontWeight: 700 }}>{k.digit}</span>
                  {k.sub && (
                    <span style={{ fontSize: '0.58rem', color: 'var(--text-muted)', letterSpacing: '0.08em' }}>
                      {k.sub}
                    </span>
                  )}
                </Button>
              ))}
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: '1fr auto 1fr', alignItems: 'center', gap: 12, direction: 'ltr' }}>
              <div />
              <Button
                variant="filled"
                size="lg"
                icon={<Phone size={22} strokeWidth={1.5} />}
                aria-label="برقراری تماس"
                disabled={!dialNumber.trim()}
                onClick={() => void handleCall(dialNumber, dialNumber)}
                style={{ width: 68, height: 68, borderRadius: 9999 }}
              />
              <div style={{ display: 'flex', justifyContent: 'flex-start' }}>
                {dialNumber && (
                  <Button
                    variant="glass"
                    size="lg"
                    icon={<Delete size={18} strokeWidth={1.5} />}
                    aria-label="پاک کردن رقم"
                    onClick={() => {
                      hapticService.trigger('light');
                      setDialNumber((p) => p.slice(0, -1));
                    }}
                    style={{ width: 48, height: 48, borderRadius: 9999 }}
                  />
                )}
              </div>
            </div>
          </Glass>
        </div>
      ) : (
        <>
          <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
            <div style={{ flex: 1, minWidth: 0 }}>
              <SearchField
                aria-label="جستجوی مخاطب"
                size="lg"
                placeholder="جستجوی نام یا شماره..."
                value={search}
                onValueChange={setSearch}
              />
            </div>
            <Button
              variant="filled"
              size="lg"
              icon={<UserPlus size={17} strokeWidth={1.5} />}
              aria-label="مخاطب جدید"
              onClick={() => setAddSheetOpen(true)}
            />
          </div>

          {filteredContacts.length === 0 ? (
            <SquircleCard style={{ padding: 24 }}>
              <div style={{ textAlign: 'center', color: 'var(--text-secondary)', fontSize: '0.88rem' }}>
                {novaNative.isAvailable() ? 'مخاطبی یافت نشد.' : 'لیست مخاطبین فقط در نسخه اندروید در دسترس است.'}
              </div>
            </SquircleCard>
          ) : (
            <div
              ref={parentRef}
              className="nova-pan-y"
              style={{
                height: 'calc(100dvh - 230px - var(--safe-top) - var(--safe-bottom))',
                overflowY: 'auto',
                position: 'relative',
              }}
            >
              <div style={{ height: rowVirtualizer.getTotalSize(), position: 'relative', width: '100%' }}>
                {rowVirtualizer.getVirtualItems().map((vRow) => {
                  const c = filteredContacts[vRow.index];
                  const isSos = emergencyPrimary?.number === c.number;
                  return (
                    <div
                      key={`${c.name}_${c.number}_${vRow.index}`}
                      style={{
                        position: 'absolute',
                        top: 0,
                        left: 0,
                        width: '100%',
                        transform: `translateY(${vRow.start}px)`,
                        paddingBottom: 8,
                      }}
                    >
                      <SquircleCard onClick={() => setSelectedContact(c)} style={{ padding: '10px 14px' }}>
                        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
                          <div style={{ minWidth: 0, flex: 1 }}>
                            <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                              <span style={{ fontWeight: 700, fontSize: '0.9rem', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                                {c.name}
                              </span>
                              {isSos && <span className="nova-badge danger">SOS</span>}
                            </div>
                            <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)', direction: 'ltr', textAlign: 'right' }}>
                              {c.number}
                            </div>
                          </div>

                          <button
                            type="button"
                            className="nova-row-action primary"
                            aria-label="تماس سریع"
                            onClick={(e) => {
                              e.stopPropagation();
                              void handleCall(c.name, c.number);
                            }}
                          >
                            <Phone size={15} strokeWidth={1.5} />
                          </button>
                        </div>
                      </SquircleCard>
                    </div>
                  );
                })}
              </div>
            </div>
          )}
        </>
      )}

      {/* Contact Detail Action Sheet */}
      <Sheet
        open={Boolean(selectedContact)}
        onOpenChange={(open) => {
          if (!open) setSelectedContact(null);
        }}
        title={selectedContact?.name || 'مخاطب'}
        closeButton
      >
        {selectedContact && (
          <div style={{ padding: '6px 16px 24px', display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div style={{ textAlign: 'center', fontSize: '1.15rem', fontWeight: 700, direction: 'ltr', color: 'var(--text-secondary)' }}>
              {selectedContact.number}
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 10 }}>
              <Button
                variant="filled"
                size="lg"
                icon={<Phone size={16} strokeWidth={1.5} />}
                onClick={() => void handleCall(selectedContact.name, selectedContact.number)}
              >
                تماس
              </Button>
              <Button
                variant="glass"
                size="lg"
                icon={<MessageSquare size={16} strokeWidth={1.5} />}
                onClick={() => {
                  setDraftMessageRecipient({ name: selectedContact.name, number: selectedContact.number });
                  setSelectedContact(null);
                  setActivePage('MESSAGES');
                }}
              >
                پیامک
              </Button>
              <Button
                variant="glass"
                size="lg"
                icon={<Send size={16} strokeWidth={1.5} />}
                onClick={() => {
                  setDraftMessageRecipient({ name: selectedContact.name, number: selectedContact.number });
                  setSelectedContact(null);
                  setActivePage('MESSAGES');
                }}
              >
                پیام‌رسان
              </Button>
              {contactVideoHint && (
                <Button
                  variant="glass"
                  size="lg"
                  icon={<Video size={16} strokeWidth={1.5} />}
                  onClick={() => {
                    void novaNative.sendAppMessage('whatsapp', selectedContact.number, '');
                    toast.success(`در حال باز کردن ${contactVideoHint}...`);
                  }}
                >
                  تماس ویدیویی
                </Button>
              )}
              <Button
                variant="glass"
                size="lg"
                tint={emergencyPrimary?.number === selectedContact.number ? '#EF4444' : undefined}
                icon={<ShieldAlert size={16} strokeWidth={1.5} />}
                onClick={() => toggleEmergency(selectedContact)}
              >
                {emergencyPrimary?.number === selectedContact.number ? 'حذف SOS' : 'تنظیم SOS'}
              </Button>
              <Button
                variant="glass"
                size="lg"
                icon={<Copy size={16} strokeWidth={1.5} />}
                onClick={() => {
                  void navigator.clipboard?.writeText(selectedContact.number);
                  toast.success('شماره کپی شد.');
                }}
              >
                کپی شماره
              </Button>
            </div>
          </div>
        )}
      </Sheet>

      {/* Add New Contact Sheet */}
      <Sheet open={addSheetOpen} onOpenChange={setAddSheetOpen} title="مخاطب جدید" closeButton>
        <div style={{ padding: '6px 16px 24px', display: 'flex', flexDirection: 'column', gap: 12 }}>
          <Input size="lg" placeholder="نام و نام خانوادگی" value={newName} onValueChange={setNewName} />
          <Input size="lg" placeholder="شماره تلفن" value={newNumber} onValueChange={setNewNumber} />
          <Button variant="filled" size="lg" onClick={() => void handleSaveNewContact()}>
            ذخیره مخاطب
          </Button>
        </div>
      </Sheet>
    </div>
  );
}

import { useEffect, useMemo, useRef, useState } from 'react';
import { useVirtualizer } from '@tanstack/react-virtual';
import { Button, Glass, SearchField, SegmentedControl } from 'glisse';
import { Delete, MessageSquare, Phone, ShieldAlert } from 'lucide-react';
import { toast } from 'sonner';
import { novaNative, type ContactEntry } from '../../../platform/android/novaNative';
import { getUserSettings, updateUserSettings } from '../../../platform/settings/userSettings';
import { useNovaStore } from '../../../app/store';
import { SquircleCard } from '../../../design-system/components/SquircleCard';

const KEYPAD_KEYS = ['1', '2', '3', '4', '5', '6', '7', '8', '9', '*', '0', '#'];

export function PhonePage() {
  const { setActivePage, setDraftMessageRecipient } = useNovaStore();
  const [tab, setTab] = useState<'CONTACTS' | 'KEYPAD'>('CONTACTS');
  const [contacts, setContacts] = useState<ContactEntry[]>([]);
  const [search, setSearch] = useState('');
  const [dialNumber, setDialNumber] = useState('');
  const [emergencyPrimary, setEmergencyPrimary] = useState(() => getUserSettings().emergencyPrimary);
  const parentRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (!novaNative.isAvailable()) return;
    void novaNative.getContacts().then(setContacts);
  }, []);

  const filteredContacts = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return contacts;
    return contacts.filter((c) => c.name.toLowerCase().includes(q) || c.number.includes(q));
  }, [contacts, search]);

  const rowVirtualizer = useVirtualizer({
    count: filteredContacts.length,
    getScrollElement: () => parentRef.current,
    estimateSize: () => 74,
    overscan: 10,
  });

  const handleCall = async (name: string, number: string) => {
    if (!number.trim()) return;
    if (novaNative.isAvailable()) {
      await novaNative.callContact(name, number);
      toast.success(`در حال تماس با ${name || number}...`);
    } else {
      window.location.href = `tel:${number}`;
    }
  };

  const toggleEmergency = (c: ContactEntry) => {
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

  return (
    <div className="nova-page-shell nova-pan-y">
      <SegmentedControl
        aria-label="حالت تلفن"
        size="lg"
        value={tab}
        onValueChange={(v) => setTab(v as 'CONTACTS' | 'KEYPAD')}
        items={[
          { value: 'CONTACTS', label: `مخاطبین (${contacts.length})` },
          { value: 'KEYPAD', label: 'شماره‌گیر' },
        ]}
      />

      {tab === 'CONTACTS' ? (
        <>
          <SearchField
            aria-label="جستجوی مخاطب"
            size="lg"
            placeholder="نام یا شماره را جستجو کن..."
            value={search}
            onValueChange={setSearch}
          />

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
                height: 'calc(100dvh - 220px - var(--safe-top) - var(--safe-bottom))',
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
                      <SquircleCard style={{ padding: '10px 12px' }}>
                        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
                          <div style={{ minWidth: 0, flex: 1 }}>
                            <div style={{ fontWeight: 700, fontSize: '0.9rem', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                              {c.name}
                            </div>
                            <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)', direction: 'ltr', textAlign: 'right' }}>
                              {c.number}
                            </div>
                          </div>

                          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                            <button
                              type="button"
                              className={`nova-row-action ${isSos ? 'danger' : ''}`}
                              aria-label="تنظیم به عنوان SOS"
                              onClick={() => toggleEmergency(c)}
                            >
                              <ShieldAlert size={16} strokeWidth={1.5} />
                            </button>
                            <button
                              type="button"
                              className="nova-row-action"
                              aria-label="ارسال پیام"
                              onClick={() => {
                                setDraftMessageRecipient({ name: c.name, number: c.number });
                                setActivePage('MESSAGES');
                              }}
                            >
                              <MessageSquare size={16} strokeWidth={1.5} />
                            </button>
                            <button
                              type="button"
                              className="nova-row-action primary"
                              aria-label="تماس"
                              onClick={() => void handleCall(c.name, c.number)}
                            >
                              <Phone size={16} strokeWidth={1.5} />
                            </button>
                          </div>
                        </div>
                      </SquircleCard>
                    </div>
                  );
                })}
              </div>
            </div>
          )}
        </>
      ) : (
        <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 14 }}>
          <div
            style={{
              minHeight: 54,
              padding: '10px 14px',
              borderRadius: 16,
              background: 'var(--surface-2)',
              border: '1px solid var(--border-subtle)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              gap: 10,
            }}
          >
            <span style={{ fontSize: '1.35rem', fontWeight: 800, direction: 'ltr', flex: 1, textAlign: 'center' }}>
              {dialNumber || 'شماره را وارد کن'}
            </span>
            {dialNumber && (
              <Button
                variant="glass"
                size="md"
                icon={<Delete size={16} strokeWidth={1.5} />}
                aria-label="پاک کردن رقم"
                onClick={() => setDialNumber((p) => p.slice(0, -1))}
              />
            )}
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 10, direction: 'ltr' }}>
            {KEYPAD_KEYS.map((k) => (
              <Button
                key={k}
                variant="glass"
                size="lg"
                onClick={() => setDialNumber((p) => p + k)}
                style={{ fontSize: '1.15rem', fontWeight: 700, height: 52 }}
              >
                {k}
              </Button>
            ))}
          </div>

          <Button
            variant="filled"
            size="lg"
            icon={<Phone size={18} strokeWidth={1.5} />}
            disabled={!dialNumber.trim()}
            onClick={() => void handleCall(dialNumber, dialNumber)}
          >
            تماس
          </Button>
        </Glass>
      )}
    </div>
  );
}

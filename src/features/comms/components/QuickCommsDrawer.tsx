import { useEffect, useMemo, useState } from 'react';
import { motion } from 'motion/react';
import { Delete, MessageSquare, Phone, Search, Send, ShieldAlert, Users, X } from 'lucide-react';
import { novaNative, type ContactEntry } from '../../../platform/android/novaNative';
import { getUserSettings, updateUserSettings } from '../../../platform/settings/userSettings';

interface QuickCommsDrawerProps {
  onClose: () => void;
}

type CommsTab = 'CONTACTS' | 'KEYPAD' | 'SMS';

const KEYPAD_KEYS = ['1', '2', '3', '4', '5', '6', '7', '8', '9', '*', '0', '#'];

export function QuickCommsDrawer({ onClose }: QuickCommsDrawerProps) {
  const [tab, setTab] = useState<CommsTab>('CONTACTS');
  const [contacts, setContacts] = useState<ContactEntry[]>([]);
  const [search, setSearch] = useState('');
  const [dialNumber, setDialNumber] = useState('');
  const [smsNumber, setSmsNumber] = useState('');
  const [smsBody, setSmsBody] = useState('');
  const [statusMsg, setStatusMsg] = useState('');
  const [emergencyPrimary, setEmergencyPrimary] = useState(() => getUserSettings().emergencyPrimary);

  useEffect(() => {
    if (!novaNative.isAvailable()) return;
    void novaNative.getContacts().then(setContacts);
  }, []);

  const filteredContacts = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return contacts;
    return contacts.filter((c) => c.name.toLowerCase().includes(q) || c.number.includes(q));
  }, [contacts, search]);

  const toggleEmergencyContact = (c: ContactEntry) => {
    const current = getUserSettings().emergencyContacts;
    const isPrimary = emergencyPrimary?.number === c.number;
    if (isPrimary) {
      updateUserSettings({ emergencyPrimary: null });
      setEmergencyPrimary(null);
      setStatusMsg(`«${c.name}» از مخاطب اضطراری اصلی حذف شد.`);
    } else {
      const nextList = current.some((x) => x.number === c.number) ? current : [...current, c];
      updateUserSettings({ emergencyPrimary: c, emergencyContacts: nextList });
      setEmergencyPrimary(c);
      setStatusMsg(`«${c.name}» به عنوان مخاطب اضطراری (SOS) تنظیم شد.`);
    }
  };

  const handleCall = async (name: string, number: string) => {
    if (!number.trim()) return;
    if (novaNative.isAvailable()) {
      await novaNative.callContact(name, number);
      setStatusMsg(`در حال تماس با ${name || number}...`);
    } else {
      window.location.href = `tel:${number}`;
    }
  };

  const handleSendSms = async () => {
    if (!smsNumber.trim() || !smsBody.trim()) return;
    if (novaNative.isAvailable()) {
      const res = await novaNative.sendSms(smsNumber, smsBody, {
        number: smsNumber,
        sendDirect: true,
      });
      setStatusMsg(res.sentDirect ? 'پیامک مستقیم ارسال شد.' : 'صفحه پیامک باز شد.');
      if (res.sentDirect) setSmsBody('');
    } else {
      window.location.href = `sms:${smsNumber}?body=${encodeURIComponent(smsBody)}`;
    }
  };

  return (
    <motion.div
      className="modal-overlay"
      initial={{ opacity: 0 }}
      animate={{ opacity: 1 }}
      exit={{ opacity: 0 }}
      onClick={onClose}
    >
      <motion.div
        className="modal-card liquid-glass-refract"
        initial={{ opacity: 0, scale: 0.92, y: 18 }}
        animate={{ opacity: 1, scale: 1, y: 0 }}
        exit={{ opacity: 0, scale: 0.94, y: 12 }}
        onClick={(e) => e.stopPropagation()}
        style={{ maxHeight: '86vh', overflowY: 'auto' }}
      >
        <div className="modal-header">
          <div className="nova-brand-row">
            <Phone size={17} color="var(--emerald-primary)" />
            <span className="modal-title">هاب ارتباطی NOVA</span>
          </div>
          <button className="icon-btn" onClick={onClose}>
            <X size={16} />
          </button>
        </div>

        <div className="nova-tabs">
          <button
            className={`nova-tab ${tab === 'CONTACTS' ? 'active' : ''}`}
            onClick={() => setTab('CONTACTS')}
          >
            <Users size={14} style={{ marginLeft: 4, verticalAlign: 'middle' }} />
            مخاطبین
          </button>
          <button
            className={`nova-tab ${tab === 'KEYPAD' ? 'active' : ''}`}
            onClick={() => setTab('KEYPAD')}
          >
            <Phone size={14} style={{ marginLeft: 4, verticalAlign: 'middle' }} />
            شماره‌گیر
          </button>
          <button
            className={`nova-tab ${tab === 'SMS' ? 'active' : ''}`}
            onClick={() => setTab('SMS')}
          >
            <MessageSquare size={14} style={{ marginLeft: 4, verticalAlign: 'middle' }} />
            پیامک سریع
          </button>
        </div>

        {statusMsg && (
          <span style={{ fontSize: '0.78rem', color: 'var(--emerald-primary)', fontWeight: 600 }}>
            {statusMsg}
          </span>
        )}

        {tab === 'CONTACTS' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div className="search-bar" style={{ padding: '8px 12px' }}>
              <Search size={14} color="var(--text-muted)" />
              <input
                className="search-input"
                placeholder="جستجوی مخاطب یا شماره..."
                value={search}
                onChange={(e) => setSearch(e.target.value)}
              />
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 6, maxHeight: 280, overflowY: 'auto' }}>
              {filteredContacts.length === 0 ? (
                <div className="empty-box" style={{ padding: 20 }}>
                  {novaNative.isAvailable()
                    ? 'مخاطبی یافت نشد (دسترسی مخاطبین را بررسی کنید).'
                    : 'لیست مخاطبین در نسخه اندروید بارگذاری می‌شود.'}
                </div>
              ) : (
                filteredContacts.map((c, idx) => (
                  <div
                    key={`${c.number}-${idx}`}
                    className="subtask-row"
                    style={{ justifyContent: 'space-between' }}
                  >
                    <div style={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
                      <strong style={{ fontSize: '0.84rem' }}>{c.name}</strong>
                      <span style={{ fontSize: '0.74rem', color: 'var(--text-secondary)' }} dir="ltr">
                        {c.number}
                      </span>
                    </div>
                    <div style={{ display: 'flex', gap: 6 }}>
                      <button
                        className="icon-btn"
                        style={
                          emergencyPrimary?.number === c.number
                            ? { borderColor: 'var(--danger)', color: 'var(--danger)' }
                            : undefined
                        }
                        onClick={() => toggleEmergencyContact(c)}
                        title="تنظیم به عنوان مخاطب اضطراری SOS"
                      >
                        <ShieldAlert size={14} />
                      </button>
                      <button
                        className="icon-btn check"
                        onClick={() => void handleCall(c.name, c.number)}
                        title="تماس"
                      >
                        <Phone size={14} />
                      </button>
                      <button
                        className="icon-btn"
                        onClick={() => {
                          setSmsNumber(c.number);
                          setTab('SMS');
                        }}
                        title="پیامک"
                      >
                        <MessageSquare size={14} />
                      </button>
                    </div>
                  </div>
                ))
              )}
            </div>
          </div>
        )}

        {tab === 'KEYPAD' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
            <div className="quick-add-row" style={{ alignItems: 'center' }}>
              <input
                className="quick-input"
                dir="ltr"
                style={{ textAlign: 'center', fontSize: '1.15rem', fontWeight: 700, letterSpacing: '0.06em' }}
                placeholder="0912..."
                value={dialNumber}
                onChange={(e) => setDialNumber(e.target.value)}
              />
              <button
                className="icon-btn"
                style={{ width: 42, height: 42 }}
                onClick={() => setDialNumber((n) => n.slice(0, -1))}
              >
                <Delete size={16} />
              </button>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 8 }} dir="ltr">
              {KEYPAD_KEYS.map((k) => (
                <button
                  key={k}
                  className="btn-ghost"
                  style={{ padding: '12px 0', fontSize: '1.05rem', fontWeight: 700 }}
                  onClick={() => setDialNumber((n) => n + k)}
                >
                  {k}
                </button>
              ))}
            </div>

            <button
              className="btn-emerald"
              onClick={() => void handleCall(dialNumber, dialNumber)}
            >
              <Phone size={16} />
              <span>برقراری تماس</span>
            </button>
          </div>
        )}

        {tab === 'SMS' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            <input
              className="modal-field"
              dir="ltr"
              placeholder="شماره گیرنده (مثلاً 0912...)"
              value={smsNumber}
              onChange={(e) => setSmsNumber(e.target.value)}
            />
            <textarea
              className="modal-field"
              rows={3}
              placeholder="متن پیامک..."
              value={smsBody}
              onChange={(e) => setSmsBody(e.target.value)}
            />
            <button className="btn-emerald" onClick={() => void handleSendSms()}>
              <Send size={15} />
              <span>ارسال مستقیم پیامک</span>
            </button>
          </div>
        )}
      </motion.div>
    </motion.div>
  );
}

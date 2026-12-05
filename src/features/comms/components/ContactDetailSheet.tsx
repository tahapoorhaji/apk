import { Button, Sheet } from 'glisse';
import { Copy, MessageSquare, Pencil, Phone, ShieldAlert, Trash2, Video } from 'lucide-react';
import { toast } from 'sonner';
import type { ContactEntry } from '../../../platform/android/novaNative';
import { SquircleCard } from '../../../design-system/components/SquircleCard';

interface ContactDetailSheetProps {
  contact: ContactEntry | null;
  videoHint: string | null;
  isEmergencyPrimary: boolean;
  onClose: () => void;
  onCall: (contact: ContactEntry) => void;
  onMessage: (contact: ContactEntry) => void;
  onEdit: (contact: ContactEntry) => void;
  onDelete: (contact: ContactEntry) => void;
  onSetEmergency: (contact: ContactEntry) => void;
}

export function ContactDetailSheet({
  contact,
  videoHint,
  isEmergencyPrimary,
  onClose,
  onCall,
  onMessage,
  onEdit,
  onDelete,
  onSetEmergency,
}: ContactDetailSheetProps) {
  return (
    <Sheet
      open={Boolean(contact)}
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={contact?.name || 'جزئیات مخاطب'}
    >
      {contact && (
        <div data-qa="overlay" style={{ display: 'flex', flexDirection: 'column', gap: 14, paddingTop: 6 }}>
          <SquircleCard style={{ padding: 14, display: 'flex', alignItems: 'center', gap: 12 }}>
            <div
              style={{
                width: 52,
                height: 52,
                borderRadius: '50%',
                background: 'linear-gradient(135deg, rgba(59,130,246,0.34), rgba(168,85,247,0.32))',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                fontWeight: 800,
                fontSize: '1.2rem',
                flexShrink: 0,
              }}
            >
              {contact.name.slice(0, 1)}
            </div>
            <div style={{ flex: 1, minWidth: 0 }}>
              <div style={{ fontWeight: 800, fontSize: '1rem' }}>{contact.name}</div>
              <div style={{ fontSize: '0.86rem', color: 'var(--text-secondary)', direction: 'ltr', textAlign: 'right' }}>
                {contact.number}
              </div>
              {videoHint && (
                <div style={{ fontSize: '0.72rem', color: 'var(--accent-primary)', marginTop: 2 }}>
                  تماس تصویری در دسترس از طریق {videoHint}
                </div>
              )}
            </div>
          </SquircleCard>

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, minmax(0, 1fr))', gap: 8 }}>
            <Button
              variant="filled"
              tint="#22C55E"
              icon={<Phone size={16} strokeWidth={1.5} />}
              onClick={() => onCall(contact)}
            >
              تماس
            </Button>
            <Button
              variant="glass"
              icon={<MessageSquare size={16} strokeWidth={1.5} />}
              onClick={() => onMessage(contact)}
            >
              پیام
            </Button>
            <Button
              variant="glass"
              icon={<Video size={16} strokeWidth={1.5} />}
              onClick={() => {
                toast.info(videoHint ? `باز کردن ${videoHint}...` : 'در حال بررسی تماس تصویری...');
                onCall(contact);
              }}
            >
              تصویری
            </Button>
          </div>

          <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
            <Button
              variant="glass"
              size="sm"
              icon={<Copy size={14} strokeWidth={1.5} />}
              onClick={async () => {
                try {
                  await navigator.clipboard.writeText(contact.number);
                  toast.success('شماره کپی شد');
                } catch {
                  toast.error('کپی انجام نشد');
                }
              }}
            >
              کپی شماره
            </Button>
            <Button
              variant="glass"
              size="sm"
              icon={<Pencil size={14} strokeWidth={1.5} />}
              onClick={() => onEdit(contact)}
            >
              ویرایش
            </Button>
            <Button
              variant="glass"
              size="sm"
              tint={isEmergencyPrimary ? '#EF4444' : undefined}
              icon={<ShieldAlert size={14} strokeWidth={1.5} />}
              onClick={() => onSetEmergency(contact)}
            >
              {isEmergencyPrimary ? 'مخاطب اضطراری فعلی' : 'تنظیم به عنوان اضطراری'}
            </Button>
            <Button
              variant="glass"
              destructive
              size="sm"
              icon={<Trash2 size={14} strokeWidth={1.5} />}
              onClick={() => onDelete(contact)}
            >
              حذف
            </Button>
          </div>
        </div>
      )}
    </Sheet>
  );
}

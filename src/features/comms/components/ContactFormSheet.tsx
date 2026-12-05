import { useEffect, useState } from 'react';
import { Button, Input, Sheet } from 'glisse';
import { UserPlus } from 'lucide-react';
import { toast } from 'sonner';

interface ContactFormSheetProps {
  open: boolean;
  initialName?: string;
  initialNumber?: string;
  title?: string;
  onOpenChange: (open: boolean) => void;
  onSubmit: (name: string, number: string) => Promise<void> | void;
}

export function ContactFormSheet({
  open,
  initialName = '',
  initialNumber = '',
  title = 'مخاطب جدید',
  onOpenChange,
  onSubmit,
}: ContactFormSheetProps) {
  const [name, setName] = useState(initialName);
  const [number, setNumber] = useState(initialNumber);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (open) {
      setName(initialName);
      setNumber(initialNumber);
    }
  }, [open, initialName, initialNumber]);

  const handleSave = async () => {
    if (!name.trim() || !number.trim()) {
      toast.error('نام و شماره تلفن هر دو الزامی هستند.');
      return;
    }
    setSaving(true);
    try {
      await onSubmit(name.trim(), number.trim());
      onOpenChange(false);
    } finally {
      setSaving(false);
    }
  };

  return (
    <Sheet open={open} onOpenChange={onOpenChange} title={title}>
      <div data-qa="overlay" style={{ display: 'flex', flexDirection: 'column', gap: 12, paddingTop: 8 }}>
        <label style={{ display: 'flex', flexDirection: 'column', gap: 4, fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
          <span>نام مخاطب</span>
          <Input
            placeholder="مثلاً: متین رضایی"
            value={name}
            onValueChange={setName}
          />
        </label>
        <label style={{ display: 'flex', flexDirection: 'column', gap: 4, fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
          <span>شماره تماس</span>
          <Input
            placeholder="09123456789"
            value={number}
            onValueChange={setNumber}
            dir="ltr"
          />
        </label>
        <Button
          variant="filled"
          size="lg"
          disabled={saving}
          icon={<UserPlus size={16} strokeWidth={1.5} />}
          onClick={() => void handleSave()}
        >
          {saving ? 'در حال ذخیره...' : 'ذخیره مخاطب'}
        </Button>
      </div>
    </Sheet>
  );
}

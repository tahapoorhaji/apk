import { useEffect, useState, type FormEvent } from 'react';
import { Button, Glass, Input } from 'glisse';
import { NovaSegmentedControl } from '../../../design-system/components/NovaSegmentedControl';
import { Plus, X } from 'lucide-react';
import type { TaskPriority } from '../../../domain/entities/Task';

interface QuickAddBarProps {
  onAdd: (input: {
    title: string;
    priority: TaskPriority;
    scheduledAt?: string | null;
  }) => Promise<boolean>;
}

const PRIORITIES: { value: TaskPriority; label: string }[] = [
  { value: 'LOW', label: 'کم' },
  { value: 'MEDIUM', label: 'عادی' },
  { value: 'HIGH', label: 'مهم' },
  { value: 'URGENT', label: 'فوری' },
];

export function QuickAddBar({ onAdd }: QuickAddBarProps) {
  const [expanded, setExpanded] = useState(false);
  const [title, setTitle] = useState('');
  const [priority, setPriority] = useState<TaskPriority>('MEDIUM');
  const [time, setTime] = useState('');
  const [keyboardOffset, setKeyboardOffset] = useState(0);

  useEffect(() => {
    const vv = window.visualViewport;
    if (!vv) return;
    const updateOffset = () => {
      const offset = Math.max(0, Math.round(window.innerHeight - vv.height - vv.offsetTop));
      setKeyboardOffset(offset > 80 ? offset : 0);
    };
    vv.addEventListener('resize', updateOffset);
    vv.addEventListener('scroll', updateOffset);
    return () => {
      vv.removeEventListener('resize', updateOffset);
      vv.removeEventListener('scroll', updateOffset);
    };
  }, []);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!title.trim()) return;
    let scheduledAt: string | null = null;
    if (time) {
      const [h, m] = time.split(':').map(Number);
      const d = new Date();
      d.setHours(h, m, 0, 0);
      if (d.getTime() < Date.now()) d.setDate(d.getDate() + 1);
      scheduledAt = d.toISOString();
    }
    const ok = await onAdd({ title: title.trim(), priority, scheduledAt });
    if (ok) {
      setTitle('');
      setTime('');
      setExpanded(false);
    }
  };

  return (
    <div
      style={{
        position: 'fixed',
        left: '50%',
        bottom: 'calc(14px + var(--safe-bottom))',
        width: 'min(94vw, 650px)',
        zIndex: 35,
        transform:
          keyboardOffset > 0
            ? `translate3d(-50%, -${keyboardOffset}px, 0)`
            : 'translate3d(-50%, 0, 0)',
        transition: 'transform 0.2s ease',
      }}
    >
      <Glass variant="regular" style={{ borderRadius: 26, padding: 8, display: 'flex', flexDirection: 'column', gap: 8 }}>
        {expanded && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 8, padding: '4px 4px 2px' }}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
              <span style={{ fontSize: '0.78rem', color: 'var(--text-secondary)', fontWeight: 700 }}>اولویت و ساعت</span>
              <Button
                variant="glass"
                size="sm"
                icon={<X size={14} strokeWidth={1.5} />}
                aria-label="بستن جزئیات افزودن"
                onClick={() => setExpanded(false)}
              />
            </div>
            <NovaSegmentedControl
              aria-label="اولویت ماموریت"
              size="sm"
              value={priority}
              onValueChange={(v) => setPriority(v as TaskPriority)}
              items={PRIORITIES}
            />
            <Input
              type="time"
              size="md"
              aria-label="ساعت یادآوری"
              value={time}
              onValueChange={setTime}
            />
          </div>
        )}

        <form onSubmit={handleSubmit} style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
          <div style={{ flex: 1 }} onFocus={() => setExpanded(true)}>
            <Input
              size="lg"
              placeholder="ماموریت جدید بنویس..."
              value={title}
              onValueChange={setTitle}
            />
          </div>
          <Button
            type="submit"
            variant="filled"
            size="lg"
            className="nova-circle-action"
            icon={<Plus size={18} strokeWidth={1.5} />}
            aria-label="افزودن ماموریت"
          />
        </form>
      </Glass>
    </div>
  );
}

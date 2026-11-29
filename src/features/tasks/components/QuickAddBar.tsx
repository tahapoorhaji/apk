import { useEffect, useState, type FormEvent } from 'react';
import { AnimatePresence, motion } from 'motion/react';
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
  const [isOpen, setIsOpen] = useState(false);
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
      scheduledAt = d.toISOString();
    }

    const ok = await onAdd({ title, priority, scheduledAt });
    if (ok) {
      setTitle('');
      setPriority('MEDIUM');
      setTime('');
      setIsOpen(false);
    }
  };

  return (
    <div
      className="quick-add-dock"
      style={
        keyboardOffset > 0
          ? { transform: `translate3d(-50%, -${keyboardOffset}px, 0)` }
          : undefined
      }
    >
      <AnimatePresence mode="wait">
        {!isOpen ? (
          <motion.button
            key="fab"
            layoutId="nova-composer-morph"
            className="morph-fab"
            onClick={() => setIsOpen(true)}
            whileTap={{ scale: 0.94 }}
            transition={{ type: 'spring', stiffness: 420, damping: 30 }}
          >
            <Plus size={19} />
            <span>ماموریت جدید</span>
          </motion.button>
        ) : (
          <motion.form
            key="sheet"
            layoutId="nova-composer-morph"
            className="quick-add-box"
            onSubmit={handleSubmit}
            transition={{ type: 'spring', stiffness: 380, damping: 30 }}
          >
            <div className="quick-add-row">
              <input
                autoFocus
                className="quick-input"
                placeholder="تسک جدید بنویس..."
                value={title}
                onChange={(e) => setTitle(e.target.value)}
              />
              <button type="submit" className="quick-submit" title="ثبت">
                <Plus size={20} />
              </button>
              <button
                type="button"
                className="icon-btn"
                style={{ width: 44, height: 44 }}
                onClick={() => setIsOpen(false)}
                title="بستن"
              >
                <X size={18} />
              </button>
            </div>

            <div className="quick-options">
              <div className="priority-group">
                {PRIORITIES.map((p) => (
                  <button
                    key={p.value}
                    type="button"
                    className={`prio-pill ${priority === p.value ? 'active' : ''}`}
                    onClick={() => setPriority(p.value)}
                  >
                    {p.label}
                  </button>
                ))}
              </div>
              <input
                type="time"
                className="time-input"
                value={time}
                onChange={(e) => setTime(e.target.value)}
                title="ساعت انجام (اختیاری)"
              />
            </div>
          </motion.form>
        )}
      </AnimatePresence>
    </div>
  );
}
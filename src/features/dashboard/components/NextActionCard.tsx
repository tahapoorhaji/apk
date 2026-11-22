import { Check, Clock, Flame, CheckCircle2 } from 'lucide-react';
import type { Task } from '../../../domain/entities/Task';
import { formatLocalTime } from '../../../core/utils/date';

interface NextActionCardProps {
  task: Task | null;
  onComplete: (id: string) => void;
  onBlock: (task: Task) => void;
}

export function NextActionCard({ task, onComplete, onBlock }: NextActionCardProps) {
  if (!task) {
    return (
      <section className="next-card">
        <div className="next-badge">
          <CheckCircle2 size={16} />
          <span>همه‌چیز مرتب است</span>
        </div>
        <div className="next-title">فعلاً ماموریت فعالی نداری.</div>
        <p style={{ fontSize: '0.84rem', color: 'var(--text-secondary)' }}>
          از کادر پایین اولین کار مهمت را ثبت کن تا NOVA مسیر بعدی را مشخص کند.
        </p>
      </section>
    );
  }

  return (
    <section className="next-card">
      <div className="next-badge">
        <Flame size={16} />
        <span>NEXT ACTION — ماموریت الان تو</span>
      </div>

      <div className="next-title">{task.title}</div>

      {task.scheduledAt && (
        <div style={{ fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
          زمان برنامه‌ریزی‌شده: {formatLocalTime(task.scheduledAt)}
        </div>
      )}

      <div className="next-actions">
        <button className="btn-emerald" onClick={() => onComplete(task.id)}>
          <Check size={17} />
          <span>انجامش دادم</span>
        </button>
        <button className="btn-gold-outline" onClick={() => onBlock(task)}>
          <Clock size={16} />
          <span>الان نشد</span>
        </button>
      </div>
    </section>
  );
}
import { Button } from 'glisse';
import { Check, CheckCircle2, Clock, Edit3, Flame } from 'lucide-react';
import type { Task } from '../../../domain/entities/Task';
import { formatLocalTime } from '../../../core/utils/date';
import { SquircleCard } from '../../../design-system/components/SquircleCard';

interface NextActionCardProps {
  task: Task | null;
  onComplete: (id: string) => void;
  onBlock: (task: Task) => void;
  onEdit?: (task: Task) => void;
}

export function NextActionCard({ task, onComplete, onBlock, onEdit }: NextActionCardProps) {
  if (!task) {
    return (
      <SquircleCard gold style={{ padding: 16 }}>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
          <div className="nova-badge" style={{ alignSelf: 'flex-start' }}>
            <CheckCircle2 size={14} strokeWidth={1.5} />
            <span>همه‌چیز مرتب است</span>
          </div>
          <div style={{ fontWeight: 800, fontSize: '0.98rem' }}>فعلاً ماموریت فعالی نداری.</div>
          <p style={{ fontSize: '0.82rem', color: 'var(--text-secondary)' }}>
            از کادر پایین اولین کار مهمت را ثبت کن تا نوا مسیر بعدی را مشخص کند.
          </p>
        </div>
      </SquircleCard>
    );
  }

  return (
    <SquircleCard gold style={{ padding: 16 }}>
      <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
        <div className="nova-badge gold" style={{ alignSelf: 'flex-start' }}>
          <Flame size={14} strokeWidth={1.5} />
          <span>ماموریت الان تو</span>
        </div>

        <div style={{ fontWeight: 800, fontSize: '1.05rem', lineHeight: 1.5 }}>{task.title}</div>

        {task.scheduledAt && (
          <div style={{ fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
            زمان برنامه‌ریزی‌شده: {formatLocalTime(task.scheduledAt)}
          </div>
        )}

        <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
          <Button
            variant="filled"
            size="md"
            icon={<Check size={16} strokeWidth={1.5} />}
            onClick={() => onComplete(task.id)}
          >
            انجامش دادم
          </Button>
          <Button
            variant="glass"
            size="md"
            icon={<Clock size={16} strokeWidth={1.5} />}
            onClick={() => onBlock(task)}
          >
            الان نشد
          </Button>
          {onEdit && (
            <Button
              variant="glass"
              size="md"
              icon={<Edit3 size={16} strokeWidth={1.5} />}
              onClick={() => onEdit(task)}
            >
              ویرایش
            </Button>
          )}
        </div>
      </div>
    </SquircleCard>
  );
}

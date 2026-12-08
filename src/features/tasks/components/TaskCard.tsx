import { Menu } from 'glisse';
import { Check, Clock, Edit3, ListChecks, MoreVertical, RotateCcw, Timer, Trash2 } from 'lucide-react';
import type { Task } from '../../../domain/entities/Task';
import { formatLocalTime } from '../../../core/utils/date';
import { SquircleCard } from '../../../design-system/components/SquircleCard';
import { useNovaStore } from '../../../app/store';

interface TaskCardProps {
  task: Task;
  subtaskCount?: number;
  subtaskDoneCount?: number;
  onOpenDetail?: (task: Task) => void;
  onComplete: (id: string) => void;
  onReopen: (id: string) => void;
  onBlock: (task: Task) => void;
  onDelete: (id: string) => void;
}

const PRIORITY_LABEL: Record<Task['priority'], string> = {
  LOW: 'کم',
  MEDIUM: 'عادی',
  HIGH: 'مهم',
  URGENT: 'فوری',
};

export function TaskCard({
  task,
  subtaskCount = 0,
  subtaskDoneCount = 0,
  onOpenDetail,
  onComplete,
  onReopen,
  onBlock,
  onDelete,
}: TaskCardProps) {
  const { setActivePage } = useNovaStore();
  const isCompleted = task.status === 'COMPLETED';
  const isWaiting = task.status === 'WAITING' || task.status === 'BLOCKED';

  return (
    <SquircleCard className="nova-stack-owner" style={{ padding: '12px 14px' }}>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
        <button
          type="button"
          className={`nova-row-action ${isCompleted ? '' : 'primary'}`}
          aria-label={isCompleted ? 'بازگشایی ماموریت' : 'تکمیل ماموریت'}
          onClick={() => (isCompleted ? onReopen(task.id) : onComplete(task.id))}
        >
          {isCompleted ? <RotateCcw size={16} strokeWidth={1.5} /> : <Check size={16} strokeWidth={1.5} />}
        </button>

        <div
          onClick={() => onOpenDetail?.(task)}
          style={{
            flex: 1,
            minWidth: 0,
            cursor: onOpenDetail ? 'pointer' : undefined,
            display: 'flex',
            flexDirection: 'column',
            gap: 3,
          }}
        >
          <span
            style={{
              fontWeight: 700,
              fontSize: '0.9rem',
              textDecoration: isCompleted ? 'line-through' : 'none',
              color: isCompleted ? 'var(--text-muted)' : 'var(--text-primary)',
            }}
          >
            {task.title}
          </span>

          <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6, alignItems: 'center', fontSize: '0.72rem', color: 'var(--text-muted)' }}>
            <span className={task.priority === 'URGENT' ? 'nova-badge danger' : task.priority === 'HIGH' ? 'nova-badge gold' : 'nova-badge'}>
              {PRIORITY_LABEL[task.priority]}
            </span>
            {task.scheduledAt && <span>{formatLocalTime(task.scheduledAt)}</span>}
            {subtaskCount > 0 && (
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 3 }}>
                <ListChecks size={12} strokeWidth={1.5} />
                {subtaskDoneCount}/{subtaskCount}
              </span>
            )}
            {isWaiting && task.metadata?.reason && (
              <span style={{ color: 'var(--luxury-gold)' }}>در انتظار: {task.metadata.reason}</span>
            )}
          </div>
        </div>

        <div style={{ display: 'flex', alignItems: 'center', gap: 4, flexShrink: 0 }}>
          {onOpenDetail && (
            <button
              type="button"
              className="nova-row-action"
              aria-label="ویرایش ماموریت"
              onClick={() => onOpenDetail(task)}
            >
              <Edit3 size={15} strokeWidth={1.5} />
            </button>
          )}
          <Menu
            aria-label="عملیات ماموریت"
            align="end"
            icon={<MoreVertical size={16} strokeWidth={1.5} />}
            items={[
              ...(onOpenDetail
                ? [{ label: 'ویرایش جزئیات', icon: <Edit3 size={14} strokeWidth={1.5} />, onSelect: () => onOpenDetail(task) }]
                : []),
              { label: 'شروع فوکوس', icon: <Timer size={14} strokeWidth={1.5} />, onSelect: () => setActivePage('PROJECTS_FOCUS') },
              ...(!isCompleted && !isWaiting
                ? [{ label: 'انتقال به انتظار', icon: <Clock size={14} strokeWidth={1.5} />, onSelect: () => onBlock(task) }]
                : []),
              'separator',
              { label: 'حذف', icon: <Trash2 size={14} strokeWidth={1.5} />, destructive: true, onSelect: () => onDelete(task.id) },
            ]}
          />
        </div>
      </div>
    </SquircleCard>
  );
}

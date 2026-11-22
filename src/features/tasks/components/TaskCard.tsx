import { motion } from 'motion/react';
import { Check, Clock, ListChecks, RotateCcw, Trash2 } from 'lucide-react';
import type { Task } from '../../../domain/entities/Task';
import { formatLocalTime } from '../../../core/utils/date';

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
  const isCompleted = task.status === 'COMPLETED';
  const isWaiting = task.status === 'WAITING' || task.status === 'BLOCKED';

  return (
    <motion.div
      layoutId={`task-card-${task.id}`}
      layout="position"
      initial={{ opacity: 0, y: 28, scale: 0.86, rotate: -1.5 }}
      animate={{ opacity: 1, y: 0, scale: 1, rotate: 0 }}
      exit={{ opacity: 0, scale: 0.35, y: 36, rotate: -10, transition: { duration: 0.24 } }}
      whileHover={{ scale: 1.018 }}
      whileTap={{ scale: 0.95 }}
      transition={{ type: 'spring', stiffness: 360, damping: 22 }}
      className={`task-card ${isCompleted ? 'completed' : ''}`}
      onClick={() => onOpenDetail?.(task)}
      style={{ cursor: onOpenDetail ? 'pointer' : 'default' }}
    >
      <div className="task-card-main">
        <motion.div layoutId={`task-title-${task.id}`} className="task-card-title">
          {task.title}
        </motion.div>
        <div className="task-meta-row">
          <span
            className={`meta-chip ${
              task.priority === 'URGENT'
                ? 'urgent'
                : task.priority === 'HIGH'
                ? 'high'
                : ''
            }`}
          >
            {PRIORITY_LABEL[task.priority]}
          </span>
          {task.scheduledAt && (
            <span className="meta-chip">⏰ {formatLocalTime(task.scheduledAt)}</span>
          )}
          {subtaskCount > 0 && (
            <span className="meta-chip" style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
              <ListChecks size={12} />
              {subtaskDoneCount}/{subtaskCount}
            </span>
          )}
          {isWaiting && task.metadata?.reason && (
            <span className="meta-chip waiting">
              ⏳ {task.metadata.reason}
              {task.metadata.waitingFor ? ` (${task.metadata.waitingFor})` : ''}
            </span>
          )}
        </div>
      </div>

      <div className="task-actions" onClick={(e) => e.stopPropagation()}>
        {!isCompleted && !isWaiting && (
          <>
            <motion.button
              whileHover={{ scale: 1.15 }}
              whileTap={{ scale: 0.72, rotate: 15 }}
              className="icon-btn check"
              onClick={() => onComplete(task.id)}
              title="انجام شد"
            >
              <Check size={16} />
            </motion.button>
            <motion.button
              whileHover={{ scale: 1.15 }}
              whileTap={{ scale: 0.72, rotate: -15 }}
              className="icon-btn block"
              onClick={() => onBlock(task)}
              title="در انتظار / بلاک‌شده"
            >
              <Clock size={16} />
            </motion.button>
          </>
        )}
        {(isCompleted || isWaiting) && (
          <motion.button
            whileHover={{ scale: 1.15 }}
            whileTap={{ scale: 0.72, rotate: -90 }}
            className="icon-btn check"
            onClick={() => onReopen(task.id)}
            title="بازگشت به لیست فعال"
          >
            <RotateCcw size={16} />
          </motion.button>
        )}
        <motion.button
          whileHover={{ scale: 1.15 }}
          whileTap={{ scale: 0.72, rotate: 20 }}
          className="icon-btn danger"
          onClick={() => onDelete(task.id)}
          title="حذف"
        >
          <Trash2 size={16} />
        </motion.button>
      </div>
    </motion.div>
  );
}
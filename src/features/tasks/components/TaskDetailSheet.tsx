import { useState, type FormEvent } from 'react';
import { motion } from 'motion/react';
import { Check, Plus, Save, Trash2, X } from 'lucide-react';
import type { Task, TaskPriority } from '../../../domain/entities/Task';
import { useNovaStore } from '../../../app/store';

interface TaskDetailSheetProps {
  task: Task;
  subtasks: Task[];
  onClose: () => void;
}

const PRIORITIES: { value: TaskPriority; label: string }[] = [
  { value: 'LOW', label: 'کم' },
  { value: 'MEDIUM', label: 'عادی' },
  { value: 'HIGH', label: 'مهم' },
  { value: 'URGENT', label: 'فوری' },
];

export function TaskDetailSheet({ task, subtasks, onClose }: TaskDetailSheetProps) {
  const { updateTask, createTask, completeTask, reopenTask, deleteTask } = useNovaStore();

  const [title, setTitle] = useState(task.title);
  const [description, setDescription] = useState(task.description ?? '');
  const [priority, setPriority] = useState<TaskPriority>(task.priority);
  const [subtaskTitle, setSubtaskTitle] = useState('');

  const handleSave = async () => {
    await updateTask({ id: task.id, title, description, priority });
    onClose();
  };

  const handleAddSubtask = async (e: FormEvent) => {
    e.preventDefault();
    if (!subtaskTitle.trim()) return;
    await createTask({
      title: subtaskTitle,
      priority: 'MEDIUM',
      parentTaskId: task.id,
    });
    setSubtaskTitle('');
  };

  return (
    <motion.div
      initial={{ opacity: 0 }}
      animate={{ opacity: 1 }}
      exit={{ opacity: 0 }}
      className="modal-overlay"
      onClick={onClose}
    >
      <motion.div
        layoutId={`task-card-${task.id}`}
        className="detail-sheet liquid-glass-refract"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="modal-header">
          <span className="modal-title">جزئیات ماموریت</span>
          <button className="icon-btn" onClick={onClose}>
            <X size={16} />
          </button>
        </div>

        <motion.input
          layoutId={`task-title-${task.id}`}
          className="modal-field"
          style={{ fontWeight: 700, fontSize: '1rem' }}
          value={title}
          onChange={(e) => setTitle(e.target.value)}
        />

        <textarea
          className="modal-field"
          rows={3}
          placeholder="توضیحات یا یادداشت..."
          value={description}
          onChange={(e) => setDescription(e.target.value)}
        />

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

        <div className="subtask-section">
          <div className="card-section-title">قدم‌های کوچک (ساب‌تسک‌ها)</div>
          <form className="quick-add-row" onSubmit={handleAddSubtask}>
            <input
              className="quick-input"
              placeholder="افزودن قدم جدید..."
              value={subtaskTitle}
              onChange={(e) => setSubtaskTitle(e.target.value)}
            />
            <button type="submit" className="quick-submit">
              <Plus size={18} />
            </button>
          </form>

          <div className="subtask-list">
            {subtasks.map((st) => {
              const done = st.status === 'COMPLETED';
              return (
                <div key={st.id} className={`subtask-row ${done ? 'done' : ''}`}>
                  <button
                    type="button"
                    className={`subtask-check ${done ? 'checked' : ''}`}
                    onClick={() => (done ? void reopenTask(st.id) : void completeTask(st.id))}
                  >
                    {done && <Check size={12} />}
                  </button>
                  <span className="subtask-text">{st.title}</span>
                  <button
                    type="button"
                    className="icon-btn danger"
                    style={{ width: 28, height: 28 }}
                    onClick={() => void deleteTask(st.id)}
                  >
                    <Trash2 size={13} />
                  </button>
                </div>
              );
            })}
          </div>
        </div>

        <div className="modal-footer">
          <button className="btn-ghost" onClick={onClose}>
            بستن
          </button>
          <button className="btn-emerald" style={{ flex: 'none', padding: '10px 18px' }} onClick={() => void handleSave()}>
            <Save size={15} />
            <span>ذخیره تغییرات</span>
          </button>
        </div>
      </motion.div>
    </motion.div>
  );
}
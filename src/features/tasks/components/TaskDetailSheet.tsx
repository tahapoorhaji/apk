import { useState, type FormEvent } from 'react';
import { Button, Checkbox, Dialog, Input, Sheet } from 'glisse';
import { NovaSegmentedControl } from '../../../design-system/components/NovaSegmentedControl';
import { Plus, Save, Trash2 } from 'lucide-react';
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
  const [confirmDeleteOpen, setConfirmDeleteOpen] = useState(false);

  const handleSave = async () => {
    await updateTask({ id: task.id, title, description, priority });
    onClose();
  };

  const handleAddSubtask = async (e: FormEvent) => {
    e.preventDefault();
    if (!subtaskTitle.trim()) return;
    await createTask({
      title: subtaskTitle.trim(),
      priority: 'MEDIUM',
      parentTaskId: task.id,
    });
    setSubtaskTitle('');
  };

  return (
    <>
      <Sheet
        open
        onOpenChange={(open) => {
          if (!open) onClose();
        }}
        snapPoints={[0.68, 0.92]}
        title="جزئیات ماموریت"
        closeButton
      >
        <div style={{ padding: '4px 16px 24px', display: 'flex', flexDirection: 'column', gap: 14 }}>
          <Input size="lg" placeholder="عنوان ماموریت" value={title} onValueChange={setTitle} />

          <textarea
            className="nova-glass-textarea"
            rows={3}
            placeholder="یادداشت یا توضیحات..."
            value={description}
            onChange={(e) => setDescription(e.target.value)}
          />

          <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
            <span style={{ fontSize: '0.78rem', fontWeight: 700, color: 'var(--text-secondary)' }}>اولویت</span>
            <NovaSegmentedControl
              aria-label="اولویت"
              size="md"
              value={priority}
              onValueChange={(v) => setPriority(v as TaskPriority)}
              items={PRIORITIES}
            />
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            <span style={{ fontSize: '0.78rem', fontWeight: 700, color: 'var(--text-secondary)' }}>
              زیرکارها ({subtasks.filter((s) => s.status === 'COMPLETED').length}/{subtasks.length})
            </span>

            {subtasks.map((sub) => {
              const done = sub.status === 'COMPLETED';
              return (
                <div
                  key={sub.id}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'space-between',
                    gap: 10,
                    padding: '8px 10px',
                    borderRadius: 12,
                    background: 'rgba(255,255,255,0.04)',
                    border: '1px solid var(--border-subtle)',
                  }}
                >
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8, flex: 1 }}>
                    <Checkbox
                      aria-label={sub.title}
                      checked={done}
                      onCheckedChange={(checked) => (checked ? void completeTask(sub.id) : void reopenTask(sub.id))}
                    />
                    <span
                      style={{
                        fontSize: '0.84rem',
                        textDecoration: done ? 'line-through' : 'none',
                        color: done ? 'var(--text-muted)' : 'var(--text-primary)',
                      }}
                    >
                      {sub.title}
                    </span>
                  </div>
                  <button
                    type="button"
                    className="nova-row-action danger"
                    aria-label="حذف زیرکار"
                    onClick={() => void deleteTask(sub.id)}
                  >
                    <Trash2 size={14} strokeWidth={1.5} />
                  </button>
                </div>
              );
            })}

            <form onSubmit={handleAddSubtask} style={{ display: 'flex', gap: 8 }}>
              <div style={{ flex: 1 }}>
                <Input size="md" placeholder="افزودن زیرکار..." value={subtaskTitle} onValueChange={setSubtaskTitle} />
              </div>
              <Button
                type="submit"
                variant="glass"
                size="md"
                icon={<Plus size={16} strokeWidth={1.5} />}
                aria-label="افزودن زیرکار"
              />
            </form>
          </div>

          <div style={{ display: 'flex', gap: 10, marginTop: 6 }}>
            <Button
              variant="filled"
              size="lg"
              icon={<Save size={16} strokeWidth={1.5} />}
              onClick={() => void handleSave()}
              style={{ flex: 1 }}
            >
              ذخیره تغییرات
            </Button>
            <Button
              variant="glass"
              destructive
              size="lg"
              icon={<Trash2 size={16} strokeWidth={1.5} />}
              aria-label="حذف ماموریت"
              onClick={() => setConfirmDeleteOpen(true)}
            />
          </div>
        </div>
      </Sheet>

      <Dialog
        open={confirmDeleteOpen}
        onOpenChange={setConfirmDeleteOpen}
        title="حذف ماموریت؟"
        description={`ماموریت «${task.title}» برای همیشه حذف می‌شود.`}
        actions={
          <>
            <Button variant="glass" onClick={() => setConfirmDeleteOpen(false)}>
              انصراف
            </Button>
            <Button
              destructive
              onClick={() => {
                setConfirmDeleteOpen(false);
                void deleteTask(task.id);
                onClose();
              }}
            >
              حذف کن
            </Button>
          </>
        }
      />
    </>
  );
}

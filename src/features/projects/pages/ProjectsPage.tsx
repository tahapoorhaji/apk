import { useState, type FormEvent } from 'react';
import { Button, Dialog, Input, Modal, Progress, RadioGroup } from 'glisse';
import { FolderPlus, Plus, Trash2 } from 'lucide-react';
import { useNovaStore } from '../../../app/store';
import { SquircleCard } from '../../../design-system/components/SquircleCard';

const COLOR_ITEMS = [
  { value: '#10b981', label: 'زمردی' },
  { value: '#d4af37', label: 'طلایی' },
  { value: '#38bdf8', label: 'آبی' },
  { value: '#a855f7', label: 'بنفش' },
  { value: '#fb7185', label: 'مرجانی' },
];

export function ProjectsPage() {
  const { projects, tasks, createProject, deleteProject, createTask } = useNovaStore();
  const [modalOpen, setModalOpen] = useState(false);
  const [title, setTitle] = useState('');
  const [color, setColor] = useState(COLOR_ITEMS[0].value);
  const [quickTaskProjectId, setQuickTaskProjectId] = useState<string | null>(null);
  const [quickTaskTitle, setQuickTaskTitle] = useState('');
  const [deleteTarget, setDeleteTarget] = useState<{ id: string; title: string } | null>(null);

  const handleCreate = async (e: FormEvent) => {
    e.preventDefault();
    if (!title.trim()) return;
    await createProject({ title: title.trim(), color });
    setTitle('');
    setModalOpen(false);
  };

  const handleAddProjectTask = async (projectId: string) => {
    if (!quickTaskTitle.trim()) return;
    await createTask({ title: quickTaskTitle.trim(), priority: 'MEDIUM', projectId });
    setQuickTaskTitle('');
    setQuickTaskProjectId(null);
  };

  return (
    <div className="nova-page-shell nova-pan-y">
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <span style={{ fontSize: '0.84rem', color: 'var(--text-secondary)' }}>
          {projects.length} پروژه فعال
        </span>
        <Button
          variant="filled"
          size="md"
          icon={<FolderPlus size={16} strokeWidth={1.5} />}
          onClick={() => setModalOpen(true)}
        >
          پروژه جدید
        </Button>
      </div>

      {projects.length === 0 ? (
        <SquircleCard style={{ padding: 24 }}>
          <div style={{ textAlign: 'center', fontSize: '0.86rem', color: 'var(--text-muted)' }}>
            هنوز پروژه‌ای نساختی. دکمه «پروژه جدید» را بزن.
          </div>
        </SquircleCard>
      ) : (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          {projects.map((prj) => {
            const prjTasks = tasks.filter((t) => t.projectId === prj.id && !t.parentTaskId);
            const doneCount = prjTasks.filter((t) => t.status === 'COMPLETED').length;
            const pct = prjTasks.length > 0 ? Math.round((doneCount / prjTasks.length) * 100) : 0;
            const isAdding = quickTaskProjectId === prj.id;

            return (
              <SquircleCard key={prj.id} style={{ padding: 14 }}>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                      <span style={{ width: 10, height: 10, borderRadius: 9999, background: prj.color }} />
                      <strong style={{ fontSize: '0.96rem' }}>{prj.title}</strong>
                    </div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                      <button
                        type="button"
                        className="nova-row-action primary"
                        aria-label="افزودن ماموریت به پروژه"
                        onClick={() => setQuickTaskProjectId(isAdding ? null : prj.id)}
                      >
                        <Plus size={15} strokeWidth={1.5} />
                      </button>
                      <button
                        type="button"
                        className="nova-row-action danger"
                        aria-label="حذف پروژه"
                        onClick={() => setDeleteTarget({ id: prj.id, title: prj.title })}
                      >
                        <Trash2 size={15} strokeWidth={1.5} />
                      </button>
                    </div>
                  </div>

                  <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                    <div style={{ flex: 1 }}>
                      <Progress aria-label={`پیشرفت ${prj.title}`} value={pct} max={100} />
                    </div>
                    <span style={{ fontSize: '0.74rem', color: 'var(--text-secondary)', fontVariantNumeric: 'tabular-nums' }}>
                      {doneCount}/{prjTasks.length} ({pct}%)
                    </span>
                  </div>

                  {isAdding && (
                    <div style={{ display: 'flex', gap: 8, marginTop: 4 }}>
                      <div style={{ flex: 1 }}>
                        <Input
                          size="md"
                          placeholder="عنوان ماموریت پروژه..."
                          value={quickTaskTitle}
                          onValueChange={setQuickTaskTitle}
                        />
                      </div>
                      <Button variant="filled" size="md" onClick={() => void handleAddProjectTask(prj.id)}>
                        ثبت
                      </Button>
                    </div>
                  )}
                </div>
              </SquircleCard>
            );
          })}
        </div>
      )}

      <Modal open={modalOpen} onOpenChange={setModalOpen} title="ساخت پروژه جدید" size="md">
        <form onSubmit={handleCreate}>
          <Modal.Body style={{ display: 'flex', flexDirection: 'column', gap: 14, padding: '12px 16px' }}>
            <Input
              placeholder="نام پروژه (مثلاً: ساخت بازی، کنکور، سایت)..."
              value={title}
              onValueChange={setTitle}
            />
            <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
              <span style={{ fontSize: '0.8rem', fontWeight: 700, color: 'var(--text-secondary)' }}>رنگ شاخص</span>
              <RadioGroup
                aria-label="رنگ پروژه"
                value={color}
                onValueChange={setColor}
                items={COLOR_ITEMS}
              />
            </div>
          </Modal.Body>
          <Modal.Footer style={{ display: 'flex', gap: 8, justifyContent: 'flex-end', padding: '10px 16px' }}>
            <Button type="button" variant="glass" onClick={() => setModalOpen(false)}>
              انصراف
            </Button>
            <Button type="submit" variant="filled">
              ساخت پروژه
            </Button>
          </Modal.Footer>
        </form>
      </Modal>

      <Dialog
        open={Boolean(deleteTarget)}
        onOpenChange={(open) => {
          if (!open) setDeleteTarget(null);
        }}
        title="حذف پروژه؟"
        description={deleteTarget ? `پروژه «${deleteTarget.title}» حذف خواهد شد.` : undefined}
        actions={
          <>
            <Button variant="glass" onClick={() => setDeleteTarget(null)}>
              انصراف
            </Button>
            <Button
              destructive
              onClick={() => {
                if (deleteTarget) void deleteProject(deleteTarget.id);
                setDeleteTarget(null);
              }}
            >
              حذف کن
            </Button>
          </>
        }
      />
    </div>
  );
}

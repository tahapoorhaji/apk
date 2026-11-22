import { useState, type FormEvent } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import { FolderKanban, Plus, Trash2 } from 'lucide-react';
import { useNovaStore } from '../../../app/store';

const COLORS = ['#10b981', '#d4af37', '#38bdf8', '#a855f7', '#fb7185'];

const containerVars = {
  hidden: { opacity: 0 },
  show: { opacity: 1, transition: { staggerChildren: 0.07 } },
};

const itemVars = {
  hidden: { opacity: 0, y: 20, scale: 0.95 },
  show: { opacity: 1, y: 0, scale: 1 },
};

export function ProjectsPage() {
  const { projects, tasks, createProject, deleteProject, createTask } = useNovaStore();
  const [title, setTitle] = useState('');
  const [color, setColor] = useState(COLORS[0]);
  const [quickTaskProjectId, setQuickTaskProjectId] = useState<string | null>(null);
  const [quickTaskTitle, setQuickTaskTitle] = useState('');

  const handleCreate = async (e: FormEvent) => {
    e.preventDefault();
    if (!title.trim()) return;
    await createProject({ title, color });
    setTitle('');
  };

  const handleAddProjectTask = async (projectId: string) => {
    if (!quickTaskTitle.trim()) return;
    await createTask({ title: quickTaskTitle, priority: 'MEDIUM', projectId });
    setQuickTaskTitle('');
    setQuickTaskProjectId(null);
  };

  return (
    <motion.div className="nova-shell" variants={containerVars} initial="hidden" animate="show">
      <motion.header variants={itemVars} className="page-title-bar">
        <div className="nova-brand-row">
          <FolderKanban size={20} color="var(--emerald-primary)" />
          <h1 className="page-heading">پروژه‌ها</h1>
        </div>
        <span className="nova-date">دسته‌بندی اهداف بزرگ و پیگیری پیشرفت</span>
      </motion.header>

      <motion.form variants={itemVars} className="surface-card liquid-glass-refract" onSubmit={handleCreate}>
        <div className="quick-add-row">
          <input
            className="quick-input"
            placeholder="نام پروژه جدید (مثلاً: ساخت بازی، کنکور، سایت)..."
            value={title}
            onChange={(e) => setTitle(e.target.value)}
          />
          <motion.button whileTap={{ scale: 0.88 }} type="submit" className="quick-submit" title="ساخت پروژه">
            <Plus size={20} />
          </motion.button>
        </div>
        <div className="color-dot-row">
          {COLORS.map((c) => (
            <motion.button
              whileTap={{ scale: 0.85 }}
              key={c}
              type="button"
              className={`color-dot ${color === c ? 'selected' : ''}`}
              style={{ background: c }}
              onClick={() => setColor(c)}
            />
          ))}
        </div>
      </motion.form>

      <section className="task-list">
        <AnimatePresence mode="popLayout">
          {projects.length === 0 ? (
            <motion.div variants={itemVars} className="empty-box surface-card">
              هنوز پروژه‌ای نساختی. اولین پروژه‌ات را بالا وارد کن.
            </motion.div>
          ) : (
            projects.map((prj) => {
              const prjTasks = tasks.filter((t) => t.projectId === prj.id && !t.parentTaskId);
              const doneCount = prjTasks.filter((t) => t.status === 'COMPLETED').length;
              const pct = prjTasks.length > 0 ? Math.round((doneCount / prjTasks.length) * 100) : 0;

              return (
                <motion.div
                  layout
                  initial={{ opacity: 0, y: 18, scale: 0.94 }}
                  animate={{ opacity: 1, y: 0, scale: 1 }}
                  exit={{ opacity: 0, scale: 0.9 }}
                  key={prj.id}
                  className="surface-card project-card"
                >
                  <div className="project-card-top">
                    <div className="nova-brand-row">
                      <span className="project-dot" style={{ background: prj.color }} />
                      <strong style={{ fontSize: '0.98rem' }}>{prj.title}</strong>
                    </div>
                    <div className="task-actions">
                      <motion.button
                        whileTap={{ scale: 0.85 }}
                        className="icon-btn check"
                        onClick={() =>
                          setQuickTaskProjectId(quickTaskProjectId === prj.id ? null : prj.id)
                        }
                        title="افزودن تسک به این پروژه"
                      >
                        <Plus size={15} />
                      </motion.button>
                      <motion.button
                        whileTap={{ scale: 0.85 }}
                        className="icon-btn danger"
                        onClick={() => void deleteProject(prj.id)}
                        title="حذف پروژه"
                      >
                        <Trash2 size={15} />
                      </motion.button>
                    </div>
                  </div>

                  <div className="xp-row">
                    <div className="nova-progress-track">
                      <motion.div
                        className="nova-progress-fill"
                        initial={false}
                        animate={{ width: `${pct}%` }}
                        style={{ background: prj.color }}
                      />
                    </div>
                    <span className="xp-numbers">
                      {doneCount}/{prjTasks.length} ({pct}%)
                    </span>
                  </div>

                  <AnimatePresence>
                    {quickTaskProjectId === prj.id && (
                      <motion.div
                        initial={{ opacity: 0, height: 0, scale: 0.95 }}
                        animate={{ opacity: 1, height: 'auto', scale: 1 }}
                        exit={{ opacity: 0, height: 0, scale: 0.95 }}
                        className="quick-add-row"
                        style={{ marginTop: 4, overflow: 'hidden' }}
                      >
                        <input
                          autoFocus
                          className="quick-input"
                          placeholder="تسک جدید برای این پروژه..."
                          value={quickTaskTitle}
                          onChange={(e) => setQuickTaskTitle(e.target.value)}
                          onKeyDown={(e) => {
                            if (e.key === 'Enter') void handleAddProjectTask(prj.id);
                          }}
                        />
                        <button
                          type="button"
                          className="quick-submit"
                          onClick={() => void handleAddProjectTask(prj.id)}
                        >
                          <Plus size={18} />
                        </button>
                      </motion.div>
                    )}
                  </AnimatePresence>
                </motion.div>
              );
            })
          )}
        </AnimatePresence>
      </section>
    </motion.div>
  );
}
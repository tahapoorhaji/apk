import { useMemo, useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import { Download, Flame, Phone, Search, Settings, Sparkles, Upload } from 'lucide-react';
import { useNovaStore, type TaskFilterTab } from '../../../app/store';
import type { Task } from '../../../domain/entities/Task';
import { formatJalaliDate, nowUtcIso } from '../../../core/utils/date';
import { xpNeededForLevel } from '../../gamification/gamificationEngine';
import { NextActionCard } from '../components/NextActionCard';
import { SettingsModal } from '../components/SettingsModal';
import { QuickCommsDrawer } from '../../comms/components/QuickCommsDrawer';
import { TaskCard } from '../../tasks/components/TaskCard';
import { QuickAddBar } from '../../tasks/components/QuickAddBar';
import { BlockTaskModal } from '../../tasks/components/BlockTaskModal';
import { TaskDetailSheet } from '../../tasks/components/TaskDetailSheet';

const PRIORITY_WEIGHT: Record<Task['priority'], number> = {
  URGENT: 4,
  HIGH: 3,
  MEDIUM: 2,
  LOW: 1,
};

const cascadeContainer = {
  hidden: { opacity: 0 },
  show: {
    opacity: 1,
    transition: { staggerChildren: 0.075, delayChildren: 0.03 },
  },
};

const cascadeItem = {
  hidden: { opacity: 0, y: 26, scale: 0.9 },
  show: {
    opacity: 1,
    y: 0,
    scale: 1,
    transition: { type: 'spring' as const, stiffness: 340, damping: 22 },
  },
};

export function DashboardPage() {
  const {
    tasks,
    activeTab,
    gamification,
    setActiveTab,
    createTask,
    completeTask,
    reopenTask,
    setTaskBlocked,
    deleteTask,
    exportBackup,
    importBackup,
  } = useNovaStore();

  const [blockingTask, setBlockingTask] = useState<Task | null>(null);
  const [selectedTaskId, setSelectedTaskId] = useState<string | null>(null);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [commsOpen, setCommsOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const todayJalali = useMemo(() => formatJalaliDate(nowUtcIso()), []);
  const rootTasks = useMemo(() => tasks.filter((t) => !t.parentTaskId), [tasks]);

  const subtasksMap = useMemo(() => {
    const map = new Map<string, Task[]>();
    for (const t of tasks) {
      if (!t.parentTaskId) continue;
      const list = map.get(t.parentTaskId) ?? [];
      list.push(t);
      map.set(t.parentTaskId, list);
    }
    return map;
  }, [tasks]);

  const filteredRootTasks = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return rootTasks;
    return rootTasks.filter((t) => t.title.toLowerCase().includes(q));
  }, [rootTasks, searchQuery]);

  const activeTasks = useMemo(
    () =>
      filteredRootTasks
        .filter((t) => t.status === 'INBOX' || t.status === 'PLANNED' || t.status === 'IN_PROGRESS')
        .sort((a, b) => PRIORITY_WEIGHT[b.priority] - PRIORITY_WEIGHT[a.priority]),
    [filteredRootTasks]
  );

  const waitingTasks = useMemo(
    () => filteredRootTasks.filter((t) => t.status === 'WAITING' || t.status === 'BLOCKED'),
    [filteredRootTasks]
  );

  const completedTasks = useMemo(
    () => filteredRootTasks.filter((t) => t.status === 'COMPLETED'),
    [filteredRootTasks]
  );

  const nextActionTask = activeTasks[0] ?? null;
  const selectedTask = selectedTaskId ? tasks.find((t) => t.id === selectedTaskId) ?? null : null;

  const neededXP = xpNeededForLevel(gamification.level);
  const xpPercent = Math.min(100, Math.round((gamification.xp / neededXP) * 100));

  const tabs: { id: TaskFilterTab; label: string }[] = [
    { id: 'ACTIVE', label: `فعال (${activeTasks.length})` },
    { id: 'WAITING', label: `در انتظار (${waitingTasks.length})` },
    { id: 'COMPLETED', label: `انجام‌شده (${completedTasks.length})` },
  ];

  const displayedTasks =
    activeTab === 'ACTIVE'
      ? activeTasks
      : activeTab === 'WAITING'
      ? waitingTasks
      : completedTasks;

  return (
    <motion.div
      className="nova-shell"
      variants={cascadeContainer}
      initial="hidden"
      animate="show"
    >
      <motion.header variants={cascadeItem} className="nova-header liquid-glass-refract">
        <div className="nova-header-top">
          <div className="nova-brand">
            <div
              className="nova-brand-row"
              style={{ cursor: 'pointer' }}
              onClick={() => useNovaStore.getState().setActivePage('HUB')}
              title="بازگشت به مرکز فرماندهی NOVA"
            >
              <Sparkles size={19} color="var(--emerald-primary)" />
              <span className="nova-brand-title">NOVA</span>
            </div>
            <span className="nova-date">{todayJalali}</span>
          </div>

          <div className="hud-pills">
            <motion.div
              key={gamification.streak}
              initial={{ scale: 1.3 }}
              animate={{ scale: 1 }}
              className="streak-chip"
              title="استریک روزانه"
            >
              <Flame size={15} />
              <span>{gamification.streak} روز</span>
            </motion.div>
            <motion.button
              whileTap={{ scale: 0.78 }}
              className="icon-btn"
              onClick={() => setCommsOpen(true)}
              title="تلفن و پیامک سریع"
            >
              <Phone size={15} />
            </motion.button>
            <motion.button
              whileTap={{ scale: 0.78 }}
              className="icon-btn"
              onClick={() => setSettingsOpen(true)}
              title="تنظیمات و مدل‌های آفلاین"
            >
              <Settings size={15} />
            </motion.button>
            <motion.button
              whileTap={{ scale: 0.78 }}
              className="icon-btn"
              onClick={() => void exportBackup()}
              title="بکاپ JSON"
            >
              <Download size={15} />
            </motion.button>
            <motion.button
              whileTap={{ scale: 0.78 }}
              className="icon-btn"
              onClick={() => fileInputRef.current?.click()}
              title="بازیابی بکاپ"
            >
              <Upload size={15} />
            </motion.button>
            <input
              ref={fileInputRef}
              type="file"
              accept="application/json"
              style={{ display: 'none' }}
              onChange={(e) => {
                const file = e.target.files?.[0];
                if (file) void importBackup(file);
                e.target.value = '';
              }}
            />
          </div>
        </div>

        <div className="xp-row">
          <span className="level-tag">سطح {gamification.level}</span>
          <div className="nova-progress-track">
            <motion.div
              className="nova-progress-fill"
              style={{ width: '100%', transformOrigin: 'right center', willChange: 'transform' }}
              initial={false}
              animate={{ scaleX: Math.max(0, Math.min(1, xpPercent / 100)) }}
              transition={{ type: 'spring', stiffness: 280, damping: 26 }}
            />
          </div>
          <span className="xp-numbers">
            {gamification.xp} / {neededXP} XP
          </span>
        </div>
      </motion.header>

      <motion.div variants={cascadeItem}>
        <NextActionCard
          task={nextActionTask}
          onComplete={completeTask}
          onBlock={(t) => setBlockingTask(t)}
        />
      </motion.div>

      <motion.div variants={cascadeItem} className="search-bar">
        <Search size={15} color="var(--text-muted)" />
        <input
          className="search-input"
          placeholder="جستجوی سریع در ماموریت‌ها..."
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
        />
      </motion.div>

      <motion.nav variants={cascadeItem} className="nova-tabs">
        {tabs.map((tab) => {
          const isActive = activeTab === tab.id;
          return (
            <motion.button
              whileTap={{ scale: 0.9 }}
              key={tab.id}
              className={`nova-tab ${isActive ? 'active' : ''}`}
              onClick={() => setActiveTab(tab.id)}
            >
              {isActive && (
                <motion.span
                  layoutId="nova-active-tab-pill"
                  className="nova-tab-pill"
                  transition={{ type: 'spring', stiffness: 420, damping: 24 }}
                />
              )}
              {tab.label}
            </motion.button>
          );
        })}
      </motion.nav>

      <motion.section variants={cascadeItem} className="task-list">
        <AnimatePresence mode="popLayout">
          {displayedTasks.length === 0 ? (
            <motion.div
              key="empty"
              initial={{ opacity: 0, scale: 0.9 }}
              animate={{ opacity: 1, scale: 1 }}
              exit={{ opacity: 0, scale: 0.9 }}
              className="empty-box surface-card"
            >
              {activeTab === 'ACTIVE' && 'تسک فعالی وجود ندارد.'}
              {activeTab === 'WAITING' && 'هیچ تسکی در حالت انتظار نیست.'}
              {activeTab === 'COMPLETED' && 'هنوز تسکی تکمیل نشده است.'}
            </motion.div>
          ) : (
            displayedTasks.map((task) => {
              const subs = subtasksMap.get(task.id) ?? [];
              const subsDone = subs.filter((s) => s.status === 'COMPLETED').length;
              return (
                <TaskCard
                  key={task.id}
                  task={task}
                  subtaskCount={subs.length}
                  subtaskDoneCount={subsDone}
                  onOpenDetail={(t) => setSelectedTaskId(t.id)}
                  onComplete={completeTask}
                  onReopen={reopenTask}
                  onBlock={(t) => setBlockingTask(t)}
                  onDelete={deleteTask}
                />
              );
            })
          )}
        </AnimatePresence>
      </motion.section>

      <AnimatePresence>
        {settingsOpen && <SettingsModal onClose={() => setSettingsOpen(false)} />}
        {commsOpen && <QuickCommsDrawer onClose={() => setCommsOpen(false)} />}
      </AnimatePresence>

      <QuickAddBar onAdd={createTask} />

      <AnimatePresence>
        {selectedTask && (
          <TaskDetailSheet
            task={selectedTask}
            subtasks={subtasksMap.get(selectedTask.id) ?? []}
            onClose={() => setSelectedTaskId(null)}
          />
        )}
      </AnimatePresence>

      {blockingTask && (
        <BlockTaskModal
          task={blockingTask}
          onClose={() => setBlockingTask(null)}
          onConfirm={async (reason, waitingFor) => {
            await setTaskBlocked(blockingTask.id, 'WAITING', { reason, waitingFor });
            setBlockingTask(null);
          }}
        />
      )}
    </motion.div>
  );
}
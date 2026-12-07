import { useMemo, useState } from 'react';
import { Progress, SearchField } from 'glisse';
import { NovaSegmentedControl } from '../../../design-system/components/NovaSegmentedControl';
import { Flame } from 'lucide-react';
import { useNovaStore, type TaskFilterTab } from '../../../app/store';
import type { Task } from '../../../domain/entities/Task';
import { formatJalaliDate, nowUtcIso } from '../../../core/utils/date';
import { xpNeededForLevel } from '../../gamification/gamificationEngine';
import { SquircleCard } from '../../../design-system/components/SquircleCard';
import { NextActionCard } from '../components/NextActionCard';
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

export function DashboardPage() {
  const {
    tasks,
    activeTab,
    gamification,
    missionSearchQuery,
    setActiveTab,
    setMissionSearchQuery,
    createTask,
    completeTask,
    reopenTask,
    setTaskBlocked,
    deleteTask,
  } = useNovaStore();

  const [blockingTask, setBlockingTask] = useState<Task | null>(null);
  const [selectedTaskId, setSelectedTaskId] = useState<string | null>(null);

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
    const q = missionSearchQuery.trim().toLowerCase();
    if (!q) return rootTasks;
    return rootTasks.filter((t) => t.title.toLowerCase().includes(q));
  }, [rootTasks, missionSearchQuery]);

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
  const selectedTask = selectedTaskId ? rootTasks.find((t) => t.id === selectedTaskId) ?? null : null;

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
    <div className="nova-page-shell nova-pan-y" style={{ paddingBottom: 110 }}>
      <SquircleCard gold style={{ padding: 14 }}>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
              <span style={{ fontWeight: 800, fontSize: '0.92rem' }}>سطح {gamification.level}</span>
              <span style={{ fontSize: '0.74rem', color: 'var(--text-secondary)' }}>{todayJalali}</span>
            </div>
            <div className="nova-badge gold">
              <Flame size={14} strokeWidth={1.5} />
              <span>{gamification.streak} روز</span>
            </div>
          </div>

          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <div style={{ flex: 1 }}>
              <Progress aria-label="پیشرفت سطح" value={xpPercent} max={100} />
            </div>
            <span style={{ fontSize: '0.74rem', color: 'var(--text-secondary)', fontVariantNumeric: 'tabular-nums' }}>
              {gamification.xp} / {neededXP} XP
            </span>
          </div>
        </div>
      </SquircleCard>

      <NextActionCard
        task={nextActionTask}
        onComplete={completeTask}
        onBlock={(t) => setBlockingTask(t)}
        onEdit={(t) => setSelectedTaskId(t.id)}
      />

      <SearchField
        aria-label="جستجو در ماموریت‌ها"
        size="lg"
        placeholder="جستجوی سریع در ماموریت‌ها..."
        value={missionSearchQuery}
        onValueChange={setMissionSearchQuery}
      />

      <NovaSegmentedControl
        aria-label="فیلتر ماموریت‌ها"
        size="lg"
        value={activeTab}
        onValueChange={(v) => setActiveTab(v as TaskFilterTab)}
        items={tabs.map((t) => ({ value: t.id, label: t.label }))}
      />

      <section style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
        {displayedTasks.length === 0 ? (
          <SquircleCard style={{ padding: 22 }}>
            <div style={{ textAlign: 'center', fontSize: '0.86rem', color: 'var(--text-muted)' }}>
              {activeTab === 'ACTIVE' && 'تسک فعالی وجود ندارد.'}
              {activeTab === 'WAITING' && 'هیچ تسکی در حالت انتظار نیست.'}
              {activeTab === 'COMPLETED' && 'هنوز تسکی تکمیل نشده است.'}
            </div>
          </SquircleCard>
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
      </section>

      <QuickAddBar onAdd={createTask} />

      {selectedTask && (
        <TaskDetailSheet
          task={selectedTask}
          subtasks={subtasksMap.get(selectedTask.id) ?? []}
          onClose={() => setSelectedTaskId(null)}
        />
      )}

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
    </div>
  );
}

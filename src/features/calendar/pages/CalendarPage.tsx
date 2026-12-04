import { useMemo, useState, type FormEvent } from 'react';
import { toGregorian, toJalaali, jalaaliMonthLength } from 'jalaali-js';
import { Button, Glass, Input } from 'glisse';
import { AlertTriangle, CalendarDays, ChevronLeft, ChevronRight, Plus, Sparkles } from 'lucide-react';
import { toast } from 'sonner';
import { useNovaStore } from '../../../app/store';
import { TaskCard } from '../../tasks/components/TaskCard';
import { TaskDetailSheet } from '../../tasks/components/TaskDetailSheet';
import { soundEngine } from '../../../platform/audio/soundEngine';
import { detectScheduleConflict, planOverdueReschedule } from '../../../platform/planning/adaptiveScheduler';
import { SquircleCard } from '../../../design-system/components/SquircleCard';

const JALALI_MONTHS = [
  'فروردین', 'اردیبهشت', 'خرداد', 'تیر', 'مرداد', 'شهریور',
  'مهر', 'آبان', 'آذر', 'دی', 'بهمن', 'اسفند',
];

const WEEKDAYS_SHORT = ['ش', 'ی', 'د', 'س', 'چ', 'پ', 'ج'];

function toLocalDayKey(d: Date): string {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

export function CalendarPage() {
  const { tasks, createTask, updateTask, completeTask, reopenTask, deleteTask, setTaskBlocked } = useNovaStore();
  const today = useMemo(() => new Date(), []);
  const todayJalali = useMemo(() => toJalaali(today), [today]);

  const [viewJy, setViewJy] = useState(todayJalali.jy);
  const [viewJm, setViewJm] = useState(todayJalali.jm);
  const [selectedDate, setSelectedDate] = useState<Date>(() => today);
  const [newTitle, setNewTitle] = useState('');
  const [selectedTaskId, setSelectedTaskId] = useState<string | null>(null);

  const monthDays = useMemo(() => {
    const len = jalaaliMonthLength(viewJy, viewJm);
    const firstG = toGregorian(viewJy, viewJm, 1);
    const firstDate = new Date(firstG.gy, firstG.gm - 1, firstG.gd);
    // Saturday = 0 in Persian week
    const startOffset = (firstDate.getDay() + 1) % 7;

    const cells: Array<{ date: Date | null; jd?: number }> = [];
    for (let i = 0; i < startOffset; i++) cells.push({ date: null });
    for (let jd = 1; jd <= len; jd++) {
      const g = toGregorian(viewJy, viewJm, jd);
      cells.push({ date: new Date(g.gy, g.gm - 1, g.gd), jd });
    }
    return cells;
  }, [viewJy, viewJm]);

  const shiftMonth = (delta: number) => {
    soundEngine.tap();
    let m = viewJm + delta;
    let y = viewJy;
    if (m < 1) {
      m = 12;
      y -= 1;
    } else if (m > 12) {
      m = 1;
      y += 1;
    }
    setViewJy(y);
    setViewJm(m);
  };

  const selectedKey = toLocalDayKey(selectedDate);
  const todayKey = toLocalDayKey(today);

  const tasksByDay = useMemo(() => {
    const map = new Map<string, number>();
    for (const t of tasks) {
      if (t.parentTaskId || !t.scheduledAt) continue;
      const key = toLocalDayKey(new Date(t.scheduledAt));
      map.set(key, (map.get(key) ?? 0) + 1);
    }
    return map;
  }, [tasks]);

  const dayTasks = useMemo(
    () =>
      tasks.filter((t) => {
        if (t.parentTaskId || !t.scheduledAt) return false;
        return toLocalDayKey(new Date(t.scheduledAt)) === selectedKey;
      }),
    [tasks, selectedKey]
  );

  const overduePlan = useMemo(() => planOverdueReschedule(tasks), [tasks]);

  const handleCreateForDay = async (e: FormEvent) => {
    e.preventDefault();
    if (!newTitle.trim()) return;
    const d = new Date(selectedDate);
    d.setHours(9, 0, 0, 0);
    const iso = d.toISOString();
    const conflict = detectScheduleConflict(tasks, iso);
    if (conflict) {
      toast.warning(`تداخل زمانی با «${conflict.title}» — اما ثبت شد.`);
    }
    const ok = await createTask({
      title: newTitle.trim(),
      priority: 'MEDIUM',
      scheduledAt: iso,
    });
    if (ok) setNewTitle('');
  };

  const handleAutoReschedule = async () => {
    if (overduePlan.length === 0) return;
    for (const item of overduePlan) {
      await updateTask({ id: item.task.id, scheduledAt: item.newScheduledAt });
    }
    toast.success(`${overduePlan.length} کار عقب‌افتاده در زمان‌های آزاد چیده شد.`);
  };

  const selectedJ = toJalaali(selectedDate);
  const selectedTask = selectedTaskId ? tasks.find((t) => t.id === selectedTaskId) ?? null : null;
  const selectedSubtasks = selectedTask ? tasks.filter((t) => t.parentTaskId === selectedTask.id) : [];

  return (
    <div className="nova-page-shell nova-pan-y">
      <Glass variant="regular" style={{ borderRadius: 24, padding: 16, display: 'flex', flexDirection: 'column', gap: 12 }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
          <Button
            variant="glass"
            size="md"
            icon={<ChevronRight size={16} strokeWidth={1.5} />}
            aria-label="ماه قبل"
            onClick={() => shiftMonth(-1)}
          />
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <CalendarDays size={17} strokeWidth={1.5} color="var(--accent-primary)" />
            <span style={{ fontWeight: 800, fontSize: '0.96rem' }}>
              {JALALI_MONTHS[viewJm - 1]} {viewJy}
            </span>
          </div>
          <Button
            variant="glass"
            size="md"
            icon={<ChevronLeft size={16} strokeWidth={1.5} />}
            aria-label="ماه بعد"
            onClick={() => shiftMonth(1)}
          />
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(7, 1fr)', gap: 4, textAlign: 'center' }}>
          {WEEKDAYS_SHORT.map((w) => (
            <span key={w} style={{ fontSize: '0.72rem', fontWeight: 700, color: 'var(--text-muted)', paddingBottom: 4 }}>
              {w}
            </span>
          ))}
          {monthDays.map((cell, idx) => {
            if (!cell.date) return <div key={`empty_${idx}`} />;
            const key = toLocalDayKey(cell.date);
            const isSelected = key === selectedKey;
            const isToday = key === todayKey;
            const count = tasksByDay.get(key) ?? 0;

            return (
              <button
                key={key}
                type="button"
                onClick={() => {
                  soundEngine.tap();
                  setSelectedDate(cell.date!);
                }}
                style={{
                  height: 44,
                  borderRadius: 12,
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  justifyContent: 'center',
                  gap: 2,
                  cursor: 'pointer',
                  background: isSelected
                    ? 'var(--accent-primary-muted)'
                    : isToday
                      ? 'rgba(212,175,55,0.12)'
                      : 'rgba(255,255,255,0.03)',
                  border: isSelected
                    ? '1px solid rgba(16,185,129,0.5)'
                    : isToday
                      ? '1px solid var(--luxury-gold-border)'
                      : '1px solid transparent',
                }}
              >
                <span style={{ fontSize: '0.84rem', fontWeight: isSelected || isToday ? 800 : 500 }}>
                  {cell.jd}
                </span>
                {count > 0 && (
                  <span style={{ width: 5, height: 5, borderRadius: 9999, background: 'var(--accent-primary)' }} />
                )}
              </button>
            );
          })}
        </div>
      </Glass>

      {overduePlan.length > 0 && (
        <SquircleCard gold style={{ padding: '10px 14px' }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <AlertTriangle size={16} strokeWidth={1.5} color="var(--luxury-gold)" />
              <span style={{ fontSize: '0.8rem', fontWeight: 600 }}>
                {overduePlan.length} کار عقب‌افتاده داری
              </span>
            </div>
            <Button
              variant="glass"
              size="sm"
              icon={<Sparkles size={13} strokeWidth={1.5} />}
              onClick={() => void handleAutoReschedule()}
            >
              چینش هوشمند
            </Button>
          </div>
        </SquircleCard>
      )}

      <form onSubmit={handleCreateForDay} style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
        <div style={{ flex: 1 }}>
          <Input
            size="lg"
            placeholder={`ماموریت برای ${selectedJ.jd} ${JALALI_MONTHS[selectedJ.jm - 1]}...`}
            value={newTitle}
            onValueChange={setNewTitle}
          />
        </div>
        <Button
          type="submit"
          variant="filled"
          size="lg"
          icon={<Plus size={18} strokeWidth={1.5} />}
          aria-label="افزودن به تقویم"
        />
      </form>

      <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
        {dayTasks.length === 0 ? (
          <SquircleCard style={{ padding: 20 }}>
            <div style={{ textAlign: 'center', color: 'var(--text-muted)', fontSize: '0.84rem' }}>
              برای این روز ماموریتی ثبت نشده است.
            </div>
          </SquircleCard>
        ) : (
          dayTasks.map((t) => (
            <TaskCard
              key={t.id}
              task={t}
              onOpenDetail={(task) => setSelectedTaskId(task.id)}
              onComplete={completeTask}
              onReopen={reopenTask}
              onBlock={(task) => void setTaskBlocked(task.id, 'WAITING', { reason: 'تأخیر' })}
              onDelete={deleteTask}
            />
          ))
        )}
      </div>

      {selectedTask && (
        <TaskDetailSheet
          task={selectedTask}
          subtasks={selectedSubtasks}
          onClose={() => setSelectedTaskId(null)}
        />
      )}
    </div>
  );
}

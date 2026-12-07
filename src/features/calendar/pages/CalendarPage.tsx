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
import { NovaSegmentedControl } from '../../../design-system/components/NovaSegmentedControl';
import { JalaliDayTimeline, type TimelineBlock } from '../components/JalaliDayTimeline';

const JALALI_MONTHS = [
  'فروردین', 'اردیبهشت', 'خرداد', 'تیر', 'مرداد', 'شهریور',
  'مهر', 'آبان', 'آذر', 'دی', 'بهمن', 'اسفند',
];

const WEEKDAYS_SHORT = ['ش', 'ی', 'د', 'س', 'چ', 'پ', 'ج'];

const IRANIAN_HOLIDAYS: Record<string, string> = {
  '1-1': 'جشن نوروز',
  '1-2': 'عید نوروز',
  '1-3': 'عید نوروز',
  '1-4': 'عید نوروز',
  '1-12': 'روز جمهوری اسلامی',
  '1-13': 'روز طبیعت',
  '3-14': 'رحلت امام خمینی',
  '3-15': 'قیام ۱۵ خرداد',
  '11-22': 'پیروزی انقلاب اسلامی',
  '12-29': 'ملی شدن صنعت نفت',
};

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

  const [viewMode, setViewMode] = useState<'MONTH' | 'WEEK' | 'DAY'>('MONTH');
  const [viewJy, setViewJy] = useState(todayJalali.jy);
  const [viewJm, setViewJm] = useState(todayJalali.jm);
  const [selectedDate, setSelectedDate] = useState<Date>(() => today);
  const [newTitle, setNewTitle] = useState('');
  const [selectedTaskId, setSelectedTaskId] = useState<string | null>(null);

  const monthDays = useMemo(() => {
    const len = jalaaliMonthLength(viewJy, viewJm);
    const firstG = toGregorian(viewJy, viewJm, 1);
    const firstDate = new Date(firstG.gy, firstG.gm - 1, firstG.gd);
    const startOffset = (firstDate.getDay() + 1) % 7;

    const cells: Array<{ date: Date | null; jd?: number }> = [];
    for (let i = 0; i < startOffset; i++) cells.push({ date: null });
    for (let jd = 1; jd <= len; jd++) {
      const g = toGregorian(viewJy, viewJm, jd);
      cells.push({ date: new Date(g.gy, g.gm - 1, g.gd), jd });
    }
    return cells;
  }, [viewJy, viewJm]);

  const weekDays = useMemo(() => {
    const offset = (selectedDate.getDay() + 1) % 7; // Saturday = 0
    const start = new Date(selectedDate);
    start.setDate(selectedDate.getDate() - offset);
    return Array.from({ length: 7 }, (_, i) => {
      const d = new Date(start);
      d.setDate(start.getDate() + i);
      const j = toJalaali(d);
      return { date: d, jd: j.jd, jm: j.jm, weekday: WEEKDAYS_SHORT[i] };
    });
  }, [selectedDate]);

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

  const timelineBlocks = useMemo<TimelineBlock[]>(() => {
    return dayTasks
      .map((t) => {
        const d = new Date(t.scheduledAt!);
        if (Number.isNaN(d.getTime())) return null;
        const startMin = d.getHours() * 60 + d.getMinutes();
        const dur = t.estimatedDuration && t.estimatedDuration >= 15 ? t.estimatedDuration : 60;
        return {
          task: t,
          startMin,
          endMin: Math.min(24 * 60, startMin + dur),
        };
      })
      .filter((x): x is TimelineBlock => x !== null);
  }, [dayTasks]);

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

  const handleRescheduleBlock = async (taskId: string, startMin: number) => {
    const next = new Date(selectedDate);
    next.setHours(Math.floor(startMin / 60), startMin % 60, 0, 0);
    await updateTask({ id: taskId, scheduledAt: next.toISOString() });
  };

  const selectedJ = toJalaali(selectedDate);
  const selectedHoliday = IRANIAN_HOLIDAYS[`${selectedJ.jm}-${selectedJ.jd}`];
  const selectedTask = selectedTaskId ? tasks.find((t) => t.id === selectedTaskId) ?? null : null;
  const selectedSubtasks = selectedTask ? tasks.filter((t) => t.parentTaskId === selectedTask.id) : [];

  return (
    <div className="nova-page-shell nova-pan-y" style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
      <NovaSegmentedControl
        aria-label="نمای تقویم"
        items={[
          { value: 'DAY', label: 'روز' },
          { value: 'WEEK', label: 'هفته' },
          { value: 'MONTH', label: 'ماه' },
        ]}
        value={viewMode}
        onValueChange={(v) => setViewMode(v as 'MONTH' | 'WEEK' | 'DAY')}
      />

      {viewMode === 'MONTH' && (
        <Glass variant="regular" style={{ borderRadius: 24, padding: 16, display: 'flex', flexDirection: 'column', gap: 12 }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
            <Button
              variant="glass"
              size="md"
              className="nova-circle-action"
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
              className="nova-circle-action"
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
              const isFriday = cell.date.getDay() === 5;
              const isHoliday = Boolean(IRANIAN_HOLIDAYS[`${viewJm}-${cell.jd}`]) || isFriday;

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
                    color: isHoliday ? '#FCA5A5' : 'inherit',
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
      )}

      {viewMode === 'WEEK' && (
        <Glass variant="regular" style={{ borderRadius: 24, padding: 14, display: 'flex', flexDirection: 'column', gap: 10 }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
            <span style={{ fontWeight: 800, fontSize: '0.92rem' }}>
              هفته {JALALI_MONTHS[selectedJ.jm - 1]} {selectedJ.jy}
            </span>
            {selectedHoliday && (
              <span style={{ fontSize: '0.74rem', color: '#FCA5A5', fontWeight: 700 }}>{selectedHoliday}</span>
            )}
          </div>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(7, 1fr)', gap: 6 }}>
            {weekDays.map((w) => {
              const key = toLocalDayKey(w.date);
              const isSelected = key === selectedKey;
              const count = tasksByDay.get(key) ?? 0;
              return (
                <button
                  key={key}
                  type="button"
                  onClick={() => {
                    soundEngine.tap();
                    setSelectedDate(w.date);
                  }}
                  style={{
                    padding: '8px 4px',
                    borderRadius: 14,
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: 'center',
                    gap: 4,
                    cursor: 'pointer',
                    background: isSelected ? 'var(--accent-primary-muted)' : 'rgba(255,255,255,0.04)',
                    border: isSelected ? '1px solid rgba(16,185,129,0.55)' : '1px solid transparent',
                    color: 'inherit',
                  }}
                >
                  <span style={{ fontSize: '0.68rem', color: 'var(--text-muted)' }}>{w.weekday}</span>
                  <span style={{ fontSize: '0.9rem', fontWeight: 800 }}>{w.jd}</span>
                  {count > 0 && (
                    <span style={{ width: 5, height: 5, borderRadius: 9999, background: 'var(--accent-primary)' }} />
                  )}
                </button>
              );
            })}
          </div>
        </Glass>
      )}

      {viewMode === 'DAY' && (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          <Glass variant="regular" style={{ borderRadius: 20, padding: '10px 14px', display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
            <span style={{ fontWeight: 800, fontSize: '0.92rem' }}>
              {selectedJ.jd} {JALALI_MONTHS[selectedJ.jm - 1]} {selectedJ.jy}
            </span>
            <span style={{ fontSize: '0.76rem', color: selectedHoliday ? '#FCA5A5' : 'var(--text-secondary)' }}>
              {selectedHoliday || `${dayTasks.length} برنامه`}
            </span>
          </Glass>
          <div style={{ maxHeight: '56dvh', overflowY: 'auto', borderRadius: 20 }}>
            <JalaliDayTimeline
              blocks={timelineBlocks}
              onSelectTask={(t) => setSelectedTaskId(t.id)}
              onRescheduleBlock={(id, sMin) => void handleRescheduleBlock(id, sMin)}
            />
          </div>
        </div>
      )}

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
          className="nova-circle-action"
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

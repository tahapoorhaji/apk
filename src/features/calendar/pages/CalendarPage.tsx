import { useMemo, useState, type FormEvent } from 'react';
import { motion } from 'motion/react';
import { CalendarDays, ChevronLeft, ChevronRight, ChevronsLeft, ChevronsRight, Plus } from 'lucide-react';
import { useNovaStore } from '../../../app/store';
import { TaskCard } from '../../tasks/components/TaskCard';
import { soundEngine } from '../../../platform/audio/soundEngine';

function toLocalDayKey(d: Date): string {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

function getJalaliDayNumber(d: Date): string {
  return new Intl.DateTimeFormat('fa-IR-u-ca-persian', { day: 'numeric' }).format(d);
}

function getJalaliWeekdayShort(d: Date): string {
  return new Intl.DateTimeFormat('fa-IR-u-ca-persian', { weekday: 'short' }).format(d);
}

function getJalaliMonthYear(d: Date): string {
  return new Intl.DateTimeFormat('fa-IR-u-ca-persian', {
    month: 'long',
    year: 'numeric',
  }).format(d);
}

const containerVars = {
  hidden: { opacity: 0 },
  show: { opacity: 1, transition: { staggerChildren: 0.07 } },
};

const itemVars = {
  hidden: { opacity: 0, y: 20, scale: 0.95 },
  show: { opacity: 1, y: 0, scale: 1 },
};

export function CalendarPage() {
  const { tasks, createTask, completeTask, reopenTask, deleteTask, setTaskBlocked } = useNovaStore();
  const [anchorDate, setAnchorDate] = useState<Date>(() => new Date());
  const [selectedDate, setSelectedDate] = useState<Date>(() => new Date());
  const [newTitle, setNewTitle] = useState('');

  const shiftDays = (days: number) => {
    soundEngine.tap();
    const next = new Date(anchorDate);
    next.setDate(next.getDate() + days);
    setAnchorDate(next);
    setSelectedDate(next);
  };

  // شبکه ۲۱ روزه حول تاریخ انتخاب‌شده برای انتخاب راحت و سریع
  const daysGrid = useMemo(() => {
    const start = new Date(anchorDate);
    start.setDate(start.getDate() - 7);
    return Array.from({ length: 21 }, (_, i) => {
      const d = new Date(start);
      d.setDate(start.getDate() + i);
      return d;
    });
  }, [anchorDate]);

  const selectedKey = toLocalDayKey(selectedDate);
  const todayKey = toLocalDayKey(new Date());

  const tasksByDay = useMemo(() => {
    const map = new Map<string, number>();
    for (const t of tasks) {
      if (!t.scheduledAt || t.parentTaskId) continue;
      const key = toLocalDayKey(new Date(t.scheduledAt));
      map.set(key, (map.get(key) ?? 0) + 1);
    }
    return map;
  }, [tasks]);

  const selectedDayTasks = useMemo(
    () =>
      tasks.filter(
        (t) => !t.parentTaskId && t.scheduledAt && toLocalDayKey(new Date(t.scheduledAt)) === selectedKey
      ),
    [tasks, selectedKey]
  );

  const handleScheduleForDay = async (e: FormEvent) => {
    e.preventDefault();
    if (!newTitle.trim()) return;
    const target = new Date(selectedDate);
    target.setHours(10, 0, 0, 0);
    await createTask({
      title: newTitle,
      priority: 'MEDIUM',
      scheduledAt: target.toISOString(),
    });
    setNewTitle('');
  };

  return (
    <motion.div className="nova-shell" variants={containerVars} initial="hidden" animate="show">
      <motion.header variants={itemVars} className="page-title-bar">
        <div className="nova-brand-row">
          <CalendarDays size={20} color="var(--emerald-primary)" />
          <h1 className="page-heading">تقویم شمسی</h1>
        </div>
        <span className="nova-date">{getJalaliMonthYear(selectedDate)}</span>
      </motion.header>

      <motion.section variants={itemVars} className="surface-card liquid-glass-refract">
        <div className="cal-nav-row">
          <div style={{ display: 'flex', gap: 5 }}>
            <button className="icon-btn" onClick={() => shiftDays(-365)} title="سال قبل">
              <ChevronsRight size={15} />
            </button>
            <button className="icon-btn" onClick={() => shiftDays(-30)} title="ماه قبل">
              <ChevronRight size={15} />
            </button>
          </div>

          <button
            className="prio-pill active"
            onClick={() => {
              soundEngine.tap();
              const now = new Date();
              setAnchorDate(now);
              setSelectedDate(now);
            }}
          >
            امروز
          </button>

          <div style={{ display: 'flex', gap: 5 }}>
            <button className="icon-btn" onClick={() => shiftDays(30)} title="ماه بعد">
              <ChevronLeft size={15} />
            </button>
            <button className="icon-btn" onClick={() => shiftDays(365)} title="سال بعد">
              <ChevronsLeft size={15} />
            </button>
          </div>
        </div>

        <div className="cal-grid">
          {daysGrid.map((d) => {
            const key = toLocalDayKey(d);
            const isSelected = key === selectedKey;
            const isToday = key === todayKey;
            const count = tasksByDay.get(key) ?? 0;

            return (
              <button
                key={key}
                className={`cal-day-cell ${isSelected ? 'selected' : ''} ${isToday ? 'today' : ''}`}
                onClick={() => {
                  soundEngine.tap();
                  setSelectedDate(d);
                }}
              >
                {isSelected && (
                  <motion.span
                    layoutId="cal-liquid-day-pill"
                    className="cal-day-morph-pill"
                    transition={{ type: 'spring', stiffness: 450, damping: 30 }}
                  />
                )}
                <span className="cal-weekday">{getJalaliWeekdayShort(d)}</span>
                <span className="cal-daynum">{getJalaliDayNumber(d)}</span>
                {count > 0 && <span className="cal-dot" />}
              </button>
            );
          })}
        </div>
      </motion.section>

      <motion.form variants={itemVars} className="surface-card" onSubmit={handleScheduleForDay}>
        <div className="quick-add-row">
          <input
            className="quick-input"
            placeholder="برنامه‌ریزی تسک برای این روز..."
            value={newTitle}
            onChange={(e) => setNewTitle(e.target.value)}
          />
          <button type="submit" className="quick-submit">
            <Plus size={20} />
          </button>
        </div>
      </motion.form>

      <motion.section variants={itemVars} className="task-list">
        {selectedDayTasks.length === 0 ? (
          <div className="empty-box surface-card">
            برای این روز هنوز تسک زمان‌بندی‌شده‌ای ثبت نشده.
          </div>
        ) : (
          selectedDayTasks.map((task) => (
            <TaskCard
              key={task.id}
              task={task}
              onComplete={completeTask}
              onReopen={reopenTask}
              onBlock={(t) =>
                void setTaskBlocked(t.id, 'WAITING', { reason: 'تأخیر در برنامه روزانه' })
              }
              onDelete={deleteTask}
            />
          ))
        )}
      </motion.section>
    </motion.div>
  );
}
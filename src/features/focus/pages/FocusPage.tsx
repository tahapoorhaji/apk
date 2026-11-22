import { useEffect, useMemo, useRef, useState } from 'react';
import { motion } from 'motion/react';
import { CheckCircle2, Pause, Play, RotateCcw, Timer } from 'lucide-react';
import { useNovaStore } from '../../../app/store';
import { soundEngine } from '../../../platform/audio/soundEngine';
import { haptics } from '../../../platform/haptics/haptics';

const PRESETS = [
  { label: '۱۵ دقیقه', seconds: 15 * 60 },
  { label: '۲۵ دقیقه', seconds: 25 * 60 },
  { label: '۴۵ دقیقه', seconds: 45 * 60 },
];

const containerVars = {
  hidden: { opacity: 0 },
  show: { opacity: 1, transition: { staggerChildren: 0.08 } },
};

const itemVars = {
  hidden: { opacity: 0, y: 22, scale: 0.94 },
  show: { opacity: 1, y: 0, scale: 1 },
};

export function FocusPage() {
  const { tasks, completeTask, showIsland } = useNovaStore();
  const activeTasks = useMemo(
    () =>
      tasks.filter(
        (t) => !t.parentTaskId && (t.status === 'INBOX' || t.status === 'PLANNED' || t.status === 'IN_PROGRESS')
      ),
    [tasks]
  );

  const [selectedTaskId, setSelectedTaskId] = useState<string>('');
  const [totalSeconds, setTotalSeconds] = useState<number>(25 * 60);
  const [remaining, setRemaining] = useState<number>(25 * 60);
  const [running, setRunning] = useState<boolean>(false);
  const timerRef = useRef<number | null>(null);

  const effectiveTaskId = selectedTaskId || activeTasks[0]?.id || '';
  const selectedTask = activeTasks.find((t) => t.id === effectiveTaskId) ?? null;

  useEffect(() => {
    if (!running) return;
    timerRef.current = window.setInterval(() => {
      setRemaining((prev) => {
        if (prev <= 1) {
          if (timerRef.current) window.clearInterval(timerRef.current);
          setRunning(false);
          soundEngine.levelUp();
          void haptics.success();
          showIsland('جلسه فوکوس با موفقیت تمام شد!');
          return 0;
        }
        return prev - 1;
      });
    }, 1000);

    return () => {
      if (timerRef.current) window.clearInterval(timerRef.current);
    };
  }, [running, showIsland]);

  const mins = String(Math.floor(remaining / 60)).padStart(2, '0');
  const secs = String(remaining % 60).padStart(2, '0');
  const progress = totalSeconds > 0 ? 1 - remaining / totalSeconds : 0;
  const radius = 92;
  const circumference = 2 * Math.PI * radius;

  const selectPreset = (seconds: number) => {
    setRunning(false);
    setTotalSeconds(seconds);
    setRemaining(seconds);
    soundEngine.tap();
    void haptics.light();
  };

  return (
    <motion.div className="nova-shell" variants={containerVars} initial="hidden" animate="show">
      <motion.header variants={itemVars} className="page-title-bar">
        <div className="nova-brand-row">
          <Timer size={20} color="var(--emerald-primary)" />
          <h1 className="page-heading">اتاق فوکوس عمیق</h1>
        </div>
        <span className="nova-date">بدون حواس‌پرتی، فقط یک ماموریت</span>
      </motion.header>

      <motion.section
        variants={itemVars}
        animate={{ scale: running ? 1.02 : 1 }}
        className="focus-stage liquid-glass-refract"
      >
        <div className="focus-ring-wrap">
          <svg width="216" height="216" viewBox="0 0 216 216">
            <circle
              cx="108"
              cy="108"
              r={radius}
              fill="none"
              stroke="rgba(255,255,255,0.08)"
              strokeWidth="10"
            />
            <motion.circle
              cx="108"
              cy="108"
              r={radius}
              fill="none"
              stroke="url(#focusGrad)"
              strokeWidth="10"
              strokeLinecap="round"
              strokeDasharray={circumference}
              animate={{ strokeDashoffset: circumference * (1 - progress) }}
              transition={{ duration: 0.45, ease: 'easeOut' }}
              transform="rotate(-90 108 108)"
            />
            <defs>
              <linearGradient id="focusGrad" x1="0%" y1="0%" x2="100%" y2="100%">
                <stop offset="0%" stopColor="#10b981" />
                <stop offset="100%" stopColor="#d4af37" />
              </linearGradient>
            </defs>
          </svg>
          <div className="focus-time-readout">
            <motion.span
              key={`${mins}:${secs}`}
              initial={{ scale: 0.96 }}
              animate={{ scale: 1 }}
              className="focus-digits"
            >
              {mins}:{secs}
            </motion.span>
            <span className="focus-state-label">{running ? 'در حال تمرکز عمیق' : 'آماده شروع'}</span>
          </div>
        </div>

        {/* پریست‌های مرفینگ اپل‌استایل */}
        <div className="preset-row morph-preset-bar">
          {PRESETS.map((p) => {
            const active = totalSeconds === p.seconds;
            return (
              <button
                key={p.seconds}
                className={`morph-preset-btn ${active ? 'active' : ''}`}
                onClick={() => selectPreset(p.seconds)}
              >
                {active && (
                  <motion.span
                    layoutId="focus-preset-pill"
                    className="morph-preset-pill"
                    transition={{ type: 'spring', stiffness: 460, damping: 32 }}
                  />
                )}
                {p.label}
              </button>
            );
          })}
        </div>

        <div className="focus-controls">
          <motion.button
            layout
            whileTap={{ scale: 0.94 }}
            className="btn-emerald"
            onClick={() => {
              soundEngine.tap();
              void haptics.light();
              setRunning((r) => !r);
            }}
          >
            {running ? <Pause size={18} /> : <Play size={18} />}
            <span>{running ? 'توقف موقت' : 'شروع فوکوس'}</span>
          </motion.button>

          <motion.button
            whileTap={{ scale: 0.88, rotate: -90 }}
            className="icon-btn"
            style={{ width: 46, height: 46 }}
            onClick={() => {
              setRunning(false);
              setRemaining(totalSeconds);
              soundEngine.tap();
            }}
            title="ریست تایمر"
          >
            <RotateCcw size={18} />
          </motion.button>
        </div>
      </motion.section>

      <motion.section variants={itemVars} className="surface-card">
        <div className="card-section-title">ماموریت انتخاب‌شده برای این جلسه</div>
        {activeTasks.length === 0 ? (
          <p className="nova-date">تسک فعالی وجود ندارد؛ از صفحه «امروز» یک ماموریت بساز.</p>
        ) : (
          <>
            <select
              className="modal-field"
              value={effectiveTaskId}
              onChange={(e) => setSelectedTaskId(e.target.value)}
            >
              {activeTasks.map((t) => (
                <option key={t.id} value={t.id} style={{ background: '#10141c' }}>
                  {t.title}
                </option>
              ))}
            </select>
            {selectedTask && (
              <motion.button
                whileTap={{ scale: 0.96 }}
                className="btn-gold-outline"
                style={{ width: '100%' }}
                onClick={() => {
                  setRunning(false);
                  void completeTask(selectedTask.id);
                }}
              >
                <CheckCircle2 size={16} />
                <span>اتمام این ماموریت و دریافت XP</span>
              </motion.button>
            )}
          </>
        )}
      </motion.section>
    </motion.div>
  );
}
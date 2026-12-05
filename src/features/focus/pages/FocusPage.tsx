import { useEffect, useMemo, useRef, useState } from 'react';
import { Button, Glass, Stepper } from 'glisse';
import { NovaSegmentedControl } from '../../../design-system/components/NovaSegmentedControl';
import { NovaMenuSelect } from '../../../design-system/components/NovaMenuSelect';
import { CheckCircle2, Pause, Play, RotateCcw } from 'lucide-react';
import { toast } from 'sonner';
import { useNovaStore } from '../../../app/store';
import { soundEngine } from '../../../platform/audio/soundEngine';
import { haptics } from '../../../platform/haptics/haptics';
import { SquircleCard } from '../../../design-system/components/SquircleCard';

const PRESETS = [
  { value: '15', label: '۱۵ دقیقه', seconds: 15 * 60 },
  { value: '25', label: '۲۵ دقیقه', seconds: 25 * 60 },
  { value: '45', label: '۴۵ دقیقه', seconds: 45 * 60 },
];

export function FocusPage() {
  const { tasks, completeTask } = useNovaStore();
  const activeTasks = useMemo(
    () =>
      tasks.filter(
        (t) => !t.parentTaskId && (t.status === 'INBOX' || t.status === 'PLANNED' || t.status === 'IN_PROGRESS')
      ),
    [tasks]
  );

  const [selectedTaskId, setSelectedTaskId] = useState<string>('');
  const [minutes, setMinutes] = useState<number>(25);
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
          toast.success('جلسه فوکوس با موفقیت تمام شد!');
          return 0;
        }
        return prev - 1;
      });
    }, 1000);

    return () => {
      if (timerRef.current) window.clearInterval(timerRef.current);
    };
  }, [running]);

  const mins = String(Math.floor(remaining / 60)).padStart(2, '0');
  const secs = String(remaining % 60).padStart(2, '0');
  const progress = totalSeconds > 0 ? 1 - remaining / totalSeconds : 0;
  const radius = 92;
  const circumference = 2 * Math.PI * radius;

  const applyMinutes = (m: number) => {
    const clamped = Math.max(5, Math.min(120, m));
    setRunning(false);
    setMinutes(clamped);
    setTotalSeconds(clamped * 60);
    setRemaining(clamped * 60);
    soundEngine.tap();
    void haptics.light();
  };

  return (
    <div className="nova-page-shell nova-pan-y">
      <Glass
        variant="regular"
        style={{
          borderRadius: 28,
          padding: 20,
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          gap: 16,
        }}
      >
        <div style={{ position: 'relative', width: 216, height: 216, display: 'grid', placeItems: 'center' }}>
          <svg width="216" height="216" viewBox="0 0 216 216" style={{ transform: 'rotate(-90deg)' }}>
            <circle cx="108" cy="108" r={radius} fill="none" stroke="rgba(255,255,255,0.08)" strokeWidth="10" />
            <circle
              cx="108"
              cy="108"
              r={radius}
              fill="none"
              stroke="var(--accent-primary)"
              strokeWidth="10"
              strokeLinecap="round"
              strokeDasharray={circumference}
              strokeDashoffset={circumference * (1 - progress)}
              style={{ transition: 'stroke-dashoffset 0.35s ease' }}
            />
          </svg>
          <div style={{ position: 'absolute', display: 'flex', flexDirection: 'column', alignItems: 'center' }}>
            <span style={{ fontSize: '2.4rem', fontWeight: 800, fontVariantNumeric: 'tabular-nums' }}>
              {mins}:{secs}
            </span>
            <span style={{ fontSize: '0.76rem', color: 'var(--text-secondary)' }}>
              {running ? 'در حال تمرکز' : 'آماده شروع'}
            </span>
          </div>
        </div>

        <NovaSegmentedControl
          aria-label="مدت زمان فوکوس"
          size="md"
          value={PRESETS.some((p) => Number(p.value) === minutes) ? String(minutes) : null}
          onValueChange={(v) => applyMinutes(Number(v))}
          items={PRESETS.map((p) => ({ value: p.value, label: p.label }))}
        />

        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
          <span style={{ fontSize: '0.8rem', color: 'var(--text-secondary)' }}>تنظیم دستی ({minutes} دقیقه):</span>
          <Stepper
            aria-label="تنظیم دقیقه فوکوس"
            size="md"
            min={5}
            max={120}
            step={5}
            value={minutes}
            onValueChange={applyMinutes}
          />
        </div>

        <div style={{ display: 'flex', gap: 10 }}>
          <Button
            variant="filled"
            size="lg"
            icon={running ? <Pause size={18} strokeWidth={1.5} /> : <Play size={18} strokeWidth={1.5} />}
            onClick={() => {
              soundEngine.tap();
              setRunning((r) => !r);
            }}
          >
            {running ? 'توقف' : 'شروع فوکوس'}
          </Button>
          <Button
            variant="glass"
            size="lg"
            icon={<RotateCcw size={18} strokeWidth={1.5} />}
            aria-label="بازنشانی تایمر"
            onClick={() => applyMinutes(minutes)}
          />
        </div>
      </Glass>

      <SquircleCard style={{ padding: 14 }}>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          <span style={{ fontWeight: 700, fontSize: '0.88rem' }}>ماموریت فعال در این جلسه</span>
          {activeTasks.length === 0 ? (
            <span style={{ fontSize: '0.82rem', color: 'var(--text-muted)' }}>
              ماموریت فعالی برای انتخاب وجود ندارد.
            </span>
          ) : (
            <>
              <NovaMenuSelect
                aria-label="انتخاب ماموریت فوکوس"
                value={effectiveTaskId}
                onValueChange={setSelectedTaskId}
                items={activeTasks.map((t) => ({ value: t.id, label: t.title }))}
              />
              {selectedTask && (
                <Button
                  variant="glass"
                  size="md"
                  icon={<CheckCircle2 size={16} strokeWidth={1.5} />}
                  onClick={() => {
                    void completeTask(selectedTask.id);
                    setRunning(false);
                  }}
                >
                  تکمیل «{selectedTask.title}»
                </Button>
              )}
            </>
          )}
        </div>
      </SquircleCard>
    </div>
  );
}

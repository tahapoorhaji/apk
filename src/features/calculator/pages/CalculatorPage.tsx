import { useRef, useState } from 'react';
import { motion } from 'motion/react';
import { Button, Glass, Sheet } from 'glisse';
import { FlaskConical, History } from 'lucide-react';
import { toast } from 'sonner';
import { formatMathResult, safeEvaluateMath } from '../evalMath';
import { hapticService } from '../../../platform/haptics/hapticService';

interface CalcHistoryEntry {
  id: string;
  expr: string;
  result: string;
}

const HISTORY_KEY = 'nova_calc_history_v1';

function loadHistory(): CalcHistoryEntry[] {
  try {
    const raw = window.localStorage.getItem(HISTORY_KEY);
    return raw ? (JSON.parse(raw) as CalcHistoryEntry[]) : [];
  } catch {
    return [];
  }
}

function saveHistory(list: CalcHistoryEntry[]): void {
  try {
    window.localStorage.setItem(HISTORY_KEY, JSON.stringify(list.slice(0, 30)));
  } catch {
    // Ignore
  }
}

const SCIENTIFIC_KEYS = [
  'sin(', 'cos(', 'tan(', 'DEG',
  'ln(', 'log(', '√(', '^',
  '(', ')', 'π', 'e',
];

export function CalculatorPage() {
  const [expr, setExpr] = useState('0');
  const [resultPreview, setResultPreview] = useState<string>('');
  const [angleMode, setAngleMode] = useState<'DEG' | 'RAD'>('DEG');
  const [scientificOpen, setScientificOpen] = useState(false);
  const [historyOpen, setHistoryOpen] = useState(false);
  const [history, setHistory] = useState<CalcHistoryEntry[]>(() => loadHistory());
  const [activeOp, setActiveOp] = useState<string | null>(null);
  const swipeStartX = useRef<number | null>(null);

  const appendToken = (tok: string) => {
    hapticService.trigger('selection');
    setActiveOp(['+', '−', '×', '÷'].includes(tok) ? tok : null);
    setExpr((prev) => {
      const next = prev === '0' && !['.', '+', '−', '×', '÷', '^', ')'].includes(tok) ? tok : prev + tok;
      try {
        const val = safeEvaluateMath(next, angleMode);
        setResultPreview(formatMathResult(val));
      } catch {
        setResultPreview('');
      }
      return next;
    });
  };

  const handleBackspace = () => {
    hapticService.trigger('selection');
    setExpr((prev) => {
      const next = prev.length <= 1 ? '0' : prev.slice(0, -1);
      try {
        setResultPreview(formatMathResult(safeEvaluateMath(next, angleMode)));
      } catch {
        setResultPreview('');
      }
      return next;
    });
  };

  const handleClear = () => {
    hapticService.trigger('light');
    setExpr('0');
    setResultPreview('');
    setActiveOp(null);
  };

  const handleEquals = () => {
    hapticService.trigger('medium');
    try {
      const val = safeEvaluateMath(expr, angleMode);
      const formatted = formatMathResult(val);
      const nextHist = [{ id: `${Date.now()}`, expr, result: formatted }, ...history].slice(0, 30);
      setHistory(nextHist);
      saveHistory(nextHist);
      setExpr(formatted);
      setResultPreview('');
      setActiveOp(null);
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'عبارت نامعتبر');
    }
  };

  const applyConversion = (label: string, factor: (v: number) => number) => {
    try {
      const val = safeEvaluateMath(expr, angleMode);
      const converted = formatMathResult(factor(val));
      toast.info(`${label}: ${converted}`);
      setExpr(converted);
      setResultPreview('');
    } catch {
      toast.error('عدد معتبری وارد نشده است');
    }
  };

  const keypadRows: Array<Array<{ label: string; kind: 'util' | 'num' | 'op' | 'eq'; span2?: boolean }>> = [
    [
      { label: expr === '0' ? 'AC' : 'C', kind: 'util' },
      { label: '⌫', kind: 'util' },
      { label: '%', kind: 'util' },
      { label: '÷', kind: 'op' },
    ],
    [
      { label: '7', kind: 'num' },
      { label: '8', kind: 'num' },
      { label: '9', kind: 'num' },
      { label: '×', kind: 'op' },
    ],
    [
      { label: '4', kind: 'num' },
      { label: '5', kind: 'num' },
      { label: '6', kind: 'num' },
      { label: '−', kind: 'op' },
    ],
    [
      { label: '1', kind: 'num' },
      { label: '2', kind: 'num' },
      { label: '3', kind: 'num' },
      { label: '+', kind: 'op' },
    ],
    [
      { label: '±', kind: 'num' },
      { label: '0', kind: 'num' },
      { label: '.', kind: 'num' },
      { label: '=', kind: 'eq' },
    ],
  ];

  return (
    <div
      className="nova-page-shell nova-pan-y"
      style={{
        display: 'flex',
        flexDirection: 'column',
        justifyContent: 'space-between',
        gap: 10,
        minHeight: 'calc(100dvh - 108px)',
        width: '100%',
        maxWidth: '100%',
        boxSizing: 'border-box',
      }}
    >
      {/* Top Bar: History & Scientific Toggle + Quick Conversions */}
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
        <div style={{ display: 'flex', gap: 6 }}>
          <Button
            variant="glass"
            size="sm"
            className="nova-circle-action"
            icon={<History size={16} />}
            aria-label="تاریخچه محاسبات"
            onClick={() => setHistoryOpen(true)}
          />
          <Button
            variant={scientificOpen ? 'filled' : 'glass'}
            size="sm"
            className="nova-circle-action"
            icon={<FlaskConical size={16} />}
            aria-label="حالت علمی"
            onClick={() => setScientificOpen((v) => !v)}
          />
        </div>

        <div data-qa-overflow-ok="true" style={{ display: 'flex', gap: 6, overflowX: 'auto', maxWidth: '72%' }}>
          <Button variant="glass" size="sm" onClick={() => applyConversion('تومان ← ریال', (v) => v * 10)}>
            تومان←ریال
          </Button>
          <Button variant="glass" size="sm" onClick={() => applyConversion('ریال ← تومان', (v) => v / 10)}>
            ریال←تومان
          </Button>
          <Button variant="glass" size="sm" onClick={() => applyConversion('کیلومتر ← مایل', (v) => v * 0.621371)}>
            km←mi
          </Button>
          <Button variant="glass" size="sm" onClick={() => applyConversion('°C ← °F', (v) => (v * 9) / 5 + 32)}>
            °C←°F
          </Button>
        </div>
      </div>

      {/* Readout Display (strict LTR, tabular-nums, swipe-to-delete) */}
      <Glass
        variant="regular"
        style={{
          borderRadius: 24,
          padding: '16px 18px',
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'flex-end',
          justifyContent: 'flex-end',
          minHeight: 112,
          direction: 'ltr',
          fontVariantNumeric: 'tabular-nums',
          overflow: 'hidden',
        }}
      >
        <div
          onPointerDown={(e) => {
            swipeStartX.current = e.clientX;
          }}
          onPointerUp={(e) => {
            if (swipeStartX.current !== null && Math.abs(e.clientX - swipeStartX.current) > 35) {
              handleBackspace();
            }
            swipeStartX.current = null;
          }}
          data-qa="calc-display"
          style={{
            width: '100%',
            textAlign: 'right',
            fontSize: expr.length > 12 ? '1.85rem' : '2.7rem',
            fontWeight: 600,
            lineHeight: 1.15,
            overflow: 'hidden',
            textOverflow: 'ellipsis',
            whiteSpace: 'nowrap',
            cursor: 'grab',
          }}
        >
          {expr}
        </div>
        {resultPreview && resultPreview !== expr && (
          <div style={{ fontSize: '1rem', color: 'var(--text-muted)', marginTop: 4 }}>
            = {resultPreview}
          </div>
        )}
      </Glass>

      {/* Expandable Scientific Panel */}
      {scientificOpen && (
        <div
          dir="ltr"
          style={{
            display: 'grid',
            gridTemplateColumns: 'repeat(4, minmax(0, 1fr))',
            gap: 8,
          }}
        >
          {SCIENTIFIC_KEYS.map((sk) => (
            <Button
              key={sk}
              variant="glass"
              size="sm"
              onClick={() => {
                if (sk === 'DEG') {
                  setAngleMode((m) => (m === 'DEG' ? 'RAD' : 'DEG'));
                } else {
                  appendToken(sk);
                }
              }}
            >
              {sk === 'DEG' ? angleMode : sk}
            </Button>
          ))}
        </div>
      )}

      {/* iOS 26 Circular Liquid Glass Keypad (strictly LTR) */}
      <div
        dir="ltr"
        style={{
          display: 'grid',
          gridTemplateColumns: 'repeat(4, clamp(62px, 18vw, 74px))',
          justifyContent: 'center',
          gap: '10px 12px',
          paddingBottom: 8,
        }}
      >
        {keypadRows.flat().map((btn) => {
          const isOp = btn.kind === 'op';
          const isEq = btn.kind === 'eq';
          const isUtil = btn.kind === 'util';
          const isActiveOp = isOp && activeOp === btn.label;

          const tint =
            isEq || isOp
              ? isActiveOp
                ? 'rgba(255, 255, 255, 0.85)'
                : 'rgba(245, 158, 11, 0.72)'
              : isUtil
                ? 'rgba(148, 163, 184, 0.28)'
                : undefined;

          return (
            <motion.button
              key={btn.label}
              type="button"
              aria-label={btn.label}
              whileTap={{ scale: 0.88 }}
              transition={{ type: 'spring', stiffness: 520, damping: 24, mass: 0.6 }}
              onClick={() => {
                if (btn.label === 'AC' || btn.label === 'C') handleClear();
                else if (btn.label === '⌫') handleBackspace();
                else if (btn.label === '=') handleEquals();
                else if (btn.label === '±') {
                  setExpr((p) => (p.startsWith('-') ? p.slice(1) : p === '0' ? '0' : `-${p}`));
                } else {
                  appendToken(btn.label);
                }
              }}
              style={{
                width: 'clamp(62px, 18vw, 74px)',
                height: 'clamp(62px, 18vw, 74px)',
                borderRadius: 9999,
                padding: 0,
                border: 'none',
                background: 'transparent',
                color: isActiveOp ? '#111827' : 'inherit',
                cursor: 'pointer',
              }}
            >
              <Glass
                variant="regular"
                interactive
                tint={tint}
                style={{
                  width: '100%',
                  height: '100%',
                  borderRadius: 9999,
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  fontSize: isOp || isEq ? '1.6rem' : '1.45rem',
                  fontWeight: 600,
                }}
              >
                {btn.label}
              </Glass>
            </motion.button>
          );
        })}
      </div>

      {/* History Tape Sheet */}
      <Sheet open={historyOpen} onOpenChange={setHistoryOpen} title="تاریخچه محاسبات">
        <div data-qa="overlay" style={{ display: 'flex', flexDirection: 'column', gap: 10, padding: '8px 4px' }}>
          {history.length === 0 ? (
            <div style={{ textAlign: 'center', color: 'var(--text-muted)', padding: 20 }}>
              هنوز محاسبه‌ای ثبت نشده است.
            </div>
          ) : (
            history.map((item) => (
              <Glass
                key={item.id}
                variant="regular"
                style={{ borderRadius: 16, padding: '10px 14px', cursor: 'pointer', direction: 'ltr' }}
                onClick={() => {
                  setExpr(item.result);
                  setHistoryOpen(false);
                }}
              >
                <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>{item.expr}</div>
                <div style={{ fontSize: '1.1rem', fontWeight: 700 }}>= {item.result}</div>
              </Glass>
            ))
          )}
        </div>
      </Sheet>
    </div>
  );
}

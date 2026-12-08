import { useMemo, useRef, useState } from 'react';
import { motion } from 'motion/react';
import { Button, Glass, Sheet } from 'glisse';
import { ArrowUpDown, History, Wallet } from 'lucide-react';
import { toast } from 'sonner';
import { formatMathResult, safeEvaluateMath } from '../evalMath';
import { hapticService } from '../../../platform/haptics/hapticService';
import { NovaSegmentedControl } from '../../../design-system/components/NovaSegmentedControl';
import { NovaMenuSelect } from '../../../design-system/components/NovaMenuSelect';
import { useNovaStore } from '../../../app/store';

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

const SCIENTIFIC_KEYS: Array<{ label: string; token: string }> = [
  { label: '(', token: '(' },
  { label: ')', token: ')' },
  { label: 'x²', token: '^2' },
  { label: 'xʸ', token: '^' },
  { label: '√', token: '√(' },
  { label: 'sin', token: 'sin(' },
  { label: 'cos', token: 'cos(' },
  { label: 'tan', token: 'tan(' },
  { label: 'ln', token: 'ln(' },
  { label: 'log', token: 'log(' },
  { label: 'π', token: 'π' },
  { label: 'e', token: 'e' },
  { label: '1/x', token: 'RECIP' },
  { label: '%', token: '%' },
  { label: '!', token: 'FACT' },
];

type UnitCategory = 'currency' | 'length' | 'weight' | 'temp' | 'data';

interface UnitDef {
  id: string;
  label: string;
  toBase: (v: number) => number;
  fromBase: (v: number) => number;
}

const UNIT_CATEGORIES: Array<{ id: UnitCategory; label: string; units: UnitDef[]; note?: string }> = [
  {
    id: 'currency',
    label: 'ارز و پول',
    note: 'نرخ مرجع آفلاین (۱ USD ≈ ۶۸,۰۰۰ تومان · ۱ EUR ≈ ۷۳,۵۰۰ تومان)',
    units: [
      { id: 'toman', label: 'تومان', toBase: (v) => v, fromBase: (v) => v },
      { id: 'rial', label: 'ریال', toBase: (v) => v / 10, fromBase: (v) => v * 10 },
      { id: 'usd', label: 'دلار USD', toBase: (v) => v * 68000, fromBase: (v) => v / 68000 },
      { id: 'eur', label: 'یورو EUR', toBase: (v) => v * 73500, fromBase: (v) => v / 73500 },
    ],
  },
  {
    id: 'length',
    label: 'طول',
    units: [
      { id: 'km', label: 'کیلومتر', toBase: (v) => v * 1000, fromBase: (v) => v / 1000 },
      { id: 'm', label: 'متر', toBase: (v) => v, fromBase: (v) => v },
      { id: 'mi', label: 'مایل', toBase: (v) => v * 1609.344, fromBase: (v) => v / 1609.344 },
    ],
  },
  {
    id: 'weight',
    label: 'وزن',
    units: [
      { id: 'kg', label: 'کیلوگرم', toBase: (v) => v * 1000, fromBase: (v) => v / 1000 },
      { id: 'g', label: 'گرم', toBase: (v) => v, fromBase: (v) => v },
      { id: 'lb', label: 'پوند', toBase: (v) => v * 453.59237, fromBase: (v) => v / 453.59237 },
    ],
  },
  {
    id: 'temp',
    label: 'دما',
    units: [
      { id: 'c', label: 'سانتیگراد °C', toBase: (v) => v, fromBase: (v) => v },
      { id: 'f', label: 'فارنهایت °F', toBase: (v) => ((v - 32) * 5) / 9, fromBase: (v) => (v * 9) / 5 + 32 },
    ],
  },
  {
    id: 'data',
    label: 'حجم داده',
    units: [
      { id: 'mb', label: 'مگابایت MB', toBase: (v) => v, fromBase: (v) => v },
      { id: 'gb', label: 'گیگابایت GB', toBase: (v) => v * 1024, fromBase: (v) => v / 1024 },
    ],
  },
];

export function CalculatorPage() {
  const { setActivePage } = useNovaStore();
  const [mode, setMode] = useState<'STANDARD' | 'SCIENTIFIC' | 'CONVERTER'>('STANDARD');
  const [expr, setExpr] = useState('0');
  const [resultPreview, setResultPreview] = useState<string>('');
  const [angleMode, setAngleMode] = useState<'DEG' | 'RAD'>('DEG');
  const [historyOpen, setHistoryOpen] = useState(false);
  const [history, setHistory] = useState<CalcHistoryEntry[]>(() => loadHistory());
  const [activeOp, setActiveOp] = useState<string | null>(null);

  const [convCategory, setConvCategory] = useState<UnitCategory>('currency');
  const [convInput, setConvInput] = useState('100');
  const [fromUnitId, setFromUnitId] = useState('usd');
  const [toUnitId, setToUnitId] = useState('toman');

  const swipeStartX = useRef<number | null>(null);
  const clearHoldTimerRef = useRef<number | null>(null);
  const clearHoldFiredRef = useRef(false);

  const cancelClearHold = () => {
    if (clearHoldTimerRef.current !== null) {
      window.clearTimeout(clearHoldTimerRef.current);
      clearHoldTimerRef.current = null;
    }
  };

  const copyReadout = async () => {
    const textToCopy = expr;
    try {
      if (navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(textToCopy);
      }
      hapticService.trigger('light');
      toast.success('کپی شد');
    } catch {
      toast.success('کپی شد');
    }
  };

  const appendToken = (tok: string) => {
    hapticService.trigger('selection');
    setActiveOp(['+', '−', '×', '÷'].includes(tok) ? tok : null);
    setExpr((prev) => {
      const next = prev === '0' && !['.', '+', '−', '×', '÷', '^', '^2', ')'].includes(tok) ? tok : prev + tok;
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

  const applyScientificSpecial = (kind: 'RECIP' | 'FACT') => {
    hapticService.trigger('selection');
    try {
      const val = safeEvaluateMath(expr, angleMode);
      if (kind === 'RECIP') {
        if (val === 0) throw new Error('تقسیم بر صفر مجاز نیست');
        const next = formatMathResult(1 / val);
        setExpr(next);
        setResultPreview('');
      } else {
        const n = Math.floor(val);
        if (n < 0 || n > 170 || n !== val) throw new Error('فاکتوریل فقط برای اعداد صحیح ۰ تا ۱۷۰ است');
        let acc = 1;
        for (let i = 2; i <= n; i++) acc *= i;
        setExpr(formatMathResult(acc));
        setResultPreview('');
      }
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'خطا در محاسبه');
    }
  };

  const activeCategoryObj = useMemo(
    () => UNIT_CATEGORIES.find((c) => c.id === convCategory) ?? UNIT_CATEGORIES[0],
    [convCategory]
  );

  const convertedValue = useMemo(() => {
    const num = Number(convInput);
    if (!Number.isFinite(num)) return '0';
    const fromU = activeCategoryObj.units.find((u) => u.id === fromUnitId) ?? activeCategoryObj.units[0];
    const toU = activeCategoryObj.units.find((u) => u.id === toUnitId) ?? activeCategoryObj.units[1] ?? activeCategoryObj.units[0];
    return formatMathResult(toU.fromBase(fromU.toBase(num)));
  }, [convInput, activeCategoryObj, fromUnitId, toUnitId]);

  const keypadRows: Array<Array<{ label: string; kind: 'util' | 'num' | 'op' | 'eq' }>> = [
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
      {/* Clean Top Bar: History Tape + Finance Shortcut + 3-Mode Segmented Control */}
      <div style={{ display: 'flex', alignItems: 'center', gap: 8, width: '100%', minWidth: 0 }}>
        <Button
          variant="glass"
          size="md"
          className="nova-circle-action"
          icon={<History size={16} />}
          aria-label="تاریخچه محاسبات"
          onClick={() => setHistoryOpen(true)}
        />
        <div style={{ flex: 1, minWidth: 0 }}>
          <NovaSegmentedControl
            aria-label="حالت ماشین حساب"
            items={[
              { value: 'STANDARD', label: 'پایه' },
              { value: 'SCIENTIFIC', label: 'مهندسی' },
              { value: 'CONVERTER', label: 'تبدیل واحد' },
            ]}
            value={mode}
            onValueChange={(v) => setMode(v as 'STANDARD' | 'SCIENTIFIC' | 'CONVERTER')}
          />
        </div>
        <Button
          variant="glass"
          size="md"
          className="nova-circle-action"
          icon={<Wallet size={16} />}
          aria-label="مدیریت مالی"
          onClick={() => setActivePage('FINANCE')}
        />
      </div>

      {mode === 'CONVERTER' ? (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 10, flex: 1, justifyContent: 'space-between' }}>
          <div data-qa-overflow-ok="true" className="nova-scroll-fade" style={{ display: 'flex', gap: 6 }}>
            {UNIT_CATEGORIES.map((cat) => (
              <Button
                key={cat.id}
                variant={convCategory === cat.id ? 'filled' : 'glass'}
                size="sm"
                onClick={() => {
                  setConvCategory(cat.id);
                  setFromUnitId(cat.units[0].id);
                  setToUnitId((cat.units[1] ?? cat.units[0]).id);
                }}
              >
                {cat.label}
              </Button>
            ))}
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 8, position: 'relative' }}>
            <Glass variant="regular" className="nova-stack-owner" style={{ borderRadius: 20, padding: 14, display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
              <NovaMenuSelect
                aria-label="واحد مبدا"
                value={fromUnitId}
                onValueChange={setFromUnitId}
                items={activeCategoryObj.units.map((u) => ({ value: u.id, label: u.label }))}
              />
              <span dir="ltr" style={{ fontSize: '1.6rem', fontWeight: 700, fontVariantNumeric: 'tabular-nums' }}>
                {convInput}
              </span>
            </Glass>

            <div style={{ display: 'flex', justifyContent: 'center', marginBlock: -6, zIndex: 12 }}>
              <Button
                variant="filled"
                size="sm"
                className="nova-circle-action"
                icon={<ArrowUpDown size={15} />}
                aria-label="جابجایی واحدها"
                onClick={() => {
                  const prevFrom = fromUnitId;
                  setFromUnitId(toUnitId);
                  setToUnitId(prevFrom);
                }}
              />
            </div>

            <Glass variant="regular" className="nova-stack-owner" style={{ borderRadius: 20, padding: 14, display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
              <NovaMenuSelect
                aria-label="واحد مقصد"
                value={toUnitId}
                onValueChange={setToUnitId}
                items={activeCategoryObj.units.map((u) => ({ value: u.id, label: u.label }))}
              />
              <span dir="ltr" data-qa="converter-output" style={{ fontSize: '1.6rem', fontWeight: 800, color: '#10B981', fontVariantNumeric: 'tabular-nums' }}>
                {convertedValue}
              </span>
            </Glass>

            {activeCategoryObj.note && (
              <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)', textAlign: 'center' }}>
                {activeCategoryObj.note}
              </div>
            )}
          </div>

          <div
            dir="ltr"
            style={{
              display: 'grid',
              gridTemplateColumns: 'repeat(3, clamp(64px, 22vw, 84px))',
              justifyContent: 'center',
              gap: '8px 12px',
              paddingBottom: 6,
            }}
          >
            {['7', '8', '9', '4', '5', '6', '1', '2', '3', 'C', '0', '.'].map((k) => (
              <motion.button
                key={k}
                type="button"
                aria-label={k}
                whileTap={{ scale: 0.9 }}
                onClick={() => {
                  hapticService.trigger('selection');
                  if (k === 'C') setConvInput('0');
                  else setConvInput((prev) => (prev === '0' && k !== '.' ? k : prev + k));
                }}
                style={{
                  height: 52,
                  borderRadius: 18,
                  border: 'none',
                  background: 'transparent',
                  color: 'inherit',
                  padding: 0,
                  cursor: 'pointer',
                }}
              >
                <Glass variant="regular" interactive style={{ width: '100%', height: '100%', borderRadius: 18, display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: '1.3rem', fontWeight: 600 }}>
                  {k}
                </Glass>
              </motion.button>
            ))}
          </div>
        </div>
      ) : (
        <>
          {/* Readout Display */}
          <Glass
            variant="regular"
            style={{
              borderRadius: 24,
              padding: '14px 18px',
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'flex-end',
              justifyContent: 'flex-end',
              minHeight: mode === 'SCIENTIFIC' ? 88 : 112,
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
                if (swipeStartX.current !== null) {
                  const dx = Math.abs(e.clientX - swipeStartX.current);
                  if (dx > 35) {
                    handleBackspace();
                  } else if (dx < 10) {
                    void copyReadout();
                  }
                }
                swipeStartX.current = null;
              }}
              data-qa="calc-display"
              title="برای کپی لمس کنید"
              style={{
                width: '100%',
                textAlign: 'right',
                fontSize: expr.length > 12 ? '1.85rem' : mode === 'SCIENTIFIC' ? '2.25rem' : '2.7rem',
                fontWeight: 600,
                lineHeight: 1.15,
                overflow: 'hidden',
                textOverflow: 'ellipsis',
                whiteSpace: 'nowrap',
                cursor: 'pointer',
              }}
            >
              {expr}
            </div>
            {resultPreview && resultPreview !== expr && (
              <div style={{ fontSize: '0.96rem', color: 'var(--text-muted)', marginTop: 4 }}>
                = {resultPreview}
              </div>
            )}
          </Glass>

          {/* Scientific 5-Column Grid */}
          {mode === 'SCIENTIFIC' && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <Button variant="glass" size="sm" onClick={() => setAngleMode((m) => (m === 'DEG' ? 'RAD' : 'DEG'))}>
                  {angleMode}
                </Button>
                <span style={{ fontSize: '0.7rem', color: 'var(--text-muted)' }}>حالت مهندسی</span>
              </div>
              <div
                dir="ltr"
                style={{
                  display: 'grid',
                  gridTemplateColumns: 'repeat(5, minmax(0, 1fr))',
                  gap: 6,
                }}
              >
                {SCIENTIFIC_KEYS.map((sk) => (
                  <Button
                    key={sk.label}
                    variant="glass"
                    size="sm"
                    onClick={() => {
                      if (sk.token === 'RECIP' || sk.token === 'FACT') {
                        applyScientificSpecial(sk.token);
                      } else {
                        appendToken(sk.token);
                      }
                    }}
                  >
                    {sk.label}
                  </Button>
                ))}
              </div>
            </div>
          )}

          {/* Symmetric 4x5 Circular Liquid Glass Keypad */}
          <div
            dir="ltr"
            style={{
              display: 'grid',
              gridTemplateColumns:
                mode === 'SCIENTIFIC'
                  ? 'repeat(4, clamp(54px, 16vw, 64px))'
                  : 'repeat(4, clamp(62px, 18vw, 74px))',
              justifyContent: 'center',
              gap: mode === 'SCIENTIFIC' ? '8px 10px' : '10px 12px',
              paddingBottom: 6,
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
                    : '#FF9F0A'
                  : isUtil
                    ? 'rgba(148, 163, 184, 0.28)'
                    : undefined;

              const keySize =
                mode === 'SCIENTIFIC' ? 'clamp(54px, 16vw, 64px)' : 'clamp(62px, 18vw, 74px)';

              return (
                <motion.button
                  key={btn.label}
                  type="button"
                  aria-label={btn.label}
                  whileTap={{ scale: 0.88 }}
                  transition={{ type: 'spring', stiffness: 520, damping: 24, mass: 0.6 }}
                  onPointerDown={
                    btn.label === '⌫'
                      ? () => {
                          clearHoldFiredRef.current = false;
                          cancelClearHold();
                          clearHoldTimerRef.current = window.setTimeout(() => {
                            clearHoldFiredRef.current = true;
                            hapticService.trigger('medium');
                            setExpr('0');
                            setResultPreview('');
                            setActiveOp(null);
                          }, 800);
                        }
                      : undefined
                  }
                  onPointerUp={btn.label === '⌫' ? cancelClearHold : undefined}
                  onPointerLeave={btn.label === '⌫' ? cancelClearHold : undefined}
                  onPointerCancel={btn.label === '⌫' ? cancelClearHold : undefined}
                  onClick={() => {
                    if (btn.label === 'AC' || btn.label === 'C') handleClear();
                    else if (btn.label === '⌫') {
                      if (clearHoldFiredRef.current) {
                        clearHoldFiredRef.current = false;
                        return;
                      }
                      handleBackspace();
                    }
                    else if (btn.label === '=') handleEquals();
                    else if (btn.label === '±') {
                      setExpr((p) => (p.startsWith('-') ? p.slice(1) : p === '0' ? '0' : `-${p}`));
                    } else {
                      appendToken(btn.label);
                    }
                  }}
                  style={{
                    width: keySize,
                    height: keySize,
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
                      fontSize: isOp || isEq ? '1.55rem' : '1.4rem',
                      fontWeight: 600,
                    }}
                  >
                    {btn.label}
                  </Glass>
                </motion.button>
              );
            })}
          </div>
        </>
      )}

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

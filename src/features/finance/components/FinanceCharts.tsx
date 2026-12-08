import { motion } from 'motion/react';
import { toJalaali } from 'jalaali-js';
import type { FinanceCategoryId } from '../iranBankSmsParser';
import type { DisplayCurrency, FinanceTransaction } from '../financeStore';
import { formatMoneyRial } from '../financeStore';

const CATEGORY_META: Record<FinanceCategoryId, { label: string; color: string }> = {
  food: { label: 'خوراک و کافه', color: '#10B981' },
  transport: { label: 'حمل‌ونقل', color: '#38BDF8' },
  shopping: { label: 'خرید', color: '#F59E0B' },
  bills: { label: 'قبض و شارژ', color: '#A855F7' },
  installment: { label: 'قسط و وام', color: '#F43F5E' },
  income: { label: 'درآمد', color: '#22C55E' },
  other: { label: 'سایر', color: '#94A3B8' },
};

const JALALI_MONTHS = [
  'فرو', 'ارد', 'خرد', 'تیر', 'مرد', 'شهر',
  'مهر', 'آبا', 'آذر', 'دی', 'بهم', 'اسف',
];

interface FinanceChartsProps {
  transactions: FinanceTransaction[];
  unit: DisplayCurrency;
}

export function FinanceCharts({ transactions, unit }: FinanceChartsProps) {
  const debits = transactions.filter((t) => t.direction === 'debit');
  const totalDebit = debits.reduce((sum, t) => sum + t.amountRial, 0);

  const byCat = new Map<FinanceCategoryId, number>();
  for (const t of debits) {
    byCat.set(t.category, (byCat.get(t.category) ?? 0) + t.amountRial);
  }
  const catRows = Array.from(byCat.entries()).sort((a, b) => b[1] - a[1]);

  // 6-month Jalali bar chart
  const monthBuckets = new Map<string, { label: string; income: number; expense: number }>();
  const now = new Date();
  for (let i = 5; i >= 0; i--) {
    const d = new Date(now.getFullYear(), now.getMonth() - i, 15);
    const j = toJalaali(d);
    const key = `${j.jy}-${j.jm}`;
    monthBuckets.set(key, { label: JALALI_MONTHS[j.jm - 1], income: 0, expense: 0 });
  }
  for (const t of transactions) {
    const j = toJalaali(new Date(t.occurredAt));
    const key = `${j.jy}-${j.jm}`;
    const b = monthBuckets.get(key);
    if (!b) continue;
    if (t.direction === 'credit') b.income += t.amountRial;
    else b.expense += t.amountRial;
  }
  const bars = Array.from(monthBuckets.values());
  const maxBar = Math.max(1, ...bars.flatMap((b) => [b.income, b.expense]));

  // SVG Donut ring geometry
  const radius = 44;
  const circumference = 2 * Math.PI * radius;
  let accumulated = 0;

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
      {/* Donut Chart */}
      <div style={{ display: 'flex', alignItems: 'center', gap: 14, flexWrap: 'wrap' }}>
        <svg width={116} height={116} viewBox="0 0 116 116" style={{ flexShrink: 0 }}>
          <circle cx={58} cy={58} r={radius} fill="none" stroke="rgba(255,255,255,0.08)" strokeWidth={14} />
          {totalDebit > 0 &&
            catRows.map(([cat, amt]) => {
              const frac = amt / totalDebit;
              const dash = frac * circumference;
              const offset = -accumulated;
              accumulated += dash;
              return (
                <motion.circle
                  key={cat}
                  cx={58}
                  cy={58}
                  r={radius}
                  fill="none"
                  stroke={CATEGORY_META[cat].color}
                  strokeWidth={14}
                  strokeDasharray={`${dash} ${circumference}`}
                  strokeDashoffset={offset}
                  transform="rotate(-90 58 58)"
                  initial={{ opacity: 0 }}
                  animate={{ opacity: 1 }}
                  transition={{ duration: 0.45 }}
                />
              );
            })}
        </svg>

        <div style={{ flex: 1, minWidth: 140, display: 'flex', flexDirection: 'column', gap: 6 }}>
          {catRows.length === 0 ? (
            <span style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>
              هنوز هزینه‌ای ثبت نشده است.
            </span>
          ) : (
            catRows.map(([cat, amt]) => (
              <div key={cat} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: '0.76rem', gap: 8 }}>
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
                  <span style={{ width: 8, height: 8, borderRadius: '50%', background: CATEGORY_META[cat].color }} />
                  {CATEGORY_META[cat].label}
                </span>
                <span style={{ fontWeight: 700, fontVariantNumeric: 'tabular-nums' }}>
                  {formatMoneyRial(amt, unit)}
                </span>
              </div>
            ))
          )}
        </div>
      </div>

      {/* 6-Month Jalali Bar Chart */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(6, minmax(0, 1fr))', gap: 6, alignItems: 'end', height: 92, paddingTop: 8 }}>
        {bars.map((b, i) => {
          const incH = Math.max(4, Math.round((b.income / maxBar) * 64));
          const expH = Math.max(4, Math.round((b.expense / maxBar) * 64));
          return (
            <div key={`${b.label}-${i}`} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 4 }}>
              <div style={{ display: 'flex', alignItems: 'flex-end', gap: 3, height: 66 }}>
                <motion.div
                  initial={{ height: 4 }}
                  animate={{ height: incH }}
                  style={{ width: 8, borderRadius: 4, background: '#10B981' }}
                />
                <motion.div
                  initial={{ height: 4 }}
                  animate={{ height: expH }}
                  style={{ width: 8, borderRadius: 4, background: '#F43F5E' }}
                />
              </div>
              <span style={{ fontSize: '0.68rem', color: 'var(--text-muted)' }}>{b.label}</span>
            </div>
          );
        })}
      </div>
    </div>
  );
}

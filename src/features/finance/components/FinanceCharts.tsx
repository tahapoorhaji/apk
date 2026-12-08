import { useMemo, useState } from 'react';
import { toJalaali } from 'jalaali-js';
import { Button, Progress, Sheet } from 'glisse';
import { Layers, X } from 'lucide-react';
import {
  getCategoryMeta,
  PARENT_GROUPS,
  type ParentCategoryGroup,
} from '../financeCategories';
import type { FinanceCategoryId } from '../iranBankSmsParser';
import { formatMoneyRial, type DisplayCurrency, type FinanceTransaction } from '../financeStore';

const JALALI_MONTHS_SHORT = [
  'فرو', 'ارد', 'خرد', 'تیر', 'مرد', 'شهر',
  'مهر', 'آبا', 'آذر', 'دی', 'بهم', 'اسف',
];

const JALALI_MONTHS_FULL = [
  'فروردین', 'اردیبهشت', 'خرداد', 'تیر', 'مرداد', 'شهریور',
  'مهر', 'آبان', 'آذر', 'دی', 'بهمن', 'اسفند',
];

interface FinanceChartsProps {
  transactions: FinanceTransaction[];
  unit: DisplayCurrency;
  periodMonths?: 3 | 6 | 12;
}

export function FinanceCharts({ transactions, unit, periodMonths = 6 }: FinanceChartsProps) {
  const [selectedMonthKey, setSelectedMonthKey] = useState<string | null>(null);
  const [groupByParent, setGroupByParent] = useState(false);
  const [drillCatId, setDrillCatId] = useState<string | null>(null);

  const monthBuckets = useMemo(() => {
    const map = new Map<string, { key: string; label: string; fullLabel: string; income: number; expense: number }>();
    const now = new Date();
    for (let i = periodMonths - 1; i >= 0; i--) {
      const d = new Date(now.getFullYear(), now.getMonth() - i, 15);
      const j = toJalaali(d);
      const key = `${j.jy}-${j.jm}`;
      map.set(key, {
        key,
        label: JALALI_MONTHS_SHORT[j.jm - 1],
        fullLabel: `${JALALI_MONTHS_FULL[j.jm - 1]} ${j.jy}`,
        income: 0,
        expense: 0,
      });
    }
    for (const t of transactions) {
      const j = toJalaali(new Date(t.occurredAt));
      const b = map.get(`${j.jy}-${j.jm}`);
      if (!b) continue;
      if (t.direction === 'credit') b.income += t.amountRial;
      else b.expense += t.amountRial;
    }
    return Array.from(map.values());
  }, [transactions, periodMonths]);

  const activeBucketSet = useMemo(() => new Set(monthBuckets.map((b) => b.key)), [monthBuckets]);

  const filteredDebits = useMemo(() => {
    return transactions.filter((t) => {
      if (t.direction !== 'debit') return false;
      const j = toJalaali(new Date(t.occurredAt));
      const key = `${j.jy}-${j.jm}`;
      if (selectedMonthKey) return key === selectedMonthKey;
      return activeBucketSet.has(key);
    });
  }, [transactions, selectedMonthKey, activeBucketSet]);

  const totalDebit = filteredDebits.reduce((sum, t) => sum + t.amountRial, 0);

  const breakdownRows = useMemo(() => {
    const map = new Map<string, { id: string; label: string; color: string; amount: number }>();
    for (const t of filteredDebits) {
      const meta = getCategoryMeta(t.category);
      const id = groupByParent ? meta.parent : meta.id;
      const label = groupByParent ? PARENT_GROUPS[meta.parent as ParentCategoryGroup].label : meta.label;
      const color = groupByParent ? PARENT_GROUPS[meta.parent as ParentCategoryGroup].color : meta.color;
      const prev = map.get(id);
      if (prev) prev.amount += t.amountRial;
      else map.set(id, { id, label, color, amount: t.amountRial });
    }
    return Array.from(map.values()).sort((a, b) => b.amount - a.amount);
  }, [filteredDebits, groupByParent]);

  const maxBar = Math.max(1, ...monthBuckets.flatMap((b) => [b.income, b.expense]));
  const selectedBucket = monthBuckets.find((b) => b.key === selectedMonthKey) ?? null;

  const drillTransactions = useMemo(() => {
    if (!drillCatId) return [];
    return filteredDebits.filter((t) => {
      const meta = getCategoryMeta(t.category);
      return groupByParent ? meta.parent === drillCatId : meta.id === drillCatId;
    });
  }, [filteredDebits, drillCatId, groupByParent]);

  const drillTitle = useMemo(() => {
    if (!drillCatId) return '';
    if (groupByParent) {
      return PARENT_GROUPS[drillCatId as ParentCategoryGroup]?.label ?? 'دسته اصلی';
    }
    return getCategoryMeta(drillCatId as FinanceCategoryId).label;
  }, [drillCatId, groupByParent]);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
      {/* Interactive Jalali Monthly Bar Chart */}
      <div>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 6 }}>
          <span style={{ fontSize: '0.78rem', fontWeight: 700, color: 'var(--text-secondary)' }}>
            روند ماهانه ({periodMonths} ماه اخیر · برای فیلتر روی ماه بزن)
          </span>
          {selectedBucket && (
            <Button
              variant="glass"
              size="sm"
              icon={<X size={12} />}
              onClick={() => setSelectedMonthKey(null)}
            >
              {selectedBucket.fullLabel}
            </Button>
          )}
        </div>

        <div
          style={{
            display: 'grid',
            gridTemplateColumns: `repeat(${monthBuckets.length}, minmax(0, 1fr))`,
            gap: periodMonths === 12 ? 3 : 6,
            alignItems: 'end',
            height: 108,
            paddingTop: 8,
          }}
        >
          {monthBuckets.map((b) => {
            const incH = Math.max(3, Math.round((b.income / maxBar) * 68));
            const expH = Math.max(3, Math.round((b.expense / maxBar) * 68));
            const isSelected = selectedMonthKey === b.key;
            const dimmed = Boolean(selectedMonthKey && !isSelected);
            return (
              <button
                key={b.key}
                type="button"
                data-qa={`chart-bar-${b.key}`}
                onClick={() => setSelectedMonthKey((prev) => (prev === b.key ? null : b.key))}
                style={{
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  gap: 4,
                  background: isSelected ? 'rgba(16, 185, 129, 0.14)' : 'transparent',
                  border: isSelected ? '1px solid rgba(16, 185, 129, 0.35)' : '1px solid transparent',
                  borderRadius: 10,
                  padding: '4px 2px',
                  opacity: dimmed ? 0.45 : 1,
                  cursor: 'pointer',
                  color: 'inherit',
                }}
              >
                <div style={{ display: 'flex', gap: 2, alignItems: 'flex-end', height: 70 }}>
                  <div style={{ width: periodMonths === 12 ? 5 : 8, height: incH, borderRadius: 4, background: '#10B981' }} />
                  <div style={{ width: periodMonths === 12 ? 5 : 8, height: expH, borderRadius: 4, background: '#F43F5E' }} />
                </div>
                <span style={{ fontSize: periodMonths === 12 ? '0.6rem' : '0.68rem', color: isSelected ? '#fff' : 'var(--text-muted)', fontWeight: isSelected ? 700 : 400 }}>
                  {b.label}
                </span>
              </button>
            );
          })}
        </div>
      </div>

      {/* Category Progress Breakdown */}
      <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
          <span style={{ fontSize: '0.8rem', fontWeight: 700 }}>
            تفکیک هزینه‌ها {selectedBucket ? `(${selectedBucket.fullLabel})` : ''}
          </span>
          <Button
            variant={groupByParent ? 'filled' : 'glass'}
            size="sm"
            icon={<Layers size={13} />}
            onClick={() => setGroupByParent((v) => !v)}
          >
            دسته اصلی
          </Button>
        </div>

        {breakdownRows.length === 0 ? (
          <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)', textAlign: 'center', padding: 14 }}>
            در این بازه هزینه‌ای ثبت نشده است.
          </div>
        ) : (
          breakdownRows.map((row) => {
            const pct = totalDebit > 0 ? Math.max(1, Math.round((row.amount / totalDebit) * 100)) : 0;
            return (
              <button
                key={row.id}
                type="button"
                onClick={() => setDrillCatId(row.id)}
                style={{
                  display: 'flex',
                  flexDirection: 'column',
                  gap: 5,
                  padding: '9px 11px',
                  borderRadius: 14,
                  background: 'rgba(255,255,255,0.03)',
                  border: '1px solid rgba(255,255,255,0.07)',
                  cursor: 'pointer',
                  textAlign: 'right',
                  color: 'inherit',
                }}
              >
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: '0.78rem' }}>
                  <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontWeight: 700 }}>
                    <span style={{ width: 8, height: 8, borderRadius: '50%', background: row.color }} />
                    {row.label}
                    <span style={{ fontSize: '0.68rem', color: 'var(--text-muted)' }}>({pct}%)</span>
                  </span>
                  <span style={{ fontWeight: 800, fontVariantNumeric: 'tabular-nums' }}>
                    {formatMoneyRial(row.amount, unit)}
                  </span>
                </div>
                <Progress value={pct} />
              </button>
            );
          })
        )}
      </div>

      {/* Category Drill-Down Sheet */}
      <Sheet open={Boolean(drillCatId)} onOpenChange={(o) => !o && setDrillCatId(null)} title={`جزئیات: ${drillTitle}`}>
        <div data-qa="overlay" style={{ display: 'flex', flexDirection: 'column', gap: 8, padding: '6px 4px 18px' }}>
          {drillTransactions.length === 0 ? (
            <div style={{ fontSize: '0.8rem', color: 'var(--text-muted)', textAlign: 'center', padding: 16 }}>
              تراکنشی یافت نشد.
            </div>
          ) : (
            drillTransactions.map((t) => {
              const j = toJalaali(new Date(t.occurredAt));
              return (
                <div
                  key={t.id}
                  style={{
                    display: 'flex',
                    justifyContent: 'space-between',
                    alignItems: 'center',
                    gap: 8,
                    padding: '9px 11px',
                    borderRadius: 14,
                    background: 'rgba(255,255,255,0.04)',
                    border: '1px solid rgba(255,255,255,0.07)',
                  }}
                >
                  <div style={{ minWidth: 0 }}>
                    <div style={{ fontWeight: 700, fontSize: '0.82rem', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                      {t.title || t.note}
                    </div>
                    <div style={{ fontSize: '0.7rem', color: 'var(--text-muted)' }}>
                      {j.jd} {JALALI_MONTHS_FULL[j.jm - 1]} · {t.bankLabel}
                    </div>
                  </div>
                  <span style={{ fontWeight: 800, fontSize: '0.82rem', color: '#FB7185', whiteSpace: 'nowrap' }}>
                    {formatMoneyRial(t.amountRial, unit)}
                  </span>
                </div>
              );
            })
          )}
        </div>
      </Sheet>
    </div>
  );
}

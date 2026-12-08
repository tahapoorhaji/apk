import { useMemo, useState } from 'react';
import { toGregorian, toJalaali } from 'jalaali-js';
import { Button, Glass, Input, Sheet } from 'glisse';
import {
  Calculator,
  CalendarDays,
  ChevronDown,
  CreditCard,
  Delete,
  ImagePlus,
  MessageSquareText,
  Plus,
  Tag,
} from 'lucide-react';
import { toast } from 'sonner';
import { hapticService } from '../../../platform/haptics/hapticService';
import { NovaMenuSelect } from '../../../design-system/components/NovaMenuSelect';
import { safeEvaluateMath, formatMathResult } from '../../calculator/evalMath';
import { EXPENSE_PICKER_CATEGORIES } from '../financeCategories';
import { useFinanceStore } from '../financeStore';
import type { FinanceCategoryId, TransactionDirection } from '../iranBankSmsParser';

interface AddExpenseSheetProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onOpenSmsReview: () => void;
  initialScope?: 'personal' | 'group' | 'event';
  initialGroupId?: string;
}

const PRESET_TAGS = ['اسنپ', 'تپسی', 'دیجیکالا', 'اسنپ‌فود'];
const JALALI_MONTHS = [
  'فروردین', 'اردیبهشت', 'خرداد', 'تیر', 'مرداد', 'شهریور',
  'مهر', 'آبان', 'آذر', 'دی', 'بهمن', 'اسفند',
];

export function AddExpenseSheet({
  open,
  onOpenChange,
  onOpenSmsReview,
  initialScope = 'personal',
  initialGroupId = '',
}: AddExpenseSheetProps) {
  const {
    accounts,
    splitGroups,
    events,
    bnplServices,
    addManualTransaction,
    addSplitExpense,
    addInstallmentPlan,
  } = useFinanceStore();

  const todayJ = useMemo(() => toJalaali(new Date()), []);

  const [direction, setDirection] = useState<TransactionDirection>('debit');
  const [scope, setScope] = useState<'personal' | 'group' | 'event'>(initialScope);
  const [selectedGroupId, setSelectedGroupId] = useState(initialGroupId || splitGroups[0]?.id || '');
  const [selectedEventId, setSelectedEventId] = useState(events[0]?.id || '');
  const [paidById, setPaidById] = useState('');

  const [tomanStr, setTomanStr] = useState('');
  const [title, setTitle] = useState('');

  const [payKind, setPayKind] = useState<'card' | 'bnpl'>('card');
  const [accountId, setAccountId] = useState(accounts[0]?.id ?? 'acc-wallet');
  const [bnplId, setBnplId] = useState(bnplServices[0]?.id ?? 'snapppay');
  const [bnplPlanType, setBnplPlanType] = useState<'lump' | 'installments'>('installments');
  const [bnplStart, setBnplStart] = useState<'now' | 'next_month'>('now');
  const [bnplCountStr, setBnplCountStr] = useState('4');
  const [bnplFirstCustomStr, setBnplFirstCustomStr] = useState('');

  const [detailsOpen, setDetailsOpen] = useState(false);
  const [category, setCategory] = useState<FinanceCategoryId>('other');
  const [datePreset, setDatePreset] = useState<'today' | 'yesterday' | 'custom'>('today');
  const [jYear, setJYear] = useState(todayJ.jy);
  const [jMonth, setJMonth] = useState(todayJ.jm);
  const [jDay, setJDay] = useState(todayJ.jd);
  const [tags, setTags] = useState<string[]>([]);
  const [newTagInput, setNewTagInput] = useState('');
  const [note, setNote] = useState('');
  const [receiptPreview, setReceiptPreview] = useState<string | null>(null);

  const [calcOpen, setCalcOpen] = useState(false);
  const [calcExpr, setCalcExpr] = useState('0');
  const [confirmCloseOpen, setConfirmCloseOpen] = useState(false);

  const hasUnsaved = Boolean(tomanStr.trim() || title.trim() || note.trim());

  const resetForm = () => {
    setDirection('debit');
    setScope(initialScope);
    setTomanStr('');
    setTitle('');
    setPayKind('card');
    setBnplPlanType('installments');
    setBnplStart('now');
    setBnplCountStr('4');
    setBnplFirstCustomStr('');
    setDetailsOpen(false);
    setCategory('other');
    setDatePreset('today');
    setTags([]);
    setNewTagInput('');
    setNote('');
    setReceiptPreview(null);
    setCalcOpen(false);
    setCalcExpr('0');
    setConfirmCloseOpen(false);
  };

  const handleRequestClose = () => {
    if (hasUnsaved) {
      setConfirmCloseOpen(true);
      return;
    }
    resetForm();
    onOpenChange(false);
  };

  const resolveTimestampMs = (): number => {
    if (datePreset === 'today') return Date.now();
    if (datePreset === 'yesterday') return Date.now() - 86400_000;
    try {
      const g = toGregorian(jYear, jMonth, Math.min(29, Math.max(1, jDay)));
      return new Date(g.gy, g.gm - 1, g.gd, 12, 0, 0).getTime();
    } catch {
      return Date.now();
    }
  };

  const handleSave = async () => {
    const cleanNum = Number(tomanStr.replace(/[,٬\s]/g, ''));
    if (!Number.isFinite(cleanNum) || cleanNum <= 0) {
      toast.error('مبلغ معتبر به تومان وارد کن.');
      return;
    }

    const totalRial = Math.round(cleanNum * 10);
    const occurredAt = resolveTimestampMs();
    const resolvedCategory: FinanceCategoryId = direction === 'credit' ? 'income' : category;
    const cleanTitle = title.trim() || (direction === 'credit' ? 'درآمد جدید' : 'هزینه روزمره');

    if (scope === 'group' && direction === 'debit') {
      const grp = splitGroups.find((g) => g.id === selectedGroupId) ?? splitGroups[0];
      if (!grp) {
        toast.error('ابتدا در تب گروه‌ها یک گروه بساز.');
        return;
      }
      const payer = paidById || grp.members[0]?.id || '';
      addSplitExpense(grp.id, cleanTitle, totalRial, payer, resolvedCategory);
      await addManualTransaction({
        direction: 'debit',
        category: resolvedCategory,
        amountRial: totalRial,
        title: `${cleanTitle} (${grp.name})`,
        note: note.trim() || `خرج گروهی: ${grp.name}`,
        accountId,
        groupId: grp.id,
        tags,
        receiptPreview: receiptPreview ?? undefined,
        occurredAt,
      });
      hapticService.trigger('medium');
      toast.success('خرج گروهی ثبت شد.');
      resetForm();
      onOpenChange(false);
      return;
    }

    if (direction === 'debit' && payKind === 'bnpl') {
      const srv = bnplServices.find((b) => b.id === bnplId) ?? bnplServices[0];
      const count = bnplPlanType === 'lump' ? 1 : Math.max(2, Number(bnplCountStr) || 4);
      const customFirstToman = Number(bnplFirstCustomStr.replace(/[,٬\s]/g, ''));
      const firstRial =
        Number.isFinite(customFirstToman) && customFirstToman > 0 && customFirstToman * 10 < totalRial
          ? Math.round(customFirstToman * 10)
          : Math.round(totalRial / count);

      const restEachRial =
        count > 1 ? Math.round(Math.max(0, totalRial - firstRial) / (count - 1)) : totalRial;
      const schedule = Array.from({ length: count }, (_, idx) => (idx === 0 ? firstRial : restEachRial));

      const planId = addInstallmentPlan({
        title: `${cleanTitle} (${srv.name})`,
        provider: (['snapppay', 'digipay', 'tara', 'torobpay'].includes(srv.id)
          ? srv.id
          : 'credit') as 'snapppay' | 'digipay' | 'tara' | 'torobpay' | 'credit',
        planKind: 'bnpl',
        bnplServiceId: srv.id,
        totalInstallments: count,
        installmentAmountRial: restEachRial,
        customScheduleRial: schedule,
        nextDueDateMs: bnplStart === 'now' ? occurredAt : occurredAt + 30 * 86400_000,
      });

      if (bnplStart === 'now') {
        const { payInstallment } = useFinanceStore.getState();
        await payInstallment(planId, true);
      }
      hapticService.trigger('medium');
      toast.success(`خرید اعتباری ${srv.name} (${count} قسط) در سررسیدها ثبت شد.`);
      resetForm();
      onOpenChange(false);
      return;
    }

    await addManualTransaction({
      direction,
      category: resolvedCategory,
      amountRial: totalRial,
      title: cleanTitle,
      note: note.trim() || cleanTitle,
      accountId,
      eventId: scope === 'event' ? selectedEventId || undefined : undefined,
      tags,
      receiptPreview: receiptPreview ?? undefined,
      occurredAt,
    });
    hapticService.trigger('medium');
    toast.success(direction === 'credit' ? 'درآمد ثبت شد.' : 'هزینه ثبت شد.');
    resetForm();
    onOpenChange(false);
  };

  const activeGroup = splitGroups.find((g) => g.id === selectedGroupId) ?? splitGroups[0];

  const handleCalcTap = (tok: string) => {
    hapticService.trigger('selection');
    if (tok === 'C') {
      setCalcExpr('0');
      return;
    }
    if (tok === '⌫') {
      setCalcExpr((p) => (p.length <= 1 ? '0' : p.slice(0, -1)));
      return;
    }
    if (tok === '=') {
      try {
        const val = safeEvaluateMath(calcExpr, 'DEG');
        const rounded = Math.max(0, Math.round(val));
        setCalcExpr(String(rounded));
        setTomanStr(String(rounded));
        setCalcOpen(false);
      } catch {
        toast.error('عبارت ماشین‌حساب نامعتبر است');
      }
      return;
    }
    setCalcExpr((prev) => {
      if (prev === '0' && !['.', '+', '−', '×', '÷'].includes(tok)) {
        return tok === '000' ? '0' : tok;
      }
      return prev + tok;
    });
  };

  let calcPreview = '';
  try {
    const v = safeEvaluateMath(calcExpr, 'DEG');
    calcPreview = formatMathResult(v);
  } catch {
    calcPreview = '';
  }

  return (
    <>
      <Sheet
        open={open}
        onOpenChange={(nextOpen) => {
          if (!nextOpen) handleRequestClose();
          else onOpenChange(true);
        }}
        title={direction === 'credit' ? 'ثبت درآمد جدید' : 'ثبت خرج جدید'}
      >
        <div data-qa="overlay" style={{ display: 'flex', flexDirection: 'column', gap: 11, padding: '4px 4px 20px' }}>
          {confirmCloseOpen && (
            <Glass variant="regular" tint="rgba(244, 63, 94, 0.22)" style={{ borderRadius: 16, padding: 12 }}>
              <div style={{ fontWeight: 800, fontSize: '0.86rem', marginBottom: 4 }}>بستن بدون ثبت؟</div>
              <div style={{ fontSize: '0.76rem', color: 'var(--text-secondary)', marginBottom: 10 }}>
                مبلغ یا عنوان واردشده هنوز ذخیره نشده است.
              </div>
              <div style={{ display: 'flex', gap: 8 }}>
                <Button variant="glass" size="sm" onClick={() => setConfirmCloseOpen(false)}>
                  ادامه ویرایش
                </Button>
                <Button
                  variant="filled"
                  tint="#F43F5E"
                  size="sm"
                  onClick={() => {
                    resetForm();
                    onOpenChange(false);
                  }}
                >
                  بستن بدون ثبت
                </Button>
              </div>
            </Glass>
          )}

          {/* Expense vs Income + Scope */}
          <div style={{ display: 'flex', justifyContent: 'space-between', gap: 8, flexWrap: 'wrap' }}>
            <div style={{ display: 'flex', gap: 6 }}>
              <Button
                variant={direction === 'debit' ? 'filled' : 'glass'}
                tint="#F43F5E"
                size="sm"
                onClick={() => setDirection('debit')}
              >
                هزینه
              </Button>
              <Button
                variant={direction === 'credit' ? 'filled' : 'glass'}
                tint="#10B981"
                size="sm"
                onClick={() => {
                  setDirection('credit');
                  setScope('personal');
                  setPayKind('card');
                }}
              >
                درآمد
              </Button>
            </div>

            {direction === 'debit' && (
              <div style={{ display: 'flex', gap: 6 }}>
                {(
                  [
                    { id: 'personal', label: 'شخصی' },
                    { id: 'group', label: 'گروه' },
                    { id: 'event', label: 'رویداد' },
                  ] as const
                ).map((sc) => (
                  <Button
                    key={sc.id}
                    variant={scope === sc.id ? 'filled' : 'glass'}
                    size="sm"
                    onClick={() => setScope(sc.id)}
                  >
                    {sc.label}
                  </Button>
                ))}
              </div>
            )}
          </div>

          {/* Group / Event Selector */}
          {scope === 'group' && direction === 'debit' && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              {splitGroups.length === 0 ? (
                <div style={{ fontSize: '0.76rem', color: '#FBBF24' }}>
                  هنوز گروهی نساخته‌ای — از تب «گروه‌ها» بساز یا نوع را روی «شخصی» بگذار.
                </div>
              ) : (
                <>
                  <NovaMenuSelect
                    aria-label="گروه هزینه"
                    value={activeGroup?.id ?? ''}
                    onValueChange={(v) => setSelectedGroupId(v)}
                    items={splitGroups.map((g) => ({ value: g.id, label: g.name }))}
                  />
                  {activeGroup && (
                    <NovaMenuSelect
                      aria-label="پرداخت‌کننده"
                      value={paidById || activeGroup.members[0]?.id || ''}
                      onValueChange={setPaidById}
                      items={activeGroup.members.map((m) => ({ value: m.id, label: `پرداخت با: ${m.name}` }))}
                    />
                  )}
                </>
              )}
            </div>
          )}

          {scope === 'event' && direction === 'debit' && (
            events.length === 0 ? (
              <div style={{ fontSize: '0.76rem', color: '#FBBF24' }}>
                رویدادی ثبت نشده است (در تب گروه‌ها · رویدادها بساز).
              </div>
            ) : (
              <NovaMenuSelect
                aria-label="رویداد"
                value={selectedEventId || events[0]?.id || ''}
                onValueChange={setSelectedEventId}
                items={events.map((ev) => ({ value: ev.id, label: ev.title }))}
              />
            )
          )}

          {/* Amount (Toman) + Inline Calculator & SMS Quick Fill */}
          <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
            <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
              <div style={{ flex: 1 }}>
                <Input
                  type="number"
                  dir="ltr"
                  placeholder="مبلغ (تومان)"
                  value={tomanStr}
                  onValueChange={(val) => setTomanStr(val)}
                />
              </div>
              <Button
                variant={calcOpen ? 'filled' : 'glass'}
                size="sm"
                icon={<Calculator size={15} />}
                aria-label="ماشین حساب سریع"
                onClick={() => {
                  if (!calcOpen) setCalcExpr(tomanStr.trim() || '0');
                  setCalcOpen((o) => !o);
                }}
              >
                ماشین‌حساب
              </Button>
              <Button
                variant="glass"
                size="sm"
                icon={<MessageSquareText size={15} />}
                aria-label="از پیامک"
                onClick={() => {
                  onOpenChange(false);
                  onOpenSmsReview();
                }}
              >
                از پیامک
              </Button>
            </div>
            {tomanStr.trim() && Number(tomanStr) > 0 && (
              <div style={{ fontSize: '0.74rem', color: '#34D399', paddingInline: 4 }}>
                {Number(tomanStr).toLocaleString('fa-IR')} تومان
              </div>
            )}

            {calcOpen && (
              <Glass variant="regular" style={{ borderRadius: 16, padding: 10, display: 'flex', flexDirection: 'column', gap: 8 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', direction: 'ltr' }}>
                  <div style={{ fontSize: '1.3rem', fontWeight: 700, fontVariantNumeric: 'tabular-nums' }}>{calcExpr}</div>
                  {calcPreview && calcPreview !== calcExpr && (
                    <span style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>= {calcPreview}</span>
                  )}
                </div>
                <div dir="ltr" style={{ display: 'flex', justifyContent: 'space-between', gap: 6 }}>
                  <Button variant="glass" size="sm" onClick={() => handleCalcTap('C')}>C</Button>
                  <Button variant="glass" size="sm" icon={<Delete size={14} />} onClick={() => handleCalcTap('⌫')} />
                  <Button variant="filled" tint="#10B981" size="sm" onClick={() => handleCalcTap('=')}>
                    تایید و جایگذاری (=)
                  </Button>
                </div>
                <div dir="ltr" style={{ display: 'grid', gridTemplateColumns: 'repeat(4, minmax(0, 1fr))', gap: 6 }}>
                  {['7', '8', '9', '÷', '4', '5', '6', '×', '1', '2', '3', '−', '0', '000', '.', '+'].map((k) => {
                    const isOp = ['÷', '×', '−', '+'].includes(k);
                    return (
                      <Button
                        key={k}
                        variant={isOp ? 'filled' : 'glass'}
                        tint={isOp ? '#FF9F0A' : undefined}
                        size="md"
                        onClick={() => handleCalcTap(k)}
                      >
                        {k}
                      </Button>
                    );
                  })}
                </div>
              </Glass>
            )}
          </div>

          <Input
            placeholder="بابتِ چه؟ (مثلاً ناهار، اسنپ، خرید خواربار)"
            value={title}
            onValueChange={(val) => setTitle(val)}
          />

          {/* Payment Method: Card vs BNPL */}
          <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            <div style={{ display: 'flex', gap: 8 }}>
              <Button
                variant={payKind === 'card' ? 'filled' : 'glass'}
                size="sm"
                icon={<CreditCard size={14} />}
                onClick={() => setPayKind('card')}
              >
                کارت / کیف پول
              </Button>
              {direction === 'debit' && scope === 'personal' && (
                <Button
                  variant={payKind === 'bnpl' ? 'filled' : 'glass'}
                  tint="#8B5CF6"
                  size="sm"
                  icon={<Plus size={14} />}
                  onClick={() => setPayKind('bnpl')}
                >
                  سرویس اعتباری
                </Button>
              )}
            </div>

            {payKind === 'card' ? (
              <NovaMenuSelect
                aria-label="انتخاب کارت"
                value={accountId}
                onValueChange={setAccountId}
                items={accounts.map((a) => ({
                  value: a.id,
                  label: `${a.bankLabel}${a.cardLast4 !== '0000' ? ` (••${a.cardLast4})` : ''}`,
                }))}
              />
            ) : (
              <Glass variant="regular" style={{ borderRadius: 16, padding: 10, display: 'flex', flexDirection: 'column', gap: 8 }}>
                <div className="nova-scroll-fade" data-qa-overflow-ok="true" style={{ display: 'flex', gap: 6 }}>
                  {bnplServices.map((srv) => (
                    <Button
                      key={srv.id}
                      variant={bnplId === srv.id ? 'filled' : 'glass'}
                      tint={bnplId === srv.id ? srv.accent : undefined}
                      size="sm"
                      style={{ flexShrink: 0 }}
                      onClick={() => setBnplId(srv.id)}
                    >
                      {srv.name}
                    </Button>
                  ))}
                </div>
                <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                  <Button
                    variant={bnplPlanType === 'installments' ? 'filled' : 'glass'}
                    size="sm"
                    onClick={() => setBnplPlanType('installments')}
                  >
                    قسطی
                  </Button>
                  <Button
                    variant={bnplPlanType === 'lump' ? 'filled' : 'glass'}
                    size="sm"
                    onClick={() => setBnplPlanType('lump')}
                  >
                    اعتباری یکجا
                  </Button>
                  <Button
                    variant={bnplStart === 'now' ? 'filled' : 'glass'}
                    size="sm"
                    onClick={() => setBnplStart('now')}
                  >
                    همین الان
                  </Button>
                  <Button
                    variant={bnplStart === 'next_month' ? 'filled' : 'glass'}
                    size="sm"
                    onClick={() => setBnplStart('next_month')}
                  >
                    ماه بعد
                  </Button>
                </div>
                {bnplPlanType === 'installments' && (
                  <div style={{ display: 'flex', gap: 8 }}>
                    <Input
                      type="number"
                      dir="ltr"
                      placeholder="تعداد قسط (مثلاً ۴)"
                      value={bnplCountStr}
                      onValueChange={(val) => setBnplCountStr(val)}
                    />
                    <Input
                      type="number"
                      dir="ltr"
                      placeholder="قسط اول دلخواه (تومان)"
                      value={bnplFirstCustomStr}
                      onValueChange={(val) => setBnplFirstCustomStr(val)}
                    />
                  </div>
                )}
              </Glass>
            )}
          </div>

          {/* Expandable Optional Details (15 Categories + Jalali Date + Tags + Note + Receipt) */}
          <button
            type="button"
            onClick={() => setDetailsOpen((o) => !o)}
            style={{
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              padding: '9px 12px',
              borderRadius: 14,
              background: 'rgba(255,255,255,0.04)',
              border: '1px solid rgba(255,255,255,0.08)',
              color: 'var(--text-secondary)',
              fontSize: '0.8rem',
              fontWeight: 700,
              cursor: 'pointer',
            }}
          >
            <span>جزئیات اختیاری (دسته‌بندی، تاریخ، تگ، یادداشت)</span>
            <ChevronDown size={15} style={{ transform: detailsOpen ? 'rotate(180deg)' : 'none', transition: 'transform 160ms' }} />
          </button>

          {detailsOpen && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
              {direction === 'debit' && (
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, minmax(0, 1fr))', gap: 6 }}>
                  {EXPENSE_PICKER_CATEGORIES.slice(0, 15).map((cat) => {
                    const selected = category === cat.id;
                    return (
                      <button
                        key={cat.id}
                        type="button"
                        onClick={() => setCategory(cat.id)}
                        style={{
                          padding: '7px 6px',
                          borderRadius: 11,
                          fontSize: '0.73rem',
                          fontWeight: selected ? 700 : 500,
                          cursor: 'pointer',
                          color: selected ? '#fff' : 'var(--text-secondary)',
                          background: selected ? `${cat.color}33` : 'rgba(255,255,255,0.04)',
                          border: selected ? `1px solid ${cat.color}` : '1px solid rgba(255,255,255,0.08)',
                          overflow: 'hidden',
                          textOverflow: 'ellipsis',
                          whiteSpace: 'nowrap',
                        }}
                      >
                        {cat.shortLabel}
                      </button>
                    );
                  })}
                </div>
              )}

              {/* Jalali Date */}
              <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                <div style={{ display: 'flex', gap: 6, alignItems: 'center' }}>
                  <CalendarDays size={15} style={{ color: 'var(--text-muted)' }} />
                  <Button variant={datePreset === 'today' ? 'filled' : 'glass'} size="sm" onClick={() => setDatePreset('today')}>
                    امروز
                  </Button>
                  <Button variant={datePreset === 'yesterday' ? 'filled' : 'glass'} size="sm" onClick={() => setDatePreset('yesterday')}>
                    دیروز
                  </Button>
                  <Button variant={datePreset === 'custom' ? 'filled' : 'glass'} size="sm" onClick={() => setDatePreset('custom')}>
                    انتخاب تاریخ
                  </Button>
                </div>
                {datePreset === 'custom' && (
                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1.2fr 1fr', gap: 6 }}>
                    <Input type="number" dir="ltr" placeholder="روز" value={String(jDay)} onValueChange={(val) => setJDay(Number(val) || 1)} />
                    <NovaMenuSelect
                      aria-label="ماه"
                      value={String(jMonth)}
                      onValueChange={(v) => setJMonth(Number(v))}
                      items={JALALI_MONTHS.map((m, idx) => ({ value: String(idx + 1), label: m }))}
                    />
                    <Input type="number" dir="ltr" placeholder="سال" value={String(jYear)} onValueChange={(val) => setJYear(Number(val) || todayJ.jy)} />
                  </div>
                )}
              </div>

              {/* Tags */}
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6, alignItems: 'center' }}>
                <Tag size={14} style={{ color: 'var(--text-muted)' }} />
                {PRESET_TAGS.map((t) => {
                  const active = tags.includes(t);
                  return (
                    <Button
                      key={t}
                      variant={active ? 'filled' : 'glass'}
                      size="sm"
                      onClick={() => setTags(active ? tags.filter((x) => x !== t) : [...tags, t])}
                    >
                      {t}
                    </Button>
                  );
                })}
                <div style={{ display: 'flex', gap: 4 }}>
                  <Input
                    placeholder="+ تگ جدید"
                    value={newTagInput}
                    onValueChange={(val) => setNewTagInput(val)}
                    style={{ width: 96 }}
                  />
                  <Button
                    variant="glass"
                    size="sm"
                    icon={<Plus size={13} />}
                    aria-label="افزودن تگ"
                    onClick={() => {
                      const clean = newTagInput.trim();
                      if (!clean) return;
                      if (!tags.includes(clean)) setTags([...tags, clean]);
                      setNewTagInput('');
                    }}
                  />
                </div>
              </div>

              <Input placeholder="یادداشت (اختیاری)" value={note} onValueChange={(val) => setNote(val)} />

              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <label style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: '0.78rem', cursor: 'pointer', padding: '7px 10px', borderRadius: 12, background: 'rgba(255,255,255,0.06)' }}>
                  <ImagePlus size={15} />
                  <span>{receiptPreview ? 'تغییر تصویر رسید' : 'پیوست رسید / عکس'}</span>
                  <input
                    type="file"
                    accept="image/*"
                    style={{ display: 'none' }}
                    onChange={(e) => {
                      const file = e.target.files?.[0];
                      if (!file) return;
                      const reader = new FileReader();
                      reader.onload = () => setReceiptPreview(typeof reader.result === 'string' ? reader.result : null);
                      reader.readAsDataURL(file);
                    }}
                  />
                </label>
                {receiptPreview && (
                  <img src={receiptPreview} alt="پیش‌نمایش رسید" style={{ width: 42, height: 42, borderRadius: 8, objectFit: 'cover' }} />
                )}
              </div>
            </div>
          )}

          <Button variant="filled" tint="#10B981" size="lg" onClick={() => void handleSave()}>
            ذخیره تراکنش
          </Button>
        </div>
      </Sheet>
    </>
  );
}

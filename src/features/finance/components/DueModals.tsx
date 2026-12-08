import { useState } from 'react';
import { toJalaali } from 'jalaali-js';
import { Button, Glass, Input, Sheet } from 'glisse';
import {
  Bell,
  Building2,
  CalendarCheck2,
  CheckCircle2,
  ChevronLeft,
  CreditCard,
  FileText,
  Home,
  Landmark,
  Pencil,
  Plus,
  Shield,
  Sparkles,
  Trash2,
} from 'lucide-react';
import { toast } from 'sonner';
import { hapticService } from '../../../platform/haptics/hapticService';
import { NovaMenuSelect } from '../../../design-system/components/NovaMenuSelect';
import {
  formatMoneyRial,
  getInstallmentAmountForIndex,
  useFinanceStore,
  type DisplayCurrency,
  type InstallmentPlan,
  type InstallmentPlanKind,
} from '../financeStore';

const JALALI_MONTHS = [
  'فروردین', 'اردیبهشت', 'خرداد', 'تیر', 'مرداد', 'شهریور',
  'مهر', 'آبان', 'آذر', 'دی', 'بهمن', 'اسفند',
];

function formatJalaliFull(ts: number): string {
  const j = toJalaali(new Date(ts));
  return `${j.jd} ${JALALI_MONTHS[j.jm - 1]} ${j.jy}`;
}

function reminderLabel(days: number | null | undefined): string {
  if (days === null || days === undefined) return 'یادآور خاموش';
  if (days === 0) return 'یادآور: روز سررسید';
  if (days === 1) return 'یادآور: ۱ روز قبل';
  return `یادآور: ${days} روز قبل`;
}

export function DueQuickPaySheet({
  plan,
  unit,
  open,
  onOpenChange,
  onOpenDetail,
}: {
  plan: InstallmentPlan | null;
  unit: DisplayCurrency;
  open: boolean;
  onOpenChange: (o: boolean) => void;
  onOpenDetail: (p: InstallmentPlan) => void;
}) {
  const { payInstallment } = useFinanceStore();
  if (!plan) return null;

  const remainingCount = Math.max(0, plan.totalInstallments - plan.paidInstallments);
  let remainingTotalRial = 0;
  for (let i = plan.paidInstallments; i < plan.totalInstallments; i++) {
    remainingTotalRial += getInstallmentAmountForIndex(plan, i);
  }
  const endDateMs = plan.nextDueDateMs + Math.max(0, remainingCount - 1) * 30 * 86400_000;
  const nextDueAmt = getInstallmentAmountForIndex(plan, plan.paidInstallments);

  const previewSlots = Array.from({ length: Math.min(5, remainingCount) }, (_, idx) => ({
    instNumber: plan.paidInstallments + idx + 1,
    dateMs: plan.nextDueDateMs + idx * 30 * 86400_000,
    amountRial: getInstallmentAmountForIndex(plan, plan.paidInstallments + idx),
  }));

  return (
    <Sheet open={open} onOpenChange={onOpenChange} title={plan.title}>
      <div data-qa="overlay" style={{ display: 'flex', flexDirection: 'column', gap: 12, padding: '6px 4px 18px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 8 }}>
          <span
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: 5,
              padding: '4px 10px',
              borderRadius: 999,
              background: 'rgba(16, 185, 129, 0.14)',
              color: '#A7F3D0',
              fontSize: '0.74rem',
              fontWeight: 700,
            }}
          >
            <Bell size={13} />
            {reminderLabel(plan.reminderDaysBefore)}
          </span>
          <span style={{ fontSize: '0.76rem', color: 'var(--text-muted)' }}>
            پایان: {formatJalaliFull(endDateMs)}
          </span>
        </div>

        {/* 5-Month Timeline Preview */}
        <Glass variant="regular" style={{ borderRadius: 16, padding: 12 }}>
          <div style={{ fontSize: '0.75rem', color: 'var(--text-secondary)', marginBottom: 8 }}>
            نمای اقساط پیش‌رو
          </div>
          <div style={{ display: 'grid', gridTemplateColumns: `repeat(${Math.max(1, previewSlots.length)}, minmax(0, 1fr))`, gap: 6 }}>
            {previewSlots.map((slot, i) => (
              <div
                key={slot.instNumber}
                style={{
                  padding: '8px 4px',
                  borderRadius: 12,
                  textAlign: 'center',
                  background: i === 0 ? 'rgba(16, 185, 129, 0.18)' : 'rgba(255,255,255,0.04)',
                  border: i === 0 ? '1px solid rgba(16, 185, 129, 0.4)' : '1px solid rgba(255,255,255,0.08)',
                }}
              >
                <div style={{ fontSize: '0.68rem', color: 'var(--text-muted)' }}>قسط {slot.instNumber}</div>
                <div style={{ fontSize: '0.72rem', fontWeight: 700, marginTop: 2 }}>
                  {JALALI_MONTHS[toJalaali(new Date(slot.dateMs)).jm - 1]}
                </div>
              </div>
            ))}
          </div>
          <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: '0.8rem', marginTop: 10, paddingTop: 8, borderTop: '1px solid rgba(255,255,255,0.08)' }}>
            <span style={{ color: 'var(--text-muted)' }}>کل مانده ({remainingCount} قسط)</span>
            <span style={{ fontWeight: 800 }}>{formatMoneyRial(remainingTotalRial, unit)}</span>
          </div>
        </Glass>

        <div style={{ display: 'flex', gap: 8 }}>
          <Button
            variant="filled"
            tint="#10B981"
            size="lg"
            style={{ flex: 1 }}
            disabled={Boolean(plan.settled)}
            icon={<CheckCircle2 size={16} />}
            onClick={async () => {
              await payInstallment(plan.id, true);
              hapticService.trigger('medium');
              toast.success('پرداخت قسط ثبت و به هزینه‌ها اضافه شد.');
              onOpenChange(false);
            }}
          >
            ثبت پرداخت ({formatMoneyRial(nextDueAmt, unit)})
          </Button>
          <Button
            variant="glass"
            size="lg"
            icon={<ChevronLeft size={16} />}
            onClick={() => {
              onOpenChange(false);
              onOpenDetail(plan);
            }}
          >
            جزئیات
          </Button>
        </div>
      </div>
    </Sheet>
  );
}

export function DuePlanDetailSheet({
  planId,
  unit,
  open,
  onOpenChange,
}: {
  planId: string | null;
  unit: DisplayCurrency;
  open: boolean;
  onOpenChange: (o: boolean) => void;
}) {
  const {
    installments,
    payInstallment,
    settleInstallmentPlan,
    updateInstallmentAmount,
    setInstallmentReminder,
    deleteInstallmentPlan,
  } = useFinanceStore();

  const [subTab, setSubTab] = useState<'schedule' | 'payments'>('schedule');
  const [editingIdx, setEditingIdx] = useState<number | null>(null);
  const [editTomanStr, setEditTomanStr] = useState('');

  const plan = installments.find((p) => p.id === planId);
  if (!plan) return null;

  const nextDueAmt = getInstallmentAmountForIndex(plan, plan.paidInstallments);

  return (
    <Sheet open={open} onOpenChange={onOpenChange} title={plan.title}>
      <div data-qa="overlay" style={{ display: 'flex', flexDirection: 'column', gap: 11, padding: '4px 4px 20px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
          <Button
            variant="filled"
            tint="#10B981"
            size="sm"
            disabled={Boolean(plan.settled)}
            onClick={async () => {
              await settleInstallmentPlan(plan.id, true);
              toast.success('تمام اقساط باقی‌مانده تسویه شد.');
            }}
          >
            تسویه کامل
          </Button>
          <Button
            variant="glass"
            size="sm"
            icon={<Trash2 size={14} />}
            onClick={() => {
              deleteInstallmentPlan(plan.id);
              toast.info('برنامه سررسید حذف شد.');
              onOpenChange(false);
            }}
          >
            حذف
          </Button>
        </div>

        {/* Reminder Config */}
        <NovaMenuSelect
          aria-label="یادآور سررسید"
          value={plan.reminderDaysBefore === null || plan.reminderDaysBefore === undefined ? 'off' : String(plan.reminderDaysBefore)}
          onValueChange={(v) => {
            setInstallmentReminder(plan.id, v === 'off' ? null : Number(v));
            toast.success('تنظیم یادآور به‌روز شد.');
          }}
          items={[
            { value: 'off', label: 'یادآور: خاموش' },
            { value: '0', label: 'یادآور: روز سررسید' },
            { value: '1', label: 'یادآور: ۱ روز قبل' },
            { value: '3', label: 'یادآور: ۳ روز قبل' },
          ]}
        />

        {/* Schedule vs Payments Tabs */}
        <div style={{ display: 'flex', gap: 6 }}>
          <Button
            variant={subTab === 'schedule' ? 'filled' : 'glass'}
            size="sm"
            onClick={() => setSubTab('schedule')}
          >
            برنامه پرداخت
          </Button>
          <Button
            variant={subTab === 'payments' ? 'filled' : 'glass'}
            size="sm"
            onClick={() => setSubTab('payments')}
          >
            پرداخت‌ها ({plan.paymentHistory?.length ?? plan.paidInstallments})
          </Button>
        </div>

        {subTab === 'schedule' ? (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 7, maxHeight: 280, overflowY: 'auto' }}>
            {Array.from({ length: plan.totalInstallments }, (_, idx) => {
              const isPaid = idx < plan.paidInstallments;
              const amtRial = getInstallmentAmountForIndex(plan, idx);
              const dueMs =
                isPaid
                  ? plan.paymentHistory?.find((h) => h.idx === idx)?.paidAt ?? plan.nextDueDateMs
                  : plan.nextDueDateMs + (idx - plan.paidInstallments) * 30 * 86400_000;

              return (
                <div
                  key={idx}
                  style={{
                    display: 'flex',
                    flexDirection: 'column',
                    gap: 6,
                    padding: '9px 11px',
                    borderRadius: 14,
                    background: isPaid ? 'rgba(16, 185, 129, 0.10)' : 'rgba(255,255,255,0.04)',
                    border: isPaid ? '1px solid rgba(16, 185, 129, 0.25)' : '1px solid rgba(255,255,255,0.08)',
                  }}
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                    <div>
                      <div style={{ fontWeight: 700, fontSize: '0.82rem' }}>
                        قسط {idx + 1} از {plan.totalInstallments} {isPaid ? '· پرداخت‌شده' : ''}
                      </div>
                      <div style={{ fontSize: '0.7rem', color: 'var(--text-muted)' }}>
                        {formatJalaliFull(dueMs)}
                      </div>
                    </div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                      <span style={{ fontWeight: 800, fontSize: '0.82rem' }}>
                        {formatMoneyRial(amtRial, unit)}
                      </span>
                      {!isPaid && (
                        <Button
                          variant="glass"
                          size="sm"
                          icon={<Pencil size={12} />}
                          aria-label={`ویرایش قسط ${idx + 1}`}
                          onClick={() => {
                            setEditingIdx(idx);
                            setEditTomanStr(String(Math.round(amtRial / 10)));
                          }}
                        />
                      )}
                    </div>
                  </div>
                  {editingIdx === idx && (
                    <div style={{ display: 'flex', gap: 6, alignItems: 'center' }}>
                      <Input
                        type="number"
                        dir="ltr"
                        placeholder="مبلغ جدید (تومان)"
                        value={editTomanStr}
                        onValueChange={(val) => setEditTomanStr(val)}
                      />
                      <Button
                        variant="filled"
                        size="sm"
                        onClick={() => {
                          const v = Number(editTomanStr);
                          if (Number.isFinite(v) && v > 0) {
                            updateInstallmentAmount(plan.id, idx, Math.round(v * 10));
                            toast.success('مبلغ قسط ویرایش شد.');
                          }
                          setEditingIdx(null);
                        }}
                      >
                        تایید
                      </Button>
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        ) : (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 7, maxHeight: 280, overflowY: 'auto' }}>
            {(plan.paymentHistory ?? []).length === 0 ? (
              <div style={{ textAlign: 'center', padding: 16, fontSize: '0.78rem', color: 'var(--text-muted)' }}>
                هنوز پرداختی ثبت نشده است.
              </div>
            ) : (
              (plan.paymentHistory ?? []).map((h, i) => (
                <div
                  key={`${h.idx}-${i}`}
                  style={{
                    display: 'flex',
                    justifyContent: 'space-between',
                    padding: '9px 11px',
                    borderRadius: 14,
                    background: 'rgba(16, 185, 129, 0.1)',
                  }}
                >
                  <span style={{ fontSize: '0.8rem', fontWeight: 700 }}>
                    قسط {h.idx + 1} · {formatJalaliFull(h.paidAt)}
                  </span>
                  <span style={{ fontSize: '0.8rem', fontWeight: 800, color: '#34D399' }}>
                    {formatMoneyRial(h.amountRial, unit)}
                  </span>
                </div>
              ))
            )}
          </div>
        )}

        {!plan.settled && (
          <Button
            variant="filled"
            tint="#10B981"
            size="lg"
            onClick={async () => {
              await payInstallment(plan.id, true);
              toast.success('پرداخت ثبت شد.');
            }}
          >
            ثبت پرداخت {formatJalaliFull(plan.nextDueDateMs)} · {formatMoneyRial(nextDueAmt, unit)}
          </Button>
        )}
      </div>
    </Sheet>
  );
}

const PLAN_TEMPLATES: Array<{
  kind: InstallmentPlanKind;
  label: string;
  defaultCount: string;
  icon: typeof Landmark;
}> = [
  { kind: 'loan', label: 'وام و قسط', defaultCount: '12', icon: Landmark },
  { kind: 'one_time', label: 'پرداخت یکباره', defaultCount: '1', icon: CalendarCheck2 },
  { kind: 'rent', label: 'اجاره', defaultCount: '12', icon: Home },
  { kind: 'bills', label: 'قبض‌ها', defaultCount: '12', icon: FileText },
  { kind: 'building', label: 'شارژ ساختمان', defaultCount: '12', icon: Building2 },
  { kind: 'insurance', label: 'بیمه', defaultCount: '4', icon: Shield },
  { kind: 'custom', label: 'مورد دلخواه', defaultCount: '6', icon: Sparkles },
  { kind: 'bnpl', label: 'سرویس اعتباری', defaultCount: '4', icon: CreditCard },
];

export function AddDuePlanSheet({
  open,
  onOpenChange,
  onOpenBnplHub,
}: {
  open: boolean;
  onOpenChange: (o: boolean) => void;
  onOpenBnplHub: () => void;
}) {
  const { addInstallmentPlan } = useFinanceStore();
  const [selectedKind, setSelectedKind] = useState<InstallmentPlanKind | null>(null);
  const [title, setTitle] = useState('');
  const [tomanStr, setTomanStr] = useState('');
  const [countStr, setCountStr] = useState('12');
  const [reminder, setReminder] = useState('1');

  const handleSave = () => {
    const amt = Number(tomanStr.replace(/[,٬\s]/g, ''));
    if (!title.trim() || !Number.isFinite(amt) || amt <= 0) {
      toast.error('عنوان و مبلغ معتبر را وارد کن.');
      return;
    }
    const kind = selectedKind ?? 'loan';
    addInstallmentPlan({
      title: title.trim(),
      provider: kind === 'bnpl' ? 'snapppay' : 'bank',
      planKind: kind,
      totalInstallments: kind === 'one_time' ? 1 : Math.max(1, Number(countStr) || 1),
      installmentAmountRial: Math.round(amt * 10),
      reminderDaysBefore: reminder === 'off' ? null : Number(reminder),
    });
    hapticService.trigger('medium');
    toast.success('سررسید جدید ثبت شد.');
    setSelectedKind(null);
    setTitle('');
    setTomanStr('');
    onOpenChange(false);
  };

  return (
    <Sheet open={open} onOpenChange={onOpenChange} title="افزودن سررسید یا قسط">
      <div data-qa="overlay" style={{ display: 'flex', flexDirection: 'column', gap: 11, padding: '6px 4px 18px' }}>
        {!selectedKind ? (
          <>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 8 }}>
              {PLAN_TEMPLATES.map((tpl) => {
                const Icon = tpl.icon;
                return (
                  <button
                    key={tpl.kind}
                    type="button"
                    onClick={() => {
                      if (tpl.kind === 'bnpl') {
                        onOpenChange(false);
                        onOpenBnplHub();
                        return;
                      }
                      setSelectedKind(tpl.kind);
                      setTitle(tpl.label === 'مورد دلخواه' ? '' : tpl.label);
                      setCountStr(tpl.defaultCount);
                    }}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: 8,
                      padding: '11px 12px',
                      borderRadius: 15,
                      background: 'rgba(255,255,255,0.05)',
                      border: '1px solid rgba(255,255,255,0.09)',
                      color: 'inherit',
                      cursor: 'pointer',
                      fontSize: '0.82rem',
                      fontWeight: 700,
                    }}
                  >
                    <Icon size={16} color="#10B981" />
                    <span>{tpl.label}</span>
                  </button>
                );
              })}
            </div>
            <Button
              variant="glass"
              size="md"
              onClick={() => {
                onOpenChange(false);
                onOpenBnplHub();
              }}
            >
              بدهی قبلی در سرویس‌های اعتباری دارم
            </Button>
          </>
        ) : (
          <>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span style={{ fontSize: '0.82rem', fontWeight: 800 }}>
                {PLAN_TEMPLATES.find((t) => t.kind === selectedKind)?.label}
              </span>
              <Button variant="glass" size="sm" onClick={() => setSelectedKind(null)}>
                تغییر نوع
              </Button>
            </div>
            <Input placeholder="عنوان سررسید" value={title} onValueChange={(val) => setTitle(val)} />
            <Input type="number" dir="ltr" placeholder="مبلغ هر پرداخت (تومان)" value={tomanStr} onValueChange={(val) => setTomanStr(val)} />
            {selectedKind !== 'one_time' && (
              <Input type="number" dir="ltr" placeholder="تعداد دفعات" value={countStr} onValueChange={(val) => setCountStr(val)} />
            )}
            <NovaMenuSelect
              aria-label="یادآور"
              value={reminder}
              onValueChange={setReminder}
              items={[
                { value: '1', label: 'یادآور: ۱ روز قبل' },
                { value: '0', label: 'یادآور: روز سررسید' },
                { value: '3', label: 'یادآور: ۳ روز قبل' },
                { value: 'off', label: 'یادآور: خاموش' },
              ]}
            />
            <Button variant="filled" tint="#10B981" size="lg" onClick={handleSave}>
              ثبت سررسید
            </Button>
          </>
        )}
      </div>
    </Sheet>
  );
}

export function BnplHubSheet({ open, onOpenChange }: { open: boolean; onOpenChange: (o: boolean) => void }) {
  const { bnplServices, addBnplService, addInstallmentPlan } = useFinanceStore();
  const [newServiceName, setNewServiceName] = useState('');
  const [priorOpen, setPriorOpen] = useState(false);
  const [priorServiceId, setPriorServiceId] = useState(bnplServices[0]?.id ?? 'snapppay');
  const [priorMode, setPriorMode] = useState<'single_purchase' | 'monthly_total'>('single_purchase');
  const [priorTitle, setPriorTitle] = useState('');
  const [priorToman, setPriorToman] = useState('');
  const [priorMonths, setPriorMonths] = useState('3');

  const handleSavePrior = () => {
    const amt = Number(priorToman.replace(/[,٬\s]/g, ''));
    const months = Math.max(1, Number(priorMonths) || 1);
    if (!Number.isFinite(amt) || amt <= 0) {
      toast.error('مبلغ معتبر وارد کن.');
      return;
    }
    const srv = bnplServices.find((b) => b.id === priorServiceId) ?? bnplServices[0];
    const eachRial = priorMode === 'single_purchase' ? Math.round((amt * 10) / months) : Math.round(amt * 10);
    addInstallmentPlan({
      title: priorTitle.trim() || `بدهی قبلی ${srv.name}`,
      provider: (['snapppay', 'digipay', 'tara', 'torobpay'].includes(srv.id) ? srv.id : 'credit') as InstallmentPlan['provider'],
      planKind: 'bnpl',
      bnplServiceId: srv.id,
      totalInstallments: months,
      installmentAmountRial: eachRial,
    });
    hapticService.trigger('medium');
    toast.success(`بدهی قبلی ${srv.name} به سررسیدها اضافه شد.`);
    setPriorOpen(false);
    setPriorTitle('');
    setPriorToman('');
    onOpenChange(false);
  };

  return (
    <Sheet open={open} onOpenChange={onOpenChange} title="سرویس‌های اعتباری (BNPL)">
      <div data-qa="overlay" style={{ display: 'flex', flexDirection: 'column', gap: 11, padding: '6px 4px 18px' }}>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 8 }}>
          {bnplServices.map((srv) => (
            <div
              key={srv.id}
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: 8,
                padding: '10px 12px',
                borderRadius: 14,
                background: `${srv.accent}18`,
                border: `1px solid ${srv.accent}44`,
                fontWeight: 700,
                fontSize: '0.82rem',
              }}
            >
              <span style={{ width: 9, height: 9, borderRadius: '50%', background: srv.accent }} />
              <span>{srv.name}</span>
            </div>
          ))}
        </div>

        {/* + سرویس تازه */}
        <div style={{ display: 'flex', gap: 6 }}>
          <Input placeholder="نام سرویس اعتباری جدید..." value={newServiceName} onValueChange={(val) => setNewServiceName(val)} />
          <Button
            variant="glass"
            size="sm"
            icon={<Plus size={15} />}
            onClick={() => {
              if (!newServiceName.trim()) return;
              addBnplService(newServiceName.trim(), 'bnpl');
              setNewServiceName('');
              toast.success('سرویس تازه اضافه شد.');
            }}
          >
            سرویس تازه
          </Button>
        </div>

        <Button variant={priorOpen ? 'filled' : 'glass'} size="md" onClick={() => setPriorOpen((o) => !o)}>
          بدهی قبلی دارم
        </Button>

        {priorOpen && (
          <Glass variant="regular" style={{ borderRadius: 16, padding: 12, display: 'flex', flexDirection: 'column', gap: 8 }}>
            <NovaMenuSelect
              aria-label="سرویس بدهی قبلی"
              value={priorServiceId}
              onValueChange={setPriorServiceId}
              items={bnplServices.map((s) => ({ value: s.id, label: s.name }))}
            />
            <div style={{ display: 'flex', gap: 6 }}>
              <Button
                variant={priorMode === 'single_purchase' ? 'filled' : 'glass'}
                size="sm"
                onClick={() => setPriorMode('single_purchase')}
              >
                یک خرید قسطی
              </Button>
              <Button
                variant={priorMode === 'monthly_total' ? 'filled' : 'glass'}
                size="sm"
                onClick={() => setPriorMode('monthly_total')}
              >
                جمع هر ماه
              </Button>
            </div>
            <Input placeholder="عنوان (مثلاً خرید گوشی یا سررسید ماهانه)" value={priorTitle} onValueChange={(val) => setPriorTitle(val)} />
            <div style={{ display: 'flex', gap: 8 }}>
              <Input
                type="number"
                dir="ltr"
                placeholder={priorMode === 'single_purchase' ? 'کل مانده (تومان)' : 'مبلغ هر ماه (تومان)'}
                value={priorToman}
                onValueChange={(val) => setPriorToman(val)}
              />
              <Input type="number" dir="ltr" placeholder="تعداد ماه" value={priorMonths} onValueChange={(val) => setPriorMonths(val)} />
            </div>
            <Button variant="filled" tint="#10B981" size="md" onClick={handleSavePrior}>
              ثبت بدهی قبلی
            </Button>
          </Glass>
        )}
      </div>
    </Sheet>
  );
}

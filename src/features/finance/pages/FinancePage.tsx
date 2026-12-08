import { useState } from 'react';
import { toJalaali } from 'jalaali-js';
import { Button, Glass, Input, Progress, Sheet } from 'glisse';
import { NovaMenuSelect } from '../../../design-system/components/NovaMenuSelect';
import {
  Calculator,
  Check,
  CreditCard,
  Plus,
  ReceiptText,
  RefreshCw,
  Trash2,
  Users,
  Wallet,
} from 'lucide-react';
import { toast } from 'sonner';
import { useNovaStore } from '../../../app/store';
import { novaNative } from '../../../platform/android/novaNative';
import { NovaSegmentedControl } from '../../../design-system/components/NovaSegmentedControl';
import { SquircleCard } from '../../../design-system/components/SquircleCard';
import {
  computeMinDebtTransfers,
  formatMoneyRial,
  useFinanceStore,
  type InstallmentPlan,
} from '../financeStore';
import type { FinanceCategoryId, TransactionDirection } from '../iranBankSmsParser';
import { FinanceCharts } from '../components/FinanceCharts';
import { ReceiptImportSheet } from '../components/ReceiptImportSheet';

const JALALI_MONTHS = [
  'فروردین', 'اردیبهشت', 'خرداد', 'تیر', 'مرداد', 'شهریور',
  'مهر', 'آبان', 'آذر', 'دی', 'بهمن', 'اسفند',
];

const CATEGORIES: Array<{ id: FinanceCategoryId; label: string }> = [
  { id: 'food', label: 'خوراک و کافه' },
  { id: 'transport', label: 'حمل‌ونقل' },
  { id: 'shopping', label: 'خرید' },
  { id: 'bills', label: 'قبض و شارژ' },
  { id: 'installment', label: 'قسط و وام' },
  { id: 'income', label: 'درآمد' },
  { id: 'other', label: 'سایر' },
];

function formatJalaliShort(ts: number): string {
  const j = toJalaali(new Date(ts));
  return `${j.jd} ${JALALI_MONTHS[j.jm - 1]}`;
}

export function FinancePage() {
  const { setActivePage, setDraftMessageRecipient } = useNovaStore();
  const {
    displayCurrency,
    accounts,
    transactions,
    splitGroups,
    splitExpenses,
    installments,
    toggleCurrency,
    addManualTransaction,
    deleteTransaction,
    confirmReviewTransaction,
    importSmsList,
    createSplitGroup,
    addSplitExpense,
    addInstallmentPlan,
    payInstallment,
  } = useFinanceStore();

  const [tab, setTab] = useState<'OVERVIEW' | 'BANK' | 'SPLIT' | 'INSTALLMENTS'>('OVERVIEW');
  const [addTxOpen, setAddTxOpen] = useState(false);
  const [receiptOpen, setReceiptOpen] = useState(false);
  const [txDir, setTxDir] = useState<TransactionDirection>('debit');
  const [txCat, setTxCat] = useState<FinanceCategoryId>('food');
  const [txAmount, setTxAmount] = useState('');
  const [txNote, setTxNote] = useState('');

  const [groupName, setGroupName] = useState('');
  const [groupMembersRaw, setGroupMembersRaw] = useState('طاها، علی');
  const [expenseTitle, setExpenseTitle] = useState('');
  const [expenseAmount, setExpenseAmount] = useState('');
  const [selectedGroupId, setSelectedGroupId] = useState<string>('');
  const [paidById, setPaidById] = useState<string>('');

  const [instTitle, setInstTitle] = useState('');
  const [instProvider, setInstProvider] = useState<InstallmentPlan['provider']>('snapppay');
  const [instCount, setInstCount] = useState('4');
  const [instAmount, setInstAmount] = useState('');

  const totalBalanceRial = accounts.reduce((s, a) => s + a.balanceRial, 0);
  const monthStart = new Date();
  monthStart.setDate(1);
  monthStart.setHours(0, 0, 0, 0);

  const monthIncome = transactions
    .filter((t) => t.direction === 'credit' && t.occurredAt >= monthStart.getTime())
    .reduce((s, t) => s + t.amountRial, 0);
  const monthExpense = transactions
    .filter((t) => t.direction === 'debit' && t.occurredAt >= monthStart.getTime())
    .reduce((s, t) => s + t.amountRial, 0);
  const pendingInstallmentsRial = installments
    .filter((p) => p.paidInstallments < p.totalInstallments)
    .reduce((s, p) => s + p.installmentAmountRial, 0);
  const spendableAfterInstRial = Math.max(0, totalBalanceRial - pendingInstallmentsRial);
  const reviewQueue = transactions.filter((t) => t.needsReview);

  const handleScanBankSms = async () => {
    let rawMessages: Array<{ address: string; body: string; date: number }> = [];
    if (novaNative.isAvailable()) {
      const threads = await novaNative.getSmsThreads(50, 0);
      for (const th of threads.slice(0, 20)) {
        const msgs = await novaNative.getThreadMessages(th.threadId, 0, 15);
        for (const m of msgs) {
          rawMessages.push({ address: m.address || th.address, body: m.body, date: m.date });
        }
      }
    } else {
      try {
        const mockThreadsRaw = window.localStorage.getItem('nova_mock_sms_threads_v1');
        const mockMsgsRaw = window.localStorage.getItem('nova_mock_sms_messages_v1');
        const map = mockMsgsRaw
          ? (JSON.parse(mockMsgsRaw) as Record<string, Array<{ address: string; body: string; date: number }>>)
          : {};
        for (const arr of Object.values(map)) {
          rawMessages.push(...arr);
        }
        if (rawMessages.length === 0 && mockThreadsRaw) {
          const ths = JSON.parse(mockThreadsRaw) as Array<{ address: string; snippet: string; date: number }>;
          rawMessages = ths.map((t) => ({ address: t.address, body: t.snippet, date: t.date }));
        }
      } catch {
        // Ignore
      }
    }

    const res = await importSmsList(rawMessages);
    toast.success(`${res.imported} تراکنش جدید وارد شد (رد OTP: ${res.skippedOtp}، تکراری: ${res.duplicated})`);
  };

  const handleSaveManualTx = async () => {
    const clean = Number(txAmount.replace(/[,٬\s]/g, ''));
    if (!Number.isFinite(clean) || clean <= 0) {
      toast.error('مبلغ معتبر وارد کن.');
      return;
    }
    const rial = displayCurrency === 'TOMAN' ? clean * 10 : clean;
    await addManualTransaction({
      direction: txDir,
      category: txCat,
      amountRial: rial,
      note: txNote,
    });
    toast.success('تراکنش ثبت شد.');
    setTxAmount('');
    setTxNote('');
    setAddTxOpen(false);
  };

  const activeGroup =
    splitGroups.find((g) => g.id === selectedGroupId) ?? splitGroups[0] ?? null;

  return (
    <div
      className="nova-page-shell nova-pan-y"
      style={{
        display: 'flex',
        flexDirection: 'column',
        gap: 12,
        width: '100%',
        maxWidth: '100%',
        minWidth: 0,
        boxSizing: 'border-box',
      }}
    >
      <NovaSegmentedControl
        aria-label="بخش‌های مالی"
        items={[
          { value: 'OVERVIEW', label: 'خلاصه' },
          { value: 'BANK', label: 'بانک و پیامک' },
          { value: 'SPLIT', label: 'دنگ گروهی' },
          { value: 'INSTALLMENTS', label: 'اقساط و وام' },
        ]}
        value={tab}
        onValueChange={(v) => setTab(v as typeof tab)}
      />

      {tab === 'OVERVIEW' && (
        <>
          {/* Hero Obsidian-Gold Total Balance Card */}
          <SquircleCard gold style={{ padding: 16, display: 'flex', flexDirection: 'column', gap: 12 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <Wallet size={18} color="var(--luxury-gold)" />
                <span style={{ fontSize: '0.84rem', fontWeight: 700, color: 'var(--text-secondary)' }}>
                  موجودی کل حساب‌ها
                </span>
              </div>
              <div style={{ display: 'flex', gap: 6 }}>
                <Button variant="glass" size="sm" onClick={toggleCurrency}>
                  {displayCurrency === 'TOMAN' ? 'تومان' : 'ریال'}
                </Button>
                <Button
                  variant="glass"
                  size="sm"
                  className="nova-circle-action"
                  icon={<Calculator size={15} />}
                  aria-label="ماشین حساب"
                  onClick={() => setActivePage('CALCULATOR')}
                />
              </div>
            </div>

            <div data-qa="finance-total-balance" style={{ fontSize: '1.55rem', fontWeight: 900, fontVariantNumeric: 'tabular-nums' }}>
              {formatMoneyRial(totalBalanceRial, displayCurrency)}
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, minmax(0, 1fr))', gap: 8 }}>
              <Glass variant="regular" style={{ borderRadius: 14, padding: '8px 10px' }}>
                <div style={{ fontSize: '0.68rem', color: 'var(--text-muted)' }}>درآمد ماه</div>
                <div style={{ fontSize: '0.8rem', fontWeight: 800, color: '#10B981' }}>
                  {formatMoneyRial(monthIncome, displayCurrency)}
                </div>
              </Glass>
              <Glass variant="regular" style={{ borderRadius: 14, padding: '8px 10px' }}>
                <div style={{ fontSize: '0.68rem', color: 'var(--text-muted)' }}>خرج ماه</div>
                <div style={{ fontSize: '0.8rem', fontWeight: 800, color: '#F43F5E' }}>
                  {formatMoneyRial(monthExpense, displayCurrency)}
                </div>
              </Glass>
              <Glass variant="regular" style={{ borderRadius: 14, padding: '8px 10px' }}>
                <div style={{ fontSize: '0.68rem', color: 'var(--text-muted)' }}>قابل خرج</div>
                <div style={{ fontSize: '0.8rem', fontWeight: 800, color: '#F59E0B' }}>
                  {formatMoneyRial(spendableAfterInstRial, displayCurrency)}
                </div>
              </Glass>
            </div>

            <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
              <Button variant="filled" tint="#10B981" size="sm" icon={<Plus size={15} />} onClick={() => setAddTxOpen(true)}>
                ثبت تراکنش
              </Button>
              <Button variant="glass" size="sm" icon={<ReceiptText size={14} />} onClick={() => setReceiptOpen(true)}>
                ثبت از رسید
              </Button>
            </div>
          </SquircleCard>

          <Glass variant="regular" style={{ borderRadius: 22, padding: 16 }}>
            <div style={{ fontWeight: 800, fontSize: '0.92rem', marginBottom: 10 }}>نمودار هزینه‌ها و روند ۶ ماهه</div>
            <FinanceCharts transactions={transactions} unit={displayCurrency} />
          </Glass>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            <span style={{ fontWeight: 800, fontSize: '0.88rem' }}>تراکنش‌های اخیر</span>
            {transactions.length === 0 ? (
              <SquircleCard style={{ padding: 18 }}>
                <div style={{ textAlign: 'center', color: 'var(--text-muted)', fontSize: '0.82rem' }}>
                  تراکنشی ثبت نشده است. با دکمه «ثبت تراکنش» یا «بانک و پیامک» شروع کن.
                </div>
              </SquircleCard>
            ) : (
              transactions.slice(0, 15).map((tx) => (
                <SquircleCard key={tx.id} style={{ padding: '10px 14px' }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
                    <div style={{ minWidth: 0, flex: 1 }}>
                      <div style={{ fontWeight: 700, fontSize: '0.86rem', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                        {tx.note}
                      </div>
                      <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>
                        {tx.bankLabel} · {formatJalaliShort(tx.occurredAt)}
                      </div>
                    </div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexShrink: 0 }}>
                      <span
                        style={{
                          fontWeight: 800,
                          fontSize: '0.84rem',
                          color: tx.direction === 'credit' ? '#10B981' : '#F43F5E',
                          fontVariantNumeric: 'tabular-nums',
                        }}
                      >
                        {tx.direction === 'credit' ? '+' : '-'}
                        {formatMoneyRial(tx.amountRial, displayCurrency)}
                      </span>
                      <button
                        type="button"
                        aria-label="حذف تراکنش"
                        onClick={() => deleteTransaction(tx.id)}
                        style={{ background: 'none', border: 'none', color: 'var(--text-muted)', cursor: 'pointer', padding: 4 }}
                      >
                        <Trash2 size={14} />
                      </button>
                    </div>
                  </div>
                </SquircleCard>
              ))
            )}
          </div>
        </>
      )}

      {tab === 'BANK' && (
        <>
          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
            <Button
              variant="filled"
              tint="#10B981"
              size="md"
              icon={<RefreshCw size={15} />}
              onClick={() => void handleScanBankSms()}
            >
              همگام‌سازی پیامک‌های بانکی
            </Button>
            <Button
              variant="glass"
              size="md"
              icon={<ReceiptText size={15} />}
              onClick={() => setReceiptOpen(true)}
            >
              ثبت از متن/رسید
            </Button>
          </div>

          <div data-qa-overflow-ok="true" className="nova-scroll-fade" style={{ display: 'flex', gap: 10 }}>
            {accounts.map((acc) => (
              <Glass
                key={acc.id}
                variant="regular"
                style={{
                  minWidth: 210,
                  flexShrink: 0,
                  borderRadius: 20,
                  padding: 14,
                  display: 'flex',
                  flexDirection: 'column',
                  gap: 6,
                }}
              >
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <span style={{ fontWeight: 800, fontSize: '0.88rem' }}>{acc.bankLabel}</span>
                  <CreditCard size={16} color="var(--luxury-gold)" />
                </div>
                <div dir="ltr" style={{ fontSize: '0.76rem', color: 'var(--text-muted)', textAlign: 'right' }}>
                  •••• {acc.cardLast4}
                </div>
                <div style={{ fontWeight: 900, fontSize: '1rem', color: '#10B981', marginTop: 4 }}>
                  {formatMoneyRial(acc.balanceRial, displayCurrency)}
                </div>
              </Glass>
            ))}
          </div>

          {reviewQueue.length > 0 && (
            <Glass variant="regular" style={{ borderRadius: 20, padding: 14, display: 'flex', flexDirection: 'column', gap: 8 }}>
              <span style={{ fontWeight: 800, fontSize: '0.88rem', color: '#F59E0B' }}>
                صف تایید تراکنش‌های نیازمند بررسی ({reviewQueue.length})
              </span>
              {reviewQueue.map((tx) => (
                <SquircleCard key={tx.id} style={{ padding: 10, display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div style={{ fontSize: '0.82rem', fontWeight: 700 }}>{tx.bankLabel} · {formatMoneyRial(tx.amountRial, displayCurrency)}</div>
                    <div style={{ fontSize: '0.7rem', color: 'var(--text-muted)' }}>{tx.reviewReason}</div>
                  </div>
                  <Button variant="filled" size="sm" icon={<Check size={14} />} onClick={() => confirmReviewTransaction(tx.id)}>
                    تایید
                  </Button>
                </SquircleCard>
              ))}
            </Glass>
          )}
        </>
      )}

      {tab === 'SPLIT' && (
        <>
          <Glass variant="regular" style={{ borderRadius: 20, padding: 14, display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <Users size={17} color="var(--accent-primary)" />
              <span style={{ fontWeight: 800, fontSize: '0.9rem' }}>ساخت گروه دنگ جدید</span>
            </div>
            <Input placeholder="نام گروه (مثلاً: سفر شمال)" value={groupName} onValueChange={setGroupName} />
            <Input placeholder="اعضا با کاما (مثلاً: طاها، علی، متین)" value={groupMembersRaw} onValueChange={setGroupMembersRaw} />
            <Button
              variant="filled"
              size="md"
              onClick={() => {
                const members = groupMembersRaw.split(/[,،]+/);
                if (!groupName.trim() || members.filter((m) => m.trim()).length < 2) {
                  toast.error('نام گروه و حداقل ۲ عضو را وارد کن.');
                  return;
                }
                createSplitGroup(groupName, members);
                setGroupName('');
                toast.success('گروه ساخته شد.');
              }}
            >
              ساخت گروه
            </Button>
          </Glass>

          {activeGroup && (
            <Glass variant="regular" className="nova-stack-owner" style={{ borderRadius: 20, padding: 14, display: 'flex', flexDirection: 'column', gap: 10 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
                <NovaMenuSelect
                  aria-label="انتخاب گروه دنگ"
                  value={activeGroup.id}
                  onValueChange={(id) => {
                    setSelectedGroupId(id);
                    const g = splitGroups.find((x) => x.id === id);
                    setPaidById(g?.members[0]?.id ?? '');
                  }}
                  items={splitGroups.map((g) => ({ value: g.id, label: g.name }))}
                />
                <span style={{ fontSize: '0.74rem', color: 'var(--text-muted)' }}>
                  {activeGroup.members.map((m) => m.name).join(' · ')}
                </span>
              </div>

              <Input placeholder="عنوان هزینه (مثلاً: شام)" value={expenseTitle} onValueChange={setExpenseTitle} />
              <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
                <div style={{ flex: 1, minWidth: 130 }}>
                  <Input
                    placeholder={`مبلغ (${displayCurrency === 'TOMAN' ? 'تومان' : 'ریال'})`}
                    value={expenseAmount}
                    onValueChange={setExpenseAmount}
                    dir="ltr"
                  />
                </div>
                <NovaMenuSelect
                  aria-label="پرداخت‌کننده"
                  value={paidById || activeGroup.members[0]?.id || ''}
                  onValueChange={setPaidById}
                  items={activeGroup.members.map((m) => ({ value: m.id, label: m.name }))}
                />
                <Button
                  variant="filled"
                  size="md"
                  onClick={() => {
                    const num = Number(expenseAmount.replace(/[,٬\s]/g, ''));
                    if (!Number.isFinite(num) || num <= 0) {
                      toast.error('مبلغ معتبر وارد کن.');
                      return;
                    }
                    const payer = paidById || activeGroup.members[0]?.id;
                    if (!payer) return;
                    addSplitExpense(
                      activeGroup.id,
                      expenseTitle,
                      displayCurrency === 'TOMAN' ? num * 10 : num,
                      payer
                    );
                    setExpenseTitle('');
                    setExpenseAmount('');
                    toast.success('دنگ ثبت شد.');
                  }}
                >
                  ثبت هزینه
                </Button>
              </div>

              {/* Settlement Min Transfers */}
              {(() => {
                const transfers = computeMinDebtTransfers(activeGroup, splitExpenses);
                return (
                  <SquircleCard gold style={{ padding: 12, display: 'flex', flexDirection: 'column', gap: 8 }}>
                    <span style={{ fontWeight: 800, fontSize: '0.86rem' }}>تسویه‌حساب بهینه</span>
                    {transfers.length === 0 ? (
                      <span style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>
                        همه‌چیز تسویه است.
                      </span>
                    ) : (
                      transfers.map((tr, i) => (
                        <div key={i} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
                          <span style={{ fontSize: '0.8rem' }}>
                            «{tr.fromName}» باید <b>{formatMoneyRial(tr.amountRial, displayCurrency)}</b> به «{tr.toName}» بزند
                          </span>
                          <Button
                            variant="glass"
                            size="sm"
                            onClick={() => {
                              setDraftMessageRecipient({ name: tr.fromName, number: tr.fromName });
                              setActivePage('MESSAGES');
                            }}
                          >
                            یادآوری پیامکی
                          </Button>
                        </div>
                      ))
                    )}
                  </SquircleCard>
                );
              })()}
            </Glass>
          )}
        </>
      )}

      {tab === 'INSTALLMENTS' && (
        <>
          <Glass variant="regular" className="nova-stack-owner" style={{ borderRadius: 20, padding: 14, display: 'flex', flexDirection: 'column', gap: 10 }}>
            <span style={{ fontWeight: 800, fontSize: '0.9rem' }}>افزودن قسط یا وام (اسنپ‌پی / دیجی‌پی / بانک)</span>
            <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
              <NovaMenuSelect
                aria-label="ارائه‌دهنده قسط"
                value={instProvider}
                onValueChange={(v) => {
                  const p = v as InstallmentPlan['provider'];
                  setInstProvider(p);
                  if (p === 'snapppay') setInstCount('4');
                }}
                items={[
                  { value: 'snapppay', label: 'اسنپ‌پی (۴ قسطه)' },
                  { value: 'digipay', label: 'دیجی‌پی' },
                  { value: 'bank', label: 'وام بانکی' },
                ]}
              />
            </div>
            <Input placeholder="عنوان خرید یا وام (مثلاً: هدفون سونی)" value={instTitle} onValueChange={setInstTitle} />
            <div style={{ display: 'flex', gap: 8 }}>
              <div style={{ flex: 1 }}>
                <Input
                  placeholder={`مبلغ هر قسط (${displayCurrency === 'TOMAN' ? 'تومان' : 'ریال'})`}
                  value={instAmount}
                  onValueChange={setInstAmount}
                  dir="ltr"
                />
              </div>
              <div style={{ width: 90 }}>
                <Input placeholder="تعداد" value={instCount} onValueChange={setInstCount} dir="ltr" />
              </div>
            </div>
            <Button
              variant="filled"
              size="md"
              onClick={() => {
                const amt = Number(instAmount.replace(/[,٬\s]/g, ''));
                const cnt = Number(instCount);
                if (!instTitle.trim() || !Number.isFinite(amt) || amt <= 0) {
                  toast.error('عنوان و مبلغ هر قسط را وارد کن.');
                  return;
                }
                addInstallmentPlan({
                  title: instTitle,
                  provider: instProvider,
                  totalInstallments: Number.isFinite(cnt) && cnt > 0 ? cnt : 4,
                  installmentAmountRial: displayCurrency === 'TOMAN' ? amt * 10 : amt,
                });
                setInstTitle('');
                setInstAmount('');
                toast.success('برنامه اقساط ثبت شد.');
              }}
            >
              ثبت قسط
            </Button>
          </Glass>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            {installments.map((plan) => {
              const remaining = (plan.totalInstallments - plan.paidInstallments) * plan.installmentAmountRial;
              const pct = Math.round((plan.paidInstallments / plan.totalInstallments) * 100);
              return (
                <SquircleCard key={plan.id} style={{ padding: 14, display: 'flex', flexDirection: 'column', gap: 8 }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                    <span style={{ fontWeight: 800, fontSize: '0.9rem' }}>{plan.title}</span>
                    <span style={{ fontSize: '0.74rem', color: 'var(--luxury-gold)' }}>
                      {plan.paidInstallments} از {plan.totalInstallments} قسط
                    </span>
                  </div>
                  <Progress aria-label={plan.title} value={pct} max={100} />
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: '0.76rem', color: 'var(--text-secondary)' }}>
                    <span>باقیمانده: {formatMoneyRial(remaining, displayCurrency)}</span>
                    <span>سررسید: {formatJalaliShort(plan.nextDueDateMs)}</span>
                  </div>
                  {plan.paidInstallments < plan.totalInstallments && (
                    <Button variant="glass" size="sm" onClick={() => void payInstallment(plan.id, true)}>
                      ثبت پرداخت قسط ({formatMoneyRial(plan.installmentAmountRial, displayCurrency)})
                    </Button>
                  )}
                </SquircleCard>
              );
            })}
          </div>
        </>
      )}

      {/* Manual Transaction Sheet */}
      <Sheet open={addTxOpen} onOpenChange={setAddTxOpen} title="ثبت تراکنش جدید">
        <div data-qa="overlay" style={{ display: 'flex', flexDirection: 'column', gap: 12, padding: '6px 4px 18px' }}>
          <NovaSegmentedControl
            aria-label="نوع تراکنش"
            items={[
              { value: 'debit', label: 'هزینه' },
              { value: 'credit', label: 'درآمد' },
            ]}
            value={txDir}
            onValueChange={(v) => setTxDir(v as TransactionDirection)}
          />
          <Input
            placeholder={`مبلغ (${displayCurrency === 'TOMAN' ? 'تومان' : 'ریال'})`}
            value={txAmount}
            onValueChange={setTxAmount}
            dir="ltr"
          />
          <Input placeholder="توضیحات (مثلاً: قهوه کافه)" value={txNote} onValueChange={setTxNote} />
          <NovaMenuSelect
            aria-label="دسته‌بندی مالی"
            value={txCat}
            onValueChange={(v) => setTxCat(v as FinanceCategoryId)}
            items={CATEGORIES.map((c) => ({ value: c.id, label: c.label }))}
          />
          <Button variant="filled" tint="#10B981" size="lg" onClick={() => void handleSaveManualTx()}>
            ذخیره تراکنش
          </Button>
        </div>
      </Sheet>

      <ReceiptImportSheet open={receiptOpen} onOpenChange={setReceiptOpen} />
    </div>
  );
}

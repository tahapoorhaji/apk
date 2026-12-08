import { useMemo, useState } from 'react';
import { toJalaali } from 'jalaali-js';
import { Button, Glass, Input, Progress, Sheet } from 'glisse';
import {
  BarChart3,
  Briefcase,
  Calculator,
  CalendarClock,
  Car,
  Check,
  ChevronLeft,
  Coffee,
  Copy,
  CreditCard,
  Gift,
  HeartHandshake,
  Home as HomeIcon,
  MessageSquareText,
  Pencil,
  PieChart,
  Plane,
  Plus,
  ReceiptText,
  ShoppingBag,
  Sparkles,
  Trash2,
  UserPlus,
  Users,
  Wallet,
} from 'lucide-react';
import { toast } from 'sonner';
import { useNovaStore } from '../../../app/store';
import { NovaSegmentedControl } from '../../../design-system/components/NovaSegmentedControl';
import { NovaMenuSelect } from '../../../design-system/components/NovaMenuSelect';
import { SquircleCard } from '../../../design-system/components/SquircleCard';
import { AddExpenseSheet } from '../components/AddExpenseSheet';
import { BankSmsReviewSheet } from '../components/BankSmsReviewSheet';
import { AddDuePlanSheet, BnplHubSheet, DuePlanDetailSheet, DueQuickPaySheet } from '../components/DueModals';
import { FinanceCharts } from '../components/FinanceCharts';
import { EXPENSE_PICKER_CATEGORIES, getCategoryMeta } from '../financeCategories';
import {
  computeMinDebtTransfers,
  formatMoneyRial,
  getInstallmentAmountForIndex,
  useFinanceStore,
  type FinanceTransaction,
  type GroupIconId,
  type InstallmentPlan,
} from '../financeStore';
import type { FinanceCategoryId } from '../iranBankSmsParser';

const JALALI_MONTHS = [
  'فروردین', 'اردیبهشت', 'خرداد', 'تیر', 'مرداد', 'شهریور',
  'مهر', 'آبان', 'آذر', 'دی', 'بهمن', 'اسفند',
];

const GROUP_ICONS: Array<{ id: GroupIconId; label: string; icon: typeof Users }> = [
  { id: 'group', label: 'عمومی', icon: Users },
  { id: 'home', label: 'خانه', icon: HomeIcon },
  { id: 'trip', label: 'سفر', icon: Plane },
  { id: 'coffee', label: 'کافه', icon: Coffee },
  { id: 'shopping', label: 'خرید', icon: ShoppingBag },
  { id: 'car', label: 'خودرو', icon: Car },
  { id: 'gift', label: 'هدیه', icon: Gift },
  { id: 'work', label: 'کار', icon: Briefcase },
  { id: 'friends', label: 'دوستان', icon: HeartHandshake },
];

function getGroupIconComponent(id: GroupIconId | undefined) {
  return GROUP_ICONS.find((g) => g.id === id)?.icon ?? Users;
}

function getJalaliDayBucketLabel(ts: number): string {
  const now = new Date();
  const d = new Date(ts);
  const startToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
  const startTarget = new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime();
  const diffDays = Math.round((startToday - startTarget) / 86400_000);
  if (diffDays === 0) return 'امروز';
  if (diffDays === 1) return 'دیروز';
  const j = toJalaali(d);
  return `${j.jd} ${JALALI_MONTHS[j.jm - 1]}`;
}

function daysUntilMs(ts: number): number {
  const now = new Date();
  const todayStart = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
  return Math.round((ts - todayStart) / 86400_000);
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
    budgetsRial,
    monthlyBudgetCapRial,
    friends,
    events,
    userBankCard,
    toggleCurrency,
    setUserBankCard,
    setMonthlyBudgetCap,
    updateTransaction,
    deleteTransaction,
    createSplitGroup,
    addFriend,
    deleteFriend,
    addEvent,
    deleteEvent,
  } = useFinanceStore();

  const [tab, setTab] = useState<'HOME' | 'DUES' | 'GROUPS' | 'ANALYTICS'>('HOME');
  const [addExpenseOpen, setAddExpenseOpen] = useState(false);
  const [addExpenseScope, setAddExpenseScope] = useState<'personal' | 'group' | 'event'>('personal');
  const [smsReviewOpen, setSmsReviewOpen] = useState(false);
  const [historySheetOpen, setHistorySheetOpen] = useState(false);

  // History filter state
  const currentJ = useMemo(() => toJalaali(new Date()), []);
  const [historyScope, setHistoryScope] = useState<'all' | 'personal' | 'group'>('all');
  const [historyMonthFilter, setHistoryMonthFilter] = useState<string>(`${currentJ.jy}-${currentJ.jm}`);

  // Expense detail edit sheet
  const [detailTx, setDetailTx] = useState<FinanceTransaction | null>(null);
  const [editingDetail, setEditingDetail] = useState(false);
  const [editTxTitle, setEditTxTitle] = useState('');
  const [editTxToman, setEditTxToman] = useState('');
  const [editTxCat, setEditTxCat] = useState<FinanceCategoryId>('other');

  // Dues state
  const [duesFilterName, setDuesFilterName] = useState<string>('ALL');
  const [duesShowPaid, setDuesShowPaid] = useState(false);
  const [quickPayPlan, setQuickPayPlan] = useState<InstallmentPlan | null>(null);
  const [detailPlanId, setDetailPlanId] = useState<string | null>(null);
  const [addDueOpen, setAddDueOpen] = useState(false);
  const [bnplHubOpen, setBnplHubOpen] = useState(false);

  // Groups/Friends/Events state
  const [groupsSubTab, setGroupsSubTab] = useState<'groups' | 'friends' | 'events'>('groups');
  const [createGroupOpen, setCreateGroupOpen] = useState(false);
  const [newGroupName, setNewGroupName] = useState('');
  const [newGroupMembers, setNewGroupMembers] = useState('طاها، علی');
  const [newGroupIcon, setNewGroupIcon] = useState<GroupIconId>('group');
  const [newGroupMode, setNewGroupMode] = useState<'split' | 'track_only'>('split');
  const [selectedGroupId, setSelectedGroupId] = useState('');
  const [cardInputOpen, setCardInputOpen] = useState(false);
  const [cardDraft, setCardDraft] = useState(userBankCard);

  const [friendName, setFriendName] = useState('');
  const [friendPhone, setFriendPhone] = useState('');
  const [eventTitle, setEventTitle] = useState('');
  const [eventGuests, setEventGuests] = useState('');

  // Analytics & Budget state
  const [analyticsSubTab, setAnalyticsSubTab] = useState<'analytics' | 'budget'>('analytics');
  const [analyticsScope, setAnalyticsScope] = useState<'all' | 'personal' | 'group'>('all');
  const [analyticsPeriod, setAnalyticsPeriod] = useState<3 | 6 | 12>(6);
  const [budgetCapDraft, setBudgetCapDraft] = useState(String(Math.round(monthlyBudgetCapRial / 10)));

  const totalBalanceRial = accounts.reduce((s, a) => s + a.balanceRial, 0);

  const monthStats = useMemo(() => {
    let income = 0;
    let expense = 0;
    for (const t of transactions) {
      const j = toJalaali(new Date(t.occurredAt));
      if (j.jy === currentJ.jy && j.jm === currentJ.jm) {
        if (t.direction === 'credit') income += t.amountRial;
        else expense += t.amountRial;
      }
    }
    return { income, expense };
  }, [transactions, currentJ]);

  const unreviewedCount = useMemo(
    () => transactions.filter((t) => t.needsReview).length,
    [transactions]
  );

  const activePlans = useMemo(
    () => installments.filter((p) => !p.settled && p.paidInstallments < p.totalInstallments),
    [installments]
  );
  const settledPlans = useMemo(
    () => installments.filter((p) => p.settled || p.paidInstallments >= p.totalInstallments),
    [installments]
  );

  // Recent expenses grouped by Jalali day
  const recentGrouped = useMemo(() => {
    const groups: Array<{ dayLabel: string; totalDebitRial: number; items: FinanceTransaction[] }> = [];
    const byLabel = new Map<string, { dayLabel: string; totalDebitRial: number; items: FinanceTransaction[] }>();
    for (const tx of transactions.slice(0, 24)) {
      const label = getJalaliDayBucketLabel(tx.occurredAt);
      let grp = byLabel.get(label);
      if (!grp) {
        grp = { dayLabel: label, totalDebitRial: 0, items: [] };
        byLabel.set(label, grp);
        groups.push(grp);
      }
      if (tx.direction === 'debit') grp.totalDebitRial += tx.amountRial;
      grp.items.push(tx);
    }
    return groups;
  }, [transactions]);

  // History sheet filtered transactions
  const historyFiltered = useMemo(() => {
    return transactions.filter((t) => {
      if (historyScope === 'personal' && t.groupId) return false;
      if (historyScope === 'group' && !t.groupId) return false;
      if (historyMonthFilter !== 'ALL') {
        const j = toJalaali(new Date(t.occurredAt));
        if (`${j.jy}-${j.jm}` !== historyMonthFilter) return false;
      }
      return true;
    });
  }, [transactions, historyScope, historyMonthFilter]);

  // Dues calculations
  const filteredPlans = useMemo(() => {
    const base = duesShowPaid ? settledPlans : activePlans;
    if (duesFilterName === 'ALL') return base;
    return base.filter((p) => p.title === duesFilterName);
  }, [activePlans, settledPlans, duesShowPaid, duesFilterName]);

  const monthRemainingDuesRial = useMemo(() => {
    return activePlans.reduce((acc, p) => {
      const j = toJalaali(new Date(p.nextDueDateMs));
      if (j.jy === currentJ.jy && j.jm === currentJ.jm) {
        return acc + getInstallmentAmountForIndex(p, p.paidInstallments);
      }
      return acc;
    }, 0);
  }, [activePlans, currentJ]);

  const duesForecastBars = useMemo(() => {
    const arr: Array<{ label: string; amountRial: number }> = [];
    for (let m = 0; m < 5; m++) {
      const targetJm = ((currentJ.jm - 1 + m) % 12) + 1;
      const targetJy = currentJ.jy + Math.floor((currentJ.jm - 1 + m) / 12);
      let amountRial = 0;
      for (const p of activePlans) {
        const rem = p.totalInstallments - p.paidInstallments;
        if (m < rem) {
          amountRial += getInstallmentAmountForIndex(p, p.paidInstallments + m);
        }
      }
      arr.push({
        label: `${JALALI_MONTHS[targetJm - 1].slice(0, 3)}${targetJy !== currentJ.jy ? ' ' + String(targetJy).slice(2) : ''}`,
        amountRial,
      });
    }
    return arr;
  }, [activePlans, currentJ]);
  const maxForecastRial = Math.max(1, ...duesForecastBars.map((b) => b.amountRial));

  // Analytics scoped transactions
  const analyticsTransactions = useMemo(() => {
    return transactions.filter((t) => {
      if (analyticsScope === 'personal') return !t.groupId;
      if (analyticsScope === 'group') return Boolean(t.groupId);
      return true;
    });
  }, [transactions, analyticsScope]);

  const budgetProgressPct = monthlyBudgetCapRial > 0
    ? Math.min(100, Math.round((monthStats.expense / monthlyBudgetCapRial) * 100))
    : 0;
  const remainingBudgetRial = Math.max(0, monthlyBudgetCapRial - monthStats.expense);
  const remainingDaysInMonth = Math.max(1, (currentJ.jm <= 6 ? 31 : 30) - currentJ.jd + 1);
  const dailyAllowanceRial = Math.round(remainingBudgetRial / remainingDaysInMonth);

  const activeGroup = splitGroups.find((g) => g.id === selectedGroupId) ?? splitGroups[0] ?? null;

  const openTxDetail = (tx: FinanceTransaction) => {
    setDetailTx(tx);
    setEditingDetail(false);
    setEditTxTitle(tx.title || tx.note);
    setEditTxToman(String(Math.round(tx.amountRial / 10)));
    setEditTxCat(tx.category);
  };

  return (
    <div
      className="nova-page-shell nova-pan-y"
      style={{ display: 'flex', flexDirection: 'column', gap: 12, paddingBottom: 82 }}
    >
      {/* Clean Header Bar with 1-Tap Calculator & Unit Toggle */}
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
          <Wallet size={18} color="#10B981" />
          <span style={{ fontWeight: 800, fontSize: '0.96rem' }}>مالی نوا</span>
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
          <Button
            variant="glass"
            size="sm"
            onClick={toggleCurrency}
          >
            {displayCurrency === 'TOMAN' ? 'تومان' : 'ریال'}
          </Button>
          <Button
            variant="glass"
            size="sm"
            className="nova-circle-action"
            icon={<Calculator size={16} />}
            aria-label="باز کردن ماشین‌حساب"
            data-qa="finance-open-calculator"
            onClick={() => setActivePage('CALCULATOR')}
          />
          <Button
            variant="filled"
            tint="#10B981"
            size="sm"
            className="nova-circle-action"
            icon={<Plus size={16} />}
            aria-label="ثبت خرج"
            onClick={() => {
              setAddExpenseScope('personal');
              setAddExpenseOpen(true);
            }}
          />
        </div>
      </div>

      {/* 4-Tab Tallio Architecture Segmented Header */}
      <NovaSegmentedControl
        aria-label="بخش‌های مالی نوا"
        items={[
          { value: 'HOME', label: 'خانه' },
          { value: 'DUES', label: 'سررسیدها' },
          { value: 'GROUPS', label: 'گروهها' },
          { value: 'ANALYTICS', label: 'تحلیل' },
        ]}
        value={tab}
        onValueChange={(v) => setTab(v as typeof tab)}
      />

      {/* ==================== TAB 1: HOME (خانه) ==================== */}
      {tab === 'HOME' && (
        <>
          {/* Hero Spend Card (Tapping opens full Expenses History) */}
          <SquircleCard
            onClick={() => setHistorySheetOpen(true)}
            data-qa="finance-hero-spend"
            style={{
              padding: 16,
              cursor: 'pointer',
              background: 'linear-gradient(145deg, rgba(16, 185, 129, 0.16), rgba(10, 14, 22, 0.85))',
              border: '1px solid rgba(16, 185, 129, 0.28)',
            }}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 4 }}>
              <span style={{ fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
                خرج {JALALI_MONTHS[currentJ.jm - 1]} ماه
              </span>
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 3, fontSize: '0.72rem', color: '#34D399' }}>
                تاریخچه هزینه‌ها <ChevronLeft size={13} />
              </span>
            </div>
            <div style={{ fontSize: '1.65rem', fontWeight: 900, fontVariantNumeric: 'tabular-nums' }}>
              {formatMoneyRial(monthStats.expense, displayCurrency)}
            </div>
            <div style={{ marginTop: 10 }}>
              <Progress value={budgetProgressPct} />
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: '0.7rem', color: 'var(--text-muted)', marginTop: 5 }}>
                <span>{budgetProgressPct}% از بودجه ماهانه</span>
                <span>موجودی کل: {formatMoneyRial(totalBalanceRial, displayCurrency)}</span>
              </div>
            </div>
          </SquircleCard>

          {/* Secondary Account & Income Strip + Quick Actions */}
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8, flexWrap: 'wrap' }}>
            <Button
              variant="filled"
              tint="#10B981"
              size="sm"
              icon={<Plus size={15} />}
              onClick={() => {
                setAddExpenseScope('personal');
                setAddExpenseOpen(true);
              }}
            >
              ثبت خرج امروز
            </Button>

            <Button
              variant="glass"
              size="sm"
              data-qa="finance-open-sms-review"
              icon={<MessageSquareText size={15} />}
              onClick={() => setSmsReviewOpen(true)}
            >
              {unreviewedCount > 0
                ? `صف پیامک بانکی (${unreviewedCount})`
                : 'بررسی پیامک بانکی'}
            </Button>

            <span style={{ fontSize: '0.74rem', color: '#34D399', fontWeight: 700 }}>
              درآمد ماه: +{formatMoneyRial(monthStats.income, displayCurrency)}
            </span>
          </div>

          {/* Upcoming Dues Carousel */}
          <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span style={{ fontWeight: 800, fontSize: '0.84rem' }}>سررسیدهای پیش‌رو</span>
              <button
                type="button"
                onClick={() => setTab('DUES')}
                style={{
                  background: 'transparent',
                  border: 'none',
                  color: '#34D399',
                  fontSize: '0.76rem',
                  fontWeight: 700,
                  cursor: 'pointer',
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: 2,
                }}
              >
                همه <ChevronLeft size={13} />
              </button>
            </div>

            {activePlans.length === 0 ? (
              <SquircleCard style={{ padding: 12 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                  <span style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>
                    سررسید یا قسط فعالی ثبت نشده است.
                  </span>
                  <Button variant="glass" size="sm" onClick={() => setAddDueOpen(true)}>
                    + سررسید جدید
                  </Button>
                </div>
              </SquircleCard>
            ) : (
              <div className="nova-scroll-fade" data-qa-overflow-ok="true" style={{ display: 'flex', gap: 8 }}>
                {activePlans.slice(0, 8).map((p) => {
                  const dLeft = daysUntilMs(p.nextDueDateMs);
                  const dueBadge = dLeft <= 0 ? 'امروز' : `${dLeft} روز دیگر`;
                  const amt = getInstallmentAmountForIndex(p, p.paidInstallments);
                  return (
                    <button
                      key={p.id}
                      type="button"
                      onClick={() => setQuickPayPlan(p)}
                      style={{
                        minWidth: 164,
                        flexShrink: 0,
                        padding: '10px 12px',
                        borderRadius: 16,
                        textAlign: 'right',
                        cursor: 'pointer',
                        color: 'inherit',
                        background: dLeft <= 1 ? 'rgba(245, 158, 11, 0.14)' : 'rgba(255,255,255,0.05)',
                        border: dLeft <= 1 ? '1px solid rgba(245, 158, 11, 0.35)' : '1px solid rgba(255,255,255,0.09)',
                      }}
                    >
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: '0.7rem', color: dLeft <= 1 ? '#FBBF24' : 'var(--text-muted)' }}>
                        <span>{dueBadge}</span>
                        <span>قسط {p.paidInstallments + 1}/{p.totalInstallments}</span>
                      </div>
                      <div style={{ fontWeight: 800, fontSize: '0.82rem', marginTop: 4, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                        {p.title}
                      </div>
                      <div style={{ fontSize: '0.8rem', fontWeight: 700, color: '#F43F5E', marginTop: 3 }}>
                        {formatMoneyRial(amt, displayCurrency)}
                      </div>
                    </button>
                  );
                })}
              </div>
            )}
          </div>

          {/* 4 Quick Access Tiles */}
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, minmax(0, 1fr))', gap: 7 }}>
            {(
              [
                { label: 'هزینه‌ها', icon: ReceiptText, action: () => setHistorySheetOpen(true) },
                { label: 'تحلیل', icon: PieChart, action: () => { setAnalyticsSubTab('analytics'); setTab('ANALYTICS'); } },
                { label: 'بودجه', icon: BarChart3, action: () => { setAnalyticsSubTab('budget'); setTab('ANALYTICS'); } },
                { label: 'رویدادها', icon: Sparkles, action: () => { setGroupsSubTab('events'); setTab('GROUPS'); } },
              ] as const
            ).map((tile) => {
              const Icon = tile.icon;
              return (
                <button
                  key={tile.label}
                  type="button"
                  onClick={tile.action}
                  style={{
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: 'center',
                    gap: 5,
                    padding: '10px 6px',
                    borderRadius: 15,
                    background: 'rgba(255,255,255,0.04)',
                    border: '1px solid rgba(255,255,255,0.08)',
                    color: 'inherit',
                    cursor: 'pointer',
                  }}
                >
                  <Icon size={17} color="#10B981" />
                  <span style={{ fontSize: '0.73rem', fontWeight: 700 }}>{tile.label}</span>
                </button>
              );
            })}
          </div>

          {/* Recent Expenses Grouped by Jalali Day */}
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span style={{ fontWeight: 800, fontSize: '0.86rem' }}>آخرین هزینه‌ها</span>
              {transactions.length > 0 && (
                <button
                  type="button"
                  onClick={() => setHistorySheetOpen(true)}
                  style={{ background: 'transparent', border: 'none', color: 'var(--text-secondary)', fontSize: '0.74rem', cursor: 'pointer' }}
                >
                  مشاهده همه
                </button>
              )}
            </div>

            {recentGrouped.length === 0 ? (
              <SquircleCard style={{ padding: 16 }}>
                <div style={{ textAlign: 'center', fontSize: '0.82rem', color: 'var(--text-muted)' }}>
                  هنوز تراکنشی ثبت نشده — با دکمه «+ ثبت خرج» شروع کن.
                </div>
              </SquircleCard>
            ) : (
              recentGrouped.map((grp) => (
                <div key={grp.dayLabel} style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: '0.72rem', color: 'var(--text-muted)', paddingInline: 4 }}>
                    <span>{grp.dayLabel}</span>
                    {grp.totalDebitRial > 0 && <span>جمع روز: {formatMoneyRial(grp.totalDebitRial, displayCurrency)}</span>}
                  </div>
                  {grp.items.map((tx) => {
                    const meta = getCategoryMeta(tx.category);
                    return (
                      <button
                        key={tx.id}
                        type="button"
                        onClick={() => openTxDetail(tx)}
                        style={{
                          display: 'flex',
                          justifyContent: 'space-between',
                          alignItems: 'center',
                          gap: 10,
                          padding: '10px 12px',
                          borderRadius: 16,
                          textAlign: 'right',
                          cursor: 'pointer',
                          color: 'inherit',
                          background: 'rgba(255,255,255,0.04)',
                          border: tx.needsReview
                            ? '1px solid rgba(245, 158, 11, 0.45)'
                            : '1px solid rgba(255,255,255,0.07)',
                        }}
                      >
                        <div style={{ display: 'flex', alignItems: 'center', gap: 9, minWidth: 0 }}>
                          <span style={{ width: 9, height: 9, borderRadius: '50%', background: meta.color, flexShrink: 0 }} />
                          <div style={{ minWidth: 0 }}>
                            <div style={{ fontWeight: 700, fontSize: '0.83rem', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                              {tx.title || tx.note}
                            </div>
                            <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', fontSize: '0.7rem', color: 'var(--text-muted)', marginTop: 2 }}>
                              <span>{meta.shortLabel}</span>
                              <span>· {tx.bankLabel}</span>
                              {tx.bnplInstallmentLabel && (
                                <span style={{ color: '#A78BFA' }}>· {tx.bnplInstallmentLabel}</span>
                              )}
                            </div>
                          </div>
                        </div>
                        <span
                          style={{
                            fontWeight: 800,
                            fontSize: '0.84rem',
                            fontVariantNumeric: 'tabular-nums',
                            color: tx.direction === 'credit' ? '#34D399' : '#FB7185',
                            whiteSpace: 'nowrap',
                          }}
                        >
                          {tx.direction === 'credit' ? '+' : '−'}
                          {formatMoneyRial(tx.amountRial, displayCurrency)}
                        </span>
                      </button>
                    );
                  })}
                </div>
              ))
            )}
          </div>
        </>
      )}

      {/* ==================== TAB 2: DUES (سررسیدها) ==================== */}
      {tab === 'DUES' && (
        <>
          <SquircleCard style={{ padding: 15 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
              <div>
                <div style={{ fontSize: '0.74rem', color: 'var(--text-muted)' }}>باقی‌مانده این ماه</div>
                <div style={{ fontSize: '1.35rem', fontWeight: 900, marginTop: 2 }}>
                  {formatMoneyRial(monthRemainingDuesRial, displayCurrency)}
                </div>
              </div>
              {activePlans.some((p) => daysUntilMs(p.nextDueDateMs) <= 0) && (
                <span
                  style={{
                    padding: '4px 10px',
                    borderRadius: 999,
                    background: 'rgba(245, 158, 11, 0.2)',
                    color: '#FBBF24',
                    fontSize: '0.72rem',
                    fontWeight: 800,
                  }}
                >
                  پرداخت بعدی امروز
                </span>
              )}
            </div>

            <div style={{ display: 'flex', gap: 8, marginTop: 10, flexWrap: 'wrap' }}>
              <Button variant="filled" tint="#10B981" size="sm" icon={<Plus size={14} />} onClick={() => setAddDueOpen(true)}>
                افزودن سررسید
              </Button>
              <Button variant="glass" size="sm" icon={<CreditCard size={14} />} onClick={() => setBnplHubOpen(true)}>
                سرویس‌های اعتباری (BNPL)
              </Button>
            </div>
          </SquircleCard>

          {/* Horizontal Filter Pills by Plan Name */}
          {installments.length > 0 && (
            <div className="nova-scroll-fade" data-qa-overflow-ok="true" style={{ display: 'flex', gap: 6 }}>
              <Button
                variant={duesFilterName === 'ALL' ? 'filled' : 'glass'}
                size="sm"
                style={{ flexShrink: 0 }}
                onClick={() => setDuesFilterName('ALL')}
              >
                همه سررسیدها
              </Button>
              {Array.from(new Set(installments.map((p) => p.title))).map((title) => (
                <Button
                  key={title}
                  variant={duesFilterName === title ? 'filled' : 'glass'}
                  size="sm"
                  style={{ flexShrink: 0 }}
                  onClick={() => setDuesFilterName(title)}
                >
                  {title}
                </Button>
              ))}
            </div>
          )}

          {/* Multi-Month Forecast Chart */}
          <SquircleCard style={{ padding: 14 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 8 }}>
              <span style={{ fontSize: '0.78rem', fontWeight: 700, color: 'var(--text-secondary)' }}>
                پیش‌بینی ۵ ماه پیش‌رو
              </span>
              <CalendarClock size={15} color="#10B981" />
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(5, minmax(0, 1fr))', gap: 8, alignItems: 'end', height: 84 }}>
              {duesForecastBars.map((b, i) => {
                const h = b.amountRial === 0 ? 4 : Math.max(8, Math.round((b.amountRial / maxForecastRial) * 56));
                return (
                  <div key={i} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 4 }}>
                    <div style={{ width: 14, height: h, borderRadius: 6, background: i === 0 ? '#F59E0B' : '#10B981' }} />
                    <span style={{ fontSize: '0.68rem', color: 'var(--text-muted)' }}>{b.label}</span>
                  </div>
                );
              })}
            </div>
          </SquircleCard>

          {/* Remaining vs Paid Filter */}
          <div style={{ display: 'flex', gap: 8 }}>
            <Button variant={!duesShowPaid ? 'filled' : 'glass'} size="sm" onClick={() => setDuesShowPaid(false)}>
              مانده ({activePlans.length})
            </Button>
            <Button variant={duesShowPaid ? 'filled' : 'glass'} size="sm" onClick={() => setDuesShowPaid(true)}>
              پرداخت‌شده ({settledPlans.length})
            </Button>
          </div>

          {/* Plans List */}
          {filteredPlans.length === 0 ? (
            <SquircleCard style={{ padding: 16 }}>
              <div style={{ textAlign: 'center', fontSize: '0.8rem', color: 'var(--text-muted)' }}>
                {duesShowPaid ? 'سررسید تسویه‌شده‌ای وجود ندارد.' : 'همه سررسیدها صاف است!'}
              </div>
            </SquircleCard>
          ) : (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              {filteredPlans.map((plan) => {
                const pct = Math.round((plan.paidInstallments / Math.max(1, plan.totalInstallments)) * 100);
                const nextAmt = getInstallmentAmountForIndex(plan, Math.min(plan.paidInstallments, plan.totalInstallments - 1));
                return (
                  <SquircleCard
                    key={plan.id}
                    onClick={() => {
                      if (plan.settled) setDetailPlanId(plan.id);
                      else setQuickPayPlan(plan);
                    }}
                    style={{ padding: 13, cursor: 'pointer' }}
                  >
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                      <div>
                        <div style={{ fontWeight: 800, fontSize: '0.86rem' }}>{plan.title}</div>
                        <div style={{ fontSize: '0.73rem', color: 'var(--text-muted)', marginTop: 2 }}>
                          قسط {plan.paidInstallments} از {plan.totalInstallments}
                        </div>
                      </div>
                      <span style={{ fontWeight: 800, fontSize: '0.85rem', color: plan.settled ? '#34D399' : '#FB7185' }}>
                        {formatMoneyRial(nextAmt, displayCurrency)}
                      </span>
                    </div>
                    <div style={{ marginTop: 8 }}>
                      <Progress value={pct} />
                    </div>
                  </SquircleCard>
                );
              })}
            </div>
          )}
        </>
      )}

      {/* ==================== TAB 3: GROUPS (گروهها) ==================== */}
      {tab === 'GROUPS' && (
        <>
          <div style={{ display: 'flex', gap: 6 }}>
            {(
              [
                { id: 'groups', label: 'گروه‌ها' },
                { id: 'friends', label: 'دوستان' },
                { id: 'events', label: 'رویدادها' },
              ] as const
            ).map((sub) => (
              <Button
                key={sub.id}
                variant={groupsSubTab === sub.id ? 'filled' : 'glass'}
                size="sm"
                onClick={() => setGroupsSubTab(sub.id)}
              >
                {sub.label}
              </Button>
            ))}
          </div>

          {groupsSubTab === 'groups' && (
            <>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                <Button
                  variant={createGroupOpen ? 'filled' : 'glass'}
                  size="sm"
                  icon={<Plus size={14} />}
                  onClick={() => setCreateGroupOpen((o) => !o)}
                >
                  ساخت گروه جدید
                </Button>
                <Button
                  variant="glass"
                  size="sm"
                  icon={<CreditCard size={14} />}
                  onClick={() => {
                    setCardDraft(userBankCard);
                    setCardInputOpen((o) => !o);
                  }}
                >
                  {userBankCard ? `کارت من (${userBankCard.slice(-4)})` : 'ثبت شماره کارت من'}
                </Button>
              </div>

              {cardInputOpen && (
                <SquircleCard style={{ padding: 12 }}>
                  <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
                    <Input
                      dir="ltr"
                      placeholder="شماره کارت ۱۶ رقمی شما"
                      value={cardDraft}
                      onValueChange={(val) => setCardDraft(val)}
                    />
                    <Button
                      variant="filled"
                      tint="#10B981"
                      size="sm"
                      onClick={() => {
                        setUserBankCard(cardDraft);
                        setCardInputOpen(false);
                        toast.success('شماره کارت ذخیره شد.');
                      }}
                    >
                      ذخیره
                    </Button>
                  </div>
                </SquircleCard>
              )}

              {createGroupOpen && (
                <SquircleCard style={{ padding: 14 }}>
                  <div style={{ display: 'flex', flexDirection: 'column', gap: 9 }}>
                    <div style={{ fontWeight: 800, fontSize: '0.84rem' }}>گروه مشترک جدید</div>
                    <Input
                      placeholder="نام گروه (مثلاً سفر شمال یا هزینه خانه)"
                      value={newGroupName}
                      onValueChange={(val) => setNewGroupName(val)}
                    />
                    <Input
                      placeholder="اعضا با کاما (مثلاً طاها، علی، سارا)"
                      value={newGroupMembers}
                      onValueChange={(val) => setNewGroupMembers(val)}
                    />

                    {/* Mode: Split vs Track-only */}
                    <div style={{ display: 'flex', gap: 6 }}>
                      <Button
                        variant={newGroupMode === 'split' ? 'filled' : 'glass'}
                        size="sm"
                        onClick={() => setNewGroupMode('split')}
                      >
                        تقسیم و تسویه
                      </Button>
                      <Button
                        variant={newGroupMode === 'track_only' ? 'filled' : 'glass'}
                        size="sm"
                        onClick={() => setNewGroupMode('track_only')}
                      >
                        فقط ثبت خرج
                      </Button>
                    </div>

                    {/* 9 Situational Icons */}
                    <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                      {GROUP_ICONS.map((ic) => {
                        const Icon = ic.icon;
                        const active = newGroupIcon === ic.id;
                        return (
                          <button
                            key={ic.id}
                            type="button"
                            onClick={() => setNewGroupIcon(ic.id)}
                            title={ic.label}
                            style={{
                              width: 34,
                              height: 34,
                              borderRadius: 10,
                              display: 'flex',
                              alignItems: 'center',
                              justifyContent: 'center',
                              cursor: 'pointer',
                              background: active ? 'rgba(16, 185, 129, 0.25)' : 'rgba(255,255,255,0.05)',
                              border: active ? '1px solid #10B981' : '1px solid rgba(255,255,255,0.08)',
                              color: active ? '#34D399' : 'var(--text-secondary)',
                            }}
                          >
                            <Icon size={15} />
                          </button>
                        );
                      })}
                    </div>

                    <Button
                      variant="filled"
                      tint="#10B981"
                      size="md"
                      onClick={() => {
                        const list = newGroupMembers.split(/[،,]/).map((s) => s.trim()).filter(Boolean);
                        if (!newGroupName.trim() || list.length < 2) {
                          toast.error('نام گروه و حداقل ۲ عضو را وارد کن.');
                          return;
                        }
                        createSplitGroup(newGroupName, list, { iconId: newGroupIcon, mode: newGroupMode });
                        setNewGroupName('');
                        setCreateGroupOpen(false);
                        toast.success('گروه ساخته شد.');
                      }}
                    >
                      ایجاد گروه
                    </Button>
                  </div>
                </SquircleCard>
              )}

              {splitGroups.length === 0 ? (
                <SquircleCard style={{ padding: 16 }}>
                  <div style={{ textAlign: 'center', fontSize: '0.8rem', color: 'var(--text-muted)' }}>
                    گروهی نداری — برای سفر، هم‌خانه یا دورهمی یک گروه بساز.
                  </div>
                </SquircleCard>
              ) : (
                <>
                  <div className="nova-scroll-fade" data-qa-overflow-ok="true" style={{ display: 'flex', gap: 6 }}>
                    {splitGroups.map((g) => {
                      const Icon = getGroupIconComponent(g.iconId);
                      return (
                        <Button
                          key={g.id}
                          variant={activeGroup?.id === g.id ? 'filled' : 'glass'}
                          size="sm"
                          icon={<Icon size={14} />}
                          style={{ flexShrink: 0 }}
                          onClick={() => setSelectedGroupId(g.id)}
                        >
                          {g.name}
                        </Button>
                      );
                    })}
                  </div>

                  {activeGroup && (
                    <SquircleCard style={{ padding: 14 }}>
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8, marginBottom: 10 }}>
                        <div>
                          <div style={{ fontWeight: 800, fontSize: '0.9rem' }}>{activeGroup.name}</div>
                          <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>
                            {activeGroup.mode === 'track_only' ? 'دفتر مشترک (بدون تسویه)' : 'تقسیم و تسویه دنگ'} · {activeGroup.members.map((m) => m.name).join('، ')}
                          </div>
                        </div>
                        <Button
                          variant="filled"
                          tint="#10B981"
                          size="sm"
                          icon={<Plus size={14} />}
                          onClick={() => {
                            setAddExpenseScope('group');
                            setAddExpenseOpen(true);
                          }}
                        >
                          ثبت خرج
                        </Button>
                      </div>

                      {activeGroup.mode === 'track_only' ? (
                        <div style={{ fontSize: '0.82rem', fontWeight: 700, padding: '8px 10px', borderRadius: 12, background: 'rgba(255,255,255,0.04)' }}>
                          مجموع کل هزینه ثبت‌شده:{' '}
                          {formatMoneyRial(
                            splitExpenses
                              .filter((e) => e.groupId === activeGroup.id)
                              .reduce((s, e) => s + e.totalRial, 0),
                            displayCurrency
                          )}
                        </div>
                      ) : (
                        <div style={{ display: 'flex', flexDirection: 'column', gap: 7 }}>
                          {userBankCard && (
                            <Button
                              variant="glass"
                              size="sm"
                              icon={<Copy size={13} />}
                              onClick={async () => {
                                try {
                                  await navigator.clipboard?.writeText(userBankCard);
                                } catch {
                                  // Ignore
                                }
                                toast.success('شماره کارت کپی شد');
                              }}
                            >
                              کپی کارت تسویه: {userBankCard}
                            </Button>
                          )}
                          {computeMinDebtTransfers(activeGroup, splitExpenses).length === 0 ? (
                            <div style={{ fontSize: '0.76rem', color: 'var(--text-muted)' }}>
                              در حال حاضر حساب این گروه تسویه است.
                            </div>
                          ) : (
                            computeMinDebtTransfers(activeGroup, splitExpenses).map((tr, i) => (
                              <div
                                key={i}
                                style={{
                                  display: 'flex',
                                  justifyContent: 'space-between',
                                  alignItems: 'center',
                                  gap: 8,
                                  padding: '8px 10px',
                                  borderRadius: 12,
                                  background: 'rgba(255,255,255,0.04)',
                                }}
                              >
                                <span style={{ fontSize: '0.78rem' }}>
                                  <b>{tr.fromName}</b> ← <b>{tr.toName}</b>:{' '}
                                  <span style={{ color: '#FBBF24', fontWeight: 800 }}>
                                    {formatMoneyRial(tr.amountRial, displayCurrency)}
                                  </span>
                                </span>
                                <Button
                                  variant="glass"
                                  size="sm"
                                  icon={<MessageSquareText size={13} />}
                                  onClick={() => {
                                    setDraftMessageRecipient({
                                      name: tr.fromName,
                                      number: '',
                                    });
                                    setActivePage('MESSAGES');
                                    toast.info(`دنگ ${tr.fromName} آماده پیامک است.`);
                                  }}
                                >
                                  یادآوری
                                </Button>
                              </div>
                            ))
                          )}
                        </div>
                      )}
                    </SquircleCard>
                  )}
                </>
              )}
            </>
          )}

          {groupsSubTab === 'friends' && (
            <>
              <SquircleCard style={{ padding: 14 }}>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                  <div style={{ fontWeight: 800, fontSize: '0.84rem' }}>افزودن دوست</div>
                  <Input placeholder="نام دوست" value={friendName} onValueChange={(val) => setFriendName(val)} />
                  <Input dir="ltr" placeholder="شماره تماس (اختیاری)" value={friendPhone} onValueChange={(val) => setFriendPhone(val)} />
                  <Button
                    variant="filled"
                    tint="#10B981"
                    size="sm"
                    icon={<UserPlus size={14} />}
                    onClick={() => {
                      if (!friendName.trim()) return;
                      addFriend(friendName, friendPhone);
                      setFriendName('');
                      setFriendPhone('');
                      toast.success('دوست اضافه شد.');
                    }}
                  >
                    ذخیره دوست
                  </Button>
                </div>
              </SquircleCard>

              <div style={{ display: 'flex', flexDirection: 'column', gap: 7 }}>
                {friends.map((fr) => (
                  <SquircleCard key={fr.id} style={{ padding: 11 }}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                      <div>
                        <div style={{ fontWeight: 700, fontSize: '0.84rem' }}>{fr.name}</div>
                        {fr.phone && <div dir="ltr" style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>{fr.phone}</div>}
                      </div>
                      <Button variant="glass" size="sm" icon={<Trash2 size={13} />} onClick={() => deleteFriend(fr.id)} />
                    </div>
                  </SquircleCard>
                ))}
              </div>
            </>
          )}

          {groupsSubTab === 'events' && (
            <>
              <SquircleCard style={{ padding: 14 }}>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                  <div style={{ fontWeight: 800, fontSize: '0.84rem' }}>ایجاد رویداد جدید</div>
                  <Input placeholder="عنوان رویداد (مثلاً سفر کیش یا تولد)" value={eventTitle} onValueChange={(val) => setEventTitle(val)} />
                  <Input placeholder="مهمان‌ها با کاما (اختیاری)" value={eventGuests} onValueChange={(val) => setEventGuests(val)} />
                  <Button
                    variant="filled"
                    tint="#10B981"
                    size="sm"
                    icon={<Sparkles size={14} />}
                    onClick={() => {
                      if (!eventTitle.trim()) return;
                      addEvent(eventTitle, eventGuests.split(/[،,]/));
                      setEventTitle('');
                      setEventGuests('');
                      toast.success('رویداد ساخته شد.');
                    }}
                  >
                    ایجاد رویداد
                  </Button>
                </div>
              </SquircleCard>

              {events.map((ev) => {
                const evTotal = transactions
                  .filter((t) => t.eventId === ev.id && t.direction === 'debit')
                  .reduce((s, t) => s + t.amountRial, 0);
                return (
                  <SquircleCard key={ev.id} style={{ padding: 12 }}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                      <div>
                        <div style={{ fontWeight: 800, fontSize: '0.85rem' }}>{ev.title}</div>
                        <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>
                          مجموع هزینه: {formatMoneyRial(evTotal, displayCurrency)}
                        </div>
                      </div>
                      <div style={{ display: 'flex', gap: 6 }}>
                        <Button
                          variant="glass"
                          size="sm"
                          onClick={() => {
                            setAddExpenseScope('event');
                            setAddExpenseOpen(true);
                          }}
                        >
                          + خرج
                        </Button>
                        <Button variant="glass" size="sm" icon={<Trash2 size={13} />} onClick={() => deleteEvent(ev.id)} />
                      </div>
                    </div>
                  </SquircleCard>
                );
              })}
            </>
          )}
        </>
      )}

      {/* ==================== TAB 4: ANALYTICS & BUDGET (تحلیل و بودجه) ==================== */}
      {tab === 'ANALYTICS' && (
        <>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
            <div style={{ display: 'flex', gap: 6 }}>
              <Button
                variant={analyticsSubTab === 'analytics' ? 'filled' : 'glass'}
                size="sm"
                onClick={() => setAnalyticsSubTab('analytics')}
              >
                تحلیل
              </Button>
              <Button
                variant={analyticsSubTab === 'budget' ? 'filled' : 'glass'}
                size="sm"
                onClick={() => setAnalyticsSubTab('budget')}
              >
                بودجه
              </Button>
            </div>

            {analyticsSubTab === 'analytics' && (
              <div style={{ display: 'flex', gap: 4 }}>
                {(
                  [
                    { id: 'all', label: 'هر دو' },
                    { id: 'personal', label: 'شخصی' },
                    { id: 'group', label: 'مشترک' },
                  ] as const
                ).map((s) => (
                  <Button key={s.id} variant={analyticsScope === s.id ? 'filled' : 'glass'} size="sm" onClick={() => setAnalyticsScope(s.id)}>
                    {s.label}
                  </Button>
                ))}
              </div>
            )}
          </div>

          {analyticsSubTab === 'analytics' ? (
            <SquircleCard style={{ padding: 14 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 10 }}>
                <span style={{ fontSize: '0.78rem', fontWeight: 700 }}>بازه زمانی</span>
                <div style={{ display: 'flex', gap: 5 }}>
                  {([3, 6, 12] as const).map((m) => (
                    <Button key={m} variant={analyticsPeriod === m ? 'filled' : 'glass'} size="sm" onClick={() => setAnalyticsPeriod(m)}>
                      {m} ماه
                    </Button>
                  ))}
                </div>
              </div>
              <FinanceCharts transactions={analyticsTransactions} unit={displayCurrency} periodMonths={analyticsPeriod} />
            </SquircleCard>
          ) : (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
              <SquircleCard style={{ padding: 15 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 6 }}>
                  <span style={{ fontWeight: 800, fontSize: '0.88rem' }}>بودجه ماهانه</span>
                  <span style={{ fontSize: '0.76rem', color: '#34D399', fontWeight: 700 }}>
                    سهمیه روزانه: {formatMoneyRial(dailyAllowanceRial, displayCurrency)}
                  </span>
                </div>
                <Progress value={budgetProgressPct} />
                <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: '0.74rem', color: 'var(--text-muted)', marginTop: 6 }}>
                  <span>خرج‌شده: {formatMoneyRial(monthStats.expense, displayCurrency)}</span>
                  <span>سقف: {formatMoneyRial(monthlyBudgetCapRial, displayCurrency)}</span>
                </div>
                <div style={{ display: 'flex', gap: 8, marginTop: 10 }}>
                  <Input
                    type="number"
                    dir="ltr"
                    placeholder="سقف بودجه ماهانه (تومان)"
                    value={budgetCapDraft}
                    onValueChange={(val) => setBudgetCapDraft(val)}
                  />
                  <Button
                    variant="filled"
                    tint="#10B981"
                    size="sm"
                    onClick={() => {
                      const v = Number(budgetCapDraft);
                      if (Number.isFinite(v) && v > 0) {
                        setMonthlyBudgetCap(Math.round(v * 10));
                        toast.success('بودجه ماهانه به‌روز شد.');
                      }
                    }}
                  >
                    تنظیم سقف
                  </Button>
                </div>
              </SquircleCard>

              <SquircleCard style={{ padding: 14 }}>
                <div style={{ fontWeight: 800, fontSize: '0.84rem', marginBottom: 8 }}>پایش دسته‌های اصلی</div>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 9 }}>
                  {(['food', 'transport', 'shopping', 'bills', 'installment'] as FinanceCategoryId[]).map((catId) => {
                    const meta = getCategoryMeta(catId);
                    const spent = transactions
                      .filter((t) => {
                        if (t.direction !== 'debit' || t.category !== catId) return false;
                        const j = toJalaali(new Date(t.occurredAt));
                        return j.jy === currentJ.jy && j.jm === currentJ.jm;
                      })
                      .reduce((s, t) => s + t.amountRial, 0);
                    const cap = budgetsRial[catId] ?? 50_000_000;
                    const pct = cap > 0 ? Math.min(100, Math.round((spent / cap) * 100)) : 0;
                    return (
                      <div key={catId} style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
                        <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: '0.76rem' }}>
                          <span style={{ fontWeight: 700 }}>{meta.label}</span>
                          <span style={{ color: 'var(--text-muted)' }}>
                            {formatMoneyRial(spent, displayCurrency)} / {formatMoneyRial(cap, displayCurrency)}
                          </span>
                        </div>
                        <Progress value={pct} />
                      </div>
                    );
                  })}
                </div>
              </SquircleCard>
            </div>
          )}
        </>
      )}

      {/* Sticky Docked + ثبت خرج CTA across all tabs */}
      <div
        style={{
          position: 'sticky',
          bottom: 14,
          alignSelf: 'flex-end',
          zIndex: 35,
          pointerEvents: 'auto',
          marginTop: 4,
        }}
      >
        <Button
          variant="filled"
          tint="#10B981"
          size="md"
          data-qa="finance-floating-add"
          icon={<Plus size={17} />}
          onClick={() => {
            setAddExpenseScope(tab === 'GROUPS' ? 'group' : 'personal');
            setAddExpenseOpen(true);
          }}
        >
          ثبت خرج
        </Button>
      </div>

      {/* ==================== SHEETS ==================== */}
      <AddExpenseSheet
        open={addExpenseOpen}
        onOpenChange={setAddExpenseOpen}
        initialScope={addExpenseScope}
        initialGroupId={activeGroup?.id ?? ''}
        onOpenSmsReview={() => setSmsReviewOpen(true)}
      />

      <BankSmsReviewSheet open={smsReviewOpen} onOpenChange={setSmsReviewOpen} />

      <DueQuickPaySheet
        plan={quickPayPlan}
        unit={displayCurrency}
        open={Boolean(quickPayPlan)}
        onOpenChange={(o) => !o && setQuickPayPlan(null)}
        onOpenDetail={(p) => setDetailPlanId(p.id)}
      />

      <DuePlanDetailSheet
        planId={detailPlanId}
        unit={displayCurrency}
        open={Boolean(detailPlanId)}
        onOpenChange={(o) => !o && setDetailPlanId(null)}
      />

      <AddDuePlanSheet
        open={addDueOpen}
        onOpenChange={setAddDueOpen}
        onOpenBnplHub={() => setBnplHubOpen(true)}
      />

      <BnplHubSheet open={bnplHubOpen} onOpenChange={setBnplHubOpen} />

      {/* Expense Detail & Edit Sheet */}
      <Sheet open={Boolean(detailTx)} onOpenChange={(o) => !o && setDetailTx(null)} title="جزئیات تراکنش">
        {detailTx && (
          <div data-qa="overlay" style={{ display: 'flex', flexDirection: 'column', gap: 11, padding: '6px 4px 18px' }}>
            {editingDetail ? (
              <>
                <Input placeholder="عنوان" value={editTxTitle} onValueChange={(val) => setEditTxTitle(val)} />
                <Input type="number" dir="ltr" placeholder="مبلغ (تومان)" value={editTxToman} onValueChange={(val) => setEditTxToman(val)} />
                <NovaMenuSelect
                  aria-label="دسته‌بندی"
                  value={editTxCat}
                  onValueChange={(v) => setEditTxCat(v as FinanceCategoryId)}
                  items={EXPENSE_PICKER_CATEGORIES.map((c) => ({ value: c.id, label: c.label }))}
                />
                <div style={{ display: 'flex', gap: 8 }}>
                  <Button
                    variant="filled"
                    tint="#10B981"
                    size="md"
                    icon={<Check size={15} />}
                    onClick={() => {
                      const amt = Number(editTxToman);
                      updateTransaction(detailTx.id, {
                        title: editTxTitle.trim() || detailTx.title,
                        note: editTxTitle.trim() || detailTx.note,
                        category: editTxCat,
                        amountRial: Number.isFinite(amt) && amt > 0 ? Math.round(amt * 10) : detailTx.amountRial,
                      });
                      toast.success('تراکنش ویرایش شد.');
                      setDetailTx(null);
                    }}
                  >
                    ذخیره تغییرات
                  </Button>
                  <Button variant="glass" size="md" onClick={() => setEditingDetail(false)}>
                    انصراف
                  </Button>
                </div>
              </>
            ) : (
              <>
                <Glass variant="regular" style={{ borderRadius: 16, padding: 14 }}>
                  <div style={{ fontWeight: 800, fontSize: '0.96rem' }}>{detailTx.title || detailTx.note}</div>
                  <div style={{ fontSize: '1.28rem', fontWeight: 900, marginTop: 6, color: detailTx.direction === 'credit' ? '#34D399' : '#FB7185' }}>
                    {detailTx.direction === 'credit' ? '+' : '−'}
                    {formatMoneyRial(detailTx.amountRial, displayCurrency)}
                  </div>
                  <div style={{ fontSize: '0.76rem', color: 'var(--text-muted)', marginTop: 6 }}>
                    {getCategoryMeta(detailTx.category).label} · {detailTx.bankLabel} · {getJalaliDayBucketLabel(detailTx.occurredAt)}
                  </div>
                  {detailTx.bnplInstallmentLabel && (
                    <div style={{ fontSize: '0.76rem', color: '#A78BFA', marginTop: 4 }}>
                      پرداخت اعتباری: {detailTx.bnplInstallmentLabel}
                    </div>
                  )}
                  {detailTx.receiptPreview && (
                    <img
                      src={detailTx.receiptPreview}
                      alt="تصویر رسید"
                      style={{ marginTop: 10, maxHeight: 150, borderRadius: 10, objectFit: 'contain' }}
                    />
                  )}
                </Glass>

                <div style={{ display: 'flex', gap: 8 }}>
                  <Button variant="glass" size="md" style={{ flex: 1 }} icon={<Pencil size={14} />} onClick={() => setEditingDetail(true)}>
                    ویرایش
                  </Button>
                  <Button
                    variant="filled"
                    tint="#F43F5E"
                    size="md"
                    icon={<Trash2 size={14} />}
                    onClick={() => {
                      deleteTransaction(detailTx.id);
                      toast.info('تراکنش حذف شد.');
                      setDetailTx(null);
                    }}
                  >
                    حذف
                  </Button>
                </div>
              </>
            )}
          </div>
        )}
      </Sheet>

      {/* Full Expense History Sheet */}
      <Sheet open={historySheetOpen} onOpenChange={setHistorySheetOpen} title="تاریخچه هزینه‌ها">
        <div data-qa="overlay" style={{ display: 'flex', flexDirection: 'column', gap: 10, padding: '6px 4px 18px' }}>
          <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
            {(
              [
                { id: 'all', label: 'همه' },
                { id: 'personal', label: 'شخصی' },
                { id: 'group', label: 'گروهی' },
              ] as const
            ).map((sc) => (
              <Button key={sc.id} variant={historyScope === sc.id ? 'filled' : 'glass'} size="sm" onClick={() => setHistoryScope(sc.id)}>
                {sc.label}
              </Button>
            ))}
          </div>

          <NovaMenuSelect
            aria-label="فیلتر ماه شمسی"
            value={historyMonthFilter}
            onValueChange={setHistoryMonthFilter}
            items={[
              { value: 'ALL', label: 'همه ماه‌ها' },
              ...JALALI_MONTHS.map((m, i) => ({
                value: `${currentJ.jy}-${i + 1}`,
                label: `${m} ${currentJ.jy}`,
              })),
            ]}
          />

          <div style={{ display: 'flex', flexDirection: 'column', gap: 7, maxHeight: 380, overflowY: 'auto' }}>
            {historyFiltered.length === 0 ? (
              <div style={{ textAlign: 'center', padding: 18, fontSize: '0.8rem', color: 'var(--text-muted)' }}>
                تراکنشی در این فیلتر یافت نشد.
              </div>
            ) : (
              historyFiltered.map((t) => (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => {
                    setHistorySheetOpen(false);
                    openTxDetail(t);
                  }}
                  style={{
                    display: 'flex',
                    justifyContent: 'space-between',
                    alignItems: 'center',
                    padding: '9px 11px',
                    borderRadius: 14,
                    background: 'rgba(255,255,255,0.04)',
                    border: '1px solid rgba(255,255,255,0.08)',
                    cursor: 'pointer',
                    textAlign: 'right',
                    color: 'inherit',
                  }}
                >
                  <div style={{ minWidth: 0 }}>
                    <div style={{ fontWeight: 700, fontSize: '0.82rem' }}>{t.title || t.note}</div>
                    <div style={{ fontSize: '0.7rem', color: 'var(--text-muted)' }}>
                      {getCategoryMeta(t.category).shortLabel} · {getJalaliDayBucketLabel(t.occurredAt)}
                    </div>
                  </div>
                  <span style={{ fontWeight: 800, fontSize: '0.82rem', color: t.direction === 'credit' ? '#34D399' : '#FB7185' }}>
                    {t.direction === 'credit' ? '+' : '−'}
                    {formatMoneyRial(t.amountRial, displayCurrency)}
                  </span>
                </button>
              ))
            )}
          </div>
        </div>
      </Sheet>
    </div>
  );
}

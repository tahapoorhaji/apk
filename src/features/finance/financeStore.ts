import { create } from 'zustand';
import {
  computeSmsDedupHash,
  parseIranianBankSms,
  type BankCode,
  type FinanceCategoryId,
  type TransactionDirection,
  type TransactionKind,
} from './iranBankSmsParser';

export interface FinanceAccount {
  id: string;
  bankCode: BankCode;
  bankLabel: string;
  cardLast4: string;
  balanceRial: number;
  lastSyncAt: number;
}

export interface FinanceTransaction {
  id: string;
  accountId: string;
  bankLabel: string;
  direction: TransactionDirection;
  category: FinanceCategoryId;
  amountRial: number;
  title?: string;
  note: string;
  tags?: string[];
  eventId?: string;
  groupId?: string;
  bnplServiceId?: string;
  bnplInstallmentLabel?: string;
  receiptPreview?: string;
  occurredAt: number;
  dedupHash: string;
  needsReview?: boolean;
  reviewReason?: string;
}

export interface BankSmsCandidate {
  id: string;
  address: string;
  rawBody: string;
  date: number;
  bankCode: BankCode;
  bankLabel: string;
  direction: TransactionDirection;
  kind: TransactionKind;
  suggestedCategory: FinanceCategoryId;
  suggestedTitle: string;
  amountRial: number;
  balanceRial?: number;
  cardLast4?: string;
  dedupHash: string;
  needsReview: boolean;
  reviewReason?: string;
}

export interface SplitGroupMember {
  id: string;
  name: string;
  phone?: string;
}

export interface SplitExpense {
  id: string;
  groupId: string;
  title: string;
  totalRial: number;
  paidById: string;
  shares: Record<string, number>;
  category?: FinanceCategoryId;
  createdAt: number;
}

export type GroupIconId = 'group' | 'home' | 'trip' | 'coffee' | 'shopping' | 'car' | 'gift' | 'work' | 'friends';

export interface SplitGroup {
  id: string;
  name: string;
  iconId?: GroupIconId;
  mode?: 'split' | 'track_only';
  members: SplitGroupMember[];
}

export interface DebtTransfer {
  fromId: string;
  fromName: string;
  toId: string;
  toName: string;
  amountRial: number;
}

export interface FriendEntry {
  id: string;
  name: string;
  phone?: string;
}

export interface FinanceEvent {
  id: string;
  title: string;
  guestNames: string[];
  createdAt: number;
}

export interface BnplService {
  id: string;
  name: string;
  accent: string;
  kind: 'bnpl' | 'credit_card';
}

export type InstallmentPlanKind =
  | 'loan'
  | 'one_time'
  | 'rent'
  | 'bills'
  | 'building'
  | 'insurance'
  | 'custom'
  | 'bnpl';

export interface InstallmentPaymentRecord {
  idx: number;
  amountRial: number;
  paidAt: number;
}

export interface InstallmentPlan {
  id: string;
  title: string;
  provider: 'snapppay' | 'digipay' | 'tara' | 'torobpay' | 'credit' | 'bank';
  planKind?: InstallmentPlanKind;
  bnplServiceId?: string;
  totalInstallments: number;
  paidInstallments: number;
  installmentAmountRial: number;
  customScheduleRial?: number[];
  paymentHistory?: InstallmentPaymentRecord[];
  reminderDaysBefore?: number | null; // null = off, 0 = due day, 1 = 1 day before, 3 = 3 days before
  nextDueDateMs: number;
  settled?: boolean;
}

export type DisplayCurrency = 'TOMAN' | 'RIAL';

const STORAGE_KEY = 'nova_finance_state_v1';

const DEFAULT_BNPL_SERVICES: BnplService[] = [
  { id: 'snapppay', name: 'اسنپ‌پی', accent: '#10B981', kind: 'bnpl' },
  { id: 'digipay', name: 'دیجی‌پی', accent: '#0A84FF', kind: 'bnpl' },
  { id: 'tara', name: 'تارا', accent: '#8B5CF6', kind: 'bnpl' },
  { id: 'torobpay', name: 'ترب‌پی', accent: '#F43F5E', kind: 'bnpl' },
  { id: 'credit_card', name: 'کارت اعتباری', accent: '#F59E0B', kind: 'credit_card' },
];

const DEFAULT_BUDGETS: Record<FinanceCategoryId, number> = {
  food: 60_000_000,
  cafe: 20_000_000,
  grocery: 50_000_000,
  transport: 30_000_000,
  shopping: 80_000_000,
  bills: 25_000_000,
  housing: 150_000_000,
  health: 30_000_000,
  education: 25_000_000,
  entertainment: 20_000_000,
  travel: 50_000_000,
  installment: 100_000_000,
  gift: 15_000_000,
  income: 0,
  other: 40_000_000,
};

interface PersistedFinanceData {
  displayCurrency: DisplayCurrency;
  accounts: FinanceAccount[];
  transactions: FinanceTransaction[];
  splitGroups: SplitGroup[];
  splitExpenses: SplitExpense[];
  installments: InstallmentPlan[];
  budgetsRial: Record<FinanceCategoryId, number>;
  monthlyBudgetCapRial: number;
  dismissedSmsHashes: string[];
  bnplServices: BnplService[];
  friends: FriendEntry[];
  events: FinanceEvent[];
  userBankCard: string;
}

function loadPersisted(): PersistedFinanceData {
  const defaultWallet: FinanceAccount = {
    id: 'acc-wallet',
    bankCode: 'blubank',
    bankLabel: 'کیف پول نوا',
    cardLast4: '0000',
    balanceRial: 0,
    lastSyncAt: Date.now(),
  };

  if (typeof window === 'undefined') {
    return {
      displayCurrency: 'TOMAN',
      accounts: [defaultWallet],
      transactions: [],
      splitGroups: [],
      splitExpenses: [],
      installments: [],
      budgetsRial: { ...DEFAULT_BUDGETS },
      monthlyBudgetCapRial: 200_000_000,
      dismissedSmsHashes: [],
      bnplServices: [...DEFAULT_BNPL_SERVICES],
      friends: [],
      events: [],
      userBankCard: '',
    };
  }
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as Partial<PersistedFinanceData>;
      return {
        displayCurrency: parsed.displayCurrency ?? 'TOMAN',
        accounts: Array.isArray(parsed.accounts) && parsed.accounts.length > 0 ? parsed.accounts : [defaultWallet],
        transactions: Array.isArray(parsed.transactions) ? parsed.transactions : [],
        splitGroups: Array.isArray(parsed.splitGroups) ? parsed.splitGroups : [],
        splitExpenses: Array.isArray(parsed.splitExpenses) ? parsed.splitExpenses : [],
        installments: Array.isArray(parsed.installments) ? parsed.installments : [],
        budgetsRial: { ...DEFAULT_BUDGETS, ...(parsed.budgetsRial ?? {}) },
        monthlyBudgetCapRial:
          typeof parsed.monthlyBudgetCapRial === 'number' && parsed.monthlyBudgetCapRial > 0
            ? parsed.monthlyBudgetCapRial
            : 200_000_000,
        dismissedSmsHashes: Array.isArray(parsed.dismissedSmsHashes) ? parsed.dismissedSmsHashes : [],
        bnplServices:
          Array.isArray(parsed.bnplServices) && parsed.bnplServices.length > 0
            ? parsed.bnplServices
            : [...DEFAULT_BNPL_SERVICES],
        friends: Array.isArray(parsed.friends) ? parsed.friends : [],
        events: Array.isArray(parsed.events) ? parsed.events : [],
        userBankCard: typeof parsed.userBankCard === 'string' ? parsed.userBankCard : '',
      };
    }
  } catch {
    // Ignore corrupt local state
  }
  return {
    displayCurrency: 'TOMAN',
    accounts: [defaultWallet],
    transactions: [],
    splitGroups: [],
    splitExpenses: [],
    installments: [],
    budgetsRial: { ...DEFAULT_BUDGETS },
    monthlyBudgetCapRial: 200_000_000,
    dismissedSmsHashes: [],
    bnplServices: [...DEFAULT_BNPL_SERVICES],
    friends: [],
    events: [],
    userBankCard: '',
  };
}

function savePersisted(state: PersistedFinanceData): void {
  if (typeof window === 'undefined') return;
  try {
    const cleanTransactions = state.transactions.map((tx) =>
      tx.receiptPreview && tx.receiptPreview.startsWith('data:')
        ? { ...tx, receiptPreview: undefined }
        : tx
    );
    window.localStorage.setItem(
      STORAGE_KEY,
      JSON.stringify({ ...state, transactions: cleanTransactions })
    );
  } catch {
    // Ignore storage quota errors
  }
}

export function formatMoneyRial(amountRial: number, unit: DisplayCurrency = 'TOMAN'): string {
  const safeRial = Math.round(amountRial);
  if (unit === 'TOMAN') {
    const toman = Math.round(safeRial / 10);
    return `${toman.toLocaleString('fa-IR')} تومان`;
  }
  return `${safeRial.toLocaleString('fa-IR')} ریال`;
}

export function formatTomanNumber(amountRial: number): string {
  return Math.round(amountRial / 10).toLocaleString('fa-IR');
}

export function getInstallmentAmountForIndex(plan: InstallmentPlan, idx: number): number {
  if (plan.customScheduleRial && typeof plan.customScheduleRial[idx] === 'number') {
    return plan.customScheduleRial[idx];
  }
  return plan.installmentAmountRial;
}

export function computeMinDebtTransfers(
  group: SplitGroup,
  expenses: SplitExpense[]
): DebtTransfer[] {
  const balances = new Map<string, number>();
  for (const m of group.members) balances.set(m.id, 0);

  for (const exp of expenses) {
    if (exp.groupId !== group.id) continue;
    balances.set(exp.paidById, (balances.get(exp.paidById) ?? 0) + exp.totalRial);
    for (const [mid, share] of Object.entries(exp.shares)) {
      balances.set(mid, (balances.get(mid) ?? 0) - share);
    }
  }

  const debtors: Array<{ id: string; name: string; amount: number }> = [];
  const creditors: Array<{ id: string; name: string; amount: number }> = [];

  for (const m of group.members) {
    const net = Math.round(balances.get(m.id) ?? 0);
    if (net < -10) debtors.push({ id: m.id, name: m.name, amount: -net });
    else if (net > 10) creditors.push({ id: m.id, name: m.name, amount: net });
  }

  debtors.sort((a, b) => b.amount - a.amount);
  creditors.sort((a, b) => b.amount - a.amount);

  const transfers: DebtTransfer[] = [];
  let i = 0;
  let j = 0;
  while (i < debtors.length && j < creditors.length) {
    const d = debtors[i];
    const c = creditors[j];
    const amt = Math.min(d.amount, c.amount);
    if (amt > 10) {
      transfers.push({
        fromId: d.id,
        fromName: d.name,
        toId: c.id,
        toName: c.name,
        amountRial: amt,
      });
    }
    d.amount -= amt;
    c.amount -= amt;
    if (d.amount <= 10) i++;
    if (c.amount <= 10) j++;
  }
  return transfers;
}

function defaultSmsTitle(bankLabel: string, kind: TransactionKind, direction: TransactionDirection): string {
  if (direction === 'credit') {
    return kind === 'salary' ? `واریز حقوق (${bankLabel})` : `واریز به ${bankLabel}`;
  }
  const map: Record<TransactionKind, string> = {
    purchase: `خرید با کارت ${bankLabel}`,
    p2p: `کارت‌به‌کارت ${bankLabel}`,
    paya: `حواله پایا ${bankLabel}`,
    satna: `حواله ساتنا ${bankLabel}`,
    atm: `برداشت خودپرداز ${bankLabel}`,
    salary: `تراکنش ${bankLabel}`,
    other: `برداشت ${bankLabel}`,
  };
  return map[kind];
}

export interface AddManualTxInput {
  direction: TransactionDirection;
  category: FinanceCategoryId;
  amountRial: number;
  note: string;
  title?: string;
  accountId?: string;
  occurredAt?: number;
  tags?: string[];
  eventId?: string;
  groupId?: string;
  bnplServiceId?: string;
  bnplInstallmentLabel?: string;
  receiptPreview?: string;
}

export interface CommitStagedSmsItem {
  dedupHash: string;
  title: string;
  category: FinanceCategoryId;
  amountRial: number;
  direction: TransactionDirection;
  accountId?: string;
  bankCode?: BankCode;
  bankLabel?: string;
  cardLast4?: string;
  balanceRial?: number;
  tags?: string[];
  note?: string;
  occurredAt: number;
}

interface FinanceStoreState extends PersistedFinanceData {
  toggleCurrency: () => void;
  setUserBankCard: (card: string) => void;
  setMonthlyBudgetCap: (capRial: number) => void;
  setCategoryBudget: (category: FinanceCategoryId, capRial: number) => void;

  addManualTransaction: (input: AddManualTxInput) => Promise<boolean>;
  updateTransaction: (id: string, patch: Partial<FinanceTransaction>) => void;
  deleteTransaction: (id: string) => void;
  confirmReviewTransaction: (id: string, correctedAmountRial?: number) => void;

  importSmsList: (messages: Array<{ address: string; body: string; date: number }>) => Promise<{ imported: number; skippedOtp: number; duplicated: number }>;
  parseSmsToReviewCandidates: (messages: Array<{ address: string; body: string; date: number }>) => Promise<{
    candidates: BankSmsCandidate[];
    skippedOtp: number;
    alreadyProcessed: number;
  }>;
  dismissSmsHashes: (hashes: string[]) => void;
  commitStagedBankTransactions: (
    approved: CommitStagedSmsItem[],
    discardedHashes: string[]
  ) => Promise<number>;

  createSplitGroup: (
    name: string,
    memberNames: string[],
    options?: { iconId?: GroupIconId; mode?: 'split' | 'track_only' }
  ) => void;
  addSplitExpense: (
    groupId: string,
    title: string,
    totalRial: number,
    paidById: string,
    category?: FinanceCategoryId
  ) => void;
  addFriend: (name: string, phone?: string) => void;
  deleteFriend: (id: string) => void;
  addEvent: (title: string, guestNames: string[]) => string;
  deleteEvent: (id: string) => void;

  addBnplService: (name: string, kind: 'bnpl' | 'credit_card', accent?: string) => BnplService;
  addInstallmentPlan: (input: {
    title: string;
    provider: InstallmentPlan['provider'];
    planKind?: InstallmentPlanKind;
    bnplServiceId?: string;
    totalInstallments: number;
    installmentAmountRial: number;
    customScheduleRial?: number[];
    reminderDaysBefore?: number | null;
    nextDueDateMs?: number;
  }) => string;
  payInstallment: (planId: string, logExpense?: boolean) => Promise<void>;
  settleInstallmentPlan: (planId: string, logExpense?: boolean) => Promise<void>;
  updateInstallmentAmount: (planId: string, installmentIndex: number, amountRial: number) => void;
  setInstallmentReminder: (planId: string, daysBefore: number | null) => void;
  deleteInstallmentPlan: (planId: string) => void;
}

const initial = loadPersisted();

export const useFinanceStore = create<FinanceStoreState>((set, get) => {
  const persist = () => {
    const s = get();
    savePersisted({
      displayCurrency: s.displayCurrency,
      accounts: s.accounts,
      transactions: s.transactions,
      splitGroups: s.splitGroups,
      splitExpenses: s.splitExpenses,
      installments: s.installments,
      budgetsRial: s.budgetsRial,
      monthlyBudgetCapRial: s.monthlyBudgetCapRial,
      dismissedSmsHashes: s.dismissedSmsHashes,
      bnplServices: s.bnplServices,
      friends: s.friends,
      events: s.events,
      userBankCard: s.userBankCard,
    });
  };

  return {
    ...initial,

    toggleCurrency: () => {
      set((s) => ({ displayCurrency: s.displayCurrency === 'TOMAN' ? 'RIAL' : 'TOMAN' }));
      persist();
    },

    setUserBankCard: (card) => {
      set({ userBankCard: card.replace(/[^\d-\s]/g, '').slice(0, 24) });
      persist();
    },

    setMonthlyBudgetCap: (capRial) => {
      if (!Number.isFinite(capRial) || capRial <= 0) return;
      set({ monthlyBudgetCapRial: Math.round(capRial) });
      persist();
    },

    setCategoryBudget: (category, capRial) => {
      if (!Number.isFinite(capRial) || capRial < 0) return;
      set((s) => ({
        budgetsRial: { ...s.budgetsRial, [category]: Math.round(capRial) },
      }));
      persist();
    },

    addManualTransaction: async (input) => {
      const occurredAt = input.occurredAt ?? Date.now();
      const amountRial = Math.round(input.amountRial);
      if (amountRial <= 0) return false;
      const account = get().accounts.find((a) => a.id === input.accountId) ?? get().accounts[0];
      const dedupHash = await computeSmsDedupHash(
        `${account?.bankLabel ?? 'manual'}-${Math.random().toString(36).slice(2, 5)}`,
        amountRial,
        input.direction,
        account?.cardLast4 ?? '0000',
        occurredAt
      );

      const cleanTitle = input.title?.trim() || input.note.trim() || 'تراکنش دستی';
      const tx: FinanceTransaction = {
        id: `tx-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
        accountId: account?.id ?? 'acc-wallet',
        bankLabel: account?.bankLabel ?? 'کیف پول نوا',
        direction: input.direction,
        category: input.category,
        amountRial,
        title: cleanTitle,
        note: input.note.trim() || cleanTitle,
        tags: input.tags?.filter(Boolean),
        eventId: input.eventId,
        groupId: input.groupId,
        bnplServiceId: input.bnplServiceId,
        bnplInstallmentLabel: input.bnplInstallmentLabel,
        receiptPreview: input.receiptPreview,
        occurredAt,
        dedupHash,
      };

      set((s) => ({
        transactions: [tx, ...s.transactions].sort((a, b) => b.occurredAt - a.occurredAt),
        accounts: s.accounts.map((a) =>
          a.id === tx.accountId
            ? {
                ...a,
                balanceRial:
                  tx.direction === 'credit'
                    ? a.balanceRial + tx.amountRial
                    : Math.max(0, a.balanceRial - tx.amountRial),
                lastSyncAt: Date.now(),
              }
            : a
        ),
      }));
      persist();
      return true;
    },

    updateTransaction: (id, patch) => {
      set((s) => ({
        transactions: s.transactions
          .map((t) => (t.id === id ? { ...t, ...patch } : t))
          .sort((a, b) => b.occurredAt - a.occurredAt),
      }));
      persist();
    },

    deleteTransaction: (id) => {
      set((s) => ({ transactions: s.transactions.filter((t) => t.id !== id) }));
      persist();
    },

    confirmReviewTransaction: (id, correctedAmountRial) => {
      set((s) => ({
        transactions: s.transactions.map((t) =>
          t.id === id
            ? {
                ...t,
                amountRial: correctedAmountRial ? Math.round(correctedAmountRial) : t.amountRial,
                needsReview: false,
                reviewReason: undefined,
              }
            : t
        ),
      }));
      persist();
    },

    importSmsList: async (messages) => {
      let imported = 0;
      let skippedOtp = 0;
      let duplicated = 0;

      const existingHashes = new Set([
        ...get().transactions.map((t) => t.dedupHash),
        ...get().dismissedSmsHashes,
      ]);
      const newTxs: FinanceTransaction[] = [];
      const accounts = [...get().accounts];

      for (const msg of messages) {
        const parsed = await parseIranianBankSms(msg.address, msg.body, msg.date);
        if (!parsed) {
          skippedOtp++;
          continue;
        }
        if (existingHashes.has(parsed.dedupHash)) {
          duplicated++;
          continue;
        }
        existingHashes.add(parsed.dedupHash);

        let acc = accounts.find(
          (a) => a.bankCode === parsed.bankCode && a.cardLast4 === (parsed.cardLast4 ?? '0000')
        );
        if (!acc) {
          acc = {
            id: `acc-${parsed.bankCode}-${parsed.cardLast4 ?? '0000'}`,
            bankCode: parsed.bankCode,
            bankLabel: parsed.bankLabel,
            cardLast4: parsed.cardLast4 ?? '0000',
            balanceRial: parsed.balanceRial ?? 0,
            lastSyncAt: parsed.occurredAt,
          };
          accounts.push(acc);
        } else if (parsed.balanceRial !== undefined && parsed.occurredAt >= acc.lastSyncAt) {
          acc.balanceRial = parsed.balanceRial;
          acc.lastSyncAt = parsed.occurredAt;
        }

        const title = defaultSmsTitle(parsed.bankLabel, parsed.kind, parsed.direction);
        newTxs.push({
          id: `tx-sms-${parsed.dedupHash}`,
          accountId: acc.id,
          bankLabel: parsed.bankLabel,
          direction: parsed.direction,
          category: parsed.category,
          amountRial: parsed.amountRial,
          title,
          note: parsed.rawText.slice(0, 64),
          occurredAt: parsed.occurredAt,
          dedupHash: parsed.dedupHash,
          needsReview: parsed.needsReview,
          reviewReason: parsed.reviewReason,
        });
        imported++;
      }

      if (newTxs.length > 0) {
        set((s) => ({
          accounts,
          transactions: [...newTxs, ...s.transactions].sort((a, b) => b.occurredAt - a.occurredAt),
        }));
        persist();
      }
      return { imported, skippedOtp, duplicated };
    },

    parseSmsToReviewCandidates: async (messages) => {
      let skippedOtp = 0;
      let alreadyProcessed = 0;
      const seenHashes = new Set([
        ...get().transactions.map((t) => t.dedupHash),
        ...get().dismissedSmsHashes,
      ]);
      const candidates: BankSmsCandidate[] = [];

      for (let i = 0; i < messages.length; i++) {
        const msg = messages[i];
        const parsed = await parseIranianBankSms(msg.address, msg.body, msg.date);
        if (!parsed) {
          skippedOtp++;
          continue;
        }
        if (seenHashes.has(parsed.dedupHash)) {
          alreadyProcessed++;
          continue;
        }
        seenHashes.add(parsed.dedupHash);
        candidates.push({
          id: `sms-cand-${parsed.dedupHash}-${i}`,
          address: msg.address,
          rawBody: msg.body,
          date: parsed.occurredAt,
          bankCode: parsed.bankCode,
          bankLabel: parsed.bankLabel,
          direction: parsed.direction,
          kind: parsed.kind,
          suggestedCategory: parsed.category,
          suggestedTitle: defaultSmsTitle(parsed.bankLabel, parsed.kind, parsed.direction),
          amountRial: parsed.amountRial,
          balanceRial: parsed.balanceRial,
          cardLast4: parsed.cardLast4,
          dedupHash: parsed.dedupHash,
          needsReview: parsed.needsReview,
          reviewReason: parsed.reviewReason,
        });
      }

      return { candidates, skippedOtp, alreadyProcessed };
    },

    dismissSmsHashes: (hashes) => {
      if (hashes.length === 0) return;
      set((s) => ({
        dismissedSmsHashes: Array.from(new Set([...s.dismissedSmsHashes, ...hashes])).slice(-800),
      }));
      persist();
    },

    commitStagedBankTransactions: async (approved, discardedHashes) => {
      const existingHashes = new Set(get().transactions.map((t) => t.dedupHash));
      const accounts = [...get().accounts];
      const newTxs: FinanceTransaction[] = [];

      for (const item of approved) {
        if (item.amountRial <= 0 || existingHashes.has(item.dedupHash)) continue;
        existingHashes.add(item.dedupHash);

        const bankCode = item.bankCode ?? 'melli';
        const bankLabel = item.bankLabel ?? 'حساب بانکی';
        const cardLast4 = item.cardLast4 ?? '0000';
        let acc = accounts.find((a) => a.id === item.accountId)
          ?? accounts.find((a) => a.bankCode === bankCode && a.cardLast4 === cardLast4);

        if (!acc) {
          acc = {
            id: `acc-${bankCode}-${cardLast4}`,
            bankCode,
            bankLabel,
            cardLast4,
            balanceRial: item.balanceRial ?? 0,
            lastSyncAt: item.occurredAt,
          };
          accounts.push(acc);
        } else if (item.balanceRial !== undefined && item.occurredAt >= acc.lastSyncAt) {
          acc.balanceRial = item.balanceRial;
          acc.lastSyncAt = item.occurredAt;
        }

        newTxs.push({
          id: `tx-sms-${item.dedupHash}`,
          accountId: acc.id,
          bankLabel: acc.bankLabel,
          direction: item.direction,
          category: item.category,
          amountRial: Math.round(item.amountRial),
          title: item.title.trim() || `تراکنش ${acc.bankLabel}`,
          note: item.note?.trim() || item.title.trim(),
          tags: item.tags?.filter(Boolean),
          occurredAt: item.occurredAt,
          dedupHash: item.dedupHash,
          needsReview: false,
        });
      }

      const processedHashes = [
        ...discardedHashes,
        ...approved.map((a) => a.dedupHash),
      ];

      set((s) => ({
        accounts,
        transactions: [...newTxs, ...s.transactions].sort((a, b) => b.occurredAt - a.occurredAt),
        dismissedSmsHashes: Array.from(new Set([...s.dismissedSmsHashes, ...processedHashes])).slice(-800),
      }));
      persist();
      return newTxs.length;
    },

    createSplitGroup: (name, memberNames, options) => {
      const cleanMembers: SplitGroupMember[] = memberNames
        .map((n) => n.trim())
        .filter(Boolean)
        .map((n, i) => ({ id: `m-${Date.now()}-${i}`, name: n }));
      if (!name.trim() || cleanMembers.length < 2) return;
      const group: SplitGroup = {
        id: `grp-${Date.now()}`,
        name: name.trim(),
        iconId: options?.iconId ?? 'group',
        mode: options?.mode ?? 'split',
        members: cleanMembers,
      };
      set((s) => ({ splitGroups: [group, ...s.splitGroups] }));
      persist();
    },

    addSplitExpense: (groupId, title, totalRial, paidById, category = 'other') => {
      const group = get().splitGroups.find((g) => g.id === groupId);
      if (!group || group.members.length === 0 || totalRial <= 0) return;
      const safeTotal = Math.round(totalRial);
      const count = group.members.length;
      const each = Math.floor(safeTotal / count);
      let remainder = safeTotal - each * count;
      const shares: Record<string, number> = {};
      for (const m of group.members) {
        shares[m.id] = each + (remainder > 0 ? 1 : 0);
        if (remainder > 0) remainder--;
      }
      const exp: SplitExpense = {
        id: `exp-${Date.now()}`,
        groupId,
        title: title.trim() || 'هزینه گروهی',
        totalRial: safeTotal,
        paidById,
        shares,
        category,
        createdAt: Date.now(),
      };
      set((s) => ({ splitExpenses: [exp, ...s.splitExpenses] }));
      persist();
    },

    addFriend: (name, phone) => {
      const clean = name.trim();
      if (!clean) return;
      const entry: FriendEntry = {
        id: `fr-${Date.now()}-${Math.random().toString(36).slice(2, 5)}`,
        name: clean,
        phone: phone?.trim() || undefined,
      };
      set((s) => ({ friends: [entry, ...s.friends] }));
      persist();
    },

    deleteFriend: (id) => {
      set((s) => ({ friends: s.friends.filter((f) => f.id !== id) }));
      persist();
    },

    addEvent: (title, guestNames) => {
      const clean = title.trim();
      const id = `ev-${Date.now()}`;
      if (!clean) return id;
      const ev: FinanceEvent = {
        id,
        title: clean,
        guestNames: guestNames.map((g) => g.trim()).filter(Boolean),
        createdAt: Date.now(),
      };
      set((s) => ({ events: [ev, ...s.events] }));
      persist();
      return id;
    },

    deleteEvent: (id) => {
      set((s) => ({ events: s.events.filter((e) => e.id !== id) }));
      persist();
    },

    addBnplService: (name, kind, accent = '#38BDF8') => {
      const clean = name.trim();
      const srv: BnplService = {
        id: `bnpl-${Date.now()}`,
        name: clean || 'سرویس اعتباری',
        accent,
        kind,
      };
      set((s) => ({ bnplServices: [...s.bnplServices, srv] }));
      persist();
      return srv;
    },

    addInstallmentPlan: (input) => {
      const id = `inst-${Date.now()}`;
      const plan: InstallmentPlan = {
        id,
        title: input.title.trim() || 'تعهد مالی',
        provider: input.provider,
        planKind: input.planKind ?? 'loan',
        bnplServiceId: input.bnplServiceId,
        totalInstallments: Math.max(1, input.totalInstallments),
        paidInstallments: 0,
        installmentAmountRial: Math.round(input.installmentAmountRial),
        customScheduleRial: input.customScheduleRial,
        paymentHistory: [],
        reminderDaysBefore: input.reminderDaysBefore ?? 1,
        nextDueDateMs: input.nextDueDateMs ?? Date.now() + 30 * 86400_000,
        settled: false,
      };
      set((s) => ({ installments: [plan, ...s.installments] }));
      persist();
      return id;
    },

    payInstallment: async (planId, logExpense = true) => {
      const plan = get().installments.find((p) => p.id === planId);
      if (!plan || plan.settled || plan.paidInstallments >= plan.totalInstallments) return;

      const idx = plan.paidInstallments;
      const dueAmt = getInstallmentAmountForIndex(plan, idx);

      if (logExpense) {
        await get().addManualTransaction({
          direction: 'debit',
          category: 'installment',
          amountRial: dueAmt,
          title: `${plan.title} · قسط ${idx + 1} از ${plan.totalInstallments}`,
          note: `پرداخت قسط ${idx + 1} از ${plan.totalInstallments}: ${plan.title}`,
          bnplServiceId: plan.bnplServiceId,
          bnplInstallmentLabel: `${plan.title} · ${idx + 1} از ${plan.totalInstallments}`,
        });
      }

      const nextPaid = plan.paidInstallments + 1;
      const isDone = nextPaid >= plan.totalInstallments;
      const historyEntry: InstallmentPaymentRecord = {
        idx,
        amountRial: dueAmt,
        paidAt: Date.now(),
      };

      set((s) => ({
        installments: s.installments.map((p) =>
          p.id === planId
            ? {
                ...p,
                paidInstallments: nextPaid,
                settled: isDone,
                paymentHistory: [...(p.paymentHistory ?? []), historyEntry],
                nextDueDateMs: p.nextDueDateMs + 30 * 86400_000,
              }
            : p
        ),
      }));
      persist();
    },

    settleInstallmentPlan: async (planId, logExpense = true) => {
      const plan = get().installments.find((p) => p.id === planId);
      if (!plan || plan.settled) return;
      const remainingIndices: number[] = [];
      for (let i = plan.paidInstallments; i < plan.totalInstallments; i++) {
        remainingIndices.push(i);
      }
      const totalRemaining = remainingIndices.reduce(
        (acc, idx) => acc + getInstallmentAmountForIndex(plan, idx),
        0
      );

      if (logExpense && totalRemaining > 0) {
        await get().addManualTransaction({
          direction: 'debit',
          category: 'installment',
          amountRial: totalRemaining,
          title: `تسویه کامل: ${plan.title}`,
          note: `تسویه یکجای ${remainingIndices.length} قسط باقی‌مانده`,
          bnplServiceId: plan.bnplServiceId,
        });
      }

      const now = Date.now();
      const appended = remainingIndices.map((idx) => ({
        idx,
        amountRial: getInstallmentAmountForIndex(plan, idx),
        paidAt: now,
      }));

      set((s) => ({
        installments: s.installments.map((p) =>
          p.id === planId
            ? {
                ...p,
                paidInstallments: p.totalInstallments,
                settled: true,
                paymentHistory: [...(p.paymentHistory ?? []), ...appended],
              }
            : p
        ),
      }));
      persist();
    },

    updateInstallmentAmount: (planId, installmentIndex, amountRial) => {
      if (!Number.isFinite(amountRial) || amountRial <= 0) return;
      set((s) => ({
        installments: s.installments.map((p) => {
          if (p.id !== planId) return p;
          const schedule =
            p.customScheduleRial && p.customScheduleRial.length === p.totalInstallments
              ? [...p.customScheduleRial]
              : Array.from({ length: p.totalInstallments }, () => p.installmentAmountRial);
          if (installmentIndex < 0 || installmentIndex >= schedule.length) return p;
          schedule[installmentIndex] = Math.round(amountRial);
          return { ...p, customScheduleRial: schedule };
        }),
      }));
      persist();
    },

    setInstallmentReminder: (planId, daysBefore) => {
      set((s) => ({
        installments: s.installments.map((p) =>
          p.id === planId ? { ...p, reminderDaysBefore: daysBefore } : p
        ),
      }));
      persist();
    },

    deleteInstallmentPlan: (planId) => {
      set((s) => ({ installments: s.installments.filter((p) => p.id !== planId) }));
      persist();
    },
  };
});

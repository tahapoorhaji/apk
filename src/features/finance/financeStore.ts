import { create } from 'zustand';
import {
  computeSmsDedupHash,
  parseIranianBankSms,
  type BankCode,
  type FinanceCategoryId,
  type TransactionDirection,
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
  note: string;
  occurredAt: number;
  dedupHash: string;
  needsReview?: boolean;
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
  shares: Record<string, number>; // memberId -> amountRial
  createdAt: number;
}

export interface SplitGroup {
  id: string;
  name: string;
  members: SplitGroupMember[];
}

export interface DebtTransfer {
  fromId: string;
  fromName: string;
  toId: string;
  toName: string;
  amountRial: number;
}

export interface InstallmentPlan {
  id: string;
  title: string;
  provider: 'snapppay' | 'digipay' | 'bank';
  totalInstallments: number;
  paidInstallments: number;
  installmentAmountRial: number;
  nextDueDateMs: number;
}

export type DisplayCurrency = 'TOMAN' | 'RIAL';

const STORAGE_KEY = 'nova_finance_state_v1';

interface PersistedFinanceData {
  displayCurrency: DisplayCurrency;
  accounts: FinanceAccount[];
  transactions: FinanceTransaction[];
  splitGroups: SplitGroup[];
  splitExpenses: SplitExpense[];
  installments: InstallmentPlan[];
  budgetsRial: Record<FinanceCategoryId, number>;
}

const DEFAULT_BUDGETS: Record<FinanceCategoryId, number> = {
  food: 60_000_000,
  transport: 30_000_000,
  shopping: 80_000_000,
  bills: 25_000_000,
  installment: 100_000_000,
  income: 0,
  other: 40_000_000,
};

function loadPersisted(): PersistedFinanceData {
  if (typeof window === 'undefined') {
    return {
      displayCurrency: 'TOMAN',
      accounts: [],
      transactions: [],
      splitGroups: [],
      splitExpenses: [],
      installments: [],
      budgetsRial: { ...DEFAULT_BUDGETS },
    };
  }
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as Partial<PersistedFinanceData>;
      return {
        displayCurrency: parsed.displayCurrency ?? 'TOMAN',
        accounts: Array.isArray(parsed.accounts) ? parsed.accounts : [],
        transactions: Array.isArray(parsed.transactions) ? parsed.transactions : [],
        splitGroups: Array.isArray(parsed.splitGroups) ? parsed.splitGroups : [],
        splitExpenses: Array.isArray(parsed.splitExpenses) ? parsed.splitExpenses : [],
        installments: Array.isArray(parsed.installments) ? parsed.installments : [],
        budgetsRial: parsed.budgetsRial ?? { ...DEFAULT_BUDGETS },
      };
    }
  } catch {
    // Ignore
  }
  return {
    displayCurrency: 'TOMAN',
    accounts: [
      {
        id: 'acc-wallet',
        bankCode: 'blubank',
        bankLabel: 'کیف پول نوا',
        cardLast4: '0000',
        balanceRial: 0,
        lastSyncAt: Date.now(),
      },
    ],
    transactions: [],
    splitGroups: [],
    splitExpenses: [],
    installments: [],
    budgetsRial: { ...DEFAULT_BUDGETS },
  };
}

function savePersisted(state: PersistedFinanceData): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
  } catch {
    // Ignore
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

interface FinanceStoreState extends PersistedFinanceData {
  toggleCurrency: () => void;
  addManualTransaction: (input: {
    direction: TransactionDirection;
    category: FinanceCategoryId;
    amountRial: number;
    note: string;
    accountId?: string;
    occurredAt?: number;
  }) => Promise<boolean>;
  deleteTransaction: (id: string) => void;
  confirmReviewTransaction: (id: string, correctedAmountRial?: number) => void;
  importSmsList: (messages: Array<{ address: string; body: string; date: number }>) => Promise<{ imported: number; skippedOtp: number; duplicated: number }>;
  createSplitGroup: (name: string, memberNames: string[]) => void;
  addSplitExpense: (groupId: string, title: string, totalRial: number, paidById: string) => void;
  addInstallmentPlan: (input: {
    title: string;
    provider: InstallmentPlan['provider'];
    totalInstallments: number;
    installmentAmountRial: number;
    nextDueDateMs?: number;
  }) => void;
  payInstallment: (planId: string, logExpense?: boolean) => Promise<void>;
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
    });
  };

  return {
    ...initial,

    toggleCurrency: () => {
      set((s) => ({ displayCurrency: s.displayCurrency === 'TOMAN' ? 'RIAL' : 'TOMAN' }));
      persist();
    },

    addManualTransaction: async (input) => {
      const occurredAt = input.occurredAt ?? Date.now();
      const amountRial = Math.round(input.amountRial);
      if (amountRial <= 0) return false;
      const account = get().accounts.find((a) => a.id === input.accountId) ?? get().accounts[0];
      const dedupHash = await computeSmsDedupHash(
        account?.bankLabel ?? 'manual',
        amountRial,
        input.direction,
        account?.cardLast4 ?? '0000',
        occurredAt
      );
      if (get().transactions.some((t) => t.dedupHash === dedupHash)) {
        return false;
      }

      const tx: FinanceTransaction = {
        id: `tx-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
        accountId: account?.id ?? 'acc-wallet',
        bankLabel: account?.bankLabel ?? 'کیف پول نوا',
        direction: input.direction,
        category: input.category,
        amountRial,
        note: input.note.trim() || 'تراکنش دستی',
        occurredAt,
        dedupHash,
      };

      set((s) => ({
        transactions: [tx, ...s.transactions],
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

      const existingHashes = new Set(get().transactions.map((t) => t.dedupHash));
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

        newTxs.push({
          id: `tx-sms-${parsed.dedupHash}`,
          accountId: acc.id,
          bankLabel: parsed.bankLabel,
          direction: parsed.direction,
          category: parsed.category,
          amountRial: parsed.amountRial,
          note: parsed.rawText.slice(0, 48),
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

    createSplitGroup: (name, memberNames) => {
      const cleanMembers: SplitGroupMember[] = memberNames
        .map((n) => n.trim())
        .filter(Boolean)
        .map((n, i) => ({ id: `m-${Date.now()}-${i}`, name: n }));
      if (!name.trim() || cleanMembers.length < 2) return;
      const group: SplitGroup = {
        id: `grp-${Date.now()}`,
        name: name.trim(),
        members: cleanMembers,
      };
      set((s) => ({ splitGroups: [group, ...s.splitGroups] }));
      persist();
    },

    addSplitExpense: (groupId, title, totalRial, paidById) => {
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
        createdAt: Date.now(),
      };
      set((s) => ({ splitExpenses: [exp, ...s.splitExpenses] }));
      persist();
    },

    addInstallmentPlan: (input) => {
      const plan: InstallmentPlan = {
        id: `inst-${Date.now()}`,
        title: input.title.trim(),
        provider: input.provider,
        totalInstallments: Math.max(1, input.totalInstallments),
        paidInstallments: 0,
        installmentAmountRial: Math.round(input.installmentAmountRial),
        nextDueDateMs: input.nextDueDateMs ?? Date.now() + 30 * 86400_000,
      };
      set((s) => ({ installments: [plan, ...s.installments] }));
      persist();
    },

    payInstallment: async (planId, logExpense = true) => {
      const plan = get().installments.find((p) => p.id === planId);
      if (!plan || plan.paidInstallments >= plan.totalInstallments) return;

      if (logExpense) {
        await get().addManualTransaction({
          direction: 'debit',
          category: 'installment',
          amountRial: plan.installmentAmountRial,
          note: `قسط ${plan.paidInstallments + 1} از ${plan.totalInstallments}: ${plan.title}`,
        });
      }

      set((s) => ({
        installments: s.installments.map((p) =>
          p.id === planId
            ? {
                ...p,
                paidInstallments: p.paidInstallments + 1,
                nextDueDateMs: p.nextDueDateMs + 30 * 86400_000,
              }
            : p
        ),
      }));
      persist();
    },
  };
});

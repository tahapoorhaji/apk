import type { FinanceCategoryId } from './iranBankSmsParser';

export type ParentCategoryGroup = 'daily' | 'bills_home' | 'lifestyle' | 'finance';

export interface FinanceCategoryMeta {
  id: FinanceCategoryId;
  label: string;
  shortLabel: string;
  color: string;
  parent: ParentCategoryGroup;
  parentLabel: string;
}

export const PARENT_GROUPS: Record<ParentCategoryGroup, { label: string; color: string }> = {
  daily: { label: 'روزمره و تردد', color: '#10B981' },
  bills_home: { label: 'خانه و قبوض', color: '#8B5CF6' },
  lifestyle: { label: 'خرید و سبک زندگی', color: '#F59E0B' },
  finance: { label: 'مالی و تعهدات', color: '#F43F5E' },
};

/** 15 clean Tallio-grade Persian categories with parent grouping for analytics toggle. */
export const FINANCE_CATEGORIES: FinanceCategoryMeta[] = [
  { id: 'food', label: 'خوراک و غذا', shortLabel: 'خوراک', color: '#10B981', parent: 'daily', parentLabel: 'روزمره و تردد' },
  { id: 'cafe', label: 'کافه و نوشیدنی', shortLabel: 'کافه', color: '#34D399', parent: 'daily', parentLabel: 'روزمره و تردد' },
  { id: 'grocery', label: 'سوپرمارکت', shortLabel: 'سوپر', color: '#059669', parent: 'daily', parentLabel: 'روزمره و تردد' },
  { id: 'transport', label: 'حمل‌ونقل', shortLabel: 'تردد', color: '#38BDF8', parent: 'daily', parentLabel: 'روزمره و تردد' },
  { id: 'shopping', label: 'خرید و پوشاک', shortLabel: 'خرید', color: '#F59E0B', parent: 'lifestyle', parentLabel: 'خرید و سبک زندگی' },
  { id: 'bills', label: 'قبض و شارژ', shortLabel: 'قبض', color: '#A855F7', parent: 'bills_home', parentLabel: 'خانه و قبوض' },
  { id: 'housing', label: 'خانه و اجاره', shortLabel: 'مسکن', color: '#8B5CF6', parent: 'bills_home', parentLabel: 'خانه و قبوض' },
  { id: 'health', label: 'درمان و سلامت', shortLabel: 'سلامت', color: '#EC4899', parent: 'lifestyle', parentLabel: 'خرید و سبک زندگی' },
  { id: 'education', label: 'آموزش و کتاب', shortLabel: 'آموزش', color: '#6366F1', parent: 'lifestyle', parentLabel: 'خرید و سبک زندگی' },
  { id: 'entertainment', label: 'سرگرمی', shortLabel: 'سرگرمی', color: '#FB923C', parent: 'lifestyle', parentLabel: 'خرید و سبک زندگی' },
  { id: 'travel', label: 'سفر و اقامت', shortLabel: 'سفر', color: '#06B6D4', parent: 'lifestyle', parentLabel: 'خرید و سبک زندگی' },
  { id: 'installment', label: 'قسط و وام', shortLabel: 'اقساط', color: '#F43F5E', parent: 'finance', parentLabel: 'مالی و تعهدات' },
  { id: 'gift', label: 'هدیه و کمک', shortLabel: 'هدیه', color: '#FBBF24', parent: 'finance', parentLabel: 'مالی و تعهدات' },
  { id: 'other', label: 'متفرقه', shortLabel: 'متفرقه', color: '#94A3B8', parent: 'daily', parentLabel: 'روزمره و تردد' },
  { id: 'income', label: 'درآمد و واریز', shortLabel: 'درآمد', color: '#22C55E', parent: 'finance', parentLabel: 'مالی و تعهدات' },
];

export const EXPENSE_PICKER_CATEGORIES: FinanceCategoryMeta[] = FINANCE_CATEGORIES.filter(
  (c) => c.id !== 'income'
);

export function getCategoryMeta(id: string): FinanceCategoryMeta {
  return FINANCE_CATEGORIES.find((c) => c.id === id) ?? FINANCE_CATEGORIES[FINANCE_CATEGORIES.length - 2];
}

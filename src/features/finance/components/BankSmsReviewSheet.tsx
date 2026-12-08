import { useMemo, useState } from 'react';
import { toJalaali } from 'jalaali-js';
import { Button, Glass, Input, Progress, Sheet } from 'glisse';
import {
  AlertTriangle,
  Check,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  ClipboardPaste,
  Plus,
  ShieldCheck,
  Smartphone,
  Tag,
  Trash2,
} from 'lucide-react';
import { toast } from 'sonner';
import { hapticService } from '../../../platform/haptics/hapticService';
import { fetchRecentSmsList } from '../../../platform/mcp/novaMcpRegistry';
import { NovaMenuSelect } from '../../../design-system/components/NovaMenuSelect';
import { EXPENSE_PICKER_CATEGORIES, getCategoryMeta } from '../financeCategories';
import {
  formatMoneyRial,
  useFinanceStore,
  type BankSmsCandidate,
  type CommitStagedSmsItem,
} from '../financeStore';
import type { FinanceCategoryId, TransactionDirection } from '../iranBankSmsParser';

interface BankSmsReviewSheetProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

interface EditableCandidate extends BankSmsCandidate {
  editTitle: string;
  editTomanStr: string;
  editCategory: FinanceCategoryId;
  editDirection: TransactionDirection;
  editAccountId: string;
  editTags: string[];
  discarded?: boolean;
}

const PRESET_TAGS = ['اسنپ', 'تپسی', 'دیجیکالا', 'اسنپ‌فود'];
const JALALI_MONTHS = [
  'فروردین', 'اردیبهشت', 'خرداد', 'تیر', 'مرداد', 'شهریور',
  'مهر', 'آبان', 'آذر', 'دی', 'بهمن', 'اسفند',
];

function formatJalaliDateTime(ts: number): string {
  const d = new Date(ts);
  const j = toJalaali(d);
  const hh = String(d.getHours()).padStart(2, '0');
  const mm = String(d.getMinutes()).padStart(2, '0');
  return `${j.jd} ${JALALI_MONTHS[j.jm - 1]} · ${hh}:${mm}`;
}

function readDevFallbackSms(): Array<{ address: string; body: string; date: number }> {
  try {
    const rawMap = window.localStorage.getItem('nova_mock_sms_messages_v1');
    if (!rawMap) return [];
    const parsed = JSON.parse(rawMap) as Record<string, Array<{ address: string; body: string; date: number }>>;
    return Object.values(parsed).flat();
  } catch {
    return [];
  }
}

export function BankSmsReviewSheet({ open, onOpenChange }: BankSmsReviewSheetProps) {
  const {
    accounts,
    parseSmsToReviewCandidates,
    commitStagedBankTransactions,
  } = useFinanceStore();

  const [stage, setStage] = useState<'SOURCE' | 'SELECT' | 'REVIEW'>('SOURCE');
  const [pasteText, setPasteText] = useState('');
  const [loadingPhone, setLoadingPhone] = useState(false);

  const [candidates, setCandidates] = useState<BankSmsCandidate[]>([]);
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [queue, setQueue] = useState<EditableCandidate[]>([]);
  const [reviewIdx, setReviewIdx] = useState(0);
  const [showRawSms, setShowRawSms] = useState(false);
  const [newTagInput, setNewTagInput] = useState('');
  const [confirmDiscardOpen, setConfirmDiscardOpen] = useState(false);

  const resetWizard = () => {
    setStage('SOURCE');
    setPasteText('');
    setCandidates([]);
    setSelectedIds(new Set());
    setQueue([]);
    setReviewIdx(0);
    setShowRawSms(false);
    setNewTagInput('');
    setConfirmDiscardOpen(false);
  };

  const requestClose = () => {
    if (stage !== 'SOURCE' && (candidates.length > 0 || queue.length > 0)) {
      setConfirmDiscardOpen(true);
      return;
    }
    resetWizard();
    onOpenChange(false);
  };

  const enterSelectStage = async (rawMessages: Array<{ address: string; body: string; date: number }>) => {
    const { candidates: found, skippedOtp, alreadyProcessed } = await parseSmsToReviewCandidates(rawMessages);
    if (found.length === 0) {
      toast.info(
        alreadyProcessed > 0
          ? `پیامک بانکی جدیدی نبود (${alreadyProcessed} مورد قبلاً بررسی شده، ${skippedOtp} رمز پویا نادیده گرفته شد).`
          : 'پیامک بانکی معتبری پیدا نشد.'
      );
      return;
    }
    hapticService.trigger('light');
    setCandidates(found);
    setSelectedIds(new Set(found.map((c) => c.id)));
    setStage('SELECT');
  };

  const handleReadPhoneSms = async () => {
    setLoadingPhone(true);
    try {
      let messages: Array<{ address: string; body: string; date: number }> = await fetchRecentSmsList(30);
      if (messages.length === 0) {
        messages = readDevFallbackSms();
        if (messages.length === 0) {
          messages = [
            {
              address: 'BLUBANK',
              body: 'بلوبانک\nبرداشت 245,000 تومان\nخرید از فروشگاه اسنپ‌مارکت\nکارت 62198618****4120\nمانده 14,500,000 تومان',
              date: Date.now() - 3600_000,
            },
            {
              address: 'SAMAN',
              body: 'بانک سامان\nواریز مبلغ 1,800,000 تومان به حساب\nمانده 9,200,000 تومان',
              date: Date.now() - 7200_000,
            },
          ];
        }
      }
      await enterSelectStage(messages);
    } finally {
      setLoadingPhone(false);
    }
  };

  const handleParsePasted = async () => {
    const clean = pasteText.trim();
    if (!clean) {
      toast.error('متن پیامک بانکی را وارد کن.');
      return;
    }
    const blocks = clean.split(/\n{2,}/).map((b) => b.trim()).filter(Boolean);
    const now = Date.now();
    await enterSelectStage(
      blocks.map((body, idx) => ({
        address: 'clipboard',
        body,
        date: now - idx * 60_000,
      }))
    );
  };

  const handleProceedToReview = () => {
    const selected = candidates.filter((c) => selectedIds.has(c.id));
    if (selected.length === 0) return;

    const editable: EditableCandidate[] = selected.map((c) => {
      const matchedAcc =
        accounts.find((a) => a.bankCode === c.bankCode && a.cardLast4 === (c.cardLast4 ?? '0000')) ??
        accounts.find((a) => a.bankCode === c.bankCode) ??
        accounts[0];

      return {
        ...c,
        editTitle: c.suggestedTitle,
        editTomanStr: String(Math.max(1, Math.round(c.amountRial / 10))),
        editCategory: c.suggestedCategory,
        editDirection: c.direction,
        editAccountId: matchedAcc?.id ?? 'acc-wallet',
        editTags: [],
        discarded: false,
      };
    });

    setQueue(editable);
    setReviewIdx(0);
    setShowRawSms(false);
    setStage('REVIEW');
  };

  const activeQueue = useMemo(() => queue.filter((q) => !q.discarded), [queue]);
  const safeIdx = Math.min(reviewIdx, Math.max(0, activeQueue.length - 1));
  const currentItem = activeQueue[safeIdx];

  const updateCurrent = (patch: Partial<EditableCandidate>) => {
    if (!currentItem) return;
    setQueue((prev) => prev.map((q) => (q.id === currentItem.id ? { ...q, ...patch } : q)));
  };

  const handleDiscardCurrent = () => {
    if (!currentItem) return;
    hapticService.trigger('light');
    const nextQueue = queue.map((q) => (q.id === currentItem.id ? { ...q, discarded: true } : q));
    setQueue(nextQueue);
    const remaining = nextQueue.filter((q) => !q.discarded);
    if (remaining.length === 0) {
      toast.info('همه پیامک‌ها از فهرست حذف شدند.');
      resetWizard();
      onOpenChange(false);
      return;
    }
    setReviewIdx((idx) => Math.min(idx, remaining.length - 1));
  };

  const handleCommitAll = async () => {
    const approved: CommitStagedSmsItem[] = activeQueue
      .map((item) => {
        const toman = Number(item.editTomanStr.replace(/[,٬\s]/g, ''));
        const amountRial = Number.isFinite(toman) && toman > 0 ? Math.round(toman * 10) : item.amountRial;
        return {
          dedupHash: item.dedupHash,
          title: item.editTitle,
          category: item.editDirection === 'credit' ? 'income' : item.editCategory,
          amountRial,
          direction: item.editDirection,
          accountId: item.editAccountId,
          bankCode: item.bankCode,
          bankLabel: item.bankLabel,
          cardLast4: item.cardLast4,
          balanceRial: item.balanceRial,
          tags: item.editTags,
          note: `${item.bankLabel}${item.cardLast4 ? ` (••${item.cardLast4})` : ''}`,
          occurredAt: item.date,
        };
      });

    const selectedIdSet = new Set(selectedIds);
    const unselectedHashes = candidates.filter((c) => !selectedIdSet.has(c.id)).map((c) => c.dedupHash);
    const discardedQueueHashes = queue.filter((q) => q.discarded).map((q) => q.dedupHash);

    const savedCount = await commitStagedBankTransactions(approved, [
      ...unselectedHashes,
      ...discardedQueueHashes,
    ]);
    hapticService.trigger('medium');
    toast.success(`${savedCount} تراکنش بانکی با تایید شما ثبت شد.`);
    resetWizard();
    onOpenChange(false);
  };

  return (
    <Sheet
      open={open}
      onOpenChange={(nextOpen) => {
        if (!nextOpen) requestClose();
        else onOpenChange(true);
      }}
      title={
        stage === 'SOURCE'
          ? 'بررسی پیامک‌های بانکی'
          : stage === 'SELECT'
            ? 'انتخاب پیامک‌های جدید'
            : 'بررسی و ثبت مرحله‌ای'
      }
    >
      <div data-qa="overlay" style={{ display: 'flex', flexDirection: 'column', gap: 12, padding: '6px 4px 18px' }}>
        {confirmDiscardOpen && (
          <Glass variant="regular" tint="rgba(244, 63, 94, 0.2)" style={{ borderRadius: 18, padding: 14 }}>
            <div style={{ fontWeight: 800, fontSize: '0.88rem', marginBottom: 6 }}>بستن بدون ثبت؟</div>
            <p style={{ fontSize: '0.78rem', color: 'var(--text-secondary)', margin: '0 0 10px' }}>
              پیامک‌های انتخاب‌شده هنوز ثبت نشده‌اند. مطمئنی خارج شویم؟
            </p>
            <div style={{ display: 'flex', gap: 8 }}>
              <Button variant="glass" size="sm" onClick={() => setConfirmDiscardOpen(false)}>
                ادامه بررسی
              </Button>
              <Button
                variant="filled"
                tint="#F43F5E"
                size="sm"
                onClick={() => {
                  resetWizard();
                  onOpenChange(false);
                }}
              >
                بستن بدون ثبت
              </Button>
            </div>
          </Glass>
        )}

        {/* STAGE 1: CHOOSE SOURCE */}
        {stage === 'SOURCE' && (
          <>
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: 8,
                padding: '9px 12px',
                borderRadius: 14,
                background: 'rgba(16, 185, 129, 0.12)',
                border: '1px solid rgba(16, 185, 129, 0.24)',
                fontSize: '0.76rem',
                color: '#A7F3D0',
              }}
            >
              <ShieldCheck size={16} style={{ flexShrink: 0 }} />
              <span>متن پیامک فقط روی همین دستگاه پردازش می‌شود و رمز پویا خودکار حذف می‌گردد.</span>
            </div>

            <Button
              variant="filled"
              tint="#10B981"
              size="lg"
              disabled={loadingPhone}
              icon={<Smartphone size={18} />}
              onClick={() => void handleReadPhoneSms()}
            >
              {loadingPhone ? 'در حال خواندن پیامک‌ها...' : 'خواندن پیامک‌های بانکی جدید گوشی'}
            </Button>

            <div style={{ borderTop: '1px solid rgba(255,255,255,0.08)', paddingTop: 10 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: '0.8rem', fontWeight: 700, marginBottom: 8 }}>
                <ClipboardPaste size={15} />
                <span>چسباندن از کلیپ‌بورد یا متن پیامک</span>
              </div>
              <textarea
                rows={4}
                className="nova-glass-textarea"
                placeholder="یک یا چند پیامک بانکی را اینجا پیست کن (با یک خط خالی از هم جدا کن)..."
                value={pasteText}
                onChange={(e) => setPasteText(e.target.value)}
              />
              <div style={{ display: 'flex', gap: 8, marginTop: 8 }}>
                <Button
                  variant="glass"
                  size="sm"
                  icon={<ClipboardPaste size={14} />}
                  onClick={async () => {
                    try {
                      const clip = await navigator.clipboard.readText();
                      if (clip) setPasteText((p) => (p ? `${p}\n\n${clip}` : clip));
                    } catch {
                      toast.info('متن پیامک را در کادر بالا وارد کن.');
                    }
                  }}
                >
                  چسباندن از کلیپ‌بورد
                </Button>
                <Button variant="filled" size="sm" onClick={() => void handleParsePasted()}>
                  تحلیل متن
                </Button>
              </div>
            </div>
          </>
        )}

        {/* STAGE 2: MULTI-SELECT PREVIEW LIST */}
        {stage === 'SELECT' && (
          <>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span style={{ fontSize: '0.82rem', fontWeight: 700 }}>
                {candidates.length} پیامک جدید آماده بررسی
              </span>
              <Button
                variant="glass"
                size="sm"
                onClick={() => {
                  if (selectedIds.size === candidates.length) setSelectedIds(new Set());
                  else setSelectedIds(new Set(candidates.map((c) => c.id)));
                }}
              >
                {selectedIds.size === candidates.length ? 'لغو انتخاب همه' : 'انتخاب همه'}
              </Button>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 8, maxHeight: 340, overflowY: 'auto' }}>
              {candidates.map((c) => {
                const checked = selectedIds.has(c.id);
                return (
                  <button
                    key={c.id}
                    type="button"
                    onClick={() => {
                      hapticService.trigger('selection');
                      setSelectedIds((prev) => {
                        const next = new Set(prev);
                        if (next.has(c.id)) next.delete(c.id);
                        else next.add(c.id);
                        return next;
                      });
                    }}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: 10,
                      padding: '10px 12px',
                      borderRadius: 16,
                      textAlign: 'right',
                      cursor: 'pointer',
                      color: 'inherit',
                      background: checked ? 'rgba(16, 185, 129, 0.14)' : 'rgba(255,255,255,0.04)',
                      border: checked ? '1px solid rgba(16, 185, 129, 0.36)' : '1px solid rgba(255,255,255,0.08)',
                    }}
                  >
                    <span
                      style={{
                        width: 22,
                        height: 22,
                        borderRadius: 7,
                        flexShrink: 0,
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        background: checked ? '#10B981' : 'rgba(255,255,255,0.08)',
                        color: checked ? '#07140f' : 'transparent',
                      }}
                    >
                      <Check size={14} strokeWidth={2.5} />
                    </span>

                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
                        <span style={{ fontWeight: 700, fontSize: '0.84rem' }}>{c.bankLabel}</span>
                        <span
                          style={{
                            fontSize: '0.68rem',
                            padding: '1px 7px',
                            borderRadius: 999,
                            background: 'rgba(255,255,255,0.08)',
                            color: 'var(--text-secondary)',
                          }}
                        >
                          {c.direction === 'credit' ? 'واریز' : 'برداشت'}
                        </span>
                        {c.needsReview && (
                          <span style={{ display: 'inline-flex', alignItems: 'center', gap: 3, fontSize: '0.68rem', color: '#FBBF24' }}>
                            <AlertTriangle size={12} /> بررسی واحد
                          </span>
                        )}
                      </div>
                      <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)', marginTop: 2 }}>
                        {formatJalaliDateTime(c.date)}
                      </div>
                    </div>

                    <span
                      style={{
                        fontWeight: 800,
                        fontSize: '0.86rem',
                        fontVariantNumeric: 'tabular-nums',
                        color: c.direction === 'credit' ? '#34D399' : '#FB7185',
                        whiteSpace: 'nowrap',
                      }}
                    >
                      {c.direction === 'credit' ? '+' : '−'}
                      {formatMoneyRial(c.amountRial, 'TOMAN')}
                    </span>
                  </button>
                );
              })}
            </div>

            <Button
              variant="filled"
              tint="#10B981"
              size="lg"
              disabled={selectedIds.size === 0}
              onClick={handleProceedToReview}
            >
              ادامه با {selectedIds.size} پیامک
            </Button>
          </>
        )}

        {/* STAGE 3: SEQUENTIAL FORM QUEUE */}
        {stage === 'REVIEW' && currentItem && (
          <>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: '0.78rem' }}>
                <span style={{ fontWeight: 800 }}>
                  پیامک {safeIdx + 1} از {activeQueue.length}
                </span>
                <span style={{ color: 'var(--text-muted)' }}>
                  {currentItem.bankLabel} · {formatJalaliDateTime(currentItem.date)}
                </span>
              </div>
              <Progress value={Math.round(((safeIdx + 1) / activeQueue.length) * 100)} />
            </div>

            {/* Expandable Raw SMS */}
            <button
              type="button"
              onClick={() => setShowRawSms((s) => !s)}
              style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                padding: '8px 12px',
                borderRadius: 12,
                background: 'rgba(255,255,255,0.04)',
                border: '1px solid rgba(255,255,255,0.08)',
                color: 'var(--text-secondary)',
                fontSize: '0.76rem',
                cursor: 'pointer',
              }}
            >
              <span>مشاهده متن خام پیامک</span>
              <ChevronDown size={15} style={{ transform: showRawSms ? 'rotate(180deg)' : 'none', transition: 'transform 160ms' }} />
            </button>
            {showRawSms && (
              <div
                style={{
                  fontSize: '0.75rem',
                  lineHeight: 1.55,
                  padding: '9px 11px',
                  borderRadius: 12,
                  background: 'rgba(0,0,0,0.28)',
                  color: 'var(--text-secondary)',
                  whiteSpace: 'pre-wrap',
                }}
              >
                {currentItem.rawBody}
              </div>
            )}

            <div style={{ display: 'flex', gap: 6 }}>
              <Button
                variant={currentItem.editDirection === 'debit' ? 'filled' : 'glass'}
                tint="#F43F5E"
                size="sm"
                onClick={() => updateCurrent({ editDirection: 'debit' })}
              >
                هزینه
              </Button>
              <Button
                variant={currentItem.editDirection === 'credit' ? 'filled' : 'glass'}
                tint="#10B981"
                size="sm"
                onClick={() => updateCurrent({ editDirection: 'credit', editCategory: 'income' })}
              >
                درآمد
              </Button>
              {currentItem.needsReview && (
                <Button
                  variant="glass"
                  size="sm"
                  onClick={() => {
                    const currentVal = Number(currentItem.editTomanStr || '0');
                    if (currentVal > 0) {
                      updateCurrent({
                        editTomanStr: String(Math.max(1, Math.round(currentVal / 10))),
                        needsReview: false,
                      });
                    }
                  }}
                >
                  تبدیل ریال به تومان (÷۱۰)
                </Button>
              )}
            </div>

            <Input
              placeholder="عنوان هزینه یا بابتِ چه؟"
              value={currentItem.editTitle}
              onValueChange={(val) => updateCurrent({ editTitle: val })}
            />

            <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
              <div style={{ flex: 1 }}>
                <Input
                  type="number"
                  dir="ltr"
                  placeholder="مبلغ (تومان)"
                  value={currentItem.editTomanStr}
                  onValueChange={(val) => updateCurrent({ editTomanStr: val })}
                />
              </div>
              <span style={{ fontSize: '0.78rem', color: 'var(--text-muted)', whiteSpace: 'nowrap' }}>تومان</span>
            </div>

            {currentItem.editDirection === 'debit' && (
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, minmax(0, 1fr))', gap: 6 }}>
                {EXPENSE_PICKER_CATEGORIES.slice(0, 12).map((cat) => {
                  const selected = currentItem.editCategory === cat.id;
                  return (
                    <button
                      key={cat.id}
                      type="button"
                      onClick={() => updateCurrent({ editCategory: cat.id })}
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
                      {getCategoryMeta(cat.id).shortLabel}
                    </button>
                  );
                })}
              </div>
            )}

            <NovaMenuSelect
              aria-label="حساب بانکی"
              value={currentItem.editAccountId}
              onValueChange={(v) => updateCurrent({ editAccountId: v })}
              items={accounts.map((a) => ({
                value: a.id,
                label: `${a.bankLabel}${a.cardLast4 !== '0000' ? ` (••${a.cardLast4})` : ''}`,
              }))}
            />

            {/* Tags */}
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6, alignItems: 'center' }}>
              <Tag size={14} style={{ color: 'var(--text-muted)' }} />
              {PRESET_TAGS.map((t) => {
                const active = currentItem.editTags.includes(t);
                return (
                  <Button
                    key={t}
                    variant={active ? 'filled' : 'glass'}
                    size="sm"
                    onClick={() =>
                      updateCurrent({
                        editTags: active
                          ? currentItem.editTags.filter((x) => x !== t)
                          : [...currentItem.editTags, t],
                      })
                    }
                  >
                    {t}
                  </Button>
                );
              })}
              {currentItem.editTags
                .filter((t) => !PRESET_TAGS.includes(t))
                .map((t) => (
                  <Button
                    key={t}
                    variant="filled"
                    size="sm"
                    onClick={() => updateCurrent({ editTags: currentItem.editTags.filter((x) => x !== t) })}
                  >
                    {t} ×
                  </Button>
                ))}
              <div style={{ display: 'flex', gap: 4, alignItems: 'center' }}>
                <Input
                  placeholder="+ تگ جدید"
                  value={newTagInput}
                  onValueChange={(val) => setNewTagInput(val)}
                  style={{ width: 100 }}
                />
                <Button
                  variant="glass"
                  size="sm"
                  icon={<Plus size={13} />}
                  aria-label="افزودن تگ"
                  onClick={() => {
                    const clean = newTagInput.trim();
                    if (!clean) return;
                    if (!currentItem.editTags.includes(clean)) {
                      updateCurrent({ editTags: [...currentItem.editTags, clean] });
                    }
                    setNewTagInput('');
                  }}
                />
              </div>
            </div>

            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8, marginTop: 4 }}>
              <Button variant="glass" size="sm" icon={<Trash2 size={14} />} onClick={handleDiscardCurrent}>
                حذف از فهرست
              </Button>
              <div style={{ display: 'flex', gap: 6 }}>
                <Button
                  variant="glass"
                  size="sm"
                  disabled={safeIdx === 0}
                  icon={<ChevronRight size={15} />}
                  onClick={() => setReviewIdx((i) => Math.max(0, i - 1))}
                >
                  قبلی
                </Button>
                <Button
                  variant="glass"
                  size="sm"
                  disabled={safeIdx >= activeQueue.length - 1}
                  icon={<ChevronLeft size={15} />}
                  onClick={() => setReviewIdx((i) => Math.min(activeQueue.length - 1, i + 1))}
                >
                  بعدی
                </Button>
              </div>
            </div>

            <Button variant="filled" tint="#10B981" size="lg" onClick={() => void handleCommitAll()}>
              ثبت {activeQueue.length} هزینه
            </Button>
          </>
        )}
      </div>
    </Sheet>
  );
}

import { useState } from 'react';
import { Button, Glass, Sheet } from 'glisse';
import { FileCheck2, ImagePlus } from 'lucide-react';
import { toast } from 'sonner';
import { parseIranianBankSms, type ParsedBankSms } from '../iranBankSmsParser';
import { formatMoneyRial, useFinanceStore } from '../financeStore';

interface ReceiptImportSheetProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

export function ReceiptImportSheet({ open, onOpenChange }: ReceiptImportSheetProps) {
  const { displayCurrency, addManualTransaction } = useFinanceStore();
  const [rawText, setRawText] = useState('');
  const [previewImg, setPreviewImg] = useState<string | null>(null);
  const [candidate, setCandidate] = useState<ParsedBankSms | null>(null);

  const handleAnalyze = async () => {
    if (!rawText.trim()) {
      toast.error('متن پیامک یا رسید را وارد کن.');
      return;
    }
    const parsed = await parseIranianBankSms('receipt', rawText, Date.now());
    if (!parsed) {
      toast.error('مبلغ معتبری در متن پیدا نشد (یا پیامک رمز پویا بود).');
      return;
    }
    setCandidate(parsed);
  };

  const handleConfirm = async () => {
    if (!candidate) return;
    await addManualTransaction({
      direction: candidate.direction,
      category: candidate.category,
      amountRial: candidate.amountRial,
      note: `${candidate.bankLabel}${candidate.cardLast4 ? ` (••${candidate.cardLast4})` : ''}`,
      occurredAt: candidate.occurredAt,
    });
    toast.success('تراکنش با تایید شما در دفتر ثبت شد.');
    setRawText('');
    setCandidate(null);
    setPreviewImg(null);
    onOpenChange(false);
  };

  return (
    <Sheet open={open} onOpenChange={onOpenChange} title="ثبت از رسید یا پیامک">
      <div data-qa="overlay" style={{ display: 'flex', flexDirection: 'column', gap: 12, padding: '6px 4px 18px' }}>
        <textarea
          rows={4}
          className="nova-glass-textarea"
          placeholder="متن پیامک بانکی یا رسید کارت‌به‌کارت را اینجا پیست کن..."
          value={rawText}
          onChange={(e) => setRawText(e.target.value)}
        />

        <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
          <Button variant="glass" size="sm" onClick={() => void handleAnalyze()}>
            استخراج هوشمند مبلغ
          </Button>
          <label
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: 6,
              padding: '6px 12px',
              borderRadius: 999,
              background: 'rgba(255,255,255,0.08)',
              fontSize: '0.78rem',
              cursor: 'pointer',
            }}
          >
            <ImagePlus size={14} />
            <span>انتخاب تصویر رسید (آفلاین)</span>
            <input
              type="file"
              accept="image/*"
              style={{ display: 'none' }}
              onChange={(e) => {
                const file = e.target.files?.[0];
                if (file) {
                  const url = URL.createObjectURL(file);
                  setPreviewImg(url);
                }
              }}
            />
          </label>
        </div>

        {previewImg && (
          <img
            src={previewImg}
            alt="پیش‌نمایش رسید"
            style={{ maxHeight: 140, objectFit: 'contain', borderRadius: 14 }}
          />
        )}

        {candidate && (
          <Glass variant="regular" style={{ borderRadius: 18, padding: 14, display: 'flex', flexDirection: 'column', gap: 8 }}>
            <div style={{ fontWeight: 800, fontSize: '0.9rem' }}>
              {candidate.bankLabel} · {candidate.direction === 'credit' ? 'واریز' : 'برداشت'}
            </div>
            <div style={{ fontSize: '1.05rem', fontWeight: 800, color: candidate.direction === 'credit' ? '#10B981' : '#F43F5E' }}>
              {formatMoneyRial(candidate.amountRial, displayCurrency)}
            </div>
            {candidate.needsReview && candidate.reviewReason && (
              <div style={{ fontSize: '0.74rem', color: '#F59E0B' }}>{candidate.reviewReason}</div>
            )}
            <Button
              variant="filled"
              tint="#10B981"
              icon={<FileCheck2 size={16} />}
              onClick={() => void handleConfirm()}
            >
              تایید و ثبت در دفتر مالی
            </Button>
          </Glass>
        )}
      </div>
    </Sheet>
  );
}

export type BankCode =
  | 'blubank'
  | 'saman'
  | 'mellat'
  | 'melli'
  | 'pasargad'
  | 'ayandeh'
  | 'tejarat'
  | 'saderat'
  | 'sepah'
  | 'keshavarzi'
  | 'resalat';

export type TransactionDirection = 'debit' | 'credit';
export type TransactionKind = 'purchase' | 'p2p' | 'paya' | 'satna' | 'atm' | 'salary' | 'other';
export type FinanceCategoryId =
  | 'food'
  | 'cafe'
  | 'grocery'
  | 'transport'
  | 'shopping'
  | 'bills'
  | 'housing'
  | 'health'
  | 'education'
  | 'entertainment'
  | 'travel'
  | 'installment'
  | 'gift'
  | 'income'
  | 'other';

export interface ParsedBankSms {
  bankCode: BankCode;
  bankLabel: string;
  direction: TransactionDirection;
  kind: TransactionKind;
  category: FinanceCategoryId;
  amountRial: number;
  balanceRial?: number;
  cardLast4?: string;
  occurredAt: number;
  needsReview: boolean;
  reviewReason?: string;
  dedupHash: string;
  rawText: string;
}

const PERSIAN_DIGITS = '۰۱۲۳۴۵۶۷۸۹';
const ARABIC_DIGITS = '٠١٢٣٤٥٦٧٨٩';

export function normalizeDigits(input: string): string {
  let out = '';
  for (let i = 0; i < input.length; i++) {
    const ch = input[i];
    const p = PERSIAN_DIGITS.indexOf(ch);
    if (p >= 0) out += String(p);
    else {
      const a = ARABIC_DIGITS.indexOf(ch);
      out += a >= 0 ? String(a) : ch;
    }
  }
  return out;
}

const BANK_MATCHERS: Array<{ code: BankCode; label: string; test: RegExp }> = [
  // BluBank MUST be checked BEFORE Saman for 62198618 / 62198619 prefixes!
  { code: 'blubank', label: 'بلوبانک', test: /(بلوبانک|بلو\s*بانک|blubank|6219[\s-]*861[89])/i },
  { code: 'saman', label: 'بانک سامان', test: /(بانک سامان|سامان|6219[\s-]*8610)/i },
  { code: 'mellat', label: 'بانک ملت', test: /(بانک ملت|ملت|6104[\s-]*33)/i },
  { code: 'melli', label: 'بانک ملی', test: /(بانک ملی|ملی ایران|6037[\s-]*99)/i },
  { code: 'pasargad', label: 'بانک پاسارگاد', test: /(پاسارگاد|5022[\s-]*29)/i },
  { code: 'ayandeh', label: 'بانک آینده', test: /(بانک آینده|آینده|6362[\s-]*14)/i },
  { code: 'tejarat', label: 'بانک تجارت', test: /(بانک تجارت|تجارت|5859[\s-]*83|6273[\s-]*53)/i },
  { code: 'saderat', label: 'بانک صادرات', test: /(بانک صادرات|صادرات|6037[\s-]*69)/i },
  { code: 'sepah', label: 'بانک سپه', test: /(بانک سپه|سپه|5892[\s-]*10)/i },
  { code: 'keshavarzi', label: 'بانک کشاورزی', test: /(کشاورزی|6037[\s-]*70)/i },
  { code: 'resalat', label: 'بانک رسالت', test: /(رسالت|5041[\s-]*72)/i },
];

export async function computeSmsDedupHash(
  sender: string,
  amountRial: number,
  direction: TransactionDirection,
  cardLast4: string,
  occurredAt: number
): Promise<string> {
  const bucketMin = Math.floor(occurredAt / 60_000);
  const canonical = `${sender.trim()}|${amountRial}|${direction}|${cardLast4}|${bucketMin}`;
  if (typeof crypto !== 'undefined' && crypto.subtle) {
    const buf = new TextEncoder().encode(canonical);
    const digest = await crypto.subtle.digest('SHA-256', buf);
    return Array.from(new Uint8Array(digest))
      .map((b) => b.toString(16).padStart(2, '0'))
      .join('')
      .slice(0, 24);
  }
  let h = 2166136261;
  for (let i = 0; i < canonical.length; i++) {
    h ^= canonical.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return `fnv_${(h >>> 0).toString(16)}`;
}

function parseAmountValue(rawStr: string): number {
  const clean = rawStr.replace(/[,٬،\s]/g, '');
  const num = Number(clean);
  return Number.isFinite(num) && num > 0 ? Math.round(num) : 0;
}

export async function parseIranianBankSms(
  sender: string,
  rawBody: string,
  timestampMs: number
): Promise<ParsedBankSms | null> {
  const text = normalizeDigits(rawBody).trim();
  if (!text) return null;

  // MANDATORY SAFETY RULE: immediately reject OTP / رمز پویا / CVV2 SMS!
  if (/(رمز\s*پویا|رمز\s*دوم|کد\s*تایید|کد\s*تأیید|cvv2|otp|pass\s*code|یکبار\s*مصرف)/i.test(text)) {
    return null;
  }

  const combined = `${sender} ${text}`;
  const bankMatch = BANK_MATCHERS.find((b) => b.test.test(combined));
  if (!bankMatch && !/(واریز|برداشت|مانده|موجودی|تراکنش)/.test(text)) {
    return null;
  }

  const bankCode: BankCode = bankMatch?.code ?? 'melli';
  const bankLabel = bankMatch?.label ?? 'حساب بانکی';

  // Extract amount & balance candidates
  const explicitToman = /([\d,٬،]+)\s*(?:تومان|تومن)/.exec(text);
  const explicitRial = /([\d,٬،]+)\s*(?:ریال|ريال)/.exec(text);
  const genericAmount = /(?:مبلغ|واریز|برداشت|انتقال|خرید)\s*[:\-]?\s*([\d,٬،]{3,})/.exec(text);
  const balanceMatch = /(?:مانده|موجودی|موجودی کل)\s*[:\-]?\s*([\d,٬،]{3,})\s*(تومان|تومن|ریال|ريال)?/.exec(text);

  let amountRial = 0;
  let needsReview = false;
  let reviewReason: string | undefined;

  if (explicitRial) {
    amountRial = parseAmountValue(explicitRial[1]);
  } else if (explicitToman) {
    amountRial = parseAmountValue(explicitToman[1]) * 10;
  } else if (genericAmount) {
    amountRial = parseAmountValue(genericAmount[1]);
    needsReview = true;
    reviewReason = 'واحد مبلغ (تومان/ریال) صریح نبود؛ لطفاً تایید کن.';
  } else {
    const looseNum = /\b([\d,٬،]{5,})\b/.exec(text);
    if (!looseNum) return null;
    amountRial = parseAmountValue(looseNum[1]);
    needsReview = true;
    reviewReason = 'واحد مبلغ نیاز به بررسی دارد.';
  }

  if (amountRial <= 0) return null;

  let balanceRial: number | undefined;
  if (balanceMatch) {
    const rawBal = parseAmountValue(balanceMatch[1]);
    const balUnit = balanceMatch[2];
    if (balUnit && /تومان|تومن/.test(balUnit)) {
      balanceRial = rawBal * 10;
    } else if (balUnit && /ریال|ريال/.test(balUnit)) {
      balanceRial = rawBal;
    } else {
      // Infer same explicit unit when unambiguous, else flag review
      balanceRial = explicitToman && !explicitRial ? rawBal * 10 : rawBal;
    }
  }

  const isCredit = /(واریز|افزایش|دریافت|حقوق|برگشت وجه|\+)/.test(text) && !/(برداشت|کسر|خرید|-)/.test(text.split('مانده')[0]);
  const direction: TransactionDirection = isCredit ? 'credit' : 'debit';

  let kind: TransactionKind = 'other';
  if (/خرید|فروشگاه|پوز|pos/i.test(text)) kind = 'purchase';
  else if (/کارت به کارت|انتقال/.test(text)) kind = 'p2p';
  else if (/پایا/.test(text)) kind = 'paya';
  else if (/ساتنا/.test(text)) kind = 'satna';
  else if (/خودپرداز|atm/i.test(text)) kind = 'atm';
  else if (/حقوق/.test(text)) kind = 'salary';

  const category: FinanceCategoryId =
    direction === 'credit'
      ? 'income'
      : /(کافه|قهوه|بستنی)/.test(text)
        ? 'cafe'
        : /(سوپر|هایپر|نانوایی|افق کوروش|رفاه|شهروند)/.test(text)
          ? 'grocery'
          : /(رستوران|غذا|اسنپ‌فود|اسنپ فود|فست‌فود|پیتزا)/.test(text)
            ? 'food'
            : /(اسنپ|تپسی|بنزین|مترو|بلیت|تاکسی)/.test(text)
              ? 'transport'
              : /(قسط|وام|اسنپ‌پی|اسنپ پی|دیجی‌پی|دیجی پی|تارا)/.test(text)
                ? 'installment'
                : /(اجاره|رهن|شارژ ساختمان|مسکن)/.test(text)
                  ? 'housing'
                  : /(دارو|داروخانه|دکتر|درمان|کلینیک|بیمارستان)/.test(text)
                    ? 'health'
                    : /(قبض|شارژ|اینترنت|برق|گاز|آب|مخابرات)/.test(text)
                      ? 'bills'
                      : kind === 'purchase'
                        ? 'shopping'
                        : 'other';

  const cardMatch = /(?:کارت|شماره کارت|حساب)?\s*(?:\*{2,4}|x{2,4})?(\d{4})\b/.exec(text);
  const cardLast4 = cardMatch ? cardMatch[1] : '0000';

  const dedupHash = await computeSmsDedupHash(bankCode, amountRial, direction, cardLast4, timestampMs);

  return {
    bankCode,
    bankLabel,
    direction,
    kind,
    category,
    amountRial,
    balanceRial,
    cardLast4,
    occurredAt: timestampMs,
    needsReview,
    reviewReason,
    dedupHash,
    rawText: rawBody,
  };
}

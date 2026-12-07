# 05 — Privacy-First Offline Personal & Group Finance Engine Blueprint

**Target Stack:** React 18/19, TypeScript, `@capacitor-community/sqlite` (SQLCipher encrypted), Capacitor 6 Java Bridge, `glisse` (`^1.0.2`), `motion` (`^14.14.0`).  
**Design Palette:** Dark Obsidian (`#07090d`) + Emerald (`#10B981`, income/positive) + Gold (`#F59E0B`, BNPL/savings/alerts) + Rose (`#F43F5E`, expense/debt).

---

## 1. Iranian Bank SMS Parser (100% Offline, Regex + Rule Engine)

### 1.1 Normalization, Rial vs. Toman & Duplicate-Hash Prevention
Iranian banks mix Persian/Arabic digits (`۰-۹`, `٠-٩`), thousand separators (`٬`, `،`, `,`), and **Rial vs. Toman** (some banks like **BluBank** report in **ریال** or **تومان** depending on message version, while **Mellat, Melli, Saman, Pasargad, Tejarat, Saderat, Sepah, Keshavarzi, Ayandeh, Resalat** predominantly report **ریال** — or omit the unit and imply Rial).

**Canonical Storage Rule:** Store **all amounts internally in integer `Rial`** (`INTEGER` in SQLite, avoiding IEEE-754 float errors) and convert to **Toman (`rial / 10`)** at the presentation layer!

#### Duplicate-Hash Prevention
Re-scanning `content://sms/` or receiving both `BroadcastReceiver` + `NotificationListenerService` events must never double-count a transaction:
- Compute `dedup_hash = SHA256(normalizedSender + "|" + timestampBucketMs + "|" + amountRial + "|" + txType + "|" + (balanceRial ?? ""))` (or include Android `sms_id` when available, falling back to a 60-second timestamp bucket + amount + balance + bank fingerprint so duplicate SMS/notification pairs collide cleanly).
- Enforce `UNIQUE(dedup_hash)` in SQLite (`INSERT OR IGNORE`).

### 1.2 Bank Rule Profiles & Parser (`iranBankSmsParser.ts`)
Covers **Mellat, Melli, Saman, Pasargad, BluBank, Ayandeh, Tejarat, Saderat, Sepah, Keshavarzi, Resalat**:

```ts
export type IranianBankId =
  | 'mellat' | 'melli' | 'saman' | 'pasargad' | 'blubank'
  | 'ayandeh' | 'tejarat' | 'saderat' | 'sepah' | 'keshavarzi' | 'resalat' | 'unknown';

export type TxDirection = 'debit' | 'credit';
export type TxKind = 'purchase' | 'card_to_card' | 'paya' | 'satna' | 'transfer' | 'atm' | 'salary' | 'unknown';

export interface ParsedBankSms {
  bank: IranianBankId;
  direction: TxDirection;
  kind: TxKind;
  amountRial: number;
  balanceRial: number | null;
  cardLast4: string | null;
  accountHint: string | null;
  dateTimeRaw: string | null;
  dedupHash: string;
  confidence: number;
}

const BANK_RULES: { id: IranianBankId; senderRe: RegExp; bodyRe: RegExp; defaultUnit: 'rial' | 'toman' }[] = [
  // Check BluBank BEFORE Saman (BluBank BINs 62198618 / 62198619 share Saman's 621986 prefix)
  { id: 'blubank',    senderRe: /blu|بلو/i,           bodyRe: /بلو\s*بانک|blubank|621986(18|19)/i, defaultUnit: 'rial' },
  { id: 'mellat',     senderRe: /mellat|ملت/i,        bodyRe: /بانک\s*ملت|بهپوز|610433/i,          defaultUnit: 'rial' },
  { id: 'melli',      senderRe: /melli|bmi|ملی/i,     bodyRe: /بانک\s*ملی|بام|603799/i,           defaultUnit: 'rial' },
  { id: 'saman',      senderRe: /saman|سامان/i,       bodyRe: /بانک\s*سامان|621986/i,              defaultUnit: 'rial' },
  { id: 'pasargad',   senderRe: /pasargad|پاسارگاد|bpi/i, bodyRe: /پاسارگاد|ویپاد|502229/i,       defaultUnit: 'rial' },
  { id: 'ayandeh',    senderRe: /ayandeh|آینده/i,     bodyRe: /بانک\s*آینده|636214/i,             defaultUnit: 'rial' },
  { id: 'tejarat',    senderRe: /tejarat|تجارت/i,     bodyRe: /بانک\s*تجارت|585983/i,             defaultUnit: 'rial' },
  { id: 'saderat',    senderRe: /saderat|bsi|صادرات/i,bodyRe: /بانک\s*صادرات|603769/i,            defaultUnit: 'rial' },
  { id: 'sepah',      senderRe: /sepah|سپه/i,         bodyRe: /بانک\s*سپه|589210/i,               defaultUnit: 'rial' },
  { id: 'keshavarzi', senderRe: /bki|کشاورزی/i,       bodyRe: /بانک\s*کشاورزی|603770/i,           defaultUnit: 'rial' },
  { id: 'resalat',    senderRe: /resalat|رسالت/i,     bodyRe: /قرض.?الحسنه\s*رسالت|504172/i,       defaultUnit: 'rial' },
];

export function normalizeDigits(input: string): string {
  return input
    .replace(/[۰-۹]/g, (d) => String(d.charCodeAt(0) - 0x06f0))
    .replace(/[٠-٩]/g, (d) => String(d.charCodeAt(0) - 0x0660))
    .replace(/[٬،]/g, ',')
    .replace(/ي/g, 'ی')
    .replace(/ك/g, 'ک');
}

function parseMoneyToRial(rawNum: string, unitWord: string | undefined, defaultUnit: 'rial' | 'toman'): number {
  const clean = Number(rawNum.replace(/,/g, ''));
  if (!Number.isFinite(clean)) return 0;
  const isToman = unitWord ? /تومان|تومن/i.test(unitWord) : defaultUnit === 'toman';
  return isToman ? Math.round(clean * 10) : Math.round(clean);
}

export async function parseIranianBankSms(sender: string, rawBody: string, timestampMs: number): Promise<ParsedBankSms | null> {
  const body = normalizeDigits(rawBody);
  const normSender = normalizeDigits(sender);

  // Reject OTP / dynamic password SMS immediately to avoid false expense records!
  if (/رمز\s*(پویا|دوم|یکبار)|کد\s*تایید|OTP|CVV2/i.test(body)) return null;

  const bankRule = BANK_RULES.find((r) => r.senderRe.test(normSender) || r.bodyRe.test(body));
  const bank: IranianBankId = bankRule?.id ?? 'unknown';
  const defaultUnit = bankRule?.defaultUnit ?? 'rial';

  // Direction detection (supports Mellat '-' / '+' shorthand & Persian/English keywords)
  const isDebit = /(برداشت|کسر|خرید|انتقال\s*از|پرداخت|قبض|DEBIT|WITHDRAW|-\s*[0-9,]+)/i.test(body);
  const isCredit = /(واریز|افزایش|انتقال\s*به|حقوق|برگشت|CREDIT|DEPOSIT|\+\s*[0-9,]+)/i.test(body);
  if (!isDebit && !isCredit) return null;
  const direction: TxDirection = isCredit && !isDebit ? 'credit' : 'debit';

  // Kind classification
  let kind: TxKind = 'unknown';
  if (/ساتنا|SATNA/i.test(body)) kind = 'satna';
  else if (/پایا|PAYA/i.test(body)) kind = 'paya';
  else if (/کارت\s*به\s*کارت|شبا/i.test(body)) kind = 'card_to_card';
  else if (/خرید|پوز|POS|فروشگاه/i.test(body)) kind = 'purchase';
  else if (/خودپرداز|ATM/i.test(body)) kind = 'atm';
  else if (/حقوق/i.test(body)) kind = 'salary';
  else if (/انتقال/i.test(body)) kind = 'transfer';

  // Extract amount & balance (handles "مبلغ: 1,250,000 ریال", "برداشت:250,000-", "مانده: 12,000,000")
  const amountMatch =
    body.match(/(?:مبلغ|برداشت|واریز|خرید|انتقال)\s*[:\-]?\s*([0-9]{1,3}(?:,[0-9]{3})+|[0-9]{4,})\s*(ریال|ريال|تومان|تومن)?/i) ??
    body.match(/([0-9]{1,3}(?:,[0-9]{3})+)\s*(ریال|ريال|تومان|تومن)?\s*[-+]/);

  if (!amountMatch) return null;
  const amountRial = parseMoneyToRial(amountMatch[1]!, amountMatch[2], defaultUnit);
  if (amountRial <= 0) return null;

  const balanceMatch = body.match(/(?:مانده|موجودی|باقی.?مانده|BAL)\s*[:\-]?\s*([0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)\s*(ریال|ريال|تومان|تومن)?/i);
  const balanceRial = balanceMatch ? parseMoneyToRial(balanceMatch[1]!, balanceMatch[2], defaultUnit) : null;

  const cardMatch = body.match(/(?:کارت|شماره\s*کارت|\*{4})[^0-9]*([0-9]{4})\b/);
  const acctMatch = body.match(/(?:حساب|سپرده)\s*[:\-]?\s*([0-9.\-*]{4,20})/);
  const dtMatch = body.match(/(140[0-9]\/[01]?[0-9]\/[0-3]?[0-9]\s*[0-2]?[0-9]:[0-5][0-9]|[0-2]?[0-9]:[0-5][0-9])/);

  const bucket = Math.floor(timestampMs / 60_000);
  const rawKey = `${bank}|${bucket}|${direction}|${amountRial}|${balanceRial ?? ''}`;
  const hashBuf = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(rawKey));
  const dedupHash = Array.from(new Uint8Array(hashBuf)).map((b) => b.toString(16).padStart(2, '0')).join('');

  return {
    bank,
    direction,
    kind,
    amountRial,
    balanceRial,
    cardLast4: cardMatch?.[1] ?? null,
    accountHint: acctMatch?.[1] ?? null,
    dateTimeRaw: dtMatch?.[1] ?? null,
    dedupHash,
    confidence: bank !== 'unknown' ? 0.95 : 0.75,
  };
}
```

---

## 2. On-Device Offline Receipt OCR (POS Slips & Transfer Screenshots)

### Critical Engine Finding
- **Google ML Kit Text Recognition (`com.google.android.gms:play-services-mlkit-text-recognition:19.0.0`)** runs 100% offline for **Latin script & Western digits (`0-9`)**, making it very fast for English POS terminals, card numbers, and `RRN`/`TRACE` codes—but **ML Kit does NOT natively support Persian/Arabic script**.
- **Tesseract4Android (`cz.adaptech.tesseract4android:tesseract4android:4.9.0`, via JitPack)** supports `fas.traineddata + eng.traineddata` (`"fas+eng"`) completely offline inside `context.filesDir/tessdata/`, accurately reading Persian store names, `مبلغ`, `تومان/ریال`, and Persian digits `۰-۹` alongside Latin numbers.

**Recommended Dual-Pass Offline Pipeline:**
1. Crop/deskew receipt photo in Java (`Bitmap` grayscale + adaptive contrast).
2. Run **Tesseract4Android (`fas+eng`)** on-device inside a background `ExecutorService` via Capacitor Java plugin `NovaFinanceOcrPlugin`.
3. Optionally cross-check numeric amounts/card PANs with ML Kit Latin if confidence is low, then feed extracted text into `parseIranianBankSms`-style field extractors (`مبلغ`, `تاریخ`, `شماره پیگیری`) and show a Glisse `Sheet` review card before saving to SQLite.

---

## 3. Core Financial Modules, Encrypted SQLite & UI/UX

### 3.1 Encrypted SQLite Schema (SQLCipher)
```sql
CREATE TABLE IF NOT EXISTS fin_accounts (
  id TEXT PRIMARY KEY,
  bank_id TEXT NOT NULL,
  label TEXT NOT NULL,
  card_last4 TEXT,
  balance_rial INTEGER NOT NULL DEFAULT 0,
  updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS fin_transactions (
  id TEXT PRIMARY KEY,
  account_id TEXT,
  bank_id TEXT NOT NULL,
  direction TEXT NOT NULL CHECK(direction IN ('debit','credit')),
  kind TEXT NOT NULL,
  category TEXT NOT NULL,
  amount_rial INTEGER NOT NULL,
  balance_after_rial INTEGER,
  merchant_or_note TEXT,
  tx_time INTEGER NOT NULL,
  source TEXT NOT NULL CHECK(source IN ('sms','ocr','voice','manual')),
  dedup_hash TEXT UNIQUE
);

CREATE TABLE IF NOT EXISTS fin_split_groups (
  id TEXT PRIMARY KEY,
  title TEXT NOT NULL,
  members_json TEXT NOT NULL,
  created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS fin_split_expenses (
  id TEXT PRIMARY KEY,
  group_id TEXT NOT NULL,
  payer_id TEXT NOT NULL,
  amount_rial INTEGER NOT NULL,
  participants_json TEXT NOT NULL, -- custom shares or equal split
  description TEXT,
  settled INTEGER NOT NULL DEFAULT 0,
  created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS fin_installments (
  id TEXT PRIMARY KEY,
  provider TEXT NOT NULL, -- 'snapppay' | 'digipay' | 'bank_loan' | 'other'
  title TEXT NOT NULL,
  total_installments INTEGER NOT NULL,
  paid_installments INTEGER NOT NULL DEFAULT 0,
  amount_per_installment_rial INTEGER NOT NULL,
  next_due_jalali TEXT NOT NULL,
  next_due_epoch_ms INTEGER NOT NULL
);
```

### 3.2 Group Expense Splitting (دنگ گروهی) — Minimum-Transfer Settlement
Compute each member's net balance in integer Rial, then greedily pair the largest debtor with the largest creditor (`O(N log N)`):

```ts
export interface SettlementTransfer {
  from: string;
  to: string;
  amountRial: number;
}

export function computeMinDebtTransfers(
  expenses: { payer: string; amountRial: number; shares: Record<string, number> }[]
): SettlementTransfer[] {
  const net = new Map<string, number>();

  for (const exp of expenses) {
    net.set(exp.payer, (net.get(exp.payer) ?? 0) + exp.amountRial);
    for (const [member, oweRial] of Object.entries(exp.shares)) {
      net.set(member, (net.get(member) ?? 0) - oweRial);
    }
  }

  const debtors: { id: string; amt: number }[] = [];
  const creditors: { id: string; amt: number }[] = [];

  for (const [id, bal] of net.entries()) {
    if (bal < -10) debtors.push({ id, amt: -bal });
    else if (bal > 10) creditors.push({ id, amt: bal });
  }

  debtors.sort((a, b) => b.amt - a.amt);
  creditors.sort((a, b) => b.amt - a.amt);

  const transfers: SettlementTransfer[] = [];
  let i = 0, j = 0;

  while (i < debtors.length && j < creditors.length) {
    const d = debtors[i]!;
    const c = creditors[j]!;
    const pay = Math.min(d.amt, c.amt);
    transfers.push({ from: d.id, to: c.id, amountRial: pay });
    d.amt -= pay;
    c.amt -= pay;
    if (d.amt <= 10) i++;
    if (c.amt <= 10) j++;
  }
  return transfers;
}
```

### 3.3 Installments & BNPL Tracker (اسنپ‌پی، دیجی‌پی، اقساط وام)
- **Providers:** Presets for **SnappPay** (4-month BNPL, typically 1st of each Jalali month), **DigiPay** (credit installments), and custom bank loans.
- **Due-Date Reminders:** Schedule `@capacitor/local-notifications` 48h and morning-of due dates; deduct monthly installment obligations from "قابل خرج این ماه" (Safe-to-Spend) KPI on the Obsidian + Gold summary card.

### 3.4 Analytics, Lightweight SVG Charts & Voice MCP
- **Zero-Bloat Charts:** Build lightweight responsive SVG donut (category breakdown) & Jalali monthly bar/area sparklines animated with `motion.path` (`pathLength: 0 -> 1`).
- **Voice MCP Actions:**
  - *«امروز ۲۵۰ تومن خرج کافه شد»* → `add_expense({ amountRial: 2500000, category: 'cafe_food', note: 'کافه' })` (shows confirmation toast/sheet).
  - *«موجودی و خرج این ماهم چقدره؟»* → Sums latest `balance_after_rial` per bank account + `SUM(amount_rial)` for current Jalali month (`140X/MM/01`..today), returning an interactive Glisse summary card.

---

## 4. Open-Source GitHub References (Verified)

| Repository | GitHub URL | Usage / Notes |
|---|---|---|
| **HomiBank** | `https://github.com/amir2139/HomiBank` | Offline Iranian bank SMS parser patterns (Melli, Mellat, Saman, Pasargad, Saderat, Tejarat, Resalat). |
| **ir-banks-info** | `https://github.com/IR-Banks/ir-banks-info` | MIT library of Iranian bank names, BINs, IBAN/Sheba validation. |
| **Tesseract4Android** | `https://github.com/adaptech-cz/Tesseract4Android` | Offline Android OCR with Persian (`fas`) + English (`eng`) traineddata. |
| **Spliit** | `https://github.com/spliit-app/spliit` | MIT open-source group expense sharing & debt simplification architecture. |

# 05 — NOVA Offline Personal & Group Finance Engine

**Review date:** 2026-12-07  
**Scope:** Iranian bank SMS ingestion, offline receipt OCR, ledger, group debt settlement, installments/BNPL, analytics, voice commands, encrypted SQLite.

## Executive decisions

1. Financial data is append-oriented and auditable: raw source evidence, normalized transaction, categorization and user corrections are separate records.
2. Store all money as integer minor units with an explicit currency and unit convention. For Iran, normalize the ledger to **Rial** internally and preserve the original SMS amount/unit as evidence. Never multiply by ten unless a bank-specific rule or explicit `تومان` marker establishes that the source value is Toman.
3. There is no official public SMS format specification for the listed banks. Use a generic parser plus versioned per-bank profiles backed by synthetic/anonymized fixtures. Do not invent exact regexes for Ayandeh, Sepah or Keshavarzi without real test samples.
4. ML Kit Text Recognition v2 does **not** list Persian/Arabic among its supported scripts. It supports Latin, Chinese, Devanagari, Japanese and Korean. For Persian receipts, use a local Tesseract build with `fas.traineddata` or another Persian-capable local OCR model; user confirmation is mandatory before creating a ledger entry.
5. Use SQLCipher with a Keystore-protected random database key. Keep SMS bodies and receipt images local by default; redact them from logs and analytics.
6. Debt settlement should minimize the number of transfers with a clear greedy heuristic, while explaining that globally minimum transfers is a combinatorial optimization problem for general groups; do not claim a greedy solution is always globally optimal.

## 1. Financial domain model

```ts
type Currency = 'IRR' | 'IRT'; // Rial / Toman, never implicit

type Money = {
  amountMinor: string; // decimal integer string, no JS float
  currency: Currency;
};

type Transaction = {
  id: string;
  accountId?: string;
  direction: 'income' | 'expense' | 'transfer' | 'unknown';
  kind: 'purchase' | 'withdrawal' | 'deposit' | 'card_transfer' | 'satna' | 'paya' | 'fee' | 'other';
  amountRial: string;        // canonical signed/unsigned integer string
  balanceRial?: string;
  occurredAtMs?: number;
  jalaliDate?: string;       // display/index field, not primary timestamp
  bankCode?: string;
  cardLast4?: string;
  counterparty?: string;
  source: 'bank_sms' | 'receipt_ocr' | 'manual' | 'import';
  sourceRecordId?: string;
  dedupeKey: string;
  confidence: number;
  reviewState: 'needs_review' | 'confirmed' | 'rejected';
  createdAt: number;
};
```

Do not use JS `number` for large money values; Iran's amounts can exceed safe integer range in aggregate. Use decimal integer strings or `BigInt` in the domain layer. SQLite `INTEGER` is signed 64-bit; enforce range checks and store string values if the domain may exceed it.

### Core tables

- `accounts`: bank label, account/card suffix, currency, optional user-defined opening balance.
- `transactions`: normalized financial facts; confirmed rows immutable except through correction/reversal.
- `transaction_evidence`: encrypted source SMS/OCR text or a secure pointer, parser version, source hash.
- `categories`, `budgets`, `rules`: category assignments and user-editable categorization rules.
- `groups`, `group_members`, `group_expenses`, `expense_shares`, `settlements`: group ledger and settlement history.
- `installments`, `loans`, `payment_events`: due dates, principal/fees, schedule and paid status.
- `parser_profiles`, `parser_fixtures`: versioned rules and synthetic test cases.

Use SQLCipher as described in `01_security.md`; all SQL uses bound parameters. Encrypt raw SMS evidence separately or keep it only as long as needed for review.

## 2. Iranian bank SMS parser

### 2.1 Verified ecosystem evidence and coverage gaps

The inspected open-source `amir2139/HomiBank` project documents generic parsing for Persian/Arabic/Latin digits, thousand separators, Jalali/Gregorian dates, Rial/Toman conversion and bank-specific handling for Melli, Mellat, Saderat, Tejarat, Saman, Pasargad and Resalat. It explicitly warns that bank SMS formats change and that its rules are based on observed layouts, not official specifications.

The `edrisranjbar/ir_bank_sms_parser` Dart package currently documents BluBank support and a pluggable parser registry. It demonstrates a transaction model with amount in Rial, direction, masked card suffix, balance, reference and date. Neither source verifies exact patterns for all eleven requested banks.

| Bank requested | Evidence in inspected public parser source | NOVA plan |
|---|---|---|
| Mellat | HomiBank profile; compact `MMDD-HHMM` date noted | Fixture-backed profile |
| Melli | HomiBank profile | Fixture-backed profile |
| Saman | HomiBank profile | Fixture-backed profile |
| Pasargad | HomiBank profile | Fixture-backed profile |
| BluBank | Dedicated Dart parser package | Port/adapt only after license and tests review |
| Ayandeh | No verified exact profile in inspected sources | Unknown-format queue until samples |
| Tejarat | HomiBank profile | Fixture-backed profile |
| Saderat | HomiBank profile | Fixture-backed profile |
| Sepah | No verified exact profile in inspected sources | Unknown-format queue until samples |
| Keshavarzi | No verified exact profile in inspected sources | Unknown-format queue until samples |
| Resalat | HomiBank profile | Fixture-backed profile |

Do not label an SMS as a bank transaction solely because it contains a large number. Sender ID, known bank markers and transaction vocabulary must agree; otherwise require manual classification.

### 2.2 Normalization pipeline

1. Preserve original source text encrypted (or retain a short-lived evidence record).
2. Normalize Unicode: Arabic Yeh/Kaf variants, Persian/Arabic digits, zero-width marks, whitespace and common thousand separators. Do not destroy original text.
3. Identify sender/bank using exact sender IDs and bank markers; sender ID can be spoofed in imported data, so it is only a parser hint.
4. Identify event kind and direction (`برداشت`, `واریز`, `خرید`, `انتقال`, `کارت به کارت`, `ساتنا`, `پایا`, `کارمزد`).
5. Extract candidate amount(s), balance, card suffix, reference number and date/time with provenance spans.
6. Determine unit using explicit text marker or a verified bank-profile rule. If ambiguous, set `needs_review`.
7. Convert Jalali date to canonical timestamp with a configured timezone and explicit handling for missing year/time.
8. Compute a dedupe key; insert transaction/evidence in one SQLite transaction.
9. Show a review card for ambiguous amount, direction, unit or date; only confirmed rows affect balances/budgets.

### 2.3 Digit and amount normalization

```ts
const digitMap: Record<string, string> = {
  '۰':'0','۱':'1','۲':'2','۳':'3','۴':'4','۵':'5','۶':'6','۷':'7','۸':'8','۹':'9',
  '٠':'0','١':'1','٢':'2','٣':'3','٤':'4','٥':'5','٦':'6','٧':'7','٨':'8','٩':'9',
};

export function normalizeDigitsAndSeparators(input: string): string {
  return [...input]
    .map(ch => digitMap[ch] ?? ch)
    .join('')
    .replace(/[\u200c\u200f\u202a-\u202e]/g, ' ')
    .replace(/[٬،,]/g, ',')
    .replace(/\s+/g, ' ')
    .trim();
}

export function parseIntegerAmount(token: string): bigint | null {
  const digits = token.replace(/[^0-9]/g, '');
  if (!digits) return null;
  try { return BigInt(digits); } catch { return null; }
}

function toRial(value: bigint, unit: 'IRR' | 'IRT'): bigint {
  return unit === 'IRT' ? value * 10n : value;
}
```

Do not infer Toman merely because the amount is small or the SMS comes from a particular bank. Unit detection must be explicit or attached to a tested bank profile. Preserve the raw amount, raw unit evidence and normalized Rial value.

### 2.4 Bank profiles and regex strategy

Use data-driven profiles rather than one giant regex:

```ts
type BankProfile = {
  code: string;
  senderIds: string[];
  bankMarkers: string[];
  amountRules: Array<{ label: RegExp; unit: 'IRR' | 'IRT' | 'unknown' }>;
  balanceLabels: RegExp[];
  cardSuffixPatterns: RegExp[];
  datePatterns: RegExp[];
  directionRules: Array<{ pattern: RegExp; direction: 'income' | 'expense' | 'transfer' }>;
  parserVersion: number;
};
```

For each bank profile, create at least 20 synthetic fixtures spanning purchase, cash withdrawal, card-to-card, deposit, fee, SATNA/PAYA, reversal/refund, partial/missing balance, multiple amounts, new line changes, Latin digits and no date. Add fixtures only from consented/anonymized samples; replace names, phone numbers, card numbers, references and balances with fake values.

Never commit real SMS messages to GitHub. Include tests that fail closed on unknown layouts instead of guessing.

### 2.5 Duplicate prevention

Use two keys:

- `sourceHash = HMAC-SHA-256(deviceLocalDedupeKey, normalizedFullText + sender + subscription + date)` for exact re-import prevention.
- `semanticHash = HMAC-SHA-256(key, bank + direction + amountRial + balanceRial + cardLast4 + timestampBucket + reference)` for near-duplicate reconciliation.

HMAC is preferable to a raw hash for predictable SMS text because it prevents simple offline dictionary matching if the DB is copied. Do not merge solely on amount/time; identical purchases can legitimately occur. If no stable reference or timestamp exists, mark as possible duplicate and ask the user.

```sql
CREATE UNIQUE INDEX ux_transaction_source_hash
ON transaction_evidence(source_hash);
```

Insert evidence + transaction in a single transaction; if the unique index conflicts, do not create a second financial entry. Keep user-confirmed corrections separate from parser output.

## 3. Receipt OCR: offline reality

### 3.1 ML Kit limitation

Google ML Kit Text Recognition v2 supports Latin, Chinese, Devanagari, Japanese and Korean scripts. Persian/Arabic is not listed. Thus ML Kit's Latin recognizer may read Latin digits and English merchant labels but is not a Persian receipt solution. Both bundled and unbundled models exist: bundled works immediately offline after install but increases APK size; unbundled downloads via Google Play Services and may not be ready offline until downloaded. For NOVA's Persian receipts, do not advertise ML Kit as full Persian OCR.

### 3.2 Persian OCR option

A practical offline path is Tesseract 5 with the Persian `fas.traineddata` model, built into a native Android component with the model stored locally. The `stafazzoli/FarsiOCR` project documents Persian OCR via Tesseract 5.1.0 and preprocessing; `tesseract-ocr/tessdata` publishes `fas.traineddata`. These are reference sources, not a ready-made Android SDK. Build and benchmark the native integration on real thermal receipts; receipt fonts and low contrast require deskew, crop, threshold and denoise steps.

For Latin-only receipt fragments or mixed documents, ML Kit can be a secondary recognizer:

```gradle
// Bundled Latin recognizer; verify the current version before pinning.
implementation 'com.google.mlkit:text-recognition:16.0.1'
```

```java
TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
InputImage image = InputImage.fromFilePath(context, receiptUri);
recognizer.process(image)
    .addOnSuccessListener(result -> {
        // Extract blocks/lines locally; do not upload the image or text.
    })
    .addOnFailureListener(error -> {
        // Report generic failure; never log OCR text or receipt contents.
    });
```

For the Persian Tesseract pipeline, the JNI/native layer should return structured text + bounding boxes and a confidence estimate. Store the source image in app-private storage only while the user is reviewing it; delete it on confirmation or explicit retention choice.

### 3.3 OCR-to-ledger safety

OCR output is untrusted. Extract merchant, date, total, tax, line items and currency as candidates. Amount validation rules:

- Compare subtotal + tax − discounts against total.
- Flag implausible digit grouping and missing separators.
- Compare printed total with any detected card amount only if the receipt explicitly includes it.
- Never infer transaction direction or that a receipt was actually paid; require the user to confirm “paid” and choose account/cash.
- Show a highlighted bounding-box preview for the total and date to reduce transcription errors.

## 4. Group expense splitting and settlement

### 4.1 Data model

Each group expense records payer, total, currency, participants and per-member shares. Store integer amounts; distribute remainders deterministically (e.g. by member ID order) so shares sum exactly to total. Never use floats for money.

### 4.2 Balance calculation

For each member: `net = paid − owed`. Positive means creditor; negative means debtor. Settlement creates transfers from debtors to creditors until all net balances are zero.

```ts
type Balance = { memberId: string; amount: bigint };
type Transfer = { from: string; to: string; amount: bigint };

export function settleGreedy(balances: Balance[]): Transfer[] {
  const debtors = balances.filter(x => x.amount < 0n)
    .map(x => ({ id: x.memberId, amount: -x.amount }));
  const creditors = balances.filter(x => x.amount > 0n)
    .map(x => ({ id: x.memberId, amount: x.amount }));
  const result: Transfer[] = [];
  let i = 0, j = 0;
  while (i < debtors.length && j < creditors.length) {
    const amount = debtors[i].amount < creditors[j].amount
      ? debtors[i].amount : creditors[j].amount;
    if (amount > 0n) result.push({
      from: debtors[i].id, to: creditors[j].id, amount
    });
    debtors[i].amount -= amount;
    creditors[j].amount -= amount;
    if (debtors[i].amount === 0n) i++;
    if (creditors[j].amount === 0n) j++;
  }
  if (i !== debtors.length || j !== creditors.length) {
    throw new Error('Unbalanced group ledger');
  }
  return result;
}
```

This produces a valid settlement and typically reduces transfer count. It is not guaranteed to find the global minimum number of transfers for every arbitrary balance set. For small groups, an optional exact search/bitmask DP can minimize transfers; cap group size and computation. Show the method used to users.

## 5. Installments, BNPL and loans

Use a common schedule model:

- provider (`SnappPay`, `DigiPay`, bank loan or manual), contract reference (masked), principal, fee, total payable, currency, schedule, due date, paid amount, payment evidence and status.
- Avoid implying a live integration with BNPL providers unless an official partner API is actually available. Default to manual schedule entry and reminder tracking.
- Reminders use WorkManager/AlarmManager policy appropriate to precision; never promise exact delivery from periodic work.
- Monthly cashflow projection groups confirmed expected obligations by due date; clearly label estimates and unknown fees.
- Avoid collecting credentials or scraping provider accounts.

## 6. Analytics and Persian voice

- Use category budgets and monthly summaries over confirmed transactions only; include unclassified and pending rows separately.
- Build SVG charts or a lightweight chart layer with accessible text summaries.
- Persian voice utterances should parse into a reviewable draft, e.g. «امروز ۲۵۰ تومن خرج کافه شد» → amount 250 Toman, expense, category candidate `کافه`, date today. Convert to 2,500 Rial only after unit confidence is high.
- Query voice such as «موجودی و خرج این ماهم چقدره؟» must disclose whether “balance” means bank balance inferred from SMS or NOVA's ledger balance; these are not guaranteed to match.
- Never send finance data to a remote AI by default. Local parsing and deterministic calculations should be sufficient for the first release.

## 7. Repository references and license notes

| Repository | Verified content | Reuse note |
|---|---|---|
| https://github.com/amir2139/HomiBank | Offline Iranian bank SMS parser; supports Melli, Mellat, Saderat, Tejarat, Saman, Pasargad, Resalat; Persian digits, dates, Rial/Toman and duplicate protection | Check its exact LICENSE before reuse; the README says bank patterns are observational, not official |
| https://github.com/edrisranjbar/ir_bank_sms_parser | Dart parser registry; currently documented BluBank profile; MIT in README | Porting from Dart to TS/Java requires independent tests |
| https://github.com/stafazzoli/FarsiOCR | Persian OCR preprocessing + Tesseract 5.1.0 reference | Verify project license and model license separately |
| https://github.com/tesseract-ocr/tessdata | Tesseract traineddata including `fas` Persian | Model/data license and binary integration must be reviewed |
| https://github.com/sqlcipher/sqlcipher-android | SQLCipher Android; current README documents Android API 23+ and Room integration | Community edition distribution/license review required |

## 8. QA and acceptance criteria

- [ ] Synthetic fixtures for every supported bank and each transaction type.
- [ ] Persian/Arabic/Latin digit normalization; zero-width and bidi control handling.
- [ ] Rial/Toman ambiguity never silently changes amount by ×10.
- [ ] Multiple numbers in SMS: amount vs balance vs card suffix vs reference.
- [ ] Unknown format is rejected/queued, never guessed.
- [ ] Exact duplicate and semantic near-duplicate tests; legitimate identical purchases remain distinct.
- [ ] Receipt OCR Persian digits, Latin digits, rotated/blurred/low-contrast thermal paper.
- [ ] OCR never creates a confirmed transaction without user approval.
- [ ] Group share remainder distribution and settlement conservation (`sum balances = 0`).
- [ ] Installment schedule edits, partial payments, missed due dates and reminder rescheduling.
- [ ] SQLCipher key loss, backup exclusion, migration and encrypted export/restore.
- [ ] No raw SMS/receipt content in logs, crash reports, analytics or cloud requests.

## Sources

- Google ML Kit Text Recognition v2 Android docs: https://developers.google.com/ml-kit/vision/text-recognition/v2/android
- Google ML Kit supported scripts: https://developers.google.com/ml-kit/vision/text-recognition/v2
- Tesseract Persian OCR reference: https://github.com/stafazzoli/FarsiOCR
- Tesseract trained data: https://github.com/tesseract-ocr/tessdata
- Iranian SMS parser references: https://github.com/amir2139/HomiBank ; https://github.com/edrisranjbar/ir_bank_sms_parser
- SQLCipher Android: https://github.com/sqlcipher/sqlcipher-android

**Critical warnings:** Do not promise that ML Kit recognizes Persian receipts; it does not list Persian/Arabic among supported scripts. Do not fabricate bank-specific parsing patterns. Never silently normalize Toman/Rial or count an unconfirmed OCR result as a paid expense.

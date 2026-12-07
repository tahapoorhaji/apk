# 05 — Personal & Group Finance Engine (Privacy-First, Offline)
**NOVA OS** · React 18 + TypeScript + SQLite + Capacitor Java Bridge  
**Date:** 2026-12-07

---

## 1. Iranian Bank SMS Parser (100% Offline)

**Core approach**: Rule engine + regex per bank/sender, normalize Persian/Arabic digits and separators, extract type / amount / last-4 / balance / timestamp, then hash for deduplication.

**Supported banks (priority list)**: Mellat, Melli, Saman, Pasargad, BluBank, Ayandeh, Tejarat, Saderat, Sepah, Keshavarzi, Resalat, Parsian, Refah, etc.

**Key extraction fields**:
- Type: برداشت / واریز / کارت به کارت / ساتنا / پایا / خرید / کارمزد …
- Amount: normalize Rial ↔ Toman (×10 or /10 heuristics + unit words «ریال»/«تومان»).
- Card/account last 4 digits.
- Remaining balance (مانده / موجودی).
- Date/time (Persian or Gregorian).
- Unique hash = SHA-256(normalized body + sender + date window) to prevent double-counting on re-scan.

**Reference implementations (study patterns, do not copy closed code)**:
- `doxigo/muchToman` (Android SMS.kt) — extensive real-world Iranian bank sender lists and amount heuristics.
- `edrisranjbar/ir_bank_sms_parser` (Dart) — multi-bank unified Transaction model.
- Community regex collections and zenmoney/sms-formats style format files.

**Implementation tip**: Keep parsers as pure TypeScript/Java functions that take `(sender, body) → Transaction | null`. Unit-test against a corpus of anonymized SMS samples. Prefer conservative matching (under-count better than inventing transactions).

---

## 2. On-Device Offline Receipt OCR

- Use **Google ML Kit Text Recognition** (Latin + optional other scripts) via Capacitor plugins:
  - `@capacitor-mlkit/text-recognition` (Capawesome)
  - or `@capacitor-community/image-to-text`
- Optional document scanner front-end: Capawesome Document Scanner (ML Kit Document Scanner on Android) for edge detection + perspective correction → JPEG → OCR.
- Never upload images. All processing on-device.
- Post-OCR heuristic: extract largest number near “جمع” / “مبلغ” / “total” as candidate amount; user confirms.

---

## 3. Core Financial Modules & UI/UX (Dark Obsidian + Emerald + Gold)

### Group Expense Splitting (دنگ گروهی)
- Create groups, add members (local contacts or free-text).
- Log shared expenses with payer + participants + amounts.
- Compute minimum-transfer settlement graph (classic debt simplification algorithm — reduce to fewest transfers). MIT implementations exist in many expense-splitter repos; implement as pure function.

### Installments & BNPL Tracker
- Track SnappPay, DigiPay, bank loans: principal, installment amount, due dates, remaining count.
- Monthly cash-flow impact projection.
- Local reminders via WorkManager / notification.

### Analytics & Voice
- Category budgets, income/expense charts (Recharts or lightweight SVG).
- Voice: «امروز ۲۵۰ تومن خرج کافه شد», «موجودی و خرج این ماهم چقدره؟» → parse → insert or query.

All data lives in SQLCipher-encrypted SQLite. Keys in Android Keystore.

---

## 4. Open-Source References
- Iranian SMS parsers: muchToman, ir_bank_sms_parser.
- Expense splitting algorithms: search MIT “simplify debts” / “minimum cash flow” implementations.
- Encrypted SQLite finance schemas: Capawesome SQLite + SQLCipher patterns.
- ML Kit OCR: official Google docs + Capawesome Capacitor ML Kit plugins.

**Critical**: Never send bank SMS or receipt images off-device. Deduplication hash is mandatory. Rial/Toman normalization must be explicit and user-visible.
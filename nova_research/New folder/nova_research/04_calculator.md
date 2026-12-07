# 04 — NOVA Calculator Applet (iOS-inspired Liquid Glass)

**Review date:** 2026-12-07  
**Scope:** React 18 + TypeScript + Glisse + Motion, Persian RTL/LTR mathematics, safe evaluator, scientific mode, tape/history and converters.

## Executive decisions

- Build a calculator state machine and parser, not a string-to-JavaScript evaluator. Never use `eval`, `Function`, dynamic imports or `mathjs.evaluate` on raw user input.
- Use a tokenizer → Shunting-Yard parser → RPN/AST evaluator with a strict operator/function whitelist, input/token/depth limits and deterministic error states.
- Use `decimal.js` for decimal arithmetic and explicit precision/rounding policy. Scientific functions need a documented floating-point boundary and tolerance; arbitrary-precision decimal does not make trigonometric transcendental functions exact.
- Keep the numeric expression in canonical ASCII/LTR form; localize display digits and grouping separately. Never let Persian digit shaping corrupt parsing.
- Currency conversion must display rate source, timestamp, direction and stale/offline status. It is not a substitute for financial quotes.

## 1. Interaction and visual system

### Standard layout

- Main display: large result, smaller expression line, horizontally aligned right within an LTR numeric container.
- Keypad: 4 columns; circular/rounded glass buttons; clear visual separation for destructive (`AC`), arithmetic operators and equals.
- Operator selection: persistent selected state while awaiting right operand; highlight remains until expression advances/cancels.
- `0` may span two columns only if it preserves predictable thumb reach.
- History/tape sheet: newest first, expression + result + timestamp, tap to restore expression, swipe to delete only after undo affordance.

### Scientific expansion

Use a progressive disclosure sheet or second keypad panel with explicit `sin`, `cos`, `tan`, inverse trig, `ln`, `log`, `√`, `x²`, `xʸ`, `π`, `e`, factorial, parentheses, DEG/RAD toggle. Do not silently change angle mode. Display mode persistently near scientific controls.

### Gestures and accessibility

- Swipe-to-delete removes one trailing token/digit, not arbitrary visual text.
- Keyboard: digits, decimal separator, operators, Enter, Escape, Backspace; focus state visible.
- Use spring animation for key press, operator transitions, sheet presentation and result changes. Do not animate every glyph independently.
- Respect `prefers-reduced-motion`; haptics/sounds are optional and have independent toggles.
- Glass is for surfaces, not low-contrast labels. Use an opaque fallback in low-power/reduced-transparency contexts.

## 2. Safe expression engine

### Grammar

Support a narrow grammar initially:

```text
expression := sum
sum        := product (('+' | '-') product)*
product    := unary (('*' | '/' | '%') unary)*
unary      := ('+' | '-') unary | power
power      := primary ('^' unary)?
primary    := number | constant | function '(' expression ')' | '(' expression ')'
```

Define percentage semantics explicitly. A calculator's contextual percent operation (e.g. `4,800,000 - 15%`) is not identical to mathematical modulo. Implement it as a typed calculator command that transforms the AST; do not overload `%` ambiguously.

### Tokenizer and limits

- Normalize Persian/Arabic digits (`۰۱۲۳۴۵۶۷۸۹`, `٠١٢٣٤٥٦٧٨٩`) to ASCII.
- Normalize decimal separator only when locale input mode makes it unambiguous.
- Reject all letters except allowlisted function/constant names; map UI labels to internal tokens.
- Cap expression length (e.g. 256 chars), token count (e.g. 128), nesting depth (e.g. 32), exponent magnitude and function arity.
- Reject implicit function calls, property access, brackets, quotes, semicolons, identifiers, object literals and arbitrary Unicode operators.
- Handle unary minus and exponent precedence with test vectors (`-2^2`, `(-2)^2`, `2^-2`).

### Typed tokenization example

```ts
type Token =
  | { kind: 'number'; value: string }
  | { kind: 'op'; value: '+' | '-' | '*' | '/' | '^' }
  | { kind: 'left-paren' | 'right-paren' }
  | { kind: 'function'; value: 'sin' | 'cos' | 'tan' | 'sqrt' | 'ln' | 'log' }
  | { kind: 'constant'; value: 'pi' | 'e' };

const DIGIT_MAP: Record<string, string> = {
  '۰':'0','۱':'1','۲':'2','۳':'3','۴':'4','۵':'5','۶':'6','۷':'7','۸':'8','۹':'9',
  '٠':'0','١':'1','٢':'2','٣':'3','٤':'4','٥':'5','٦':'6','٧':'7','٨':'8','٩':'9',
};

function normalizeDigits(input: string): string {
  return [...input].map(ch => DIGIT_MAP[ch] ?? ch).join('');
}
```

### Shunting-Yard / RPN evaluation

Use explicit precedence and associativity; use a distinct unary-negation token (`u-`). Build an AST or RPN list, then evaluate only those known node types. Every arithmetic operator is implemented directly; no JavaScript source is generated.

```ts
const PRECEDENCE: Record<string, number> = {
  '+': 1, '-': 1, '*': 2, '/': 2, 'u+': 3, 'u-': 3, '^': 4,
};
const RIGHT_ASSOC = new Set(['^', 'u+', 'u-']);

function shouldPop(top: string, incoming: string): boolean {
  const a = PRECEDENCE[top], b = PRECEDENCE[incoming];
  return RIGHT_ASSOC.has(incoming) ? a > b : a >= b;
}

// Tokenize first, validate the entire token stream, then convert to RPN.
// Evaluator accepts Token[]/RpnInstruction[] only, never raw source text.
```

For production, implement a tested parser module rather than treating this fragment as a complete parser. Tests must cover malformed expressions, repeated operators, division by zero, overflow, NaN, infinity, unary precedence, exponentiation, function domain errors and deeply nested parentheses.

### Decimal arithmetic

`decimal.js` is a verified MIT library with TypeScript declarations and arbitrary-precision Decimal operations. Pin a reviewed version (the current inspected package metadata reports 10.6.0) and set precision/rounding explicitly:

```ts
import Decimal from 'decimal.js';

Decimal.set({ precision: 40, rounding: Decimal.ROUND_HALF_UP });
const total = new Decimal('4800000');
const discounted = total.times(new Decimal('0.85'));
// Display policy is separate: e.g. round to whole Rial/Toman for the chosen unit.
```

Do not create a `Decimal` from a binary JS float if exact decimal input matters; construct from the normalized string. Scientific functions can use a controlled floating-point implementation or a dedicated math library behind the same parser; clamp domains and clearly define precision.

## 3. Persian voice input

Voice should be a two-stage flow: speech recognition → intent parser → editable expression preview → user taps calculate. Do not execute a recognized financial amount without showing the parsed operands and unit.

Example utterance: «۱۵ درصد تخفیف روی ۴ میلیون و ۸۰۰ هزار تومن چقدر میشه؟»

Normalized intent:

```json
{
  "intent": "discount",
  "baseAmount": "4800000",
  "unit": "TOMAN",
  "discountPercent": "15"
}
```

Calculation: `4800000 × (1 − 15/100) = 4080000` toman. Display the original amount, discount, final amount and currency unit separately. Avoid conflating Rial and Toman.

Speech recognition availability is device/engine-dependent. Android's `RecognizerIntent` and `SpeechRecognizer` are platform interfaces, not guarantees that Persian offline recognition is installed. Provide manual entry fallback and report when recognition is online or unavailable. Do not assume `fa-IR` works on every OEM speech engine.

## 4. History and unit conversion

- Tape entries: `id`, normalized expression, AST version, result decimal string, display locale, precision policy, timestamp, optional conversion metadata.
- Store local history in SQLite; no cloud sync by default. User can clear/export history.
- Unit conversions: keep a versioned offline table for exact conversion constants (length, mass, temperature, data size). Distinguish exact definitions from approximate values.
- Currency: offline last-known rate is visibly stale; require a source/time for refresh. Avoid hard-coded exchange rates.
- Quick pills are suggestions; they should not rewrite the current expression until tapped.

## 5. Component architecture

```text
CalculatorApplet/
  domain/Tokenizer.ts
  domain/ShuntingYard.ts
  domain/Evaluator.ts
  domain/CalculatorState.ts
  domain/VoiceIntent.ts
  domain/units.ts
  data/HistoryRepository.ts
  ui/CalculatorDisplay.tsx
  ui/Keypad.tsx
  ui/ScientificPanel.tsx
  ui/TapeSheet.tsx
  ui/ConversionPills.tsx
```

State machine: `empty → entering-left → operator-selected → entering-right → result → error`. Keep `expressionTokens`, `displayValue`, `lastResult`, `angleMode`, and `pendingPercentContext` distinct. This avoids brittle behavior from string concatenation.

## 6. Open-source references

- https://github.com/MikeMcl/decimal.js — MIT arbitrary-precision Decimal; current inspected package version 10.6.0.
- https://github.com/Serkanbyx/basic-calculator — MIT sample calculator using a Shunting-Yard/RPN engine, gestures and history; inspect tests before adapting.
- https://github.com/olamide203/hyoka — MIT parser/evaluator built on decimal.js; useful to compare grammar/API, but review parser edge cases before depending on it.
- https://github.com/uaskh/Calculator — React + TypeScript web calculator with backend parsing and exact-decimal approach; reference architecture, not a drop-in mobile dependency.

## 7. QA checklist

- [ ] Persian/Arabic/ASCII digits and separators; bidi isolates around LTR numeric output.
- [ ] Operator highlight persistence and repeated equals semantics.
- [ ] `-2^2`, `(-2)^2`, `2^-2`, nested function calls, missing parentheses.
- [ ] Divide by zero, invalid roots/logs, overflow, precision/rounding.
- [ ] Contextual percent vs modulo; currency units not silently mixed.
- [ ] Voice intent confidence threshold and correction before calculation.
- [ ] Swipe delete, keyboard, touch target size, TalkBack and reduced motion.
- [ ] History restores the exact normalized expression and precision policy.
- [ ] Offline currency conversion clearly marked stale; exact unit constants verified.

## Sources

- Decimal.js GitHub: https://github.com/MikeMcl/decimal.js
- Shunting-Yard calculator reference: https://github.com/Serkanbyx/basic-calculator
- Hyoka parser: https://github.com/olamide203/hyoka
- Android RecognizerIntent: https://developer.android.com/reference/android/speech/RecognizerIntent
- Android TextToSpeech: https://developer.android.com/reference/android/speech/tts/TextToSpeech

**Critical warning:** Never pass calculator input to `eval`, `new Function`, a WebView JavaScript URL, or a dynamic expression engine with arbitrary identifiers enabled. A calculator parser is a security boundary.

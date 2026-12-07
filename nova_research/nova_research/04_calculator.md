# 04 — Apple iOS 26 Liquid Glass Calculator Applet
**NOVA OS** · React 18 + TypeScript + Glisse + Motion  
**Date:** 2026-12-07

---

## Exact iOS 26 Calculator Ergonomics & Visuals

### Layout
- **Standard mode**: 4×5 / 5×5 circular Liquid Glass keys (digit, operators, clear, equals).
- **Scientific expandable**: additional functions (sin/cos/tan, log, ln, x², √, π, e, parentheses, memory).
- Operator highlight persistence (last operator stays visually selected until next digit or equals).
- Tabular numerals (`font-variant-numeric: tabular-nums`) and forced `dir="ltr"` on the display and expression.
- Swipe-left-to-delete last digit (or backspace key).
- Live calculation history “tape” sheet (bottom glass drawer) showing previous expressions + results; tap to recall.
- Quick unit/currency conversion pills under the display (common Iranian units + USD/EUR/IRT rates cached offline).

### Visual System
- Circular keys with multi-layer glass (specular highlight, subtle inner shadow, press state scale via Motion).
- Dark Obsidian base; accent operators in system blue or NOVA emerald.
- Display: large tabular font, secondary expression line above result.

### Safe Expression Evaluator (Zero `eval`)
Implement pure Shunting-Yard algorithm → RPN → AST evaluation, or a small recursive-descent parser.

```ts
// High-level interface
function evaluate(expression: string): number | Error;
// Supports + - * / ^ % parentheses, unary minus, basic functions.
// Reject any identifier that is not a known constant/function.
// Never call Function() or eval().
```

### Persian Voice Integration
Example: «۱۵ درصد تخفیف روی ۴ میلیون و ۸۰۰ هزار تومن چقدر میشه؟»

- STT → normalize Persian number words → extract numbers + operator (“درصد”, “تخفیف”, “ضرب”, etc.).
- Build safe expression string → evaluate → speak result with TTS.
- Show intermediate glass card: “۴٬۸۰۰٬۰۰۰ × ۰٫۱۵ = ۷۲۰٬۰۰۰  → remaining ۳٬۰۸۰٬۰۰۰”.

### Implementation Notes
- Keep calculator state (current value, previous value, operator, history) in a pure reducer for easy testing.
- All display strings use Persian digits optionally (user setting) while internal math stays ASCII.
- History persisted encrypted in SQLite or Secure Storage if user enables.

This applet is intentionally lightweight and fully offline; it serves as the visual quality bar for other Glisse applets.
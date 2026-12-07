# 04 — Apple iOS 26 Liquid Glass Calculator Applet Blueprint

**Target Stack:** React 18/19, TypeScript, `glisse` (`^1.0.2`), `motion` (`^14.14.0`), `@capacitor/haptics` (`^6.0.3`), `decimal.js` (optional for exact financial/decimal math).

---

## 1. Exact iOS 26 Calculator Ergonomics & Liquid Glass Visuals

### 1.1 Layout & Key Geometry (Persian RTL Chrome + LTR Math)
- **Container & Readout (`dir="ltr"`):** Mathematical expressions, operator order, and digits **must** stay strictly `dir="ltr"` with `font-variant-numeric: tabular-nums` (`tabular-nums`) even while top toolbar labels, unit conversion pills, and history sheet headers use Persian RTL (`dir="rtl"`).
- **Circular Liquid Glass Keys:** Use Glisse `Button` / `Glass` with `style={{ borderRadius: '50%' }}` (never `clip-path` or `overflow: hidden`) over a subtle `data-glisse-backdrop=""` ambient Obsidian gradient:
  - **Utility Row (`AC`/`C`, `⌫`, `±`, `%`):** Neutral light-frosted `Glass` (`variant="regular"`).
  - **Digit Keys (`0–9`, `.`):** Dark Obsidian `Glass` (`interactive`, `haptics` light impact on tap).
  - **Operators (`÷`, `×`, `−`, `+`, `=`):** Warm Amber/Orange Glass tint (`tint="rgba(255, 159, 10, 0.55)"`); **`=`** uses `variant="filled"` / high-luminance amber.
  - **Operator Highlight Persistence:** When `+`, `−`, `×`, or `÷` is active before the next operand is typed, invert/intensify its Glass rim and tint (`layoutId` or spring scale `0.95 -> 1.0`) until the user enters a digit or taps `=`.
- **Expandable Scientific Mode:** Top-right Glisse `Menu` toggles **پایه (Basic)**, **مهندسی (Scientific)**, and **تبدیل واحد (Convert)**; Scientific mode smoothly animates a 5-column extra key block (`sin`, `cos`, `tan`, `ln`, `log`, `√`, `xʸ`, `π`, `e`, `(`, `)`, `!`, `RAD/DEG`) using `motion.div` `layout` springs.

### 1.2 Gestures, History Tape & Conversion Pills
1. **Swipe-to-Delete Digit Gesture:** Wrap the expression/result readout in a `motion.div` with horizontal `onPanEnd` (`Math.abs(info.offset.x) > 32 && Math.abs(info.velocity.x) > 150`) to pop the last character and trigger `Haptics.impact({ style: ImpactStyle.Light })`. Also provide an explicit `⌫` key (matching iOS 18/26).
2. **Live Calculation History (`Sheet`):** Tapping the top-start history icon opens a Glisse `Sheet` (`title="تاریخچه محاسبات"`, `snapPoints={[0.5, 0.9]}`). Tapping any past tape row reloads its result or full expression into the display; long-press copies formatted Persian/English numbers.
3. **Quick Unit & Currency Conversion Pills:** Toggle **تبدیل (Convert)** to split the readout into two synchronized `Glass` rows (`مبدا` / `مقصد`) with quick pills (`تومان ↔ ریال`, `USD ↔ تومان`, `کیلومتر ↔ مایل`, `کیلوگرم ↔ پوند`, `سانتی‌گراد ↔ فارنهایت`), using cached offline rates when offline.

---

## 2. Zero-`eval()` Safe Expression Evaluator (Shunting-Yard + RPN)

Never pass user keystrokes, clipboard pastes, or voice transcripts to `eval()` or `new Function()` (blocked by strict CSP and OWASP MASVS). Use a pure deterministic **Tokenizer + Shunting-Yard + RPN Evaluator** (`src/applets/calculator/evalMath.ts`):

```ts
export type CalcToken =
  | { type: 'num'; value: number }
  | { type: 'op'; value: '+' | '-' | '*' | '/' | '^' | 'u-' }
  | { type: 'fn'; value: 'sin' | 'cos' | 'tan' | 'sqrt' | 'ln' | 'log' | 'pct' }
  | { type: 'lparen' }
  | { type: 'rparen' };

const PREC: Record<string, number> = { '+': 1, '-': 1, '*': 2, '/': 2, 'u-': 3, '^': 4 };
const RIGHT_ASSOC = new Set(['^', 'u-']);
const CONSTS: Record<string, number> = { pi: Math.PI, 'π': Math.PI, e: Math.E };
const FUNCS = new Set(['sin', 'cos', 'tan', 'sqrt', 'ln', 'log', 'pct']);

export function tokenizeExpression(raw: string): CalcToken[] {
  // Normalize Persian/Arabic digits & display operators
  const normalized = raw
    .replace(/[۰-۹]/g, (d) => String(d.charCodeAt(0) - 0x06f0))
    .replace(/[٠-٩]/g, (d) => String(d.charCodeAt(0) - 0x0660))
    .replace(/×/g, '*')
    .replace(/÷/g, '/')
    .replace(/−/g, '-')
    .replace(/٫|،/g, '.');

  const tokens: CalcToken[] = [];
  let i = 0;

  while (i < normalized.length) {
    const ch = normalized[i]!;
    if (/\s/.test(ch)) { i++; continue; }

    if (/[0-9.]/.test(ch)) {
      let numStr = '';
      while (i < normalized.length && /[0-9.]/.test(normalized[i]!)) {
        numStr += normalized[i++];
      }
      const n = Number(numStr);
      if (!Number.isFinite(n)) throw new Error('Invalid number');
      tokens.push({ type: 'num', value: n });
      continue;
    }

    if (/[a-zA-Zπ]/.test(ch)) {
      let id = '';
      while (i < normalized.length && /[a-zA-Z0-9π]/.test(normalized[i]!)) {
        id += normalized[i++];
      }
      const lower = id.toLowerCase();
      if (lower in CONSTS) tokens.push({ type: 'num', value: CONSTS[lower]! });
      else if (FUNCS.has(lower)) tokens.push({ type: 'fn', value: lower as any });
      else throw new Error(`Unknown symbol: ${id}`);
      continue;
    }

    if (ch === '(') { tokens.push({ type: 'lparen' }); i++; continue; }
    if (ch === ')') { tokens.push({ type: 'rparen' }); i++; continue; }

    if (ch === '%') {
      tokens.push({ type: 'op', value: '/' });
      tokens.push({ type: 'num', value: 100 });
      i++;
      continue;
    }

    if ('+-*/^'.includes(ch)) {
      const prev = tokens[tokens.length - 1];
      const isUnaryMinus =
        ch === '-' && (!prev || prev.type === 'op' || prev.type === 'lparen' || prev.type === 'fn');
      tokens.push({ type: 'op', value: isUnaryMinus ? 'u-' : (ch as any) });
      i++;
      continue;
    }

    throw new Error(`Unexpected char: ${ch}`);
  }
  return tokens;
}

export function evaluateSafeMath(expr: string, degMode = true): number {
  const tokens = tokenizeExpression(expr);
  const out: CalcToken[] = [];
  const ops: CalcToken[] = [];

  for (const t of tokens) {
    if (t.type === 'num') out.push(t);
    else if (t.type === 'fn' || t.type === 'lparen') ops.push(t);
    else if (t.type === 'op') {
      while (ops.length > 0) {
        const top = ops[ops.length - 1]!;
        if (top.type === 'fn') { out.push(ops.pop()!); continue; }
        if (top.type === 'op') {
          const p1 = PREC[t.value]!;
          const p2 = PREC[top.value]!;
          if ((!RIGHT_ASSOC.has(t.value) && p1 <= p2) || (RIGHT_ASSOC.has(t.value) && p1 < p2)) {
            out.push(ops.pop()!);
            continue;
          }
        }
        break;
      }
      ops.push(t);
    } else if (t.type === 'rparen') {
      while (ops.length > 0 && ops[ops.length - 1]!.type !== 'lparen') {
        out.push(ops.pop()!);
      }
      if (ops.length === 0) throw new Error('Mismatched parentheses');
      ops.pop(); // discard '('
      if (ops.length > 0 && ops[ops.length - 1]!.type === 'fn') out.push(ops.pop()!);
    }
  }
  while (ops.length > 0) {
    const top = ops.pop()!;
    if (top.type === 'lparen') throw new Error('Mismatched parentheses');
    out.push(top);
  }

  const stack: number[] = [];
  const toRad = (x: number) => (degMode ? (x * Math.PI) / 180 : x);

  for (const t of out) {
    if (t.type === 'num') stack.push(t.value);
    else if (t.type === 'op') {
      if (t.value === 'u-') {
        const a = stack.pop();
        if (a === undefined) throw new Error('Syntax error');
        stack.push(-a);
      } else {
        const b = stack.pop(), a = stack.pop();
        if (a === undefined || b === undefined) throw new Error('Syntax error');
        if (t.value === '+') stack.push(a + b);
        else if (t.value === '-') stack.push(a - b);
        else if (t.value === '*') stack.push(a * b);
        else if (t.value === '/') {
          if (b === 0) throw new Error('تقسیم بر صفر مجاز نیست');
          stack.push(a / b);
        } else if (t.value === '^') stack.push(Math.pow(a, b));
      }
    } else if (t.type === 'fn') {
      const a = stack.pop();
      if (a === undefined) throw new Error('Syntax error');
      if (t.value === 'sin') stack.push(Math.sin(toRad(a)));
      else if (t.value === 'cos') stack.push(Math.cos(toRad(a)));
      else if (t.value === 'tan') stack.push(Math.tan(toRad(a)));
      else if (t.value === 'sqrt') {
        if (a < 0) throw new Error('خطا');
        stack.push(Math.sqrt(a));
      } else if (t.value === 'ln') stack.push(Math.log(a));
      else if (t.value === 'log') stack.push(Math.log10(a));
    }
  }

  if (stack.length !== 1 || !Number.isFinite(stack[0]!)) throw new Error('Invalid result');
  // Strip IEEE-754 noise (e.g. 0.1 + 0.2 -> 0.3)
  return Number(stack[0]!.toPrecision(12));
}
```
*(Swap `number` for `Decimal` from `decimal.js` if supporting >15-digit Toman/Rial financial precision.)*

---

## 3. Persian Voice & AI Integration

Sample utterance: **«۱۵ درصد تخفیف روی ۴ میلیون و ۸۰۰ هزار تومن چقدر میشه؟»**
1. **Persian Number-Word Normalizer (`parsePersianAmountWords`):**
   - Converts Persian spoken multipliers (`میلیارد`, `میلیون`, `هزار`, `تومان`/`تومن`, `ریال`) → `4800000`.
   - Recognizes discount/tax/split templates:
     - `X درصد تخفیف روی Y` → `Y * (1 - X / 100)` (`4800000 * (1 - 15 / 100) = 4,080,000` تومان) + shows saved amount (`۷۲۰,۰۰۰ تومان سود تخفیف`).
     - `X درصد اضافه/مالیات روی Y` → `Y * (1 + X / 100)`.
     - `Y تقسیم بر N نفر` → `Y / N`.
2. **Dynamic Island / Applet Action:** Populates the Calculator display with the parsed expression (`4800000 × (1 − 0.15)`), logs it to the Tape History, and reads/displays the formatted Persian result without ever executing untrusted strings.

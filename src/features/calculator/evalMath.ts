const PERSIAN_DIGITS = '۰۱۲۳۴۵۶۷۸۹';
const ARABIC_DIGITS = '٠١٢٣٤٥٦٧٨٩';

export function normalizeMathDigits(raw: string): string {
  let out = '';
  for (let i = 0; i < raw.length; i++) {
    const ch = raw[i];
    const pIdx = PERSIAN_DIGITS.indexOf(ch);
    if (pIdx >= 0) {
      out += String(pIdx);
    } else {
      const aIdx = ARABIC_DIGITS.indexOf(ch);
      out += aIdx >= 0 ? String(aIdx) : ch;
    }
  }
  return out
    .replace(/×/g, '*')
    .replace(/÷/g, '/')
    .replace(/−/g, '-')
    .replace(/π/g, 'pi')
    .replace(/√/g, 'sqrt');
}

type Token =
  | { type: 'num'; value: number }
  | { type: 'op'; value: string }
  | { type: 'func'; value: string }
  | { type: 'lparen' }
  | { type: 'rparen' };

const PREC: Record<string, number> = {
  '+': 1,
  '-': 1,
  '*': 2,
  '/': 2,
  '%': 2,
  '^': 3,
  'u-': 4,
};

const RIGHT_ASSOC = new Set(['^', 'u-']);
const FUNCTIONS = new Set(['sin', 'cos', 'tan', 'ln', 'log', 'sqrt']);

function tokenize(expr: string): Token[] {
  const s = normalizeMathDigits(expr).replace(/\s+/g, '');
  const tokens: Token[] = [];
  let i = 0;

  while (i < s.length) {
    const ch = s[i];

    if ((ch >= '0' && ch <= '9') || ch === '.') {
      let numStr = '';
      let dots = 0;
      while (i < s.length && ((s[i] >= '0' && s[i] <= '9') || s[i] === '.')) {
        if (s[i] === '.') dots++;
        if (dots > 1) throw new Error('Invalid number');
        numStr += s[i++];
      }
      tokens.push({ type: 'num', value: Number(numStr) });
      continue;
    }

    if (ch >= 'a' && ch <= 'z') {
      let ident = '';
      while (i < s.length && s[i] >= 'a' && s[i] <= 'z') {
        ident += s[i++];
      }
      if (ident === 'pi') {
        tokens.push({ type: 'num', value: Math.PI });
      } else if (ident === 'e') {
        tokens.push({ type: 'num', value: Math.E });
      } else if (FUNCTIONS.has(ident)) {
        tokens.push({ type: 'func', value: ident });
      } else {
        throw new Error(`Unsupported symbol: ${ident}`);
      }
      continue;
    }

    if (ch === '(') {
      tokens.push({ type: 'lparen' });
      i++;
      continue;
    }
    if (ch === ')') {
      tokens.push({ type: 'rparen' });
      i++;
      continue;
    }

    if ('+-*/^%'.includes(ch)) {
      const prev = tokens[tokens.length - 1];
      const isUnary =
        ch === '-' &&
        (!prev || prev.type === 'op' || prev.type === 'lparen' || prev.type === 'func');
      tokens.push({ type: 'op', value: isUnary ? 'u-' : ch });
      i++;
      continue;
    }

    throw new Error(`Unexpected char: ${ch}`);
  }

  return tokens;
}

export function safeEvaluateMath(expr: string, angleMode: 'DEG' | 'RAD' = 'DEG'): number {
  const tokens = tokenize(expr);
  if (tokens.length === 0) return 0;

  // Shunting-Yard -> RPN
  const output: Token[] = [];
  const ops: Token[] = [];

  for (const tok of tokens) {
    if (tok.type === 'num') {
      output.push(tok);
    } else if (tok.type === 'func') {
      ops.push(tok);
    } else if (tok.type === 'op') {
      while (ops.length > 0) {
        const top = ops[ops.length - 1];
        if (top.type === 'func') {
          output.push(ops.pop()!);
        } else if (
          top.type === 'op' &&
          (PREC[top.value] > PREC[tok.value] ||
            (PREC[top.value] === PREC[tok.value] && !RIGHT_ASSOC.has(tok.value)))
        ) {
          output.push(ops.pop()!);
        } else {
          break;
        }
      }
      ops.push(tok);
    } else if (tok.type === 'lparen') {
      ops.push(tok);
    } else if (tok.type === 'rparen') {
      while (ops.length > 0 && ops[ops.length - 1].type !== 'lparen') {
        output.push(ops.pop()!);
      }
      if (ops.length === 0) throw new Error('Mismatched parentheses');
      ops.pop(); // pop lparen
      if (ops.length > 0 && ops[ops.length - 1].type === 'func') {
        output.push(ops.pop()!);
      }
    }
  }

  while (ops.length > 0) {
    const top = ops.pop()!;
    if (top.type === 'lparen' || top.type === 'rparen') {
      throw new Error('Mismatched parentheses');
    }
    output.push(top);
  }

  // RPN Evaluation
  const stack: number[] = [];
  const toRad = (v: number) => (angleMode === 'DEG' ? (v * Math.PI) / 180 : v);

  for (const tok of output) {
    if (tok.type === 'num') {
      stack.push(tok.value);
    } else if (tok.type === 'op') {
      if (tok.value === 'u-') {
        const a = stack.pop();
        if (a === undefined) throw new Error('Invalid unary');
        stack.push(-a);
      } else {
        const b = stack.pop();
        const a = stack.pop();
        if (a === undefined || b === undefined) throw new Error('Invalid binary');
        switch (tok.value) {
          case '+': stack.push(a + b); break;
          case '-': stack.push(a - b); break;
          case '*': stack.push(a * b); break;
          case '/':
            if (b === 0) throw new Error('تقسیم بر صفر مجاز نیست');
            stack.push(a / b);
            break;
          case '%': stack.push((a * b) / 100); break;
          case '^': stack.push(Math.pow(a, b)); break;
        }
      }
    } else if (tok.type === 'func') {
      const a = stack.pop();
      if (a === undefined) throw new Error('Invalid function arg');
      switch (tok.value) {
        case 'sin': stack.push(Math.sin(toRad(a))); break;
        case 'cos': stack.push(Math.cos(toRad(a))); break;
        case 'tan': stack.push(Math.tan(toRad(a))); break;
        case 'ln': stack.push(Math.log(a)); break;
        case 'log': stack.push(Math.log10(a)); break;
        case 'sqrt':
          if (a < 0) throw new Error('ریشه عدد منفی مجاز نیست');
          stack.push(Math.sqrt(a));
          break;
      }
    }
  }

  if (stack.length !== 1 || !Number.isFinite(stack[0])) {
    throw new Error('عبارت ریاضی نامعتبر است');
  }
  return Number(stack[0].toPrecision(12));
}

export function formatMathResult(val: number): string {
  if (!Number.isFinite(val)) return 'خطا';
  if (Math.abs(val) > 1e12 || (val !== 0 && Math.abs(val) < 1e-9)) {
    return val.toExponential(6);
  }
  return String(Number(val.toPrecision(10)));
}

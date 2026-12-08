const UNITS: Record<string, number> = {
  صفر: 0,
  یک: 1,
  یکی: 1,
  یه: 1,
  دو: 2,
  سه: 3,
  چهار: 4,
  پنج: 5,
  شش: 6,
  شیش: 6,
  هفت: 7,
  هشت: 8,
  نه: 9,
  ده: 10,
  یازده: 11,
  دوازده: 12,
  سیزده: 13,
  چهارده: 14,
  پانزده: 15,
  پونزده: 15,
  شانزده: 16,
  شونزده: 16,
  هفده: 17,
  هجده: 18,
  هژده: 18,
  نوزده: 19,
};

const TENS: Record<string, number> = {
  بیست: 20,
  سی: 30,
  چهل: 40,
  پنجاه: 50,
  شصت: 60,
  هفتاد: 70,
  هشتاد: 80,
  نود: 90,
};

const HUNDREDS: Record<string, number> = {
  صد: 100,
  یکصد: 100,
  دویست: 200,
  سیصد: 300,
  چهارصد: 400,
  پانصد: 500,
  پونصد: 500,
  ششصد: 600,
  شیشصد: 600,
  هفتصد: 700,
  هشتصد: 800,
  نهصد: 900,
};

const SCALES: Record<string, number> = {
  هزار: 1000,
  میلیون: 1000000,
  میلیارد: 1000000000,
};

function isNumberToken(token: string): boolean {
  return (
    token in UNITS ||
    token in TENS ||
    token in HUNDREDS ||
    token in SCALES ||
    token === 'نیم' ||
    /^\d+(?:\.\d+)?$/.test(token)
  );
}

function parseNumberTokens(tokens: string[]): number | null {
  if (tokens.length === 0) return null;
  let total = 0;
  let current = 0;
  let lastScale = 0;
  let sawNumber = false;

  for (let idx = 0; idx < tokens.length; idx++) {
    const tok = tokens[idx];
    if (tok === 'و') continue;

    if (tok === 'نیم') {
      if (!sawNumber) {
        current += 0.5;
        sawNumber = true;
      } else {
        // e.g. "یک و نیم میلیون" or "یه میلیون و نیم"
        const nextTok = tokens[idx + 1] ?? '';
        if (nextTok in SCALES) {
          current += 0.5;
        } else if (lastScale > 0) {
          total += 0.5 * lastScale;
        } else {
          current += 0.5;
        }
      }
      continue;
    }

    if (/^\d+(?:\.\d+)?$/.test(tok)) {
      current += Number(tok);
      sawNumber = true;
    } else if (tok in UNITS) {
      current += UNITS[tok];
      sawNumber = true;
    } else if (tok in TENS) {
      current += TENS[tok];
      sawNumber = true;
    } else if (tok in HUNDREDS) {
      current += HUNDREDS[tok];
      sawNumber = true;
    } else if (tok in SCALES) {
      const scale = SCALES[tok];
      current = (current === 0 ? 1 : current) * scale;
      total += current;
      current = 0;
      lastScale = scale;
      sawNumber = true;
    } else {
      return null;
    }
  }

  // Handle Persian spoken shorthand: "۲ میلیون و ۵۰۰" (means 2,500,000 when no "هزار" is spoken after میلیون)
  if (lastScale === 1_000_000 && current > 0 && current < 1000) {
    current *= 1000;
  }

  return sawNumber ? Math.round(total + current) : null;
}

/**
 * Converts spoken Persian number phrases inside a normalized sentence to digits.
 * Example: "بیست و پنج ضربدر چهار" -> "25 ضربدر 4"
 * Preserves "و نیم" after time words so "ساعت هفت و نیم" -> "ساعت 7 و نیم".
 */
export function replacePersianWordNumbers(normalizedText: string): string {
  const words = normalizedText.split(' ');
  const out: string[] = [];
  let i = 0;

  while (i < words.length) {
    const w = words[i];
    if (!isNumberToken(w) || w === 'نیم') {
      out.push(w);
      i++;
      continue;
    }

    // Don't convert standalone "یه" unless followed by a time/count unit or number
    if (w === 'یه') {
      const next = words[i + 1] ?? '';
      if (!/^(ساعت|دقیقه|دقه|ربع|ثانیه|روز|هفته|هزار|میلیون|میلیارد|صد|و)$/.test(next) && !isNumberToken(next)) {
        out.push(w);
        i++;
        continue;
      }
    }

    const prev = out[out.length - 1] ?? '';
    const isTimeContext = prev === 'ساعت';

    const chunk: string[] = [w];
    let j = i + 1;
    while (j < words.length) {
      const tok = words[j];
      if (tok === 'نیم' && isTimeContext) break;
      if (tok === 'و' && words[j + 1] === 'نیم' && isTimeContext) break;

      if (isNumberToken(tok)) {
        chunk.push(tok);
        j++;
      } else if (tok === 'و' && j + 1 < words.length && isNumberToken(words[j + 1])) {
        chunk.push('و');
        j++;
      } else {
        break;
      }
    }

    const parsed = parseNumberTokens(chunk);
    if (parsed !== null) {
      out.push(String(parsed));
      i = j;
    } else {
      out.push(w);
      i++;
    }
  }

  return out.join(' ');
}

export interface ParsedPersianAmount {
  value: number;
  unit: 'toman' | 'rial' | 'none';
}

/**
 * Parses compound Persian monetary or numerical phrases with explicit unit handling:
 * - "چهار میلیون و هشتصد هزار تومن" -> { value: 4800000, unit: 'toman' }
 * - "۲ میلیون و ۵۰۰" -> { value: 2500000, unit: 'none' }
 * - "یک و نیم میلیون ریال" -> { value: 1500000, unit: 'rial' }
 */
export function parseCompoundPersianAmount(normalizedText: string): ParsedPersianAmount | null {
  const withDigits = replacePersianWordNumbers(
    normalizedText
      .replace(/[,٬،]/g, '')
      .replace(/[۰-۹]/g, (d) => String('۰۱۲۳۴۵۶۷۸۹'.indexOf(d)))
      .replace(/[٠-٩]/g, (d) => String('٠١٢٣٤٥٦٧٨٩'.indexOf(d)))
      .replace(/\s+/g, ' ')
      .trim()
  );

  // Also catch "<num> میلیون" / "<num> هزار" if digits were written inline with decimals like "1.5 میلیون"
  const decimalMillion = withDigits.match(/(\d+(?:\.\d+)?)\s*میلیون(?:\s*و\s*(\d+))?/);
  let value: number | null = null;
  if (decimalMillion) {
    value = Math.round(Number(decimalMillion[1]) * 1_000_000);
    if (decimalMillion[2]) {
      const tail = Number(decimalMillion[2]);
      value += tail < 1000 ? tail * 1000 : tail;
    }
  } else {
    const decimalThousand = withDigits.match(/(\d+(?:\.\d+)?)\s*هزار/);
    if (decimalThousand) {
      value = Math.round(Number(decimalThousand[1]) * 1_000);
    } else {
      const numMatch = withDigits.match(/(\d+(?:\.\d+)?)/);
      if (numMatch) {
        value = Number(numMatch[1]);
      }
    }
  }

  if (value === null || !Number.isFinite(value) || value <= 0) return null;

  const hasToman = /تومان|تومن/.test(withDigits);
  const hasRial = /ریال|ريال/.test(withDigits) && !hasToman;
  const unit: ParsedPersianAmount['unit'] = hasToman ? 'toman' : hasRial ? 'rial' : 'none';
  return { value, unit };
}

export function amountToRial(parsed: ParsedPersianAmount): number {
  if (parsed.unit === 'rial') return Math.round(parsed.value);
  // Default conversational Iranian money is Toman; infer x1000 only if spoken < 1000 without decimal
  const baseToman =
    parsed.unit === 'toman' && parsed.value < 1000
      ? parsed.value * 1000
      : parsed.value;
  return Math.round(baseToman * 10);
}

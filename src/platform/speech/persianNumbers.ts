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
};

function isNumberToken(token: string): boolean {
  return (
    token in UNITS ||
    token in TENS ||
    token in HUNDREDS ||
    token in SCALES ||
    /^\d+$/.test(token)
  );
}

function parseNumberTokens(tokens: string[]): number | null {
  if (tokens.length === 0) return null;
  let total = 0;
  let current = 0;
  let sawNumber = false;

  for (const tok of tokens) {
    if (tok === 'و') continue;
    if (/^\d+$/.test(tok)) {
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
      sawNumber = true;
    } else {
      return null;
    }
  }

  return sawNumber ? total + current : null;
}

/**
 * Converts spoken Persian number phrases inside a normalized sentence to digits.
 * Example: "بیست و پنج ضربدر چهار" -> "25 ضربدر 4"
 * Preserves "و نیم" so "ساعت هفت و نیم" -> "ساعت 7 و نیم".
 */
export function replacePersianWordNumbers(normalizedText: string): string {
  const words = normalizedText.split(' ');
  const out: string[] = [];
  let i = 0;

  while (i < words.length) {
    const w = words[i];
    if (!isNumberToken(w)) {
      out.push(w);
      i++;
      continue;
    }

    // Don't convert standalone "یه" unless followed by a time/count unit or number
    if (w === 'یه') {
      const next = words[i + 1] ?? '';
      if (!/^(ساعت|دقیقه|دقه|ربع|ثانیه|روز|هفته|هزار|میلیون|صد)$/.test(next) && !isNumberToken(next)) {
        out.push(w);
        i++;
        continue;
      }
    }

    const chunk: string[] = [w];
    let j = i + 1;
    while (j < words.length) {
      const tok = words[j];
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

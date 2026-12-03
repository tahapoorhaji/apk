const ONES = [
  'صفر',
  'یک',
  'دو',
  'سه',
  'چهار',
  'پنج',
  'شش',
  'هفت',
  'هشت',
  'نه',
];

const TEENS = [
  'ده',
  'یازده',
  'دوازده',
  'سیزده',
  'چهارده',
  'پانزده',
  'شانزده',
  'هفده',
  'هجده',
  'نوزده',
];

const TENS = [
  '',
  'ده',
  'بیست',
  'سی',
  'چهل',
  'پنجاه',
  'شصت',
  'هفتاد',
  'هشتاد',
  'نود',
];

const HUNDREDS = [
  '',
  'صد',
  'دویست',
  'سیصد',
  'چهارصد',
  'پانصد',
  'ششصد',
  'هفتصد',
  'هشتصد',
  'نهصد',
];

const SCALES = ['', 'هزار', 'میلیون', 'میلیارد', 'تریلیون'];

function toAsciiDigits(input: string): string {
  return input
    .replace(/[۰-۹]/g, (d) => String(d.charCodeAt(0) - 0x06f0))
    .replace(/[٠-٩]/g, (d) => String(d.charCodeAt(0) - 0x0660));
}

function threeDigitsToPersian(num: number): string {
  if (num === 0) return '';
  const parts: string[] = [];
  const h = Math.floor(num / 100);
  const rem = num % 100;
  if (h > 0) parts.push(HUNDREDS[h]);
  if (rem >= 10 && rem <= 19) {
    parts.push(TEENS[rem - 10]);
  } else {
    const t = Math.floor(rem / 10);
    const o = rem % 10;
    if (t > 0) parts.push(TENS[t]);
    if (o > 0) parts.push(ONES[o]);
  }
  return parts.join(' و ');
}

export function numberToPersianWords(n: number): string {
  if (!Number.isFinite(n)) return '';
  if (n < 0) return `منفی ${numberToPersianWords(Math.abs(n))}`;
  const intVal = Math.floor(n);
  if (intVal === 0) return ONES[0];

  const groups: string[] = [];
  let remaining = intVal;
  let scaleIdx = 0;

  while (remaining > 0 && scaleIdx < SCALES.length) {
    const chunk = remaining % 1000;
    if (chunk > 0) {
      const chunkWords = threeDigitsToPersian(chunk);
      const scale = SCALES[scaleIdx];
      groups.unshift(scale ? `${chunkWords} ${scale}` : chunkWords);
    }
    remaining = Math.floor(remaining / 1000);
    scaleIdx++;
  }

  return groups.join(' و ');
}

/**
 * Converts numbers, times (HH:MM), decimals, temperatures, percentages,
 * and common symbols into natural spoken Persian for TTS ONLY.
 * Never used for UI display.
 */
export function verbalizePersianForTts(raw: string): string {
  if (!raw) return '';

  let s = toAsciiDigits(raw);

  // Strip decorative symbols/emojis that confuse phonemizers
  s = s.replace(/[✅❌⚠️🔥✨🎯📞💬🔊🔦📱🤖🧠🎙️⚡🌐📦🗑️•▪]/g, ' ');

  // 1. Time patterns: HH:MM (with optional ساعت before it)
  s = s.replace(/(?:ساعت\s*)?\b(\d{1,2}):(\d{2})\b/g, (_, hStr: string, mStr: string) => {
    const h = Number.parseInt(hStr, 10);
    const m = Number.parseInt(mStr, 10);
    if (h > 23 || m > 59) return `${hStr} ${mStr}`;
    const hWord = numberToPersianWords(h);
    if (m === 0) return `ساعت ${hWord}`;
    if (m === 30) return `ساعت ${hWord} و نیم`;
    return `ساعت ${hWord} و ${numberToPersianWords(m)} دقیقه`;
  });

  // 2. Temperature & Percentage symbols
  s = s.replace(/°\s*[cC]|درجه\s*سانتی\s*گراد/g, ' درجه سانتی‌گراد ');
  s = s.replace(/°/g, ' درجه ');
  s = s.replace(/%/g, ' درصد ');
  s = s.replace(/\$/g, ' دلار ');

  // 3. Negative numbers before digits
  s = s.replace(/(^|\s)-(\d+(?:[.,/]\d+)?)/g, '$1منفی $2');

  // 4. Decimals (e.g. 23.5 or 23/5)
  s = s.replace(/\b(\d+)[.,](\d+)\b/g, (_, intPart: string, fracPart: string) => {
    const intNum = Number.parseInt(intPart, 10);
    if (fracPart === '5') {
      return `${numberToPersianWords(intNum)} و نیم`;
    }
    const fracNum = Number.parseInt(fracPart, 10);
    return `${numberToPersianWords(intNum)} ممیز ${numberToPersianWords(fracNum)}`;
  });

  // 5. Formatted numbers with commas (e.g. 125,000) -> strip commas then verbalize
  s = s.replace(/\b\d{1,3}(?:,\d{3})+\b/g, (match) => {
    const num = Number.parseInt(match.replace(/,/g, ''), 10);
    return Number.isFinite(num) ? numberToPersianWords(num) : match;
  });

  // 6. Math operators when spaced
  s = s
    .replace(/\s\+\s/g, ' به علاوه ')
    .replace(/\s[×*]\s/g, ' ضربدر ')
    .replace(/\s=\s/g, ' مساوی است با ');

  // 7. Standalone integers
  s = s.replace(/\b\d+\b/g, (match) => {
    if (match.length >= 10) {
      // Phone numbers: read digit by digit
      return match
        .split('')
        .map((d) => ONES[Number.parseInt(d, 10)] ?? d)
        .join(' ');
    }
    const num = Number.parseInt(match, 10);
    return Number.isFinite(num) ? numberToPersianWords(num) : match;
  });

  return s.replace(/\s+/g, ' ').trim();
}

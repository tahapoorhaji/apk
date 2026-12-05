const ARABIC_TO_PERSIAN: Record<string, string> = {
  '\u064A': '\u06CC', // ي -> ی
  '\u0649': '\u06CC', // ى -> ی
  '\u0643': '\u06A9', // ك -> ک
  '\u0629': '\u0647', // ة -> ه
  '\u0623': '\u0627', // أ -> ا
  '\u0625': '\u0627', // إ -> ا
  '\u0622': '\u0627', // آ -> ا
  '\u0624': '\u0648', // ؤ -> و
  '\u0626': '\u06CC', // ئ -> ی
  '\u06C0': '\u0647', // ۀ -> ه
};

const PERSIAN_DIGITS = '۰۱۲۳۴۵۶۷۸۹';
const ARABIC_DIGITS = '٠١٢٣٤٥٦٧٨٩';

const COLLOQUIAL_REPLACEMENTS: Array<[RegExp, string]> = [
  [/\bچطوری\b/g, 'چطور'],
  [/\bچطوره\b/g, 'چطور است'],
  [/\bچیه\b/g, 'چیست'],
  [/\bکیه\b/g, 'کیست'],
  [/\bچیکار کرد\b/g, 'چه کار کرد'],
  [/\bچکار کرد\b/g, 'چه کار کرد'],
  [/\bمیخوام\b/g, 'می خواهم'],
  [/\bمی‌خوام\b/g, 'می خواهم'],
  [/\bبگو\b/g, 'بگو'],
  [/\bبهم\b/g, 'به من'],
  [/\bرو\b/g, 'را'],
  [/\bواسه\b/g, 'برای'],
  [/\bدیگه\b/g, 'دیگر'],
  [/\bالان\b/g, 'الان'],
];

export function normalizePersianText(input: string): string {
  if (!input) return '';
  let out = input.trim();

  // Strip Arabic/Persian diacritics and tatweel
  out = out.replace(/[\u064B-\u065F\u0670\u0640]/g, '');

  // Replace ZWNJ with space for consistent tokenization
  out = out.replace(/\u200C/g, ' ');

  // Normalize Arabic characters to Persian equivalents
  let mapped = '';
  for (let i = 0; i < out.length; i++) {
    const ch = out[i];
    if (ARABIC_TO_PERSIAN[ch]) {
      mapped += ARABIC_TO_PERSIAN[ch];
    } else {
      const pIdx = PERSIAN_DIGITS.indexOf(ch);
      if (pIdx >= 0) {
        mapped += String(pIdx);
      } else {
        const aIdx = ARABIC_DIGITS.indexOf(ch);
        mapped += aIdx >= 0 ? String(aIdx) : ch;
      }
    }
  }

  out = mapped
    .toLowerCase()
    .replace(/[^\p{L}\p{N}\s]/gu, ' ')
    .replace(/\s+/g, ' ')
    .trim();

  for (const [pattern, repl] of COLLOQUIAL_REPLACEMENTS) {
    out = out.replace(pattern, repl);
  }

  return out.replace(/\s+/g, ' ').trim();
}

export function tokenizePersian(input: string): string[] {
  const norm = normalizePersianText(input);
  if (!norm) return [];
  return norm.split(' ').filter(Boolean);
}

export function charNgrams(input: string, minN = 2, maxN = 5): string[] {
  const norm = normalizePersianText(input);
  if (!norm) return [];
  const padded = ` ${norm} `;
  const grams: string[] = [];
  for (let n = minN; n <= maxN; n++) {
    if (padded.length < n) continue;
    for (let i = 0; i <= padded.length - n; i++) {
      const g = padded.slice(i, i + n);
      if (g.trim().length > 0) grams.push(g);
    }
  }
  return grams;
}

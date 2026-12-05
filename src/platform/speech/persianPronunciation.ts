import { verbalizePersianForTts } from './persianVerbalizer';
import { vowelizePersianForTts } from './persianDiacritics';

/**
 * Decoupled Persian Pronunciation Frontend interface for TTS.
 * Allows swapping or augmenting with a native ONNX G2P model later
 * without changing Piper or UI code.
 */
export interface PersianPronunciationFrontend {
  prepareForTts(rawText: string): string;
}

/**
 * Layer 1: Unicode normalization that preserves ZWNJ (\u200C), explicit short vowels,
 * and sentence punctuation while unifying Arabic variants and stripping Tatweel.
 */
function normalizeForTtsPreservingProsody(raw: string): string {
  if (!raw) return '';
  return raw
    .replace(/\u0640/g, '') // Strip Tatweel
    .replace(/ي/g, 'ی')
    .replace(/ك/g, 'ک')
    .replace(/ة/g, 'ه')
    .replace(/[أإ]/g, 'ا')
    .replace(/\s+/g, ' ')
    .trim();
}

/**
 * Layer 3a: Contextual homograph disambiguation & explicit Ezafe markers
 * on verified noun-modifier phrases (inspired by Negara v7.1 & HomoRich-G2P-Persian).
 * Unknown words and proper nouns are left untouched so Piper's phonemizer never chokes.
 */
const CONTEXTUAL_RULES: Array<[RegExp, string]> = [
  // Contextual homographs
  [/\bشیر\s+آب\b/g, 'شیرِ آب'],
  [/\bشیر\s+(?:جنگل|درنده)\b/g, 'شیرِ'],
  [/\bدور\s+(?:بزن|زدن|میدان|شهر)\b/g, 'دورِ'],
  [/\bدر\s+مورد\b/g, 'دَر مورِدِ'],
  [/\bبه\s+عنوان\b/g, 'بِه عُنوانِ'],
  [/\bدر\s+حال\b/g, 'دَر حالِ'],
  [/\bآماده\s+به\s+کار\b/g, 'آمادِه بِه کار'],

  // High-frequency OS/Assistant Ezafe phrases
  [/\bساعت\s+(?=\S)/g, 'ساعَتِ '],
  [/\bوضعیت\s+(?=\S)/g, 'وَضعییَتِ '],
  [/\bقیمت\s+(?=\S)/g, 'قِیمَتِ '],
  [/\bپیام\s+(?=\S)/g, 'پَیامِ '],
  [/\bمخاطب\s+(?=\S)/g, 'مُخاطَبِ '],
  [/\bتنظیمات\s+(?=\S)/g, 'تَنظیماتِ '],
  [/\bصدای\s+(?=\S)/g, 'صِدایِ '],
  [/\bنور\s+(?=\S)/g, 'نورِ '],
  [/\bبرنامه\s+(?=\S)/g, 'بَرنامِهٔ '],
  [/\bماموریت\s+(?=\S)/g, 'مامورییَتِ '],
];

const EXACT_LEXICAL_REPAIRS: Record<string, string> = {
  سرد: 'سَرد',
  گرم: 'گَرم',
  تماس: 'تَماس',
  رسیدم: 'رِسیدَم',
  سلام: 'سَلام',
  ممنون: 'مَمنون',
  خوش: 'خُوش',
  بسیار: 'بِسیار',
  لطفا: 'لُطفاً',
  لطفاً: 'لُطفاً',
};

function applyContextualAndLexicalRepairs(text: string): string {
  let out = text;
  for (const [pattern, replacement] of CONTEXTUAL_RULES) {
    out = out.replace(pattern, replacement);
  }
  out = out.replace(/[\u0600-\u06FF\u200C]+/g, (word) => EXACT_LEXICAL_REPAIRS[word] ?? word);
  return out;
}

export const defaultPersianPronunciationFrontend: PersianPronunciationFrontend = {
  prepareForTts(rawText: string): string {
    if (!rawText) return '';
    const normalized = normalizeForTtsPreservingProsody(rawText);
    const verbalized = verbalizePersianForTts(normalized);
    const disambiguated = applyContextualAndLexicalRepairs(verbalized);
    return vowelizePersianForTts(disambiguated);
  },
};

export function preparePersianForPiperTts(rawText: string): string {
  return defaultPersianPronunciationFrontend.prepareForTts(rawText);
}

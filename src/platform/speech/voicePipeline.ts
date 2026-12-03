import type { LastActionContext } from '../../app/store';
import type { AssistantIntent } from './voiceAssistant';

const PERSIAN_DIGITS = '۰۱۲۳۴۵۶۷۸۹';
const ARABIC_DIGITS = '٠١٢٣٤٥٦٧٨٩';

/**
 * Canonicalizes Persian/Arabic text so both online Web Speech and offline Vosk STT
 * produce identical normalized input for the NLU engine.
 */
export function canonicalizePersianText(raw: string): string {
  if (!raw) return '';

  let s = raw
    // Remove BiDi / invisible formatting characters
    .replace(/[\u200B\u200D-\u200F\u202A-\u202E\uFEFF]/g, '')
    // Convert ZWNJ to space so word boundaries are uniform
    .replace(/\u200C/g, ' ')
    // Strip Arabic/Persian diacritics
    .replace(/[\u064B-\u065F\u0670]/g, '')
    // Unify Arabic/Persian letters
    .replace(/ي/g, 'ی')
    .replace(/ى/g, 'ی')
    .replace(/ئ/g, 'ی')
    .replace(/ك/g, 'ک')
    .replace(/أ|إ/g, 'ا')
    .replace(/ة/g, 'ه')
    .replace(/ؤ/g, 'و');

  // Unify Persian & Arabic-Indic digits to ASCII
  for (let i = 0; i < 10; i++) {
    s = s.replace(new RegExp(PERSIAN_DIGITS[i], 'g'), String(i));
    s = s.replace(new RegExp(ARABIC_DIGITS[i], 'g'), String(i));
  }

  // Normalize punctuation & whitespace
  s = s
    .replace(/[،؛؟!.,]+/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();

  // Split merged colloquial Persian tokens
  const mergedReplacements: Array<[RegExp, string]> = [
    [/\bصدارو\b/g, 'صدا رو'],
    [/\bصداش\b/g, 'صدا اش'],
    [/\bنوررو\b/g, 'نور رو'],
    [/\bنورو\b/g, 'نور رو'],
    [/\bچراغوه\b/g, 'چراغ قوه'],
    [/\bچراغقوه\b/g, 'چراغ قوه'],
    [/\bچراغ قووه\b/g, 'چراغ قوه'],
    [/\bبلوتوثو\b/g, 'بلوتوث رو'],
    [/\bبلوتوسو\b/g, 'بلوتوث رو'],
    [/\bوایفایو\b/g, 'وای فای رو'],
    [/\bوای فایو\b/g, 'وای فای رو'],
    [/\bبهم\b/g, 'به من'],
    [/\bبهش\b/g, 'به اش'],
    [/\bخاموشش\b/g, 'خاموش اش'],
    [/\bروشنش\b/g, 'روشن اش'],
    [/\bببندش\b/g, 'ببند اش'],
    [/\bبازش\b/g, 'باز اش'],
    [/\bزیادش\b/g, 'زیاد اش'],
    [/\bکمش\b/g, 'کم اش'],
    [/\bبیشترش\b/g, 'بیشتر اش'],
    [/\bکمترش\b/g, 'کمتر اش'],
    [/\bبلندترش\b/g, 'بلندتر اش'],
    [/\bقطعش\b/g, 'قطع اش'],
    [/\bپخشش\b/g, 'پخش اش'],
  ];

  for (const [pattern, replacement] of mergedReplacements) {
    s = s.replace(pattern, replacement);
  }

  return s.replace(/\s+/g, ' ').trim();
}

/**
 * Repairs common offline Vosk / ASR phonetic misrecognitions before NLU.
 */
export function asrPhoneticRepair(canonical: string): string {
  if (!canonical) return '';
  let s = canonical;

  const phoneticMap: Array<[RegExp, string]> = [
    [/\bچرغ قوه\b/g, 'چراغ قوه'],
    [/\bچراغ قوه ای\b/g, 'چراغ قوه'],
    [/\bفلاش\b/g, 'چراغ قوه'],
    [/\bفلش لایت\b/g, 'چراغ قوه'],
    [/\bبلوتوس\b/g, 'بلوتوث'],
    [/\bبلوتوز\b/g, 'بلوتوث'],
    [/\bوای فا\b/g, 'وای فای'],
    [/\bوایفای\b/g, 'وای فای'],
    [/\bواتس اپ\b/g, 'واتساپ'],
    [/\bتل گرام\b/g, 'تلگرام'],
    [/\bاسنب\b/g, 'اسنپ'],
    [/\bتوروب\b/g, 'ترب'],
    [/\bدیجی کالا\b/g, 'دیجیکالا'],
    [/\bچت جی پی تی\b/g, 'chatgpt'],
    [/\bچت جی بی تی\b/g, 'chatgpt'],
    [/\bدولینگو\b/g, 'duolingo'],
    [/\bدوولینگو\b/g, 'duolingo'],
    [/\bگوگل مپ\b/g, 'گوگل مپس'],
    [/\bنقشه گوگل\b/g, 'گوگل مپس'],
  ];

  for (const [pattern, replacement] of phoneticMap) {
    s = s.replace(pattern, replacement);
  }

  return s.replace(/\s+/g, ' ').trim();
}

export function prepareTextForNlu(raw: string): string {
  return asrPhoneticRepair(canonicalizePersianText(raw));
}

/**
 * Resolves short-term contextual follow-ups (2-minute TTL) such as:
 * "خاموشش کن", "بیشترش کن", "بهش پیام بده رسیدم", "بعدی".
 */
export function resolveContextualFollowUp(
  rawText: string,
  ctx: LastActionContext | null
): AssistantIntent | null {
  if (!ctx) return null;
  const text = prepareTextForNlu(rawText).toLowerCase();
  if (!text) return null;

  const isTurnOff = /^(خاموش( اش)? کن|خاموش|ببند( اش)?|قطع( اش)? کن|غیرفعال( اش)? کن)$/.test(text);
  const isTurnOn = /^(روشن( اش)? کن|روشن|باز( اش)? کن|پخش( اش)? کن|فعال( اش)? کن)$/.test(text);
  const isIncrease = /^(بیشتر( اش)? کن|زیاد( اش)? کن|بالا(تر)? ببر|بلندتر( اش)? کن|افزایش بده)$/.test(text);
  const isDecrease = /^(کمتر( اش)? کن|کم( اش)? کن|پایین(تر)? بیار|اروم تر( اش)? کن|کاهش بده)$/.test(text);

  if (isTurnOff) {
    if (ctx.domain === 'FLASHLIGHT') return { type: 'TOGGLE_FLASHLIGHT', enabled: false };
    if (ctx.domain === 'BLUETOOTH') return { type: 'TOGGLE_CONNECTIVITY', target: 'bluetooth', enabled: false };
    if (ctx.domain === 'WIFI') return { type: 'TOGGLE_CONNECTIVITY', target: 'wifi', enabled: false };
    if (ctx.domain === 'MEDIA') return { type: 'MEDIA_CONTROL', action: 'pause' };
  }

  if (isTurnOn) {
    if (ctx.domain === 'FLASHLIGHT') return { type: 'TOGGLE_FLASHLIGHT', enabled: true };
    if (ctx.domain === 'BLUETOOTH') return { type: 'TOGGLE_CONNECTIVITY', target: 'bluetooth', enabled: true };
    if (ctx.domain === 'WIFI') return { type: 'TOGGLE_CONNECTIVITY', target: 'wifi', enabled: true };
    if (ctx.domain === 'MEDIA') return { type: 'MEDIA_CONTROL', action: 'play' };
  }

  if (isIncrease) {
    if (ctx.domain === 'VOLUME') return { type: 'VOLUME_CONTROL', action: 'up' };
    if (ctx.domain === 'BRIGHTNESS') return { type: 'BRIGHTNESS_CONTROL', action: 'up' };
  }

  if (isDecrease) {
    if (ctx.domain === 'VOLUME') return { type: 'VOLUME_CONTROL', action: 'down' };
    if (ctx.domain === 'BRIGHTNESS') return { type: 'BRIGHTNESS_CONTROL', action: 'down' };
  }

  if (ctx.domain === 'MEDIA') {
    if (/^(بعدی|برو بعدی|اهنگ بعدی|ترک بعدی)$/.test(text)) {
      return { type: 'MEDIA_CONTROL', action: 'next' };
    }
    if (/^(قبلی|برگرد قبلی|اهنگ قبلی)$/.test(text)) {
      return { type: 'MEDIA_CONTROL', action: 'previous' };
    }
  }

  if (ctx.domain === 'CONTACT' && ctx.targetName) {
    if (/^(به اش زنگ بزن|زنگ بزن به اش|تماس بگیر باهاش|بهش زنگ بزن)$/.test(text)) {
      return { type: 'CALL_CONTACT', name: ctx.targetName };
    }
    const smsFollow = text.match(/^(?:به اش|بهش)\s+(?:پیام|اس ام اس)\s+(?:بده|بفرست)\s+(.+)$/);
    if (smsFollow && smsFollow[1]?.trim()) {
      return {
        type: 'SEND_SMS',
        recipient: ctx.targetName,
        body: smsFollow[1].trim(),
      };
    }
  }

  return null;
}

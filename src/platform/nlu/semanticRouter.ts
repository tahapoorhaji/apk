import { charNgrams, normalizePersianText, tokenizePersian } from './persianNormalizer';
import {
  getHabitPriorBoost,
  getLearnedExamples,
  type LearnableIntentId,
} from './personalLearning';

export interface SemanticIntentMatch {
  intent: LearnableIntentId;
  labelFa: string;
  confidence: number;
  margin: number;
  ambiguous: boolean;
  alternatives: Array<{ intent: LearnableIntentId; labelFa: string; confidence: number }>;
}

interface IntentPrototype {
  intent: LearnableIntentId;
  labelFa: string;
  phrases: string[];
}

const INTENT_PROTOTYPES: IntentPrototype[] = [
  {
    intent: 'knowledge',
    labelFa: 'جستجو و دانشنامه',
    phrases: [
      'ابوعلی سینا کی بود',
      'ابوعلی سینا کیست',
      'اینشتین کی بود',
      'حافظ کی بود',
      'سعدی که بود',
      'کورش کبیر کی بود',
      'چیه',
      'چیست',
      'کی بود',
      'کیست',
      'چیکار کرد',
      'چه کار کرد',
      'توضیح بده',
      'معنی چیست',
      'تاریخچه',
      'خلاصه بگو درباره',
      'در مورد چی هست',
      'مخترع برق کی بود',
      'پایتخت فرانسه کجاست',
      'فوتوسنتز چیست',
      'سیاهچاله چیه',
      'هوش مصنوعی چطور کار میکنه',
      'زندگینامه',
      'اطلاعات بده درباره',
    ],
  },
  {
    intent: 'call',
    labelFa: 'تماس تلفنی',
    phrases: [
      'زنگ بزن به',
      'تماس بگیر با',
      'تلفن کن به',
      'شماره بگیر',
      'به متین زنگ بزن',
      'تماس با مامان',
    ],
  },
  {
    intent: 'sms',
    labelFa: 'ارسال پیامک',
    phrases: [
      'پیامک بفرست به',
      'اس ام اس بده به',
      'پیام بده به',
      'اس بده به',
      'متن بفرست برای',
    ],
  },
  {
    intent: 'app_message',
    labelFa: 'پیام در پیام‌رسان',
    phrases: [
      'در تلگرام پیام بده',
      'توی واتساپ بفرست',
      'در ایتا پیام بفرست',
      'در بله پیام بده',
      'به تلگرام بفرست',
    ],
  },
  {
    intent: 'task_create',
    labelFa: 'ثبت کار جدید',
    phrases: [
      'یادآوری بذار',
      'تسک اضافه کن',
      'کار جدید ثبت کن',
      'یادم بنداز که',
      'برنامه ریزی کن برای',
      'توی لیست کارها بنویس',
    ],
  },
  {
    intent: 'task_complete',
    labelFa: 'تکمیل کار',
    phrases: [
      'تیک بزن تسک را',
      'انجام شد کار',
      'تمام شد تسک',
      'کار را ببند',
    ],
  },
  {
    intent: 'open_app',
    labelFa: 'باز کردن برنامه',
    phrases: [
      'باز کن برنامه',
      'تلگرام را باز کن',
      'اینستاگرام را اجرا کن',
      'برو توی برنامه',
    ],
  },
  {
    intent: 'alarm',
    labelFa: 'تنظیم آلارم',
    phrases: [
      'آلارم بذار برای',
      'ساعت بیدارباش بذار',
      'زنگ هشدار تنظیم کن',
      'بیدارم کن ساعت',
    ],
  },
  {
    intent: 'timer',
    labelFa: 'تنظیم تایمر',
    phrases: [
      'تایمر بذار',
      'زمان سنج تنظیم کن',
      'کرنومتر بذار برای',
    ],
  },
  {
    intent: 'flashlight',
    labelFa: 'چراغ قوه',
    phrases: [
      'چراغ قوه را روشن کن',
      'فلش را خاموش کن',
      'نور گوشی را روشن کن',
    ],
  },
  {
    intent: 'wifi',
    labelFa: 'تنظیم وای‌فای',
    phrases: [
      'وای فای را روشن کن',
      'وای فای را خاموش کن',
      'اینترنت بی سیم',
    ],
  },
  {
    intent: 'bluetooth',
    labelFa: 'تنظیم بلوتوث',
    phrases: [
      'بلوتوث را روشن کن',
      'بلوتوث را خاموش کن',
    ],
  },
  {
    intent: 'volume',
    labelFa: 'تنظیم صدا',
    phrases: [
      'صدا را کم کن',
      'صدا را زیاد کن',
      'گوشی را سایلنت کن',
      'صدا را قطع کن',
    ],
  },
  {
    intent: 'brightness',
    labelFa: 'تنظیم نور صفحه',
    phrases: [
      'نور صفحه را کم کن',
      'روشنایی را زیاد کن',
    ],
  },
  {
    intent: 'battery',
    labelFa: 'وضعیت باتری',
    phrases: [
      'شارژ گوشی چقدره',
      'باتری چند درصد است',
    ],
  },
  {
    intent: 'weather',
    labelFa: 'آب و هوا',
    phrases: [
      'هوا چطوره',
      'دمای هوا چند درجه است',
      'آب و هوای امروز',
    ],
  },
  {
    intent: 'time',
    labelFa: 'ساعت و تاریخ',
    phrases: [
      'ساعت چنده',
      'امروز چندمه',
      'تاریخ امروز چیه',
    ],
  },
  {
    intent: 'sos',
    labelFa: 'وضعیت اضطراری',
    phrases: [
      'کمک اضطراری',
      'حالت اس او اس',
      'تماس اضطراری بگیر',
    ],
  },
  {
    intent: 'finance',
    labelFa: 'مالی و دخل‌وخرج',
    phrases: [
      'خرج کردم هزینه ثبت کن',
      'درآمد و حقوق واریز شد',
      'موجودی حسابم چقدره',
      'اقساط و سررسید این ماه',
      'پیامک بانکی هامو بررسی کن',
      'دنگ گروه رو حساب کن',
    ],
  },
  {
    intent: 'calculator',
    labelFa: 'ماشین‌حساب و تبدیل',
    phrases: [
      'تخفیف بگیر حساب کن',
      'دلار به تومان چند میشه',
      'ماشین حساب رو باز کن',
      'تبدیل واحد انجام بده',
    ],
  },
  {
    intent: 'calendar',
    labelFa: 'تقویم و برنامه‌ریزی',
    phrases: [
      'کارهای عقب افتاده رو جابجا کن',
      'جلسه بذار از ساعت ده تا دوازده',
      'برنامه امروز تو تقویم چیه',
      'زمان بندی جدید بساز',
    ],
  },
  {
    intent: 'read_sms',
    labelFa: 'خواندن پیامک و کد تایید',
    phrases: [
      'پیامک جدید چی اومده',
      'پیامک های نخوانده رو بخون',
      'آخرین کد تایید چنده',
      'کد پویا رو کپی کن',
    ],
  },
];

type Vector = Map<string, number>;

function buildFeatureVector(text: string): Vector {
  const vec: Vector = new Map();
  const words = tokenizePersian(text);
  for (const w of words) {
    vec.set(`w:${w}`, (vec.get(`w:${w}`) ?? 0) + 1.8);
  }
  const grams = charNgrams(text, 2, 5);
  for (const g of grams) {
    vec.set(`c:${g}`, (vec.get(`c:${g}`) ?? 0) + 0.55);
  }
  return vec;
}

function cosineSimilarity(a: Vector, b: Vector): number {
  let dot = 0;
  let normA = 0;
  let normB = 0;
  for (const [k, v] of a) {
    normA += v * v;
    const bv = b.get(k);
    if (bv !== undefined) dot += v * bv;
  }
  for (const v of b.values()) {
    normB += v * v;
  }
  if (normA === 0 || normB === 0) return 0;
  return dot / (Math.sqrt(normA) * Math.sqrt(normB));
}

interface CompiledPrototype {
  intent: LearnableIntentId;
  labelFa: string;
  vectors: Vector[];
}

const COMPILED_PROTOTYPES: CompiledPrototype[] = INTENT_PROTOTYPES.map((p) => ({
  intent: p.intent,
  labelFa: p.labelFa,
  vectors: p.phrases.map((phrase) => buildFeatureVector(phrase)),
}));

const INTENT_LABELS: Record<LearnableIntentId, string> = Object.fromEntries(
  INTENT_PROTOTYPES.map((p) => [p.intent, p.labelFa])
) as Record<LearnableIntentId, string>;
INTENT_LABELS.navigate = 'رفتن به صفحه';

export function classifySemanticIntent(rawInput: string): SemanticIntentMatch | null {
  const norm = normalizePersianText(rawInput);
  if (!norm) return null;

  const inputVec = buildFeatureVector(norm);
  const learnedExamples = getLearnedExamples();

  const scores = new Map<LearnableIntentId, number>();

  for (const proto of COMPILED_PROTOTYPES) {
    let best = 0;
    for (const pv of proto.vectors) {
      const sim = cosineSimilarity(inputVec, pv);
      if (sim > best) best = sim;
    }
    const prior = getHabitPriorBoost(proto.intent);
    scores.set(proto.intent, Math.min(1, best + prior));
  }

  // Personal learning boost from user's own confirmed examples
  for (const ex of learnedExamples) {
    const sim = cosineSimilarity(inputVec, buildFeatureVector(ex.normalized));
    if (sim > 0.35) {
      const boosted = Math.min(1, sim * 1.15);
      const prev = scores.get(ex.intent) ?? 0;
      if (boosted > prev) scores.set(ex.intent, boosted);
    }
  }

  const ranked = Array.from(scores.entries())
    .map(([intent, confidence]) => ({
      intent,
      labelFa: INTENT_LABELS[intent] || intent,
      confidence,
    }))
    .sort((a, b) => b.confidence - a.confidence);

  if (ranked.length === 0) return null;
  const top = ranked[0];
  const second = ranked[1] ?? { intent: top.intent, labelFa: top.labelFa, confidence: 0 };
  const margin = top.confidence - second.confidence;
  const ambiguous = top.confidence < 0.42 || margin < 0.08;

  return {
    intent: top.intent,
    labelFa: top.labelFa,
    confidence: top.confidence,
    margin,
    ambiguous,
    alternatives: ranked.slice(0, 2),
  };
}

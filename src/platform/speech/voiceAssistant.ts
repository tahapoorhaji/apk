import type { Task, TaskPriority } from '../../domain/entities/Task';
import type { NovaPage } from '../../app/store';
import { novaNative, type SocialAppType, type SystemPanelType } from '../android/novaNative';
import { replacePersianWordNumbers } from './persianNumbers';

export type AssistantIntent =
  | { type: 'CHITCHAT'; reply: string }
  | { type: 'CAPABILITIES' }
  | { type: 'COMPLETE_TASK_FUZZY'; query: string }
  | { type: 'DELETE_TASK_FUZZY'; query: string }
  | { type: 'BLOCK_TASK_FUZZY'; query: string; reason: string }
  | { type: 'CREATE_TASK'; title: string; priority: TaskPriority; scheduledAt: string | null; ambiguousTime?: boolean }
  | { type: 'CREATE_PROJECT'; title: string }
  | { type: 'READ_TODAY' }
  | { type: 'READ_STATS' }
  | { type: 'NAVIGATE'; page: NovaPage }
  | { type: 'START_TIMER'; minutes: number; native?: boolean; seconds?: number }
  | { type: 'SET_ALARM'; hour: number; minute: number; message: string }
  | { type: 'TOGGLE_FLASHLIGHT'; enabled?: boolean }
  | { type: 'SYSTEM_PANEL'; panel: SystemPanelType; label: string }
  | { type: 'CALL_CONTACT'; name: string }
  | { type: 'SEND_SMS'; recipient: string; body: string }
  | { type: 'SEND_APP_MESSAGE'; app: SocialAppType; recipient: string; body: string }
  | { type: 'OPEN_APP'; appName: string; url: string }
  | { type: 'OPEN_WEBSITE'; siteName: string; url: string }
  | { type: 'WEB_SEARCH'; engine: 'google' | 'youtube'; query: string }
  | { type: 'KNOWLEDGE_QUERY'; query: string }
  | { type: 'SYSTEM_ACTION'; actionName: string }
  | { type: 'TIME_DATE' }
  | { type: 'CALCULATE'; expression: string; result: number }
  | { type: 'EXPORT_BACKUP' }
  | { type: 'WEATHER' }
  | { type: 'FALLBACK'; raw: string };

interface SpeechRecognitionEventLike {
  results: {
    length: number;
    [index: number]: {
      isFinal: boolean;
      [index: number]: { transcript: string };
    };
  };
}

interface SpeechRecognitionLike {
  lang: string;
  continuous: boolean;
  interimResults: boolean;
  onresult: ((e: SpeechRecognitionEventLike) => void) | null;
  onerror: ((e: { error: string }) => void) | null;
  onend: (() => void) | null;
  start: () => void;
  stop: () => void;
}

const APP_SCHEMES: Record<string, { label: string; url: string }> = {
  تلگرام: { label: 'تلگرام', url: 'tg://' },
  واتساپ: { label: 'واتساپ', url: 'whatsapp://' },
  اینستاگرام: { label: 'اینستاگرام', url: 'instagram://' },
  اینستا: { label: 'اینستاگرام', url: 'instagram://' },
  اسپاتیفای: { label: 'اسپاتیفای', url: 'spotify://' },
  یوتیوب: { label: 'یوتیوب', url: 'https://youtube.com' },
  نقشه: { label: 'گوگل مپس', url: 'geo:0,0' },
  مپ: { label: 'گوگل مپس', url: 'geo:0,0' },
  جیمیل: { label: 'جیمیل', url: 'mailto:' },
  پیامک: { label: 'پیامک‌ها', url: 'sms:' },
  تلفن: { label: 'تلفن', url: 'tel:' },
};

const KNOWN_SITES: Record<string, string> = {
  گوگل: 'https://google.com',
  یوتیوب: 'https://youtube.com',
  دیجیکالا: 'https://digikala.com',
  گیتهاب: 'https://github.com',
  آپارات: 'https://aparat.com',
  ویکیپدیا: 'https://fa.wikipedia.org',
  ترب: 'https://torob.com',
  دیوار: 'https://divar.ir',
  اسنپ: 'https://snapp.ir',
};

export function normalizePersian(input: string): string {
  return input
    .replace(/[\u064B-\u065F\u0670]/g, '')
    .replace(/ي/g, 'ی')
    .replace(/ك/g, 'ک')
    .replace(/أ|إ|آ/g, 'ا')
    .replace(/ة/g, 'ه')
    .replace(/[۰-۹]/g, (d) => String('۰۱۲۳۴۵۶۷۸۹'.indexOf(d)))
    .replace(/[٠-٩]/g, (d) => String('٠١٢٣٤٥٦٧٨٩'.indexOf(d)))
    .replace(/[\u200c]+/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
    .toLowerCase();
}

function getBigrams(str: string): Set<string> {
  const s = str.replace(/\s+/g, '');
  const set = new Set<string>();
  for (let i = 0; i < s.length - 1; i++) {
    set.add(s.slice(i, i + 2));
  }
  return set;
}

function diceSimilarity(a: string, b: string): number {
  if (!a || !b) return 0;
  if (a === b) return 1;
  const bgA = getBigrams(a);
  const bgB = getBigrams(b);
  if (bgA.size === 0 || bgB.size === 0) return 0;
  let overlap = 0;
  bgA.forEach((g) => {
    if (bgB.has(g)) overlap++;
  });
  return (2 * overlap) / (bgA.size + bgB.size);
}

export function findBestMatchingTask(tasks: Task[], query: string): Task | null {
  const q = normalizePersian(query);
  if (!q) return null;

  const qTokens = q.split(' ').filter((w) => w.length > 1);
  let bestTask: Task | null = null;
  let bestScore = 0;

  for (const task of tasks) {
    const title = normalizePersian(task.title);
    if (title === q) return task;

    let score = diceSimilarity(q, title) * 70;
    if (title.includes(q) || q.includes(title)) score += 45;

    for (const token of qTokens) {
      if (title.includes(token)) score += 22;
    }

    if (score > bestScore) {
      bestScore = score;
      bestTask = task;
    }
  }

  return bestScore >= 28 ? bestTask : null;
}

export interface PersianRecognizerHandle {
  start: () => void;
  stop: () => void;
}

export function isSpeechSupported(): boolean {
  if (novaNative.isAvailable()) return true;
  if (typeof window === 'undefined') return false;
  const w = window as unknown as Record<string, unknown>;
  return Boolean(w.SpeechRecognition || w.webkitSpeechRecognition);
}

export function createPersianRecognizer(callbacks: {
  onInterim: (text: string) => void;
  onFinal: (text: string) => void;
  onError: (msg: string) => void;
  onEnd: () => void;
}): PersianRecognizerHandle | null {
  // 1. مسیر نیتیو اندروید (SpeechRecognizer واقعی بدون محدودیت WebView)
  if (novaNative.isAvailable()) {
    let cleanup: (() => void) | null = null;
    let finished = false;

    const finish = () => {
      if (finished) return;
      finished = true;
      cleanup?.();
      cleanup = null;
      callbacks.onEnd();
    };

    return {
      start: () => {
        finished = false;
        cleanup?.();
        cleanup = novaNative.addSpeechListeners({
          onPartial: (txt) => callbacks.onInterim(txt.trim()),
          onResult: (txt) => {
            callbacks.onFinal(txt.trim());
            finish();
          },
          onError: (msg) => {
            callbacks.onError(msg);
            finish();
          },
          onState: (state) => {
            if (state === 'ended') finish();
          },
        });

        void novaNative.startListening(false).catch((err: unknown) => {
          const msg = err instanceof Error ? err.message : 'دسترسی میکروفون داده نشده';
          callbacks.onError(msg);
          finish();
        });
      },
      stop: () => {
        void novaNative.stopListening();
        finish();
      },
    };
  }

  // 2. مسیر وب (برای تست دسکتاپ)
  if (!isSpeechSupported()) return null;
  const w = window as unknown as {
    SpeechRecognition?: new () => SpeechRecognitionLike;
    webkitSpeechRecognition?: new () => SpeechRecognitionLike;
  };
  const Ctor = w.SpeechRecognition || w.webkitSpeechRecognition;
  if (!Ctor) return null;

  const rec = new Ctor();
  rec.lang = 'fa-IR';
  rec.continuous = false;
  rec.interimResults = true;

  rec.onresult = (event) => {
    let interim = '';
    let finalTxt = '';
    for (let i = 0; i < event.results.length; i++) {
      const res = event.results[i];
      const text = res[0]?.transcript ?? '';
      if (res.isFinal) finalTxt += text;
      else interim += text;
    }
    if (interim) callbacks.onInterim(interim.trim());
    if (finalTxt) callbacks.onFinal(finalTxt.trim());
  };

  rec.onerror = (e) => {
    callbacks.onError(e.error === 'not-allowed' ? 'دسترسی میکروفون داده نشده' : 'صدا دریافت نشد');
  };

  rec.onend = () => callbacks.onEnd();
  return rec;
}

export function speakPersian(text: string): void {
  if (!text) return;
  if (novaNative.isAvailable()) {
    void novaNative.speak(text);
    return;
  }
  if (typeof window === 'undefined' || !('speechSynthesis' in window)) return;
  try {
    window.speechSynthesis.cancel();
    const utter = new SpeechSynthesisUtterance(text);
    utter.lang = 'fa-IR';
    utter.rate = 1.04;
    window.speechSynthesis.speak(utter);
  } catch {
    // Ignore TTS errors
  }
}

function extractPersianDateTime(rawText: string, normalized: string): {
  scheduledAt: string | null;
  cleanedTitle: string;
  ambiguousTime: boolean;
} {
  let cleaned = rawText;
  const target = new Date();
  let hasDateOrTime = false;
  let hasExplicitTime = false;

  if (/یه ربع دیگ|یک ربع دیگ|1 ربع دیگ|ربع ساعت دیگ/.test(normalized)) {
    target.setMinutes(target.getMinutes() + 15);
    cleaned = cleaned.replace(/(یه|یک|۱|1)?\s*ربع(\s*ساعت)?\s*(دیگه|دیگر|بعد)/g, '');
    return { scheduledAt: target.toISOString(), cleanedTitle: cleaned.trim(), ambiguousTime: false };
  }

  if (/نیم ساعت دیگ|نیم ساعت بعد/.test(normalized)) {
    target.setMinutes(target.getMinutes() + 30);
    cleaned = cleaned.replace(/نیم ساعت\s*(دیگه|دیگر|بعد)/g, '');
    return { scheduledAt: target.toISOString(), cleanedTitle: cleaned.trim(), ambiguousTime: false };
  }

  const relHour = normalized.match(/(\d+|یه|یک)\s*ساعت\s*(دیگه|دیگر|بعد)/);
  if (relHour) {
    const hrs = relHour[1] === 'یه' || relHour[1] === 'یک' ? 1 : Number(relHour[1]);
    target.setHours(target.getHours() + hrs);
    cleaned = cleaned.replace(/([۰-۹0-9]+|یه|یک)\s*ساعت\s*(دیگه|دیگر|بعد)/g, '');
    return { scheduledAt: target.toISOString(), cleanedTitle: cleaned.trim(), ambiguousTime: false };
  }

  const relMin = normalized.match(/(\d+)\s*(دقیقه|دقه)\s*(دیگه|دیگر|بعد)/);
  if (relMin) {
    target.setMinutes(target.getMinutes() + Number(relMin[1]));
    cleaned = cleaned.replace(/[۰-۹0-9]+\s*(دقیقه|دقه)\s*(دیگه|دیگر|بعد)/g, '');
    return { scheduledAt: target.toISOString(), cleanedTitle: cleaned.trim(), ambiguousTime: false };
  }

  if (/پس فردا|پسفردا/.test(normalized)) {
    target.setDate(target.getDate() + 2);
    cleaned = cleaned.replace(/پس\s*فردا/g, '');
    hasDateOrTime = true;
  } else if (/فردا/.test(normalized)) {
    target.setDate(target.getDate() + 1);
    cleaned = cleaned.replace(/فردا/g, '');
    hasDateOrTime = true;
  } else if (/اخر هفته|آخر هفته/.test(normalized)) {
    const day = target.getDay(); // 0=Sun..4=Thu,5=Fri
    const daysUntilThu = (4 - day + 7) % 7 || 7;
    target.setDate(target.getDate() + daysUntilThu);
    cleaned = cleaned.replace(/آخر\s*هفته/g, '');
    hasDateOrTime = true;
  } else if (/امشب/.test(normalized)) {
    target.setHours(21, 0, 0, 0);
    cleaned = cleaned.replace(/امشب/g, '');
    hasDateOrTime = true;
    hasExplicitTime = true;
  }

  const timeMatch = normalized.match(/ساعت\s*(\d{1,2})(?::(\d{2}))?(?:\s*و\s*(نیم|ربع|(\d{1,2})\s*دقیقه))?/);
  if (timeMatch) {
    let h = Math.min(23, Number(timeMatch[1]));
    let m = timeMatch[2] ? Math.min(59, Number(timeMatch[2])) : 0;
    if (timeMatch[3] === 'نیم') m = 30;
    else if (timeMatch[3] === 'ربع') m = 15;
    else if (timeMatch[4]) m = Math.min(59, Number(timeMatch[4]));

    if (/عصر|شب|بعدازظهر|بعد از ظهر/.test(normalized) && h < 12) {
      h += 12;
    }
    target.setHours(h, m, 0, 0);
    cleaned = cleaned.replace(/ساعت\s*[۰-۹0-9]{1,2}(?::[۰-۹0-9]{2})?(\s*و\s*(نیم|ربع|[۰-۹0-9]{1,2}\s*دقیقه))?/g, '');
    cleaned = cleaned.replace(/اول\s*صبح|صبح|ظهر|عصر|شب|بعد\s*از\s*ظهر/g, '');
    hasDateOrTime = true;
    hasExplicitTime = true;
  } else if (hasDateOrTime) {
    if (/اول صبح/.test(normalized)) { target.setHours(8, 0, 0, 0); hasExplicitTime = true; }
    else if (/صبح/.test(normalized)) { target.setHours(9, 0, 0, 0); hasExplicitTime = true; }
    else if (/ظهر/.test(normalized)) { target.setHours(13, 0, 0, 0); hasExplicitTime = true; }
    else if (/عصر/.test(normalized)) { target.setHours(17, 0, 0, 0); hasExplicitTime = true; }
    else if (/شب/.test(normalized)) { target.setHours(21, 0, 0, 0); hasExplicitTime = true; }
    else target.setHours(9, 0, 0, 0);
    cleaned = cleaned.replace(/اول\s*صبح|صبح|ظهر|عصر|شب/g, '');
  }

  return {
    scheduledAt: hasDateOrTime ? target.toISOString() : null,
    cleanedTitle: cleaned.replace(/\s+/g, ' ').trim(),
    ambiguousTime: hasDateOrTime && !hasExplicitTime,
  };
}

function tryCalculate(normalized: string): { expression: string; result: number } | null {
  const m = normalized.match(
    /(\d+(?:\.\d+)?)\s*(به اضافه|بعلاوه|\+|منهای|-|ضربدر|ضرب در|\*|تقسیم بر|\/)\s*(\d+(?:\.\d+)?)/
  );
  if (!m) return null;
  const a = Number(m[1]);
  const op = m[2];
  const b = Number(m[3]);
  let result = 0;
  if (op === '+' || op.includes('اضافه') || op.includes('علاوه')) result = a + b;
  else if (op === '-' || op.includes('منها')) result = a - b;
  else if (op === '*' || op.includes('ضرب')) result = a * b;
  else if ((op === '/' || op.includes('تقسیم')) && b !== 0) result = Number((a / b).toFixed(2));
  else return null;
  return { expression: `${a} ${op} ${b}`, result };
}

interface SkillMatch {
  confidence: number; // 0 to 100
  intent: AssistantIntent;
}

/**
 * Skill-Based Assistant Router (الهام از Dicio Android & OpenVoiceOS)
 * هیچ مهارتی بدون اطمینان بالا (حداقل 70) اجرا نمی‌شود؛
 * تسک‌سازی دیگر Fallback نیست!
 */
export function parsePersianCommand(rawText: string): AssistantIntent {
  const normalizedRaw = normalizePersian(rawText);
  if (!normalizedRaw) return { type: 'FALLBACK', raw: rawText };
  const text = replacePersianWordNumbers(normalizedRaw);

  const matches: SkillMatch[] = [];

  // 1. Skill: مکالمه و احوالپرسی (Chit-Chat)
  if (/^(سلام|درود|هی|های|صبح بخیر|عصر بخیر|شب بخیر)(\s|$)/.test(text) && text.length < 24) {
    matches.push({
      confidence: 96,
      intent: { type: 'CHITCHAT', reply: 'سلام! من NOVA هستم، گوش به فرمانم. چیکار برات انجام بدم؟' },
    });
  } else if (/چطوری|حالت چطوره|خوبی|چه خبر/.test(text) && text.length < 28) {
    matches.push({
      confidence: 95,
      intent: { type: 'CHITCHAT', reply: 'عالی و پرانرژی! بگو الان چی رو برات ردیف کنم؟' },
    });
  } else if (/اسمت چیه|تو کی هستی|خودتو معرفی کن/.test(text)) {
    matches.push({
      confidence: 96,
      intent: { type: 'CHITCHAT', reply: 'من NOVA، دستیار شخصی آفلاین تو هستم.' },
    });
  } else if (/مرسی|ممنون|دمت گرم|عالی بود/.test(text) && text.length < 24) {
    matches.push({
      confidence: 95,
      intent: { type: 'CHITCHAT', reply: 'قربانت! هر وقت کاری داشتی صدام کن.' },
    });
  } else if (/چی کارا بلدی|چیکارا میتونی|چه کارایی|راهنما|کمک/.test(text) && text.length < 34) {
    matches.push({ confidence: 94, intent: { type: 'CAPABILITIES' } });
  }

  // 2. Skill: ماشین‌حساب
  const calc = tryCalculate(text);
  if (calc) matches.push({ confidence: 98, intent: { type: 'CALCULATE', ...calc } });

  // 3. Skill: ساعت و تاریخ
  if (/ساعت چنده|الان ساعت|امروز چندمه|تاریخ امروز|چند شنبه/.test(text)) {
    matches.push({ confidence: 95, intent: { type: 'TIME_DATE' } });
  }

  // 4. Skill: آلارم و تایمر
  if (/الارم|زنگ ساعت|زنگ بیدارباش|ساعت .* بیدارم کن/.test(text)) {
    const alarmMatch = text.match(/(?:ساعت\s*)?(\d{1,2})(?::(\d{2}))?/);
    let hour = alarmMatch ? Math.min(23, Number(alarmMatch[1])) : 8;
    const minute = alarmMatch?.[2] ? Math.min(59, Number(alarmMatch[2])) : 0;
    if (/عصر|شب|بعدازظهر|بعد از ظهر/.test(text) && hour < 12) hour += 12;
    matches.push({
      confidence: 96,
      intent: { type: 'SET_ALARM', hour, minute, message: 'آلارم NOVA' },
    });
  }

  const timerSecMatch = text.match(/تایمر\s*(\d+)\s*(ثانیه)/);
  if (timerSecMatch) {
    matches.push({
      confidence: 96,
      intent: {
        type: 'START_TIMER',
        minutes: 1,
        native: true,
        seconds: Math.max(1, Number(timerSecMatch[1])),
      },
    });
  }

  const timerMatch = text.match(/تایمر\s*(\d+)\s*(دقیقه|دقه)/);
  if (timerMatch) {
    const mins = Math.max(1, Number(timerMatch[1]));
    const isNative = /گوشی|اندروید|سیستم/.test(text);
    matches.push({
      confidence: 95,
      intent: { type: 'START_TIMER', minutes: mins, native: isNative, seconds: mins * 60 },
    });
  }

  // 5. Skill: تماس، پیامک و پیام‌رسان‌ها (واتساپ، تلگرام، ایتا)
  const socialApp: SocialAppType | null = /واتساپ|whatsapp/.test(text)
    ? 'whatsapp'
    : /تلگرام|telegram/.test(text)
      ? 'telegram'
      : /ایتا|eitaa/.test(text)
        ? 'eitaa'
        : null;

  if (socialApp && /پیام|بگو|بفرست|بنویس/.test(text)) {
    const cleanSocial = text
      .replace(/تو|در|داخل|از طریق|با/g, ' ')
      .replace(/واتساپ|whatsapp|تلگرام|telegram|ایتا|eitaa/g, ' ')
      .replace(/\s+/g, ' ')
      .trim();
    const msgMatch = cleanSocial.match(/(?:به)\s+(.+?)\s+(?:پیام بده|پیام بفرست|پیام|بگو|بنویس)(?:\s+که)?\s*(.*)$/);
    matches.push({
      confidence: 96,
      intent: {
        type: 'SEND_APP_MESSAGE',
        app: socialApp,
        recipient: msgMatch?.[1]?.trim() || '',
        body: msgMatch?.[2]?.trim() || '',
      },
    });
  } else if (/پیامک|اس ام اس|پیام بده|پیام بفرست/.test(text) || (/به\s+.+?\s+بگو\s+.+/.test(text) && !/یادم بنداز/.test(text))) {
    const smsMatch = text.match(/(?:به)\s+(.+?)\s+(?:پیامک بده|پیامک بفرست|اس ام اس بده|پیام بده|پیام بفرست|پیامک|اس ام اس|پیام|بگو)(?:\s+که|\s+بگو)?\s*(.*)$/);
    matches.push({
      confidence: 95,
      intent: {
        type: 'SEND_SMS',
        recipient: smsMatch?.[1]?.trim() || '',
        body: smsMatch?.[2]?.trim() || '',
      },
    });
  }

  if (/زنگ بزن|یه زنگ|تماس بگیر|شماره .* بگیر|^call\s+/.test(text)) {
    const callMatch = text.match(/(?:زنگ بزن به|تماس بگیر با|یه زنگ به|شماره|call|به)\s+(.+?)(?:\s+زنگ بزن|\s+تماس بگیر|\s+رو بگیر|\s+بگیر|\s+بزن)?$/);
    matches.push({
      confidence: 95,
      intent: { type: 'CALL_CONTACT', name: callMatch?.[1]?.trim() || 'مخاطب' },
    });
  }

  // 6. Skill: دستورات سیستمی گوشی (چراغ قوه، وای‌فای، بلوتوث، صدا، تنظیمات)
  if (/چراغ قوه|فلاش/.test(text)) {
    const enabled = /روشن/.test(text) ? true : /خاموش/.test(text) ? false : undefined;
    matches.push({ confidence: 96, intent: { type: 'TOGGLE_FLASHLIGHT', enabled } });
  } else if (/وای فای|وایفای/.test(text)) {
    matches.push({ confidence: 95, intent: { type: 'SYSTEM_PANEL', panel: 'wifi', label: 'وای‌فای' } });
  } else if (/اینترنت|دیتا/.test(text) && /باز کن|تنظیمات|پنل|روشن|خاموش/.test(text)) {
    matches.push({ confidence: 93, intent: { type: 'SYSTEM_PANEL', panel: 'internet', label: 'اینترنت' } });
  } else if (/بلوتوث/.test(text)) {
    matches.push({ confidence: 95, intent: { type: 'SYSTEM_PANEL', panel: 'bluetooth', label: 'بلوتوث' } });
  } else if (/صدای گوشی|ولوم|صدا رو/.test(text)) {
    matches.push({ confidence: 94, intent: { type: 'SYSTEM_PANEL', panel: 'volume', label: 'صدا' } });
  } else if (/تنظیمات گوشی|تنظیمات سیستم/.test(text)) {
    matches.push({ confidence: 94, intent: { type: 'SYSTEM_PANEL', panel: 'settings', label: 'تنظیمات' } });
  } else if (/حالت سکوت|سایلنت/.test(text)) {
    matches.push({ confidence: 92, intent: { type: 'SYSTEM_ACTION', actionName: rawText.trim() } });
  }

  // 7. Skill: جستجو در وب / یوتیوب
  if (/سرچ کن|بگرد دنبال|جستجو کن|پیدا کن/.test(text)) {
    const isYT = /یوتیوب/.test(text);
    const q = text.replace(/تو|در|یوتیوب|گوگل|سرچ کن|بگرد دنبال|جستجو کن|پیدا کن/g, '').trim();
    if (q) {
      matches.push({
        confidence: 94,
        intent: { type: 'WEB_SEARCH', engine: isYT ? 'youtube' : 'google', query: q },
      });
    }
  }

  // 8. Skill: باز کردن سایت‌ها و اپ‌ها
  if (/سایت|برو تو/.test(text)) {
    for (const [key, url] of Object.entries(KNOWN_SITES)) {
      if (text.includes(key)) {
        matches.push({ confidence: 93, intent: { type: 'OPEN_WEBSITE', siteName: key, url } });
      }
    }
  }
  if (/باز کن|اجرا کن|برو تو/.test(text)) {
    let matchedKnown = false;
    for (const [key, app] of Object.entries(APP_SCHEMES)) {
      if (text.includes(key)) {
        matches.push({ confidence: 94, intent: { type: 'OPEN_APP', appName: app.label, url: app.url } });
        matchedKnown = true;
      }
    }
    if (!matchedKnown) {
      const appQuery = text
        .replace(/اپلیکیشن|اپ|برنامه|رو|را|باز کن|اجرا کن|برو تو/g, '')
        .trim();
      if (appQuery && appQuery.length >= 2) {
        matches.push({ confidence: 91, intent: { type: 'OPEN_APP', appName: appQuery, url: '' } });
      }
    }
  }

  // 9. Skill: بکاپ
  if (/بکاپ|پشتیبان|ذخیره اطلاعات/.test(text)) {
    matches.push({ confidence: 92, intent: { type: 'EXPORT_BACKUP' } });
  }

  // 10. Skill: مدیریت تسک (تکمیل، حذف، انتظار، ساخت صریح)
  if (/انجام دادم|انجامش دادم|تموم شد|تمومش کردم|تمام شد|تیک .* بزن|تکمیل شد|خط بزن/.test(text)) {
    const query = text
      .replace(/تسک|ماموریت|کار|رو|را|انجام دادم|انجامش دادم|تموم شد|تمومش کردم|تمام شد|تیک|بزن|تکمیل شد|خط بزن/g, '')
      .trim();
    if (query) matches.push({ confidence: 95, intent: { type: 'COMPLETE_TASK_FUZZY', query } });
  }

  if (/پاک کن|حذف کن|بنداز دور|دیلیت کن/.test(text)) {
    const query = text
      .replace(/تسک|ماموریت|کار|رو|را|پاک کن|حذف کن|بنداز دور|دیلیت کن/g, '')
      .trim();
    if (query) matches.push({ confidence: 94, intent: { type: 'DELETE_TASK_FUZZY', query } });
  }

  if (/بنداز تو انتظار|بلاک شد|الان نشد|عقب افتاد|نمیشه انجام داد/.test(text)) {
    const parts = text.split(/چون|به خاطر/);
    const query = parts[0]
      .replace(/تسک|ماموریت|کار|رو|را|بنداز تو انتظار|بلاک شد|الان نشد|عقب افتاد|نمیشه انجام داد/g, '')
      .trim();
    const reason = parts[1]?.trim() || 'تأخیر بیرونی';
    if (query) matches.push({ confidence: 93, intent: { type: 'BLOCK_TASK_FUZZY', query, reason } });
  }

  // ساخت تسک فقط وقتی نشانهٔ صریح تسک/یادآوری یا زمان وجود داشته باشد!
  const { scheduledAt, cleanedTitle, ambiguousTime } = extractPersianDateTime(rawText, text);
  const hasExplicitTaskTrigger = /یادم بنداز|یادآوری کن|ثبت کن|اضافه کن|تسک جدید|ماموریت جدید|باید برم|باید انجام|قراره/.test(text);
  if (hasExplicitTaskTrigger || scheduledAt) {
    let taskTitle = cleanedTitle
      .replace(/^(اضافه کن|ثبت کن|یادم بنداز|یادآوری کن|تسک جدید|ماموریت جدید)\s*/i, '')
      .trim();
    let priority: TaskPriority = 'MEDIUM';
    if (/فوری|اضطراری/.test(text)) {
      priority = 'URGENT';
      taskTitle = taskTitle.replace(/فوری|اضطراری/g, '').trim();
    } else if (/مهم|حتما/.test(text)) {
      priority = 'HIGH';
      taskTitle = taskTitle.replace(/مهم|حتماً|حتما/g, '').trim();
    }
    matches.push({
      confidence: hasExplicitTaskTrigger ? 92 : 82,
      intent: {
        type: 'CREATE_TASK',
        title: taskTitle || rawText.trim(),
        priority,
        scheduledAt,
        ambiguousTime,
      },
    });
  }

  // 11. Skill: پروژه‌ها، آمار، برنامه امروز، آب‌وهوا
  if (/پروژه جدید|پروژه بساز|یه پروژه/.test(text)) {
    const title = text.replace(/پروژه جدید|پروژه بساز|یه پروژه|به اسم|با نام|بساز/g, '').trim();
    if (title) matches.push({ confidence: 92, intent: { type: 'CREATE_PROJECT', title } });
  }
  if (/لولم|سطحم|استریکم|امتیازم|چند تا کار|آمار/.test(text)) {
    matches.push({ confidence: 90, intent: { type: 'READ_STATS' } });
  }
  if (/برنامه امروز|امروز چیکار|کارهای امروز|ماموریت های امروز|چی دارم|چیکار باید بکنم/.test(text)) {
    matches.push({ confidence: 92, intent: { type: 'READ_TODAY' } });
  }
  if (/اب و هوا|هوا چطوره|دما چنده/.test(text)) {
    matches.push({ confidence: 90, intent: { type: 'WEATHER' } });
  }

  // 12. Skill: ناوبری داخل اپ
  if (text.length < 28) {
    if (/فوکوس|پومودورو|تایمر/.test(text)) matches.push({ confidence: 86, intent: { type: 'NAVIGATE', page: 'FOCUS' } });
    else if (/تقویم/.test(text)) matches.push({ confidence: 86, intent: { type: 'NAVIGATE', page: 'CALENDAR' } });
    else if (/پروژه/.test(text)) matches.push({ confidence: 84, intent: { type: 'NAVIGATE', page: 'PROJECTS' } });
    else if (/خانه|داشبورد|صفحه اصلی/.test(text)) matches.push({ confidence: 86, intent: { type: 'NAVIGATE', page: 'DASHBOARD' } });
  }

  // 13. Skill: پرسش‌های دانشی (کی بود؟ چیه؟ کجاست؟ چطور...؟) -> هرگز تسک نمی‌شود!
  if (/کی بود|کیه|چیه|چیست|کجاست|چطوری میشه|چجوری|توضیح بده|معنی/.test(text)) {
    matches.push({ confidence: 85, intent: { type: 'KNOWLEDGE_QUERY', query: rawText.trim() } });
  }

  // انتخاب بهترین مهارت با حداقل اطمینان ۷۰
  matches.sort((a, b) => b.confidence - a.confidence);
  if (matches.length > 0 && matches[0].confidence >= 70) {
    return matches[0].intent;
  }

  // اگر هیچ مهارتی مطمئن نبود، الکی تسک نساز!
  return { type: 'FALLBACK', raw: rawText.trim() };
}
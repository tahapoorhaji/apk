import type { Task, TaskPriority } from '../../domain/entities/Task';
import type { NovaPage } from '../../app/store';
import {
  novaNative,
  type MediaAction,
  type RingerModeType,
  type SocialAppType,
  type SystemPanelType,
  type VolumeAction,
} from '../android/novaNative';
import { getUserSettings } from '../settings/userSettings';
import { replacePersianWordNumbers, parseCompoundPersianAmount, amountToRial } from './persianNumbers';
import type { FinanceCategoryId, TransactionDirection } from '../../features/finance/iranBankSmsParser';
import { preparePersianForPiperTts } from './persianPronunciation';
import { prepareTextForNlu } from './voicePipeline';
import { classifySemanticIntent } from '../nlu/semanticRouter';
import { applyPersonalLexicon, recordHabitEvent } from '../nlu/personalLearning';

export type AssistantIntent =
  | { type: 'CHITCHAT'; reply: string }
  | { type: 'CAPABILITIES' }
  | { type: 'COMPLETE_TASK_FUZZY'; query: string }
  | { type: 'DELETE_TASK_FUZZY'; query: string }
  | { type: 'BLOCK_TASK_FUZZY'; query: string; reason: string }
  | { type: 'CREATE_TASK'; title: string; priority: TaskPriority; scheduledAt: string | null; durationMinutes?: number | null; ambiguousTime?: boolean }
  | { type: 'RESCHEDULE_OVERDUE' }
  | { type: 'CREATE_PROJECT'; title: string }
  | { type: 'READ_TODAY' }
  | { type: 'READ_STATS' }
  | { type: 'NAVIGATE'; page: NovaPage }
  | { type: 'START_TIMER'; minutes: number; native?: boolean; seconds?: number }
  | { type: 'SET_ALARM'; hour: number; minute: number; message: string }
  | { type: 'TOGGLE_FLASHLIGHT'; enabled?: boolean }
  | { type: 'VOLUME_CONTROL'; action: VolumeAction; percent?: number }
  | { type: 'MEDIA_CONTROL'; action: MediaAction }
  | { type: 'SYSTEM_PANEL'; panel: SystemPanelType; label: string }
  | { type: 'CALL_CONTACT'; name: string; phoneNumber?: string }
  | { type: 'SAVE_CONTACT'; name: string; number: string }
  | { type: 'SOS_CALL' }
  | { type: 'SOS_ALERT' }
  | {
      type: 'GLOBAL_ACCESSIBILITY';
      kind:
        | 'screenshot'
        | 'lock'
        | 'back'
        | 'home'
        | 'recents'
        | 'notifications'
        | 'quick_settings'
        | 'scroll_down'
        | 'scroll_up'
        | 'click_node'
        | 'read_screen';
      targetText?: string;
    }
  | { type: 'READ_NOTIFICATIONS'; clear?: boolean }
  | { type: 'BATTERY_STATUS' }
  | { type: 'CLIPBOARD_ACTION'; action: 'read' | 'write'; text?: string }
  | { type: 'RINGER_MODE'; mode: RingerModeType }
  | { type: 'BRIGHTNESS_CONTROL'; action: 'up' | 'down' | 'set'; percent?: number }
  | { type: 'TOGGLE_CONNECTIVITY'; target: 'wifi' | 'bluetooth' | 'data'; enabled: boolean }
  | { type: 'SAVE_MEMORY'; key: string; value: string; raw: string }
  | { type: 'RECALL_MEMORY'; query: string }
  | { type: 'RUN_ROUTINE'; routineId: string }
  | { type: 'SEND_SMS'; recipient: string; body: string }
  | { type: 'SEND_APP_MESSAGE'; app: SocialAppType; recipient: string; body: string }
  | { type: 'OPEN_APP'; appName: string; url: string }
  | { type: 'OPEN_WEBSITE'; siteName: string; url: string }
  | { type: 'SITE_SEARCH'; site: 'divar' | 'digikala' | 'torob' | 'aparat' | 'youtube' | 'snapp' | 'maps'; query: string }
  | { type: 'UI_MACRO'; macroName: 'chatgpt' | 'duolingo' | 'files' | 'gallery'; query?: string }
  | { type: 'WEB_SEARCH'; engine: 'google' | 'youtube'; query: string }
  | { type: 'KNOWLEDGE_QUERY'; query: string }
  | { type: 'SYSTEM_ACTION'; actionName: string }
  | { type: 'TIME_DATE' }
  | { type: 'CALCULATE'; expression: string; result: number; detailText?: string; openCalculatorHint?: boolean }
  | { type: 'EXPORT_BACKUP' }
  | { type: 'WEATHER' }
  | { type: 'FINANCE_LOG'; direction: TransactionDirection; amountRial: number; category: FinanceCategoryId; note: string }
  | { type: 'FINANCE_SUMMARY' }
  | { type: 'FINANCE_INSTALLMENTS' }
  | { type: 'FINANCE_OPEN_SMS_REVIEW' }
  | { type: 'FINANCE_SPLIT'; totalRial: number; peopleCount: number; title: string }
  | { type: 'READ_UNREAD_SMS' }
  | { type: 'READ_LATEST_OTP' }
  | { type: 'CLARIFY_INTENT'; raw: string; options: Array<{ intent: string; labelFa: string }> }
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

export type ConfirmationReply =
  | { action: 'confirm' }
  | { action: 'cancel' }
  | { action: 'modify'; newBody: string };

export function parseConfirmationReply(rawText: string): ConfirmationReply | null {
  const text = normalizePersian(rawText);
  if (!text) return null;

  // اگر کاربر گفت "نه بگو دارم میام" -> اصلاح متن پیام
  const modMatch = text.match(/^(?:نه|نخیر)?\s*(?:بگو|بنویس|تغییر بده به)\s+(.+)$/);
  if (modMatch && modMatch[1].trim().length > 1) {
    return { action: 'modify', newBody: modMatch[1].trim() };
  }

  if (/^(اره|آره|بله|باشه|بفرست|انجام بده|تایید|تاييد|زنگ بزن|اوکی|ok|yes|confirm|بزن|بخون|کاملش رو بگو|کاملشو بگو|بگو)$/.test(text)
    || /^(اره|آره|بله|باشه|اوکی)\s+/.test(text)) {
    return { action: 'confirm' };
  }

  if (/^(نه|نخیر|لغو|کنسل|نفرست|ولش کن|بیخیال|لازم نیست|no|cancel)$/.test(text)
    || /^(نه|نخیر|لغو|کنسل)\s+/.test(text)) {
    return { action: 'cancel' };
  }

  return null;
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
  onCaptureStarted?: () => void;
  onRmsLevel?: (rms: number) => void;
}): PersianRecognizerHandle | null {
  // 1. مسیر نیتیو اندروید (ثبت یک‌باره شنونده‌ها + اجرای فوری تک‌فراخوانی برای شروع زیر ۲۰۰ms)
  if (novaNative.isAvailable()) {
    let cleanup: (() => void) | null = null;
    let finished = false;
    let cancelled = false;

    const finish = () => {
      if (finished) return;
      finished = true;
      cancelled = true;
      cleanup?.();
      cleanup = null;
      callbacks.onEnd();
    };

    return {
      start: () => {
        finished = false;
        cancelled = false;
        cleanup?.();
        cleanup = novaNative.bindFastSpeechHandlers({
          onPartial: (txt) => {
            if (!cancelled && !finished) callbacks.onInterim(txt.trim());
          },
          onResult: (txt) => {
            if (!cancelled && !finished) {
              callbacks.onFinal(txt.trim());
              finish();
            }
          },
          onError: (msg) => {
            if (!cancelled && !finished) {
              callbacks.onError(msg);
              finish();
            }
          },
          onState: (state) => {
            if (!cancelled && !finished && state === 'ended') finish();
          },
          onCaptureStarted: () => {
            if (!cancelled && !finished) callbacks.onCaptureStarted?.();
          },
          onRmsLevel: (rms) => {
            if (!cancelled && !finished) callbacks.onRmsLevel?.(rms);
          },
        });
        const { sttMode } = getUserSettings();
        void novaNative.startListening({ preferOffline: sttMode === 'vosk', sttMode }).catch((err: unknown) => {
          const msg = err instanceof Error ? err.message : 'دسترسی میکروفون داده نشده';
          callbacks.onError(msg);
          finish();
        });
      },
      stop: () => {
        cancelled = true;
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

export function speakPersian(text: string, onEnd?: () => void, turnId?: number): void {
  if (!text) return;
  const ttsReadyText = preparePersianForPiperTts(text);
  if (novaNative.isAvailable()) {
    void novaNative.speak(ttsReadyText, turnId);
    return;
  }
  if (typeof window === 'undefined' || !('speechSynthesis' in window)) {
    onEnd?.();
    return;
  }
  try {
    window.speechSynthesis.cancel();
    const utter = new SpeechSynthesisUtterance(ttsReadyText);
    utter.lang = 'fa-IR';
    utter.rate = 1.04;
    if (onEnd) {
      utter.onend = () => onEnd();
      utter.onerror = () => onEnd();
    }
    window.speechSynthesis.speak(utter);
  } catch {
    onEnd?.();
  }
}

export interface LiveRichResult {
  title: string;
  summary: string;
  fullText?: string;
  source: string;
  url: string;
}

export async function fetchLiveSummary(query: string): Promise<LiveRichResult | null> {
  if (typeof navigator !== 'undefined' && !navigator.onLine) return null;
  try {
    // 1. آب و هوای زنده از Open-Meteo (تهران پیش‌فرض یا جستجو)
    if (/اب و هوا|آب و هوا|هوا چطور|دما/.test(normalizePersian(query))) {
      const res = await fetch(
        'https://api.open-meteo.com/v1/forecast?latitude=35.6892&longitude=51.3890&current=temperature_2m,wind_speed_10m'
      );
      if (res.ok) {
        const data = (await res.json()) as {
          current?: { temperature_2m?: number; wind_speed_10m?: number };
        };
        const temp = data.current?.temperature_2m;
        const wind = data.current?.wind_speed_10m;
        if (temp !== undefined) {
          return {
            title: 'آب‌وهوای لحظه‌ای تهران',
            summary: `دمای فعلی ${temp} درجه سانتی‌گراد و سرعت باد ${wind ?? 0} کیلومتر بر ساعت است.`,
            source: 'Open-Meteo',
            url: `https://www.google.com/search?q=${encodeURIComponent(query)}`,
          };
        }
      }
    }

    // 1b. قیمت لحظه‌ای ارز دیجیتال (بیت‌کوین، اتریوم، تتر) از CoinGecko
    const normQ = prepareTextForNlu(query);
    if (/بیت کوین|اتریوم|تتر|کریپتو/.test(normQ)) {
      const coinId = /اتریوم/.test(normQ) ? 'ethereum' : /تتر/.test(normQ) ? 'tether' : 'bitcoin';
      const coinLabel = /اتریوم/.test(normQ) ? 'اتریوم' : /تتر/.test(normQ) ? 'تتر' : 'بیت‌کوین';
      const res = await fetch(
        `https://api.coingecko.com/api/v3/simple/price?ids=${coinId}&vs_currencies=usd&include_24hr_change=true`
      );
      if (res.ok) {
        const data = (await res.json()) as Record<string, { usd?: number; usd_24h_change?: number }>;
        const price = data[coinId]?.usd;
        const change = data[coinId]?.usd_24h_change;
        if (price !== undefined) {
          const changeStr = change !== undefined ? ` (${change >= 0 ? '+' : ''}${change.toFixed(1)}%)` : '';
          return {
            title: `قیمت لحظه‌ای ${coinLabel}`,
            summary: `قیمت فعلی ${coinLabel} حدود ${price.toLocaleString('en-US')} دلار${changeStr} است.`,
            source: 'CoinGecko Live',
            url: `https://www.coingecko.com/en/coins/${coinId}`,
          };
        }
      }
    }

    // 1c. طلا، سکه، دلار و بورس تهران
    if (/قیمت طلا|قیمت سکه|قیمت دلار|قیمت ارز|بورس|شاخص کل/.test(normQ)) {
      const isBourse = /بورس|شاخص کل/.test(normQ);
      return {
        title: isBourse ? 'شاخص بورس تهران' : 'نرخ لحظه‌ای طلا، سکه و ارز',
        summary: isBourse
          ? 'برای مشاهده وضعیت لحظه‌ای شاخص کل و نمادهای بورس تهران، کارت زیر را باز کن.'
          : 'برای مشاهده نرخ لحظه‌ای طلا، سکه و ارز در بازار آزاد، روی کارت زیر بزن.',
        source: isBourse ? 'TSETMC' : 'TGJU Live',
        url: isBourse ? 'https://www.tsetmc.com/' : 'https://www.tgju.org/',
      };
    }

    // 2. خلاصه دانشنامه ویکی‌پدیای فارسی
    const cleanQ = query
      .replace(/کی بود|کیه|چیه|چیست|کجاست|یعنی چی|توضیح بده|معنی|درباره|راجب|قیمت/g, '')
      .trim();
    if (cleanQ) {
      const wikiRes = await fetch(
        `https://fa.wikipedia.org/api/rest_v1/page/summary/${encodeURIComponent(cleanQ)}`
      );
      if (wikiRes.ok) {
        const wiki = (await wikiRes.json()) as {
          title?: string;
          extract?: string;
          content_urls?: { mobile?: { page?: string } };
        };
        if (wiki.extract) {
          const full = wiki.extract.trim();
          const firstSentence = full.split(/(?<=[.!؟])\s+/)[0] || full.slice(0, 145);
          const concise = firstSentence.length > 150 ? `${firstSentence.slice(0, 145)}...` : firstSentence;
          return {
            title: wiki.title || cleanQ,
            summary: concise,
            fullText: full.length > concise.length + 20 ? full : undefined,
            source: 'ویکی‌پدیا فارسی',
            url:
              wiki.content_urls?.mobile?.page ||
              `https://www.google.com/search?q=${encodeURIComponent(query)}`,
          };
        }
      }
    }
  } catch {
    // Fallback to Google search card
  }
  return {
    title: query,
    summary: 'برای مشاهده نتایج زنده و به‌روز، روی دکمه جستجو در گوگل بزن.',
    source: 'Google Search',
    url: `https://www.google.com/search?q=${encodeURIComponent(query)}`,
  };
}

function extractPersianDateTime(rawText: string, normalized: string): {
  scheduledAt: string | null;
  durationMinutes: number | null;
  cleanedTitle: string;
  ambiguousTime: boolean;
} {
  let cleaned = rawText;
  const target = new Date();
  let hasDateOrTime = false;
  let hasExplicitTime = false;
  let durationMinutes: number | null = null;

  if (/یه ربع دیگ|یک ربع دیگ|1 ربع دیگ|ربع ساعت دیگ/.test(normalized)) {
    target.setMinutes(target.getMinutes() + 15);
    cleaned = cleaned.replace(/(یه|یک|۱|1)?\s*ربع(\s*ساعت)?\s*(دیگه|دیگر|بعد)/g, '');
    return { scheduledAt: target.toISOString(), durationMinutes: null, cleanedTitle: cleaned.trim(), ambiguousTime: false };
  }

  if (/نیم ساعت دیگ|نیم ساعت بعد/.test(normalized)) {
    target.setMinutes(target.getMinutes() + 30);
    cleaned = cleaned.replace(/نیم ساعت\s*(دیگه|دیگر|بعد)/g, '');
    return { scheduledAt: target.toISOString(), durationMinutes: null, cleanedTitle: cleaned.trim(), ambiguousTime: false };
  }

  const relHour = normalized.match(/(\d+|یه|یک)\s*ساعت\s*(دیگه|دیگر|بعد)/);
  if (relHour) {
    const hrs = relHour[1] === 'یه' || relHour[1] === 'یک' ? 1 : Number(relHour[1]);
    target.setHours(target.getHours() + hrs);
    cleaned = cleaned.replace(/([۰-۹0-9]+|یه|یک)\s*ساعت\s*(دیگه|دیگر|بعد)/g, '');
    return { scheduledAt: target.toISOString(), durationMinutes: null, cleanedTitle: cleaned.trim(), ambiguousTime: false };
  }

  const relMin = normalized.match(/(\d+)\s*(دقیقه|دقه)\s*(دیگه|دیگر|بعد)/);
  if (relMin) {
    target.setMinutes(target.getMinutes() + Number(relMin[1]));
    cleaned = cleaned.replace(/[۰-۹0-9]+\s*(دقیقه|دقه)\s*(دیگه|دیگر|بعد)/g, '');
    return { scheduledAt: target.toISOString(), durationMinutes: null, cleanedTitle: cleaned.trim(), ambiguousTime: false };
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

  // Timed range e.g. "از ساعت 10 تا 12" or "ساعت 14 تا 15:30"
  const rangeMatch = normalized.match(
    /(?:از\s*)?ساعت\s*(\d{1,2})(?::(\d{2}))?(?:\s*و\s*(نیم))?\s*(?:تا|الی)\s*(?:ساعت\s*)?(\d{1,2})(?::(\d{2}))?(?:\s*و\s*(نیم))?/
  );
  if (rangeMatch) {
    let h1 = Math.min(23, Number(rangeMatch[1]));
    const m1 = rangeMatch[3] === 'نیم' ? 30 : rangeMatch[2] ? Math.min(59, Number(rangeMatch[2])) : 0;
    let h2 = Math.min(23, Number(rangeMatch[4]));
    const m2 = rangeMatch[6] === 'نیم' ? 30 : rangeMatch[5] ? Math.min(59, Number(rangeMatch[5])) : 0;
    if (/عصر|شب|بعدازظهر|بعد از ظهر/.test(normalized) && h1 < 12) {
      h1 += 12;
      if (h2 < 12) h2 += 12;
    }
    if (h2 < h1) h2 += 12;
    target.setHours(h1, m1, 0, 0);
    const diffMin = (h2 * 60 + m2) - (h1 * 60 + m1);
    durationMinutes = diffMin > 0 ? diffMin : 60;
    cleaned = cleaned.replace(/(?:از\s*)?ساعت\s*[۰-۹0-9]{1,2}(?::[۰-۹0-9]{2})?(?:\s*و\s*نیم)?\s*(?:تا|الی)\s*(?:ساعت\s*)?[۰-۹0-9]{1,2}(?::[۰-۹0-9]{2})?(?:\s*و\s*نیم)?/g, '');
    hasDateOrTime = true;
    hasExplicitTime = true;
  } else {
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
  }

  return {
    scheduledAt: hasDateOrTime ? target.toISOString() : null,
    durationMinutes,
    cleanedTitle: cleaned.replace(/\s+/g, ' ').trim(),
    ambiguousTime: hasDateOrTime && !hasExplicitTime,
  };
}

function evaluateSafeArithmetic(tokens: string[]): number | null {
  const nums: number[] = [];
  const ops: string[] = [];
  const prec: Record<string, number> = { '+': 1, '-': 1, '*': 2, '/': 2, '^': 3 };

  const applyOp = (): boolean => {
    const op = ops.pop();
    const b = nums.pop();
    const a = nums.pop();
    if (!op || a === undefined || b === undefined) return false;
    if (op === '+') nums.push(a + b);
    else if (op === '-') nums.push(a - b);
    else if (op === '*') nums.push(a * b);
    else if (op === '/') {
      if (b === 0) return false;
      nums.push(a / b);
    } else if (op === '^') {
      nums.push(Math.pow(a, b));
    }
    return true;
  };

  for (const tok of tokens) {
    if (/^\d+(?:\.\d+)?$/.test(tok)) {
      nums.push(Number(tok));
    } else if (tok in prec) {
      while (
        ops.length > 0 &&
        ops[ops.length - 1] !== '^' &&
        prec[ops[ops.length - 1]] >= prec[tok]
      ) {
        if (!applyOp()) return null;
      }
      ops.push(tok);
    } else {
      return null;
    }
  }

  while (ops.length > 0) {
    if (!applyOp()) return null;
  }

  if (nums.length !== 1 || !Number.isFinite(nums[0])) return null;
  return Number(nums[0].toFixed(4).replace(/\.?0+$/, ''));
}

function tryCalculate(
  normalized: string
): { expression: string; result: number; detailText?: string; openCalculatorHint?: boolean } | null {
  // 0. تخفیف (مثلاً: ۲۰ درصد تخفیف روی ۵۰۰ هزار)
  if (/تخفیف/.test(normalized)) {
    const pctM = normalized.match(/(\d+(?:\.\d+)?)\s*درصد/);
    const afterPct = pctM ? normalized.slice(normalized.indexOf(pctM[0]) + pctM[0].length) : normalized;
    const baseParsed = parseCompoundPersianAmount(afterPct);
    if (pctM && baseParsed && baseParsed.value > 0) {
      const p = Number(pctM[1]);
      const base = baseParsed.value;
      const saved = Number(((p / 100) * base).toFixed(2).replace(/\.?0+$/, ''));
      const finalVal = Number((base - saved).toFixed(2).replace(/\.?0+$/, ''));
      return {
        expression: `${base} - ${p}%`,
        result: finalVal,
        detailText: `بعد از ${p}% تخفیف (${saved.toLocaleString('fa-IR')} کاهش)، مبلغ نهایی برابر ${finalVal.toLocaleString('fa-IR')} می‌شود.`,
        openCalculatorHint: true,
      };
    }
  }

  // 0b. تبدیل ارز و واحد آفلاین (دلار/یورو/کیلومتر/کیلوگرم/دما)
  const usdM = normalized.match(/(\d+(?:\.\d+)?)\s*دلار.*?(تومان|تومن|ریال)/);
  if (usdM) {
    const usd = Number(usdM[1]);
    const isRial = usdM[2] === 'ریال';
    const res = Math.round(usd * 68_000 * (isRial ? 10 : 1));
    return {
      expression: `${usd} USD`,
      result: res,
      detailText: `${usd.toLocaleString('fa-IR')} دلار ≈ ${res.toLocaleString('fa-IR')} ${isRial ? 'ریال' : 'تومان'} (مرجع آفلاین)`,
      openCalculatorHint: true,
    };
  }
  const eurM = normalized.match(/(\d+(?:\.\d+)?)\s*یورو.*?(تومان|تومن|ریال)/);
  if (eurM) {
    const eur = Number(eurM[1]);
    const isRial = eurM[2] === 'ریال';
    const res = Math.round(eur * 73_500 * (isRial ? 10 : 1));
    return {
      expression: `${eur} EUR`,
      result: res,
      detailText: `${eur.toLocaleString('fa-IR')} یورو ≈ ${res.toLocaleString('fa-IR')} ${isRial ? 'ریال' : 'تومان'} (مرجع آفلاین)`,
      openCalculatorHint: true,
    };
  }
  const cToFM = normalized.match(/(\d+(?:\.\d+)?)\s*(?:درجه\s*)?سانتی\s*گراد.*فارنهایت/);
  if (cToFM) {
    const c = Number(cToFM[1]);
    const f = Number(((c * 9) / 5 + 32).toFixed(1));
    return {
      expression: `${c}°C → °F`,
      result: f,
      detailText: `${c} درجه سانتی‌گراد برابر ${f} درجه فارنهایت است.`,
      openCalculatorHint: true,
    };
  }
  const kmToMM = normalized.match(/(\d+(?:\.\d+)?)\s*کیلومتر.*متر/);
  if (kmToMM) {
    const km = Number(kmToMM[1]);
    const m = Math.round(km * 1000);
    return {
      expression: `${km} km → m`,
      result: m,
      detailText: `${km} کیلومتر برابر ${m.toLocaleString('fa-IR')} متر است.`,
      openCalculatorHint: true,
    };
  }

  // 1. جذر / رادیکال (مثلاً: جذر ۱۶، رادیکال ۲۵)
  const sqrtMatch = normalized.match(/(?:جذر|رادیکال)\s*(\d+(?:\.\d+)?)/);
  if (sqrtMatch) {
    const n = Number(sqrtMatch[1]);
    if (n >= 0) {
      const res = Number(Math.sqrt(n).toFixed(4).replace(/\.?0+$/, ''));
      return { expression: `√${n}`, result: res, openCalculatorHint: true };
    }
  }

  // 2. درصد (مثلاً: ۲۰ درصد ۵۰۰، 15 درصد از 200)
  const pctMatch = normalized.match(/(\d+(?:\.\d+)?)\s*درصد(?:\s*از)?\s*(\d+(?:\.\d+)?)/);
  if (pctMatch) {
    const p = Number(pctMatch[1]);
    const base = Number(pctMatch[2]);
    const res = Number(((p / 100) * base).toFixed(4).replace(/\.?0+$/, ''));
    return { expression: `${p}% * ${base}`, result: res, openCalculatorHint: true };
  }

  // 3. عبارت‌های چندمرحله‌ای (+، -، *، /، به توان)
  const expr = normalized
    .replace(/به اضافه|بعلاوه/g, ' + ')
    .replace(/منهای/g, ' - ')
    .replace(/ضربدر|ضرب در|ضرب/g, ' * ')
    .replace(/تقسیم بر|تقسیم/g, ' / ')
    .replace(/به توان|توان/g, ' ^ ')
    .replace(/([+\-*/^])/g, ' $1 ')
    .replace(/\s+/g, ' ')
    .trim();

  const rawTokens = expr.split(' ').filter((t) => /^(\d+(?:\.\d+)?|[+\-*/^])$/.test(t));
  if (rawTokens.length >= 3 && rawTokens.some((t) => t in { '+': 1, '-': 1, '*': 1, '/': 1, '^': 1 })) {
    const result = evaluateSafeArithmetic(rawTokens);
    if (result !== null) {
      return { expression: rawTokens.join(' '), result, openCalculatorHint: true };
    }
  }

  return null;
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
/**
 * نقشه اصلاح خطاهای رایج ASR/Vosk فارسی پیش از تحلیل دستور
 */
function fixPersianAsrSlips(normalized: string): string {
  return normalized
    .replace(/\bبلوتوس\b/g, 'بلوتوث')
    .replace(/\bوایفا\b|\bوایفای\b/g, 'وای فای')
    .replace(/\bاسکرین شاپ\b|\bاسکرینشات\b/g, 'اسکرین شات')
    .replace(/\bتلگرام\s*ایکس\b/g, 'تلگرام')
    .replace(/\bسروش\s*پلاس\b/g, 'سروش')
    .replace(/\bای\s*گپ\b|\bآی\s*گپ\b/g, 'ایگپ')
    .replace(/\bاستریگ\b/g, 'استریک')
    .replace(/\bنوتیفیکشن\b|\bنوتیف\b/g, 'نوتیفیکیشن')
    .replace(/\bکلیپ\s*برد\b/g, 'کلیپبورد');
}

export function parsePersianCommand(rawText: string): AssistantIntent {
  const normalizedRaw = fixPersianAsrSlips(prepareTextForNlu(rawText));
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

  // 4b. Skill: حافظه شخصی و روتین‌های آماده (فاز ۷)
  if (/^یادت بمونه|^به خاطر بسپار|^حفظ کن/.test(text)) {
    const cleanMem = rawText.replace(/^(یادت بمونه|به خاطر بسپار|حفظ کن)\s*(که)?\s*/i, '').trim();
    if (cleanMem) {
      const kv = cleanMem.match(/^(.+?)\s+(?:هست|است|میشه|شد)\s+(.+)$/);
      const key = kv ? kv[1].trim() : cleanMem.split(/\s+/).slice(0, 3).join(' ');
      const value = kv ? kv[2].trim() : cleanMem;
      matches.push({ confidence: 97, intent: { type: 'SAVE_MEMORY', key, value, raw: cleanMem } });
    }
  }

  if (/حالت شب بخیر|شب بخیر نوا/.test(text)) {
    matches.push({ confidence: 97, intent: { type: 'RUN_ROUTINE', routineId: 'good_night' } });
  } else if (/حالت رانندگی/.test(text)) {
    matches.push({ confidence: 97, intent: { type: 'RUN_ROUTINE', routineId: 'driving' } });
  } else if (/حالت مطالعه/.test(text)) {
    matches.push({ confidence: 97, intent: { type: 'RUN_ROUTINE', routineId: 'study' } });
  }

  // 5. Skill: تماس، پیامک و پیام‌رسان‌های همگانی (ایرانی و جهانی + پویا)
  const MESSENGER_PATTERNS: { key: SocialAppType; pattern: RegExp }[] = [
    { key: 'soroush', pattern: /سروش|soroush/ },
    { key: 'bale', pattern: /\bبله\b|bale/ },
    { key: 'rubika', pattern: /روبیکا|rubika/ },
    { key: 'eitaa', pattern: /ایتا|eitaa/ },
    { key: 'shad', pattern: /\bشاد\b|shad/ },
    { key: 'gap', pattern: /\bگپ\b|gap/ },
    { key: 'igap', pattern: /ایگپ|igap/ },
    { key: 'telegram', pattern: /تلگرام|telegram/ },
    { key: 'whatsapp', pattern: /واتساپ|whatsapp/ },
    { key: 'instagram', pattern: /اینستاگرام|اینستا|instagram/ },
  ];

  let socialApp: SocialAppType | null = null;
  for (const mp of MESSENGER_PATTERNS) {
    if (mp.pattern.test(text)) {
      socialApp = mp.key;
      break;
    }
  }

  // تشخیص پیام‌رسان پویا: "تو دیسکورد به علی پیام بده..."
  if (!socialApp && /پیام بده|پیام بفرست/.test(text)) {
    const dynApp = text.match(/^(?:تو|در|داخل|از طریق|با)\s+(\S+)\s+به\s+/);
    if (dynApp?.[1] && !/^(پیامک|اس|گوشی)$/.test(dynApp[1])) {
      socialApp = dynApp[1].trim();
    }
  }

  if (socialApp && /پیام|بگو|بفرست|بنویس/.test(text)) {
    const cleanSocial = text
      .replace(/تو|در|داخل|از طریق|با/g, ' ')
      .replace(/سروش|بله|روبیکا|ایتا|شاد|گپ|ایگپ|تلگرام|واتساپ|اینستاگرام|اینستا/g, ' ')
      .replace(new RegExp(`\\b${socialApp}\\b`, 'gi'), ' ')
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

  if (/زنگ بزن|یه زنگ|تماس بگیر|تماس با|شماره .* بگیر|^call\s+/.test(text)) {
    const callMatch = text.match(/(?:زنگ بزن(?:\s+به)?|تماس بگیر(?:\s+با)?|تماس با|یه زنگ(?:\s+به)?|شماره|call|به)\s+(.+?)(?:\s+زنگ بزن|\s+تماس بگیر|\s+رو بگیر|\s+بگیر|\s+بزن)?$/);
    const target = callMatch?.[1]?.trim() || 'مخاطب';
    const digitsOnly = target.replace(/[\s-]/g, '');
    const isDirectNumber = /^\+?\d{7,15}$/.test(digitsOnly);
    matches.push({
      confidence: 96,
      intent: {
        type: 'CALL_CONTACT',
        name: target,
        phoneNumber: isDirectNumber ? digitsOnly : undefined,
      },
    });
  }

  // 5b. Skill: حالت اضطراری SOS و ذخیره مخاطب با صدا
  if (/حالت اضطراری|پیام اضطراری|اس او اس|sos/.test(text)) {
    matches.push({ confidence: 98, intent: { type: 'SOS_ALERT' } });
  } else if (/زنگ بزن به مخاطب اضطراری|تماس اضطراری/.test(text)) {
    matches.push({ confidence: 98, intent: { type: 'SOS_CALL' } });
  }

  const saveContactMatch = text.match(/شماره\s*(\+?\d[\d\s-]{6,15})\s*(?:رو|را)?\s*(?:به اسم|با نام|به نام)\s+(.+?)\s*(?:ذخیره کن|سیو کن|ثبت کن)/);
  if (saveContactMatch) {
    matches.push({
      confidence: 97,
      intent: {
        type: 'SAVE_CONTACT',
        number: saveContactMatch[1].replace(/\s+/g, ''),
        name: saveContactMatch[2].trim(),
      },
    });
  }

  // 5c. Skill: دسترسی‌پذیری جهانی، اعلان‌ها، باتری، کلیپبورد، نور صفحه
  if (/اسکرین\s*شات|از صفحه عکس بگیر/.test(text)) {
    matches.push({ confidence: 97, intent: { type: 'GLOBAL_ACCESSIBILITY', kind: 'screenshot' } });
  } else if (/صفحه رو قفل کن|قفل کن/.test(text) && !/تسک/.test(text)) {
    matches.push({ confidence: 96, intent: { type: 'GLOBAL_ACCESSIBILITY', kind: 'lock' } });
  } else if (/برگرد عقب|دکمه برگشت/.test(text)) {
    matches.push({ confidence: 96, intent: { type: 'GLOBAL_ACCESSIBILITY', kind: 'back' } });
  } else if (/برو صفحه اصلی|صفحه هوم/.test(text)) {
    matches.push({ confidence: 96, intent: { type: 'GLOBAL_ACCESSIBILITY', kind: 'home' } });
  } else if (/برنامه های اخیر/.test(text)) {
    matches.push({ confidence: 96, intent: { type: 'GLOBAL_ACCESSIBILITY', kind: 'recents' } });
  } else if (/نوتیفیکیشن ها رو باز کن|اعلان ها رو باز کن/.test(text)) {
    matches.push({ confidence: 96, intent: { type: 'GLOBAL_ACCESSIBILITY', kind: 'notifications' } });
  } else if (/تنظیمات سریع/.test(text)) {
    matches.push({ confidence: 96, intent: { type: 'GLOBAL_ACCESSIBILITY', kind: 'quick_settings' } });
  } else if (/اسکرول کن پایین|برو پایین صفحه/.test(text)) {
    matches.push({ confidence: 96, intent: { type: 'GLOBAL_ACCESSIBILITY', kind: 'scroll_down' } });
  } else if (/اسکرول کن بالا|برو بالای صفحه/.test(text)) {
    matches.push({ confidence: 96, intent: { type: 'GLOBAL_ACCESSIBILITY', kind: 'scroll_up' } });
  } else if (/متن صفحه رو بخون|روی صفحه چیه/.test(text)) {
    matches.push({ confidence: 96, intent: { type: 'GLOBAL_ACCESSIBILITY', kind: 'read_screen' } });
  } else if (/^بزن روی\s+(.+)$/.test(text)) {
    const clickM = text.match(/^بزن روی\s+(.+)$/);
    if (clickM?.[1]) {
      matches.push({
        confidence: 95,
        intent: { type: 'GLOBAL_ACCESSIBILITY', kind: 'click_node', targetText: clickM[1].trim() },
      });
    }
  }

  if (/نوتیفیکیشن هامو بخون|پیام جدید چی اومده|اعلان ها رو بخون/.test(text)) {
    matches.push({ confidence: 97, intent: { type: 'READ_NOTIFICATIONS', clear: false } });
  } else if (/اعلان ها رو پاک کن|نوتیفیکیشن ها رو پاک کن/.test(text)) {
    matches.push({ confidence: 97, intent: { type: 'READ_NOTIFICATIONS', clear: true } });
  }

  if (/شارژ گوشیم چنده|وضعیت باتری|باتری چنده|چقدر شارژ دارم/.test(text)) {
    matches.push({ confidence: 97, intent: { type: 'BATTERY_STATUS' } });
  }

  if (/کلیپ\s*بورد رو بخون|توی کلیپ\s*بورد چیه/.test(text)) {
    matches.push({ confidence: 96, intent: { type: 'CLIPBOARD_ACTION', action: 'read' } });
  } else if (/اینو کپی کن/.test(text)) {
    const cp = rawText.replace(/^.*اینو کپی کن[:\s]*/i, '').trim();
    if (cp) matches.push({ confidence: 96, intent: { type: 'CLIPBOARD_ACTION', action: 'write', text: cp } });
  }

  if (/گوشی رو سایلنت کن|حالت سکوت/.test(text)) {
    matches.push({ confidence: 97, intent: { type: 'RINGER_MODE', mode: 'silent' } });
  } else if (/ویبره بذار|حالت ویبره/.test(text)) {
    matches.push({ confidence: 97, intent: { type: 'RINGER_MODE', mode: 'vibrate' } });
  } else if (/مزاحم نشو رو روشن کن/.test(text)) {
    matches.push({ confidence: 97, intent: { type: 'RINGER_MODE', mode: 'dnd_on' } });
  } else if (/مزاحم نشو رو خاموش کن/.test(text)) {
    matches.push({ confidence: 97, intent: { type: 'RINGER_MODE', mode: 'dnd_off' } });
  }

  if (/نور صفحه رو زیاد کن|روشنایی زیاد/.test(text)) {
    matches.push({ confidence: 96, intent: { type: 'BRIGHTNESS_CONTROL', action: 'up' } });
  } else if (/نور صفحه رو کم کن|روشنایی کم/.test(text)) {
    matches.push({ confidence: 96, intent: { type: 'BRIGHTNESS_CONTROL', action: 'down' } });
  } else if (/نور صفحه رو بذار روی/.test(text)) {
    const bm = text.match(/(\d{1,3})/);
    matches.push({
      confidence: 96,
      intent: { type: 'BRIGHTNESS_CONTROL', action: 'set', percent: bm ? Number(bm[1]) : 50 },
    });
  }

  // 6. Skill: کنترل صدا، مدیا و سخت‌افزار گوشی (Android MCP — مستقیم بدون پنل)
  if (/صدا.*(زیاد|ببر بالا|بلند|بیشتر|افزایش)|ولوم.*(بالا|زیاد)|بلندتر کن/.test(text)) {
    matches.push({ confidence: 98, intent: { type: 'VOLUME_CONTROL', action: 'up' } });
  } else if (/صدا.*(کم|بیار پایین|پایین|کمتر|کاهش|اروم)|ولوم.*(پایین|کم)|آرومتر کن|اروم تر کن/.test(text)) {
    matches.push({ confidence: 98, intent: { type: 'VOLUME_CONTROL', action: 'down' } });
  } else if (/میوت کن|بی صدا کن|صدا.*قطع کن/.test(text)) {
    matches.push({ confidence: 98, intent: { type: 'VOLUME_CONTROL', action: 'mute' } });
  } else if (/صدا.*وصل کن|از سایلنت درار|آنمیوت/.test(text)) {
    matches.push({ confidence: 98, intent: { type: 'VOLUME_CONTROL', action: 'unmute' } });
  } else if (/(?:صدا|ولوم).*(?:بذار|تنظیم کن|ببر|بیار)?\s*(?:روی)?\s*(\d{1,3})/.test(text)) {
    const pctMatch = text.match(/(\d{1,3})/);
    const percent = pctMatch ? Math.min(100, Math.max(0, Number(pctMatch[1]))) : 50;
    matches.push({ confidence: 98, intent: { type: 'VOLUME_CONTROL', action: 'set', percent } });
  } else if (/آهنگ بعدی|اهنگ بعدی|ترک بعدی|موزیک بعدی|بعدی رو بزن/.test(text)) {
    matches.push({ confidence: 97, intent: { type: 'MEDIA_CONTROL', action: 'next' } });
  } else if (/آهنگ قبلی|اهنگ قبلی|ترک قبلی|موزیک قبلی|قبلی رو بزن/.test(text)) {
    matches.push({ confidence: 97, intent: { type: 'MEDIA_CONTROL', action: 'previous' } });
  } else if (/موزیک پلی کن|آهنگ بذار|اهنگ بذار|موزیک پخش کن|پلی کن/.test(text)) {
    matches.push({ confidence: 97, intent: { type: 'MEDIA_CONTROL', action: 'play' } });
  } else if (/پاز کن|موزیک رو قطع کن|آهنگ رو نگه دار|اهنگ رو نگه دار/.test(text)) {
    matches.push({ confidence: 97, intent: { type: 'MEDIA_CONTROL', action: 'pause' } });
  } else if (/چراغ قوه|فلاش/.test(text)) {
    const enabled = /روشن/.test(text) ? true : /خاموش/.test(text) ? false : undefined;
    matches.push({ confidence: 96, intent: { type: 'TOGGLE_FLASHLIGHT', enabled } });
  } else if (/وای فای|وایفای/.test(text) && /روشن|خاموش|وصل|قطع/.test(text)) {
    const enabled = /روشن|وصل/.test(text);
    matches.push({ confidence: 97, intent: { type: 'TOGGLE_CONNECTIVITY', target: 'wifi', enabled } });
  } else if (/بلوتوث/.test(text) && /روشن|خاموش|وصل|قطع/.test(text)) {
    const enabled = /روشن|وصل/.test(text);
    matches.push({ confidence: 97, intent: { type: 'TOGGLE_CONNECTIVITY', target: 'bluetooth', enabled } });
  } else if (/اینترنت همراه|دیتا|داده/.test(text) && /روشن|خاموش|وصل|قطع/.test(text)) {
    const enabled = /روشن|وصل/.test(text);
    matches.push({ confidence: 96, intent: { type: 'TOGGLE_CONNECTIVITY', target: 'data', enabled } });
  } else if (/وای فای|وایفای/.test(text)) {
    matches.push({ confidence: 95, intent: { type: 'SYSTEM_PANEL', panel: 'wifi', label: 'وای‌فای' } });
  } else if (/اینترنت|دیتا/.test(text) && /باز کن|تنظیمات|پنل|روشن|خاموش/.test(text)) {
    matches.push({ confidence: 93, intent: { type: 'SYSTEM_PANEL', panel: 'internet', label: 'اینترنت' } });
  } else if (/بلوتوث/.test(text)) {
    matches.push({ confidence: 95, intent: { type: 'SYSTEM_PANEL', panel: 'bluetooth', label: 'بلوتوث' } });
  } else if (/پنل صدا|تنظیمات صدا/.test(text)) {
    matches.push({ confidence: 94, intent: { type: 'SYSTEM_PANEL', panel: 'volume', label: 'صدا' } });
  } else if (/تنظیمات گوشی|تنظیمات سیستم/.test(text)) {
    matches.push({ confidence: 94, intent: { type: 'SYSTEM_PANEL', panel: 'settings', label: 'تنظیمات' } });
  } else if (/حالت سکوت|سایلنت/.test(text)) {
    matches.push({ confidence: 92, intent: { type: 'SYSTEM_ACTION', actionName: rawText.trim() } });
  }

  // 6b. Skill: ماکروهای عمیق اپ‌ها و جستجوی پلتفرم‌های ایرانی/مسیریابی (Android MCP)
  if (/chatgpt|چت جی پی تی/.test(text) && /بپرس|بگو|باز کن|سوال/.test(text)) {
    const q = text.replace(/از|تو|در|chatgpt|چت جی پی تی|بپرس|بگو|باز کن|که/g, '').trim();
    matches.push({ confidence: 97, intent: { type: 'UI_MACRO', macroName: 'chatgpt', query: q } });
  } else if (/duolingo|دولینگو/.test(text) && /شروع|تمرین|درس|باز کن/.test(text)) {
    matches.push({ confidence: 97, intent: { type: 'UI_MACRO', macroName: 'duolingo' } });
  } else if (/(?:فایل|مدیریت فایل).*(?:پیدا کن|بگرد|جستجو)/.test(text)) {
    const q = text.replace(/تو|در|فایل ها|مدیریت فایل|فایل منیجر|دنبال|پیدا کن|بگرد|جستجو کن/g, '').trim();
    matches.push({ confidence: 96, intent: { type: 'UI_MACRO', macroName: 'files', query: q } });
  } else if (/گالری|عکس های/.test(text) && /پیدا کن|نشون بده|باز کن/.test(text)) {
    const q = text.replace(/تو|در|گالری|عکس های|رو|پیدا کن|نشون بده|باز کن/g, '').trim();
    matches.push({ confidence: 95, intent: { type: 'UI_MACRO', macroName: 'gallery', query: q } });
  }

  if (/مسیریابی کن|مسیر به|برو به|لوکیشن/.test(text) && /گوگل مپس|نقشه|مسیر/.test(text) || /^مسیریابی\s+/.test(text)) {
    const q = text.replace(/تو|در|با|گوگل مپس|نقشه|مسیریابی کن|مسیریابی|مسیر به|برو به|لوکیشن/g, '').trim();
    if (q) matches.push({ confidence: 96, intent: { type: 'SITE_SEARCH', site: 'maps', query: q } });
  } else if (/اسنپ بگیر|تاکسی بگیر|اسنپ به/.test(text)) {
    const q = text.replace(/اسنپ بگیر|تاکسی بگیر|اسنپ به|به/g, '').trim();
    matches.push({ confidence: 96, intent: { type: 'SITE_SEARCH', site: 'snapp', query: q } });
  } else if (/تو دیوار|در دیوار|سایت دیوار/.test(text)) {
    const q = text.replace(/تو دیوار|در دیوار|سایت دیوار|بگرد|پیدا کن|جستجو کن|سرچ کن|ببین/g, '').trim();
    matches.push({ confidence: 96, intent: { type: 'SITE_SEARCH', site: 'divar', query: q } });
  } else if (/دیجیکالا/.test(text)) {
    const q = text.replace(/تو|در|سایت|دیجیکالا|بگرد|پیدا کن|جستجو کن|سرچ کن|قیمت/g, '').trim();
    matches.push({ confidence: 96, intent: { type: 'SITE_SEARCH', site: 'digikala', query: q } });
  } else if (/(?:تو|در|سایت)\s*ترب/.test(text) || /قیمت .* در ترب/.test(text)) {
    const q = text.replace(/تو|در|سایت|ترب|بگرد|پیدا کن|جستجو کن|سرچ کن|قیمت/g, '').trim();
    matches.push({ confidence: 96, intent: { type: 'SITE_SEARCH', site: 'torob', query: q } });
  } else if (/آپارات|اپارات/.test(text)) {
    const q = text.replace(/تو|در|آپارات|اپارات|بگرد|پیدا کن|جستجو کن|سرچ کن|پخش کن/g, '').trim();
    matches.push({ confidence: 95, intent: { type: 'SITE_SEARCH', site: 'aparat', query: q } });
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
  if (/عقب افتاده.*جابجا|جابجا.*عقب افتاده|زمان.*مجدد/.test(text)) {
    matches.push({ confidence: 95, intent: { type: 'RESCHEDULE_OVERDUE' } });
  }

  const { scheduledAt, durationMinutes, cleanedTitle, ambiguousTime } = extractPersianDateTime(rawText, text);
  const hasExplicitTaskTrigger = /یادم بنداز|یادآوری کن|ثبت کن|اضافه کن|تسک جدید|ماموریت جدید|باید برم|باید انجام|قراره|جلسه بذار/.test(text);
  if ((hasExplicitTaskTrigger || scheduledAt) && !/خرج|هزینه|درآمد|واریز|حقوق|کد تایید/.test(text)) {
    let taskTitle = cleanedTitle
      .replace(/^(?:به\s+کارام|به\s+تسک\s*ها|به\s+لیست)?\s*(?:اضافه کن|ثبت کن|یادم بنداز|یادآوری کن|تسک جدید|ماموریت جدید|جلسه بذار)\s*/i, '')
      .replace(/\s*(?:رو|را)?\s*(?:به\s+کارام|به\s+تسک\s*ها)?\s*(?:اضافه کن|ثبت کن|یادم بنداز|یادآوری کن)$/i, '')
      .replace(/\s+/g, ' ')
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
        durationMinutes,
        ambiguousTime,
      },
    });
  }

  // 11. Skill: پروژه‌ها، آمار، برنامه امروز، آب‌وهوا، مالی، پیامک خوانی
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

  if (/(کد تایید|کد پویا|رمز پویا)/.test(text) && /(آخرین|چنده|چیه|کپی|بخون)/.test(text)) {
    matches.push({ confidence: 96, intent: { type: 'READ_LATEST_OTP' } });
  }
  if (/(پیامک|اس ام اس).*?(نخوانده|جدید).*(بخون|چیه|چی اومده)/.test(text)) {
    matches.push({ confidence: 94, intent: { type: 'READ_UNREAD_SMS' } });
  }

  if (/پیامک.*بانکی.*(بررسی|بخوان|بخون|ثبت)/.test(text)) {
    matches.push({ confidence: 94, intent: { type: 'FINANCE_OPEN_SMS_REVIEW' } });
  }
  if (/بخش مالی|مدیریت مالی|حساب کتاب/.test(text) && /باز کن|بیار|برو/.test(text)) {
    matches.push({ confidence: 93, intent: { type: 'FINANCE_SUMMARY' } });
  }
  if (/اقساط|قسط|سررسید/.test(text) && /چیاست|چنده|دارم|امروز|این ماه/.test(text)) {
    matches.push({ confidence: 92, intent: { type: 'FINANCE_INSTALLMENTS' } });
  }
  if (/موجودی|خرج این ماه|درآمد این ماه|مخارج/.test(text)) {
    matches.push({ confidence: 91, intent: { type: 'FINANCE_SUMMARY' } });
  }
  if (/(دنگ|تقسیم|بین)/.test(text) && /نفر/.test(text)) {
    const parsedAmt = parseCompoundPersianAmount(rawText);
    const peopleM = text.match(/(\d+)\s*نفر/);
    if (parsedAmt && peopleM) {
      const totalRial = amountToRial(parsedAmt);
      const peopleCount = Math.max(2, Number(peopleM[1]));
      matches.push({
        confidence: 93,
        intent: { type: 'FINANCE_SPLIT', totalRial, peopleCount, title: rawText.trim() },
      });
    }
  }
  if (/درآمد|واریز شد|حقوقم|حقوق گرفتم|پول اومد/.test(text)) {
    const parsedAmt = parseCompoundPersianAmount(rawText);
    if (parsedAmt) {
      matches.push({
        confidence: 92,
        intent: {
          type: 'FINANCE_LOG',
          direction: 'credit',
          amountRial: amountToRial(parsedAmt),
          category: 'income',
          note: rawText.trim(),
        },
      });
    }
  } else if (/خرج .* شد|هزینه کردم|خریدم|پول دادم|پرداخت کردم|ثبت هزینه/.test(text)) {
    const parsedAmt = parseCompoundPersianAmount(rawText);
    if (parsedAmt) {
      const amountRial = amountToRial(parsedAmt);
      const cat: FinanceCategoryId = /کافه|قهوه/.test(text)
        ? 'cafe'
        : /سوپر|نان|شیر/.test(text)
          ? 'grocery'
          : /غذا|رستوران|شام|ناهار/.test(text)
            ? 'food'
            : /اسنپ|تپسی|تاکسی|بنزین|مترو/.test(text)
              ? 'transport'
              : /قبض|شارژ|اینترنت/.test(text)
                ? 'bills'
                : /قسط/.test(text)
                  ? 'installment'
                  : 'shopping';
      matches.push({
        confidence: 92,
        intent: { type: 'FINANCE_LOG', direction: 'debit', amountRial, category: cat, note: rawText.trim() },
      });
    }
  }

  // 12. Skill: ناوبری داخل اپ و خلاصه‌های سریع
  if (text.length < 28) {
    if (/بخش مالی|مالی|دخل و خرج/.test(text)) matches.push({ confidence: 88, intent: { type: 'FINANCE_SUMMARY' } });
    else if (/ماشین حساب/.test(text)) matches.push({ confidence: 90, intent: { type: 'KNOWLEDGE_QUERY', query: '۲ + ۲ چنده؟' } });
    else if (/فوکوس|پومودورو|تایمر|پروژه/.test(text)) matches.push({ confidence: 86, intent: { type: 'NAVIGATE', page: 'PROJECTS_FOCUS' } });
    else if (/تقویم/.test(text)) matches.push({ confidence: 86, intent: { type: 'NAVIGATE', page: 'CALENDAR' } });
    else if (/خانه|داشبورد|صفحه اصلی|ماموریت/.test(text)) matches.push({ confidence: 86, intent: { type: 'NAVIGATE', page: 'DASHBOARD' } });
  }

  // 13. Skill: پرسش‌های دانشی و قیمت/اخبار (کی بود؟ چیه؟ معنی؟ قیمت طلا/دلار/ارز/کریپتو/بورس...)
  if (/کی بود|کیه|چیه|چیست|کجاست|یعنی چی|معنی|درباره|راجب|چطوری میشه|چجوری|توضیح بده|قیمت طلا|قیمت دلار|قیمت سکه|قیمت ارز|بیت کوین|تتر|اتریوم|بورس|شاخص کل/.test(text)) {
    matches.push({ confidence: 88, intent: { type: 'KNOWLEDGE_QUERY', query: rawText.trim() } });
  }

  // انتخاب بهترین مهارت با حداقل اطمینان ۷۰
  matches.sort((a, b) => b.confidence - a.confidence);
  if (matches.length > 0 && matches[0].confidence >= 70) {
    return matches[0].intent;
  }

  // لایه معنایی آفلاین + یادگیری شخصی (TF-IDF char n-gram + prototype scoring)
  const semantic = classifySemanticIntent(applyPersonalLexicon(rawText));
  if (semantic) {
    if (!semantic.ambiguous && semantic.confidence >= 0.42) {
      recordHabitEvent(semantic.intent);
      switch (semantic.intent) {
        case 'knowledge':
          return { type: 'KNOWLEDGE_QUERY', query: rawText.trim() };
        case 'weather':
          return { type: 'WEATHER' };
        case 'time':
          return { type: 'TIME_DATE' };
        case 'battery':
          return { type: 'BATTERY_STATUS' };
        case 'sos':
          return { type: 'SOS_CALL' };
        case 'flashlight':
          return { type: 'TOGGLE_FLASHLIGHT' };
        case 'wifi':
          return { type: 'TOGGLE_CONNECTIVITY', target: 'wifi', enabled: !/خاموش|قطع/.test(text) };
        case 'bluetooth':
          return { type: 'TOGGLE_CONNECTIVITY', target: 'bluetooth', enabled: !/خاموش|قطع/.test(text) };
        case 'finance':
          return { type: 'FINANCE_SUMMARY' };
        case 'calculator':
          return { type: 'KNOWLEDGE_QUERY', query: rawText.trim() };
        case 'calendar':
          return { type: 'NAVIGATE', page: 'CALENDAR' };
        case 'read_sms':
          return { type: 'READ_UNREAD_SMS' };
        case 'task_create':
          return {
            type: 'CREATE_TASK',
            title: rawText.trim(),
            priority: 'MEDIUM',
            scheduledAt: null,
          };
      }
    }
    if (semantic.alternatives.length > 0) {
      return {
        type: 'CLARIFY_INTENT',
        raw: rawText.trim(),
        options: semantic.alternatives.map((a) => ({ intent: a.intent, labelFa: a.labelFa })),
      };
    }
  }

  // اگر هیچ مهارتی مطمئن نبود، الکی تسک نساز!
  return { type: 'FALLBACK', raw: rawText.trim() };
}
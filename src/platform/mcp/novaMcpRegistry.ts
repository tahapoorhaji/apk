import { novaNative, type RingerModeType } from '../android/novaNative';
import { getUserSettings, updateUserSettings } from '../settings/userSettings';
import { memoryRoutineStore } from '../../data/repositories/MemoryRoutineStore';
import type { Task } from '../../domain/entities/Task';
import { planOverdueReschedule } from '../planning/adaptiveScheduler';

export type McpToolResult = {
  reply: string;
  allowContinuous?: boolean;
};

export async function executeSaveContactTool(name: string, number: string): Promise<McpToolResult> {
  if (!novaNative.isAvailable()) {
    const aliases = { ...getUserSettings().contactAliases, [name]: number };
    updateUserSettings({ contactAliases: aliases });
    return { reply: `شماره ${number} با نام «${name}» در حافظه NOVA ذخیره شد.` };
  }
  const res = await novaNative.saveContact(name, number);
  if (res.saved) {
    return { reply: `مخاطب «${name}» با شماره ${number} در گوشی ذخیره شد.` };
  }
  const aliases = { ...getUserSettings().contactAliases, [name]: number };
  updateUserSettings({ contactAliases: aliases });
  return { reply: `دسترسی نوشتن مخاطبین نبود؛ اما «${name}» در دفترچه داخلی NOVA ذخیره شد.` };
}

export async function executeSosCallTool(): Promise<McpToolResult> {
  const { emergencyPrimary, emergencyContacts } = getUserSettings();
  const target = emergencyPrimary || emergencyContacts[0];
  if (!target) {
    return { reply: 'هنوز مخاطب اضطراری تنظیم نکردی؛ از تنظیمات انتخابش کن.' };
  }
  if (novaNative.isAvailable()) {
    await novaNative.callContact(target.name, target.number);
    return { reply: `در حال تماس فوری با مخاطب اضطراری (${target.name})...`, allowContinuous: false };
  }
  window.location.href = `tel:${target.number}`;
  return { reply: `تماس اضطراری با ${target.name}`, allowContinuous: false };
}

export async function executeSosAlertTool(): Promise<McpToolResult> {
  const { emergencyPrimary, emergencyContacts, sosMessage } = getUserSettings();
  const recipients = [...emergencyContacts];
  if (emergencyPrimary && !recipients.some((c) => c.number === emergencyPrimary.number)) {
    recipients.unshift(emergencyPrimary);
  }
  if (recipients.length === 0) {
    return { reply: 'هیچ مخاطب اضطراری برای ارسال پیام SOS ثبت نشده است.' };
  }

  let locSuffix = '';
  if (novaNative.isAvailable()) {
    const loc = await novaNative.getLocation();
    if (loc.available && loc.lat !== undefined && loc.lng !== undefined) {
      locSuffix = `\nموقعیت من: https://maps.google.com/?q=${loc.lat},${loc.lng}`;
    }
    const fullMsg = `${sosMessage}${locSuffix}`;
    for (const c of recipients) {
      await novaNative.sendSms(c.name, fullMsg, { number: c.number, sendDirect: true });
    }
    if (emergencyPrimary) {
      await novaNative.callContact(emergencyPrimary.name, emergencyPrimary.number);
    }
    return {
      reply: `پیام اضطراری SOS برای ${recipients.length} مخاطب ارسال شد.`,
      allowContinuous: false,
    };
  }
  return { reply: 'حالت اضطراری SOS در نسخه اندروید فعال می‌شود.' };
}

export async function executeGlobalAccessibilityTool(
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
    | 'read_screen',
  targetText?: string
): Promise<McpToolResult> {
  if (!novaNative.isAvailable()) {
    return { reply: 'کنترل دسترسی‌پذیری فقط در نسخه اندروید فعال است.' };
  }

  const status = await novaNative.accessibilityAction({ action: 'status' });
  if (!status.enabled) {
    await novaNative.openSystemPanel('accessibility');
    return {
      reply: 'سرویس دسترسی‌پذیری NOVA هنوز فعال نیست؛ صفحه تنظیماتش را برایت باز کردم.',
      allowContinuous: false,
    };
  }

  if (kind === 'scroll_down' || kind === 'scroll_up') {
    await novaNative.accessibilityAction({
      action: 'scroll',
      direction: kind === 'scroll_up' ? 'up' : 'down',
    });
    return { reply: kind === 'scroll_up' ? 'اسکرول به بالا انجام شد.' : 'اسکرول به پایین انجام شد.' };
  }

  if (kind === 'click_node') {
    if (!targetText) return { reply: 'نام دکمه برای کلیک مشخص نشد.' };
    const res = await novaNative.accessibilityAction({ action: 'click', text: targetText });
    return {
      reply: res.ok ? `روی «${targetText}» زدم.` : `دکمه‌ای با متن «${targetText}» روی صفحه پیدا نشد.`,
    };
  }

  if (kind === 'read_screen') {
    const res = await novaNative.accessibilityAction({ action: 'dump' });
    try {
      const nodes = JSON.parse(res.tree || '[]') as { text?: string; desc?: string }[];
      const texts = nodes
        .map((n) => n.text || n.desc || '')
        .filter((t) => t.trim().length > 1)
        .slice(0, 6);
      if (texts.length === 0) return { reply: 'متنی روی صفحه فعلی خوانده نشد.' };
      return { reply: `متن‌های صفحه: ${texts.join('، ')}` };
    } catch {
      return { reply: 'امکان خواندن صفحه فعلی وجود نداشت.' };
    }
  }

  const res = await novaNative.accessibilityAction({ action: 'global', globalAction: kind });
  const labels: Record<string, string> = {
    screenshot: 'اسکرین‌شات گرفته شد.',
    lock: 'صفحه قفل شد.',
    back: 'برگشتم عقب.',
    home: 'رفتیم صفحه اصلی.',
    recents: 'برنامه‌های اخیر باز شد.',
    notifications: 'نوار اعلان‌ها باز شد.',
    quick_settings: 'تنظیمات سریع باز شد.',
  };
  return { reply: res.ok ? labels[kind] || 'انجام شد.' : 'اجرای این دستور روی نسخه اندروید شما ممکن نشد.' };
}

export async function executeNotificationsTool(clear = false): Promise<McpToolResult> {
  if (!novaNative.isAvailable()) {
    return { reply: 'خواندن اعلان‌ها فقط در نسخه اندروید فعال است.' };
  }
  const data = await novaNative.getNotifications();
  if (!data.connected) {
    await novaNative.openSystemPanel('notifications');
    return {
      reply: 'دسترسی خواندن اعلان‌ها برای NOVA فعال نیست؛ تنظیماتش را باز کردم.',
      allowContinuous: false,
    };
  }
  if (clear) {
    await novaNative.clearNotifications();
    return { reply: 'همه اعلان‌ها پاک شدند.' };
  }
  if (data.items.length === 0) {
    return { reply: 'هیچ اعلان خوانده‌نشده‌ای نداری.' };
  }
  const summary = data.items
    .slice(0, 3)
    .map((n) => `از ${n.app}: ${n.title}${n.text ? ` (${n.text})` : ''}`)
    .join(' — ');
  return { reply: `آخرین اعلان‌ها: ${summary}` };
}

export async function executeBatteryTool(): Promise<McpToolResult> {
  if (!novaNative.isAvailable()) {
    return { reply: 'وضعیت باتری در نسخه اندروید قابل خواندن است.' };
  }
  const b = await novaNative.getBatteryStatus();
  if (b.level < 0) return { reply: 'اطلاعات باتری در دسترس نیست.' };
  return {
    reply: `شارژ باتری الان ${b.level} درصد است${b.charging ? ' و در حال شارژ شدن است.' : '.'}`,
  };
}

export async function executeClipboardTool(action: 'read' | 'write', text?: string): Promise<McpToolResult> {
  if (!novaNative.isAvailable()) {
    return { reply: 'مدیریت کلیپبورد در نسخه اندروید فعال است.' };
  }
  const res = await novaNative.clipboardAction(action, text);
  if (action === 'write') {
    return { reply: `متن در کلیپبورد کپی شد.` };
  }
  return {
    reply: res.text ? `متن داخل کلیپبورد: ${res.text}` : 'کلیپبورد الان خالی است.',
  };
}

export async function executeRingerTool(mode: RingerModeType): Promise<McpToolResult> {
  if (!novaNative.isAvailable()) {
    return { reply: 'تغییر وضعیت صدا فقط در نسخه اندروید فعال است.' };
  }
  const res = await novaNative.setRingerMode(mode);
  if (res.needsPermission) {
    return { reply: 'لطفاً دسترسی مزاحم نشو (DND) را برای NOVA فعال کن.', allowContinuous: false };
  }
  const labels: Record<RingerModeType, string> = {
    silent: 'گوشی سایلنت شد.',
    vibrate: 'گوشی روی حالت ویبره رفت.',
    normal: 'صدای زنگ گوشی وصل شد.',
    dnd_on: 'حالت مزاحم نشو روشن شد.',
    dnd_off: 'حالت مزاحم نشو خاموش شد.',
  };
  return { reply: labels[mode] };
}

export async function executeBrightnessTool(
  action: 'up' | 'down' | 'set',
  percent?: number
): Promise<McpToolResult> {
  if (!novaNative.isAvailable()) {
    return { reply: 'کنترل نور صفحه فقط در نسخه اندروید فعال است.' };
  }
  const res = await novaNative.setBrightness(action, percent);
  if (res.needsPermission) {
    return { reply: 'لطفاً اجازه تغییر تنظیمات سیستم را برای نور صفحه به NOVA بده.', allowContinuous: false };
  }
  return { reply: `نور صفحه روی ${res.percent ?? 50} درصد تنظیم شد.` };
}

export async function executeConnectivityTool(
  target: 'wifi' | 'bluetooth' | 'data',
  enabled: boolean
): Promise<McpToolResult> {
  const labels = { wifi: 'وای‌فای', bluetooth: 'بلوتوث', data: 'دیتای موبایل' };
  if (!novaNative.isAvailable()) {
    return { reply: `تغییر وضعیت ${labels[target]} فقط در نسخه اندروید فعال است.` };
  }
  const res = await novaNative.toggleConnectivity(target, enabled);
  if (res.automated) {
    return { reply: `${labels[target]} ${enabled ? 'روشن' : 'خاموش'} شد.` };
  }
  return {
    reply: `پنل ${labels[target]} باز شد. برای تغییر خودکار، دسترسی‌پذیری NOVA را فعال کن.`,
    allowContinuous: false,
  };
}

export function executeSaveMemoryTool(key: string, value: string, raw: string): McpToolResult {
  memoryRoutineStore.saveMemory(key, value, raw);
  return { reply: `یادم موند! «${key}»: ${value}` };
}

export function executeRecallMemoryTool(query: string): McpToolResult | null {
  const found = memoryRoutineStore.searchMemory(query);
  if (!found) return null;
  return { reply: `یادم هست: ${found.rawText}` };
}

export async function executeRoutineTool(
  routineId: string,
  onStartFocus: (minutes: number) => void
): Promise<McpToolResult> {
  const routine = memoryRoutineStore.getRoutines().find((r) => r.id === routineId);
  if (!routine) return { reply: 'روتین پیدا نشد.' };

  for (const act of routine.actions) {
    if (act === 'DND_ON') await novaNative.setRingerMode('dnd_on');
    else if (act === 'BRIGHTNESS_10') await novaNative.setBrightness('set', 10);
    else if (act === 'MEDIA_PAUSE') await novaNative.controlMedia('pause');
    else if (act === 'MEDIA_PLAY') await novaNative.controlMedia('play');
    else if (act === 'ALARM_0730') await novaNative.setAlarm(7, 30, 'بیدارباش NOVA');
    else if (act === 'INSTANT_ON') updateUserSettings({ instantMode: true });
    else if (act === 'FOCUS_25') onStartFocus(25);
  }
  return { reply: `${routine.label} اجرا شد!` };
}

export function extractOtpFromSmsText(body: string): string | null {
  if (!/(کد|رمز|تایید|تأیید|otp|code|verification|پویا)/i.test(body)) return null;
  const normalized = body
    .replace(/[۰-۹]/g, (d) => String('۰۱۲۳۴۵۶۷۸۹'.indexOf(d)))
    .replace(/[٠-٩]/g, (d) => String('٠١٢٣٤٥٦٧٨٩'.indexOf(d)));
  const m = normalized.match(/\b(\d{4,8})\b/);
  return m ? m[1] : null;
}

export async function fetchRecentSmsList(
  threadLimit = 15
): Promise<Array<{ address: string; body: string; date: number; read?: boolean }>> {
  if (novaNative.isAvailable()) {
    const threads = await novaNative.getSmsThreads(threadLimit, 0);
    const allMsgs = await Promise.all(
      threads.slice(0, 12).map(async (t) => {
        const msgs = await novaNative.getThreadMessages(t.threadId, 0, 15);
        return msgs.map((m) => ({
          address: m.address || t.address,
          body: m.body,
          date: m.date,
          read: m.type !== 1 ? true : !t.unread,
        }));
      })
    );
    return allMsgs.flat().sort((a, b) => b.date - a.date);
  }
  try {
    const rawMap = window.localStorage.getItem('nova_mock_sms_messages_v1');
    if (!rawMap) return [];
    const map = JSON.parse(rawMap) as Record<string, Array<{ address: string; body: string; date: number; type?: number }>>;
    const rawThreads = window.localStorage.getItem('nova_mock_sms_threads_v1');
    const threadUnread = new Map<string, boolean>();
    if (rawThreads) {
      const threads = JSON.parse(rawThreads) as Array<{ threadId: string; unread?: boolean }>;
      for (const t of threads) threadUnread.set(t.threadId, Boolean(t.unread));
    }
    return Object.entries(map)
      .flatMap(([tid, list]) =>
        list.map((m) => ({
          address: m.address,
          body: m.body,
          date: m.date,
          read: m.type !== 1 ? true : !threadUnread.get(tid),
        }))
      )
      .sort((a, b) => b.date - a.date);
  } catch {
    return [];
  }
}

export async function executeReadUnreadSmsTool(): Promise<McpToolResult & { count: number }> {
  const list = await fetchRecentSmsList();
  const unread = list.filter((m) => m.read === false || !m.read).slice(0, 4);
  if (unread.length === 0) {
    return { count: 0, reply: 'در حال حاضر پیامک جدیدی در صندوق پیامک نیست.' };
  }
  const summary = unread
    .map((m) => `از ${m.address}: ${m.body.slice(0, 52).replace(/\s+/g, ' ')}`)
    .join(' | ');
  return {
    count: unread.length,
    reply: `${unread.length} پیامک اخیر: ${summary}`,
  };
}

export async function executeLatestOtpTool(): Promise<McpToolResult & { code?: string }> {
  const list = await fetchRecentSmsList();
  for (const m of list) {
    const code = extractOtpFromSmsText(m.body);
    if (code) {
      try {
        if (navigator.clipboard?.writeText) {
          await navigator.clipboard.writeText(code);
        }
      } catch {
        // Ignore clipboard errors in background context
      }
      return {
        code,
        reply: `آخرین کد تایید (${m.address}): ${code} — کپی شد.`,
      };
    }
  }
  return { reply: 'کد تایید فعالی در پیامک‌های اخیر پیدا نشد.' };
}

export function executePlanOverdueRescheduleTool(tasks: Task[]): {
  updates: Array<{ task: Task; newScheduledAt: string }>;
  reply: string;
} {
  const updates = planOverdueReschedule(tasks);
  if (updates.length === 0) {
    return { updates: [], reply: 'هیچ کار عقب‌افتاده زمان‌بندی‌شده‌ای نداری.' };
  }
  const preview = updates
    .slice(0, 3)
    .map((u) => {
      const d = new Date(u.newScheduledAt);
      const hh = String(d.getHours()).padStart(2, '0');
      const mm = String(d.getMinutes()).padStart(2, '0');
      return `«${u.task.title}» ← ساعت ${hh}:${mm}`;
    })
    .join('، ');
  return {
    updates,
    reply: `برای ${updates.length} کار عقب‌افتاده زمان پیشنهادی آماده شد: ${preview}`,
  };
}

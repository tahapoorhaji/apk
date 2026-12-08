import { novaNative } from '../android/novaNative';
import { getSecureAiApiKey, getUserSettings } from '../settings/userSettings';
import { memoryRoutineStore } from '../../data/repositories/MemoryRoutineStore';
import {
  executeBatteryTool,
  executeBrightnessTool,
  executeConnectivityTool,
  executeGlobalAccessibilityTool,
  executeRingerTool,
  executeSaveMemoryTool,
} from '../mcp/novaMcpRegistry';
import type { TaskPriority } from '../../domain/entities/Task';

export interface BrainCallbacks {
  createTask: (input: { title: string; priority: TaskPriority; scheduledAt?: string | null }) => Promise<boolean>;
  listActiveTasks: () => { title: string; priority: string; scheduledAt: string | null }[];
  onStep: (label: string) => void;
}

const SYSTEM_PROMPT = `تو NOVA هستی، یک دستیار هوشمند فارسی روی گوشی اندروید.
پاسخ‌هایت باید کوتاه، دقیق، محاوره‌ای و به زبان فارسی باشد.
وقتی برای انجام کار کاربر نیاز به ابزار (Tool) داری، فقط و فقط یک JSON با ساختار زیر برگردان:
{"tool": "TOOL_NAME", "args": {...}}
ابزارهای مجاز:
- create_task: {"title": string, "priority": "LOW"|"MEDIUM"|"HIGH"|"URGENT", "scheduledAt": ISO string|null}
- list_tasks: {}
- launch_app: {"appName": string}
- control_volume: {"action": "up"|"down"|"mute"|"set", "percent": number}
- control_media: {"action": "play"|"pause"|"next"|"previous"}
- toggle_connectivity: {"target": "wifi"|"bluetooth"|"data", "enabled": boolean}
- set_brightness: {"action": "up"|"down"|"set", "percent": number}
- set_ringer: {"mode": "silent"|"vibrate"|"normal"|"dnd_on"|"dnd_off"}
- set_alarm: {"hour": number, "minute": number, "message": string}
- battery_status: {}
- accessibility_dump: {}
- accessibility_click: {"text": string}
- accessibility_scroll: {"direction": "up"|"down"}
- save_memory: {"key": string, "value": string}
اگر نیازی به ابزار نیست یا کار تمام شد، پاسخ نهایی را به فارسی ساده (بدون JSON) بنویس.`;

function extractJsonTool(text: string): { tool: string; args: Record<string, unknown> } | null {
  const match = text.match(/\{[\s\S]*"tool"\s*:\s*"[^"]+"[\s\S]*\}/);
  if (!match) return null;
  try {
    const parsed = JSON.parse(match[0]) as { tool?: string; args?: Record<string, unknown> };
    if (parsed.tool) return { tool: parsed.tool, args: parsed.args || {} };
  } catch {
    return null;
  }
  return null;
}

async function callModel(messages: { role: 'system' | 'user' | 'assistant'; content: string }[]): Promise<string> {
  const { aiBrain } = getUserSettings();
  if (aiBrain.provider === 'none') {
    throw new Error('AI Brain غیرفعال است.');
  }
  const apiKey = await getSecureAiApiKey();

  if (aiBrain.provider === 'gemini') {
    if (!apiKey) throw new Error('کلید API جمنای تنظیم نشده است.');
    const model = aiBrain.model.trim() || 'gemini-2.5-flash';
    const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent?key=${encodeURIComponent(apiKey)}`;
    const promptText = messages.map((m) => `${m.role.toUpperCase()}: ${m.content}`).join('\n\n');
    const res = await fetch(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        contents: [{ parts: [{ text: promptText }] }],
        generationConfig: { temperature: 0.3, maxOutputTokens: 512 },
      }),
    });
    if (!res.ok) throw new Error(`خطای Gemini (${res.status})`);
    const data = (await res.json()) as {
      candidates?: { content?: { parts?: { text?: string }[] } }[];
    };
    return data.candidates?.[0]?.content?.parts?.[0]?.text?.trim() || '';
  }

  // OpenAI-compatible / OpenRouter / Local Ollama
  const base = (aiBrain.baseUrl.trim() || 'https://api.openai.com/v1').replace(/\/+$/, '');
  const model = aiBrain.model.trim() || 'gpt-4o-mini';
  const headers: Record<string, string> = { 'Content-Type': 'application/json' };
  if (apiKey) {
    headers.Authorization = `Bearer ${apiKey}`;
  }
  const res = await fetch(`${base}/chat/completions`, {
    method: 'POST',
    headers,
    body: JSON.stringify({ model, messages, temperature: 0.3, max_tokens: 512 }),
  });
  if (!res.ok) throw new Error(`خطای AI Endpoint (${res.status})`);
  const data = (await res.json()) as {
    choices?: { message?: { content?: string } }[];
  };
  return data.choices?.[0]?.message?.content?.trim() || '';
}

async function runTool(
  tool: string,
  args: Record<string, unknown>,
  cb: BrainCallbacks
): Promise<string> {
  // گارد ایمنی برای اقدامات حساس/مالی
  const rawArgs = JSON.stringify(args);
  if (/پرداخت|خرید|انتقال وجه|حذف همه|pay|transfer|delete/i.test(rawArgs)) {
    return 'BLOCKED_SAFETY: اقدامات مالی یا حذف حساس نیاز به تایید مستقیم کاربر دارند.';
  }

  switch (tool) {
    case 'create_task': {
      cb.onStep(`ثبت تسک «${String(args.title || '')}»...`);
      const ok = await cb.createTask({
        title: String(args.title || 'تسک جدید'),
        priority: (args.priority as TaskPriority) || 'MEDIUM',
        scheduledAt: (args.scheduledAt as string | null) ?? null,
      });
      return ok ? 'تسک ثبت شد.' : 'ثبت تسک ناموفق بود.';
    }
    case 'list_tasks': {
      cb.onStep('خواندن لیست تسک‌ها...');
      return JSON.stringify(cb.listActiveTasks().slice(0, 12));
    }
    case 'launch_app': {
      cb.onStep(`باز کردن ${String(args.appName || '')}...`);
      const res = await novaNative.launchApp(String(args.appName || ''));
      return res.launched ? `اپ ${res.appLabel} باز شد.` : 'اپ پیدا نشد.';
    }
    case 'control_volume': {
      cb.onStep('تنظیم صدا...');
      const r = await novaNative.controlVolume(
        (args.action as 'up' | 'down' | 'mute' | 'set') || 'up',
        typeof args.percent === 'number' ? args.percent : undefined
      );
      return `صدا روی ${r.percent}% تنظیم شد.`;
    }
    case 'control_media': {
      cb.onStep('کنترل پخش مدیا...');
      await novaNative.controlMedia((args.action as 'play' | 'pause' | 'next' | 'previous') || 'play_pause');
      return 'دستور مدیا اجرا شد.';
    }
    case 'toggle_connectivity': {
      cb.onStep(`تغییر ${String(args.target || 'wifi')}...`);
      const r = await executeConnectivityTool(
        (args.target as 'wifi' | 'bluetooth' | 'data') || 'wifi',
        Boolean(args.enabled)
      );
      return r.reply;
    }
    case 'set_brightness': {
      cb.onStep('تنظیم روشنایی...');
      const r = await executeBrightnessTool(
        (args.action as 'up' | 'down' | 'set') || 'set',
        typeof args.percent === 'number' ? args.percent : undefined
      );
      return r.reply;
    }
    case 'set_ringer': {
      cb.onStep('تغییر وضعیت زنگ...');
      const r = await executeRingerTool((args.mode as 'silent' | 'vibrate' | 'normal' | 'dnd_on' | 'dnd_off') || 'normal');
      return r.reply;
    }
    case 'set_alarm': {
      cb.onStep('تنظیم آلارم...');
      await novaNative.setAlarm(Number(args.hour ?? 8), Number(args.minute ?? 0), String(args.message || 'آلارم NOVA'));
      return 'آلارم تنظیم شد.';
    }
    case 'battery_status': {
      cb.onStep('بررسی باتری...');
      return (await executeBatteryTool()).reply;
    }
    case 'accessibility_dump': {
      cb.onStep('خواندن درخت صفحه...');
      const res = await novaNative.accessibilityAction({ action: 'dump' });
      return res.enabled ? (res.tree || '[]') : 'دسترسی‌پذیری غیرفعال است.';
    }
    case 'accessibility_click': {
      cb.onStep(`کلیک روی «${String(args.text || '')}»...`);
      const res = await executeGlobalAccessibilityTool('click_node', String(args.text || ''));
      return res.reply;
    }
    case 'accessibility_scroll': {
      cb.onStep('اسکرول صفحه...');
      const res = await executeGlobalAccessibilityTool(args.direction === 'up' ? 'scroll_up' : 'scroll_down');
      return res.reply;
    }
    case 'save_memory': {
      cb.onStep('ذخیره در حافظه...');
      return executeSaveMemoryTool(String(args.key || ''), String(args.value || ''), String(args.value || '')).reply;
    }
    default:
      return 'ابزار ناشناخته';
  }
}

export async function runNovaAgentBrain(userText: string, cb: BrainCallbacks): Promise<string> {
  const memories = memoryRoutineStore
    .getMemories()
    .slice(0, 15)
    .map((m) => `- ${m.key}: ${m.value}`)
    .join('\n');

  const messages: { role: 'system' | 'user' | 'assistant'; content: string }[] = [
    {
      role: 'system',
      content: memories
        ? `${SYSTEM_PROMPT}\n\nحافظه ذخیره‌شده کاربر:\n${memories}`
        : SYSTEM_PROMPT,
    },
    { role: 'user', content: userText },
  ];

  // حلقه عامل چندمرحله‌ای (حداکثر ۶ گام)
  for (let step = 0; step < 6; step++) {
    const reply = await callModel(messages);
    const toolCall = extractJsonTool(reply);
    if (!toolCall) {
      return reply || 'انجام شد.';
    }

    messages.push({ role: 'assistant', content: reply });
    const observation = await runTool(toolCall.tool, toolCall.args, cb);
    messages.push({
      role: 'user',
      content: `TOOL_RESULT (${toolCall.tool}): ${observation}\nحالا اگر مرحله بعدی لازم است ابزار بعدی را صدا بزن، وگرنه نتیجه نهایی را کوتاه به فارسی بگو.`,
    });
  }

  return 'عملیات چندمرحله‌ای انجام شد.';
}

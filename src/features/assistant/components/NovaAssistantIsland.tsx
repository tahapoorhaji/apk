import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import {
  Globe,
  Keyboard,
  Mic,
  Music,
  Pause,
  Play,
  PlusCircle,
  Send,
  SkipBack,
  SkipForward,
  Sparkles,
  Volume2,
  X,
} from 'lucide-react';
import { useNovaStore } from '../../../app/store';
import {
  createPersianRecognizer,
  fetchLiveSummary,
  findBestMatchingTask,
  isSpeechSupported,
  parseConfirmationReply,
  parsePersianCommand,
  speakPersian,
  type LiveRichResult,
  type PersianRecognizerHandle,
} from '../../../platform/speech/voiceAssistant';
import { resolveContextualFollowUp } from '../../../platform/speech/voicePipeline';
import {
  executeBatteryTool,
  executeBrightnessTool,
  executeClipboardTool,
  executeConnectivityTool,
  executeGlobalAccessibilityTool,
  executeNotificationsTool,
  executeRecallMemoryTool,
  executeRingerTool,
  executeRoutineTool,
  executeSaveContactTool,
  executeSaveMemoryTool,
  executeSosAlertTool,
  executeSosCallTool,
} from '../../../platform/mcp/novaMcpRegistry';
import { runNovaAgentBrain } from '../../../platform/ai/novaBrain';
import { formatJalaliDate, formatLocalTime, nowUtcIso } from '../../../core/utils/date';
import { soundEngine } from '../../../platform/audio/soundEngine';
import { haptics } from '../../../platform/haptics/haptics';
import { novaNative, type MediaStatus, type SocialAppType } from '../../../platform/android/novaNative';
import { getUserSettings } from '../../../platform/settings/userSettings';

interface NovaAssistantIslandProps {
  isOpen: boolean;
  isOverlayMode?: boolean;
  autoListen?: boolean;
  externalCommand?: { id: number; text: string } | null;
  onClose: () => void;
}

type AssistantPhase = 'idle' | 'listening' | 'thinking' | 'speaking' | 'confirm';

interface PendingConfirmation {
  kind: 'CALL' | 'SMS' | 'APP_MSG';
  app?: SocialAppType;
  contactName: string;
  phoneNumber: string;
  body: string;
  editing?: boolean;
}

export function NovaAssistantIsland({
  isOpen,
  isOverlayMode = false,
  autoListen = false,
  externalCommand = null,
  onClose,
}: NovaAssistantIslandProps) {
  const {
    tasks,
    gamification,
    islandMessage,
    createTask,
    completeTask,
    deleteTask,
    setTaskBlocked,
    createProject,
    setActivePage,
    exportBackup,
    showIsland,
    nextTurn,
    setPendingDialog,
    clearPendingDialog,
    setLastActionContext,
    getValidLastActionContext,
    addChatMessage,
  } = useNovaStore();

  const [mode, setMode] = useState<'VOICE' | 'TEXT'>('VOICE');
  const [isListening, setIsListening] = useState(false);
  const [phase, setPhase] = useState<AssistantPhase>('idle');
  const [liveTranscript, setLiveTranscript] = useState('');
  const [replyText, setReplyText] = useState('');
  const [fallbackRaw, setFallbackRaw] = useState<string | null>(null);
  const [richCard, setRichCard] = useState<LiveRichResult | null>(null);
  const [agentSteps, setAgentSteps] = useState<string[]>([]);
  const [pendingConfirm, setPendingConfirm] = useState<PendingConfirmation | null>(null);
  const [manualInput, setManualInput] = useState('');
  const [mediaStatus, setMediaStatus] = useState<MediaStatus>({ active: false });
  const [musicExpanded, setMusicExpanded] = useState(false);
  const recognizerRef = useRef<PersianRecognizerHandle | null>(null);
  const autoStartedRef = useRef(false);
  const instantTimerRef = useRef<number | null>(null);
  const relistenTimerRef = useRef<number | null>(null);
  const continuousWaitingRef = useRef(false);
  const pendingConfirmRef = useRef<PendingConfirmation | null>(null);

  useEffect(() => {
    pendingConfirmRef.current = pendingConfirm;
  }, [pendingConfirm]);

  const clearInstantTimer = () => {
    if (instantTimerRef.current !== null) {
      window.clearTimeout(instantTimerRef.current);
      instantTimerRef.current = null;
    }
  };

  const clearRelistenTimer = () => {
    if (relistenTimerRef.current !== null) {
      window.clearTimeout(relistenTimerRef.current);
      relistenTimerRef.current = null;
    }
  };

  const respond = (
    msg: string,
    allowContinuous = true,
    chatExtra?: { card?: LiveRichResult; steps?: string[] }
  ) => {
    const turnId = nextTurn();
    setPhase((prev) => (prev === 'confirm' ? 'confirm' : 'speaking'));
    setReplyText(msg);
    addChatMessage({
      role: 'nova',
      text: msg,
      card: chatExtra?.card,
      steps: chatExtra?.steps,
    });
    continuousWaitingRef.current = allowContinuous && getUserSettings().continuousMode;
    speakPersian(
      msg,
      () => {
        if (
          useNovaStore.getState().activeTurnId === turnId &&
          continuousWaitingRef.current &&
          isOpen &&
          mode === 'VOICE'
        ) {
          continuousWaitingRef.current = false;
          clearRelistenTimer();
          relistenTimerRef.current = window.setTimeout(() => {
            startListeningFlow(true);
          }, 450);
        }
      },
      turnId
    );
  };

  const executeIntent = async (spokenText: string) => {
    addChatMessage({ role: 'user', text: spokenText });

    // قانون شماره ۰: بررسی وضعیت انتظار مکالمه در Zustand (تایید صوتی یا خواندن متن کامل)
    const pendingDlg = useNovaStore.getState().pendingDialog;
    if (pendingDlg && Date.now() < pendingDlg.expiresAt) {
      const reply = parseConfirmationReply(spokenText);
      if (reply) {
        if (pendingDlg.type === 'READ_MORE') {
          clearPendingDialog();
          if (reply.action === 'confirm') {
            respond(String(pendingDlg.payload || ''), false);
          } else {
            setPhase('idle');
            respond('باشه، هر وقت سوالی داشتی بپرس.', false);
          }
          return;
        }
        if (pendingDlg.type === 'CONFIRM_ACTION') {
          const activeConfirm = pendingDlg.payload as PendingConfirmation;
          if (reply.action === 'confirm') {
            clearPendingDialog();
            await confirmPendingAction(activeConfirm);
            return;
          }
          if (reply.action === 'cancel') {
            clearInstantTimer();
            clearPendingDialog();
            setPendingConfirm(null);
            setPhase('idle');
            respond('لغو شد.');
            return;
          }
          if (reply.action === 'modify') {
            const updated = { ...activeConfirm, body: reply.newBody };
            setPendingConfirm(updated);
            setPendingDialog({
              type: 'CONFIRM_ACTION',
              payload: updated,
              prompt: `متن تغییر کرد به «${reply.newBody}». ارسال کنم؟`,
              expiresAt: Date.now() + 60_000,
            });
            setPhase('confirm');
            respond(`متن تغییر کرد به «${reply.newBody}». ارسال کنم؟`);
            return;
          }
        }
      }
    }

    // اگر در وضعیت انتظار تایید محلی هستیم
    const activeConfirm = pendingConfirmRef.current;
    if (activeConfirm) {
      const reply = parseConfirmationReply(spokenText);
      if (reply) {
        if (reply.action === 'confirm') {
          await confirmPendingAction(activeConfirm);
          return;
        }
        if (reply.action === 'cancel') {
          clearInstantTimer();
          setPendingConfirm(null);
          setPhase('idle');
          respond('لغو شد.');
          return;
        }
        if (reply.action === 'modify') {
          const updated = { ...activeConfirm, body: reply.newBody };
          setPendingConfirm(updated);
          setPhase('confirm');
          respond(`متن تغییر کرد به «${reply.newBody}». ارسال کنم؟`);
          return;
        }
      }
    }

    setFallbackRaw(null);
    setRichCard(null);
    setAgentSteps([]);
    setPendingConfirm(null);
    setPhase('thinking');
    const contextFollowUp = resolveContextualFollowUp(spokenText, getValidLastActionContext());
    const intent = contextFollowUp ?? parsePersianCommand(spokenText);
    const activeTasks = tasks.filter(
      (t) => !t.parentTaskId && (t.status === 'INBOX' || t.status === 'PLANNED' || t.status === 'IN_PROGRESS')
    );

    switch (intent.type) {
      case 'CHITCHAT': {
        respond(intent.reply);
        break;
      }

      case 'CAPABILITIES': {
        respond(
          'می‌تونم زنگ بزنم، پیامک بفرستم، اپ و سایت باز کنم، تو گوگل و یوتیوب بگردم، حساب‌وکتاب کنم، تایمر بذارم و تسک‌هات رو مدیریت کنم.'
        );
        break;
      }

      case 'COMPLETE_TASK_FUZZY': {
        const match = findBestMatchingTask(activeTasks, intent.query);
        if (!match) {
          respond(`تسک فعالی شبیه «${intent.query}» پیدا نکردم.`);
          return;
        }
        await completeTask(match.id);
        respond(`ایول! «${match.title}» تیک خورد و امتیازت اضافه شد.`);
        break;
      }

      case 'DELETE_TASK_FUZZY': {
        const match = findBestMatchingTask(tasks, intent.query);
        if (!match) {
          respond(`تسکی شبیه «${intent.query}» برای حذف پیدا نشد.`);
          return;
        }
        await deleteTask(match.id);
        respond(`«${match.title}» حذف شد.`);
        break;
      }

      case 'BLOCK_TASK_FUZZY': {
        const match = findBestMatchingTask(activeTasks, intent.query);
        if (!match) {
          respond(`تسک فعالی شبیه «${intent.query}» پیدا نشد.`);
          return;
        }
        await setTaskBlocked(match.id, 'WAITING', { reason: intent.reason });
        respond(`«${match.title}» رفت تو انتظار و استریکت محفوظ موند.`);
        break;
      }

      case 'CREATE_TASK': {
        await createTask({
          title: intent.title,
          priority: intent.priority,
          scheduledAt: intent.scheduledAt,
        });
        if (intent.ambiguousTime) {
          respond(`باشه، «${intent.title}» رو برای ساعت ۹ صبح ثبت کردم. اگه ساعت دیگه‌ای مدنظرته بگو.`);
        } else {
          respond(`باشه، «${intent.title}» رو برات ثبت کردم.`);
        }
        break;
      }

      case 'CREATE_PROJECT': {
        await createProject({ title: intent.title, color: '#10b981' });
        respond(`پروژه «${intent.title}» ساخته شد.`);
        break;
      }

      case 'READ_TODAY': {
        const msg =
          activeTasks.length === 0
            ? 'هیچ ماموریت فعالی نداری. امروز آزادتری!'
            : `الان ${activeTasks.length} ماموریت فعال داری. مهم‌ترینش «${activeTasks[0].title}» هست.`;
        respond(msg);
        break;
      }

      case 'READ_STATS': {
        respond(
          `الان سطح ${gamification.level} هستی با ${gamification.xp} امتیاز و استریک ${gamification.streak} روزه.`
        );
        break;
      }

      case 'START_TIMER': {
        if (novaNative.isAvailable() && (intent.native || isOverlayMode)) {
          const secs = intent.seconds ?? intent.minutes * 60;
          await novaNative.setTimer(secs, 'تایمر NOVA');
          respond(`تایمر ${intent.seconds ? `${intent.seconds} ثانیه` : `${intent.minutes} دقیقه`} روی گوشی تنظیم شد.`);
        } else {
          setActivePage('FOCUS');
          respond(`رفتیم اتاق فوکوس برای ${intent.minutes} دقیقه تمرکز.`);
        }
        break;
      }

      case 'SET_ALARM': {
        if (novaNative.isAvailable()) {
          await novaNative.setAlarm(intent.hour, intent.minute, intent.message);
          const hh = String(intent.hour).padStart(2, '0');
          const mm = String(intent.minute).padStart(2, '0');
          respond(`آلارم برای ساعت ${hh}:${mm} تنظیم شد.`);
        } else {
          respond('تنظیم آلارم گوشی فقط در نسخه اندروید فعال است.');
        }
        break;
      }

      case 'TOGGLE_FLASHLIGHT': {
        if (novaNative.isAvailable()) {
          try {
            const res = await novaNative.toggleFlashlight(intent.enabled);
            setLastActionContext({ domain: 'FLASHLIGHT', lastState: res.enabled ? 'on' : 'off' });
            respond(res.enabled ? 'چراغ قوه روشن شد.' : 'چراغ قوه خاموش شد.');
          } catch {
            respond('امکان تغییر وضعیت چراغ قوه وجود ندارد.');
          }
        } else {
          respond('کنترل چراغ قوه فقط در نسخه اندروید فعال است.');
        }
        break;
      }

      case 'SYSTEM_PANEL': {
        if (novaNative.isAvailable()) {
          await novaNative.openSystemPanel(intent.panel);
          respond(`پنل ${intent.label} باز شد.`);
        } else {
          respond(`پنل ${intent.label} فقط در نسخه اندروید باز می‌شود.`);
        }
        break;
      }

      case 'NAVIGATE': {
        setActivePage(intent.page);
        respond('انجام شد.');
        window.setTimeout(onClose, 700);
        break;
      }

      case 'TIME_DATE': {
        const now = nowUtcIso();
        respond(`ساعت ${formatLocalTime(now)} هست و امروز ${formatJalaliDate(now)}.`);
        break;
      }

      case 'CALCULATE': {
        respond(`جوابش میشه ${intent.result}.`);
        break;
      }

      case 'EXPORT_BACKUP': {
        await exportBackup();
        respond('فایل بکاپ اطلاعاتت ذخیره شد.');
        break;
      }

      case 'CALL_CONTACT': {
        if (novaNative.isAvailable()) {
          try {
            let contactName = intent.name;
            let phoneNumber = intent.phoneNumber || '';

            if (!phoneNumber) {
              const lookup = await novaNative.lookupContact(intent.name);
              if (!lookup.matched || !lookup.number) {
                const candidateNames = (lookup.candidates || []).map((c) => c.name).filter(Boolean);
                if (candidateNames.length > 0) {
                  respond(`مخاطب «${intent.name}» دقیق پیدا نشد. منظورت کدوم بود؟ ${candidateNames.join('، ')}`);
                } else {
                  respond(`مخاطبی به اسم «${intent.name}» پیدا نکردم.`);
                }
                return;
              }
              contactName = lookup.name || intent.name;
              phoneNumber = lookup.number;
            }
            setLastActionContext({ domain: 'CONTACT', targetName: contactName, targetId: phoneNumber });

            const action: PendingConfirmation = {
              kind: 'CALL',
              contactName,
              phoneNumber,
              body: '',
            };
            setPendingConfirm(action);
            setPhase('confirm');

            if (getUserSettings().instantMode) {
              respond(`در حال تماس با ${contactName}...`);
              clearInstantTimer();
              instantTimerRef.current = window.setTimeout(() => {
                setPendingConfirm(null);
                void novaNative.callContact(contactName, phoneNumber).then((res) => {
                  if (res.matched) showIsland(`تماس با ${res.name || contactName}`);
                });
              }, 1500);
            } else {
              const q = `آیا با ${contactName} تماس بگیرم؟`;
              setPendingDialog({
                type: 'CONFIRM_ACTION',
                payload: action,
                prompt: q,
                expiresAt: Date.now() + 60_000,
              });
              respond(q);
            }
          } catch {
            respond('دسترسی مخاطبین داده نشد.');
          }
        } else {
          respond(`در حال آماده‌سازی تماس با «${intent.name}»...`);
          showIsland(`تماس با ${intent.name}`);
          window.location.href = intent.phoneNumber ? `tel:${intent.phoneNumber}` : 'tel:';
        }
        break;
      }

      case 'SEND_SMS': {
        if (novaNative.isAvailable()) {
          try {
            const lookup = intent.recipient
              ? await novaNative.lookupContact(intent.recipient)
              : { matched: false };
            const contactName = lookup.name || intent.recipient || 'مخاطب';
            const phoneNumber = lookup.number || '';
            const action: PendingConfirmation = {
              kind: 'SMS',
              contactName,
              phoneNumber,
              body: intent.body,
            };
            setPendingConfirm(action);
            setPhase('confirm');

            if (getUserSettings().instantMode && phoneNumber && intent.body) {
              respond(`در حال ارسال پیامک به ${contactName}...`);
              clearInstantTimer();
              instantTimerRef.current = window.setTimeout(() => {
                setPendingConfirm(null);
                void novaNative
                  .sendSms(contactName, intent.body, { number: phoneNumber, sendDirect: true })
                  .then((res) => {
                    if (res.sentDirect) showIsland(`پیامک به ${contactName} ارسال شد`);
                  });
              }, 1500);
            } else {
              const q = `پیامک برای ${contactName} آماده است. تأیید می‌کنی؟`;
              setPendingDialog({
                type: 'CONFIRM_ACTION',
                payload: action,
                prompt: q,
                expiresAt: Date.now() + 60_000,
              });
              respond(q);
            }
          } catch {
            respond('امکان دسترسی به مخاطبین وجود ندارد.');
          }
        } else {
          respond(`در حال باز کردن پیامک برای ${intent.recipient || 'مخاطب'}...`);
          const bodyParam = intent.body ? `?body=${encodeURIComponent(intent.body)}` : '';
          window.location.href = `sms:${bodyParam}`;
        }
        break;
      }

      case 'SEND_APP_MESSAGE': {
        const LABELS: Record<string, string> = {
          whatsapp: 'واتساپ',
          telegram: 'تلگرام',
          eitaa: 'ایتا',
          bale: 'بله',
          soroush: 'سروش+',
          rubika: 'روبیکا',
          shad: 'شاد',
          gap: 'گپ',
          igap: 'آیگپ',
          instagram: 'اینستاگرام',
        };
        const appLabel = LABELS[intent.app] || intent.app;
        if (novaNative.isAvailable()) {
          const lookup = intent.recipient
            ? await novaNative.lookupContact(intent.recipient)
            : { matched: false };
          const appAction: PendingConfirmation = {
            kind: 'APP_MSG',
            app: intent.app,
            contactName: lookup.name || intent.recipient || 'مخاطب',
            phoneNumber: lookup.number || '',
            body: intent.body,
          };
          const q = `پیام ${appLabel} برای ${appAction.contactName} آماده است. ارسال کنم؟`;
          setPendingConfirm(appAction);
          setPendingDialog({
            type: 'CONFIRM_ACTION',
            payload: appAction,
            prompt: q,
            expiresAt: Date.now() + 60_000,
          });
          setPhase('confirm');
          respond(q);
        } else {
          respond(`ارسال پیام در ${appLabel} فقط در نسخه اندروید فعال است.`);
        }
        break;
      }

      case 'OPEN_APP': {
        if (novaNative.isAvailable()) {
          const res = await novaNative.launchApp(intent.appName);
          if (res.launched) {
            respond(`${res.appLabel || intent.appName} باز شد.`);
          } else {
            respond(`اپلیکیشن «${intent.appName}» روی گوشی پیدا نشد.`);
          }
        } else if (intent.url) {
          respond(`در حال باز کردن ${intent.appName}...`);
          window.location.href = intent.url;
        } else {
          respond(`باز کردن مستقیم اپ «${intent.appName}» فقط در نسخه اندروید ممکن است.`);
        }
        break;
      }

      case 'OPEN_WEBSITE': {
        respond(`در حال باز کردن سایت ${intent.siteName}...`);
        window.open(intent.url, '_blank');
        break;
      }

      case 'SITE_SEARCH': {
        const q = encodeURIComponent(intent.query);
        let url = '';
        let label = '';
        switch (intent.site) {
          case 'divar':
            url = `https://divar.ir/s/tehran?q=${q}`;
            label = `جستجو در دیوار برای «${intent.query}»...`;
            break;
          case 'digikala':
            url = `https://www.digikala.com/search/?q=${q}`;
            label = `جستجو در دیجیکالا برای «${intent.query}»...`;
            break;
          case 'torob':
            url = `https://torob.com/search/?query=${q}`;
            label = `مقایسه قیمت در ترب برای «${intent.query}»...`;
            break;
          case 'aparat':
            url = `https://www.aparat.com/search/${q}`;
            label = `جستجو در آپارات برای «${intent.query}»...`;
            break;
          case 'youtube':
            url = `https://www.youtube.com/results?search_query=${q}`;
            label = `جستجو در یوتیوب برای «${intent.query}»...`;
            break;
          case 'snapp':
            url = 'https://app.snapp.taxi/';
            label = intent.query ? `در حال باز کردن اسنپ به مقصد ${intent.query}...` : 'در حال باز کردن اسنپ...';
            break;
          case 'maps':
            url = `google.navigation:q=${q}`;
            label = `شروع مسیریابی گوگل مپس به ${intent.query}...`;
            break;
        }
        respond(label);
        window.open(url, '_blank');
        break;
      }

      case 'UI_MACRO': {
        if (!novaNative.isAvailable()) {
          respond('اجرای ماکروی خودکار اپ‌ها فقط در نسخه اندروید فعال است.');
          break;
        }
        const res = await novaNative.runUiMacro({
          macroName: intent.macroName,
          query: intent.query,
        });
        if (res.needsAccessibility) {
          respond('برای اجرای خودکار داخل اپ‌ها، سرویس دسترسی‌پذیری NOVA را در تنظیمات اندروید فعال کن.');
        } else {
          respond(res.message || (res.ok ? 'ماکرو اجرا شد.' : 'امکان اجرای ماکرو نبود.'));
        }
        break;
      }

      case 'WEB_SEARCH': {
        const url =
          intent.engine === 'youtube'
            ? `https://www.youtube.com/results?search_query=${encodeURIComponent(intent.query)}`
            : `https://www.google.com/search?q=${encodeURIComponent(intent.query)}`;
        respond(`دارم دنبال «${intent.query}» می‌گردم...`);
        window.open(url, '_blank');
        break;
      }

      case 'SAVE_CONTACT': {
        const res = await executeSaveContactTool(intent.name, intent.number);
        respond(res.reply, res.allowContinuous ?? true);
        break;
      }

      case 'SOS_CALL': {
        const res = await executeSosCallTool();
        respond(res.reply, res.allowContinuous ?? false);
        break;
      }

      case 'SOS_ALERT': {
        const res = await executeSosAlertTool();
        respond(res.reply, res.allowContinuous ?? false);
        break;
      }

      case 'GLOBAL_ACCESSIBILITY': {
        const res = await executeGlobalAccessibilityTool(intent.kind, intent.targetText);
        respond(res.reply, res.allowContinuous ?? true);
        break;
      }

      case 'READ_NOTIFICATIONS': {
        const res = await executeNotificationsTool(Boolean(intent.clear));
        respond(res.reply, res.allowContinuous ?? true);
        break;
      }

      case 'BATTERY_STATUS': {
        const res = await executeBatteryTool();
        respond(res.reply);
        break;
      }

      case 'CLIPBOARD_ACTION': {
        const res = await executeClipboardTool(intent.action, intent.text);
        respond(res.reply);
        break;
      }

      case 'RINGER_MODE': {
        const res = await executeRingerTool(intent.mode);
        respond(res.reply, res.allowContinuous ?? true);
        break;
      }

      case 'BRIGHTNESS_CONTROL': {
        const res = await executeBrightnessTool(intent.action, intent.percent);
        setLastActionContext({ domain: 'BRIGHTNESS', lastState: intent.action });
        respond(res.reply, res.allowContinuous ?? true);
        break;
      }

      case 'TOGGLE_CONNECTIVITY': {
        const res = await executeConnectivityTool(intent.target, intent.enabled);
        if (intent.target === 'bluetooth') {
          setLastActionContext({ domain: 'BLUETOOTH', lastState: intent.enabled ? 'on' : 'off' });
        } else if (intent.target === 'wifi') {
          setLastActionContext({ domain: 'WIFI', lastState: intent.enabled ? 'on' : 'off' });
        }
        respond(res.reply, res.allowContinuous ?? true);
        break;
      }

      case 'SAVE_MEMORY': {
        const res = executeSaveMemoryTool(intent.key, intent.value, intent.raw);
        respond(res.reply);
        break;
      }

      case 'RECALL_MEMORY': {
        const res = executeRecallMemoryTool(intent.query);
        respond(res ? res.reply : 'چیزی در این مورد به خاطر ندارم.');
        break;
      }

      case 'RUN_ROUTINE': {
        const res = await executeRoutineTool(intent.routineId, () => setActivePage('FOCUS'));
        respond(res.reply);
        break;
      }

      case 'VOLUME_CONTROL': {
        if (novaNative.isAvailable()) {
          const res = await novaNative.controlVolume(intent.action, intent.percent);
          setLastActionContext({ domain: 'VOLUME', lastState: String(res.percent) });
          const msg =
            intent.action === 'mute'
              ? 'صدا قطع شد.'
              : intent.action === 'unmute'
                ? 'صدا وصل شد.'
                : `صدای رسانه روی ${res.percent} درصد تنظیم شد.`;
          respond(msg);
        } else {
          respond('کنترل صدای گوشی فقط در نسخه اندروید فعال است.');
        }
        break;
      }

      case 'MEDIA_CONTROL': {
        if (novaNative.isAvailable()) {
          await novaNative.controlMedia(intent.action);
          setLastActionContext({ domain: 'MEDIA', lastState: intent.action });
          respond(
            intent.action === 'next'
              ? 'رفتیم آهنگ بعدی.'
              : intent.action === 'previous'
                ? 'برگشتیم آهنگ قبلی.'
                : 'وضعیت پخش تغییر کرد.'
          );
        } else {
          respond('کنترل پخش‌کننده مدیا فقط در نسخه اندروید فعال است.');
        }
        break;
      }

      case 'KNOWLEDGE_QUERY': {
        const card = await fetchLiveSummary(intent.query);
        if (card) {
          setRichCard(card);
          setLastActionContext({ domain: 'WIKIPEDIA', targetName: card.title });
          if (card.fullText) {
            setPendingDialog({
              type: 'READ_MORE',
              payload: card.fullText,
              prompt: 'توضیحش بلنده، می‌خوای کاملشو برات بخونم؟',
              expiresAt: Date.now() + 45_000,
            });
            respond(`${card.summary} توضیحش بلنده، می‌خوای کاملشو برات بخونم؟`, true, { card });
          } else {
            respond(card.summary, true, { card });
          }
        } else {
          respond(`دارم جواب «${intent.query}» رو تو گوگل برات میارم...`);
          window.open(`https://www.google.com/search?q=${encodeURIComponent(intent.query)}`, '_blank');
        }
        break;
      }

      case 'SYSTEM_ACTION': {
        respond(`دستور سیستمی «${intent.actionName}» شناسایی شد.`);
        break;
      }

      case 'WEATHER': {
        const card = await fetchLiveSummary('آب و هوای تهران');
        if (card) {
          setRichCard(card);
          respond(card.summary);
        } else {
          respond('برای آب‌وهوای زنده اینترنت لازمه؛ می‌خوای تو گوگل برات بیارم؟');
          setFallbackRaw('آب و هوای امروز');
        }
        break;
      }

      case 'FALLBACK': {
        const memHit = executeRecallMemoryTool(intent.raw);
        if (memHit) {
          respond(memHit.reply);
          break;
        }
        const { aiBrain } = getUserSettings();
        if (aiBrain.provider !== 'none') {
          try {
            const reply = await runNovaAgentBrain(intent.raw, {
              createTask,
              listActiveTasks: () =>
                activeTasks.map((t) => ({
                  title: t.title,
                  priority: t.priority,
                  scheduledAt: t.scheduledAt ?? null,
                })),
              onStep: (label) => setAgentSteps((prev) => [...prev.slice(-3), label]),
            });
            respond(reply);
            break;
          } catch (err) {
            setFallbackRaw(intent.raw);
            respond(err instanceof Error ? err.message : 'خطا در اتصال به مغز هوش مصنوعی.');
            break;
          }
        }
        setFallbackRaw(intent.raw);
        respond('دقیق متوجه نشدم چیکار کنم؛ تو گوگل بگردم یا به عنوان تسک ثبتش کنم؟');
        break;
      }
    }
  };

  const startListeningFlow = useCallback((isAutoRelisten = false) => {
    if (!isSpeechSupported()) {
      setMode('TEXT');
      setReplyText('مرورگر این دستگاه از میکروفون وب پشتیبانی نمی‌کند؛ اینجا تایپ کن.');
      return;
    }

    clearRelistenTimer();
    clearInstantTimer();
    nextTurn();
    void novaNative.stopSpeaking();
    setLiveTranscript('');
    if (!isAutoRelisten) {
      setReplyText('');
      setRichCard(null);
    }
    setFallbackRaw(null);
    setPendingConfirm(null);
    setPhase('listening');
    soundEngine.tap();
    void haptics.light();

    let silenceTimer: number | null = null;
    if (isAutoRelisten) {
      silenceTimer = window.setTimeout(() => {
        recognizerRef.current?.stop();
        setIsListening(false);
        setPhase(pendingConfirmRef.current ? 'confirm' : 'idle');
      }, 6500);
    }

    const rec = createPersianRecognizer({
      onInterim: (txt) => {
        if (silenceTimer) {
          window.clearTimeout(silenceTimer);
          silenceTimer = null;
        }
        setLiveTranscript(txt);
      },
      onFinal: (txt) => {
        if (silenceTimer) {
          window.clearTimeout(silenceTimer);
          silenceTimer = null;
        }
        setLiveTranscript(txt);
        setIsListening(false);
        void executeIntent(txt);
      },
      onError: (err) => {
        if (silenceTimer) {
          window.clearTimeout(silenceTimer);
          silenceTimer = null;
        }
        if (!isAutoRelisten) {
          setReplyText(err);
        }
        setIsListening(false);
        setPhase('idle');
      },
      onEnd: () => {
        if (silenceTimer) {
          window.clearTimeout(silenceTimer);
          silenceTimer = null;
        }
        setIsListening(false);
      },
    });

    if (rec) {
      recognizerRef.current = rec;
      setIsListening(true);
      rec.start();
    }
  }, [tasks, gamification, isOverlayMode]);

  // گوش دادن به اتمام پخش TTS نیتیو اندروید (فقط برای turnId فعال جهت جلوگیری از تداخل پاسخ قبلی)
  useEffect(() => {
    if (!novaNative.isAvailable()) return;
    return novaNative.addTtsPlaybackListeners({
      onState: (st, turnId) => {
        const activeTurn = useNovaStore.getState().activeTurnId;
        if (turnId !== undefined && turnId !== activeTurn) return;
        if (st === 'ended' && continuousWaitingRef.current && isOpen && mode === 'VOICE') {
          continuousWaitingRef.current = false;
          clearRelistenTimer();
          relistenTimerRef.current = window.setTimeout(() => {
            startListeningFlow(true);
          }, 450);
        }
      },
    });
  }, [isOpen, mode, startListeningFlow]);

  // وضعیت پخش‌کننده زنده موزیک در Dynamic Island
  useEffect(() => {
    if (!novaNative.isAvailable()) return;
    void novaNative.getMediaStatus().then(setMediaStatus);
    const unsub = novaNative.addMediaStateListener(setMediaStatus);
    const interval = window.setInterval(() => {
      void novaNative.getMediaStatus().then(setMediaStatus);
    }, 5000);
    return () => {
      unsub();
      window.clearInterval(interval);
    };
  }, []);

  // اجرای دستورات ارسالی از صفحه چت یا کتابچه قابلیت‌ها
  useEffect(() => {
    if (externalCommand?.text) {
      setLiveTranscript(externalCommand.text);
      void executeIntent(externalCommand.text);
    }
  }, [externalCommand?.id]);

  const toggleListening = () => {
    if (isListening) {
      recognizerRef.current?.stop();
      setIsListening(false);
      return;
    }
    startListeningFlow();
  };

  // شروع خودکار گوش دادن هنگام احضار به عنوان دستیار پیش‌فرض یا بیدارباش صوتی «نوا»
  useEffect(() => {
    if (isOpen && (isOverlayMode || autoListen) && !autoStartedRef.current) {
      autoStartedRef.current = true;
      const t = window.setTimeout(() => {
        startListeningFlow();
      }, 180);
      return () => window.clearTimeout(t);
    }
    if (!isOpen) {
      autoStartedRef.current = false;
      continuousWaitingRef.current = false;
      clearInstantTimer();
      clearRelistenTimer();
      void novaNative.releaseAudioSession();
    }
  }, [isOpen, isOverlayMode, autoListen, startListeningFlow]);

  const handleManualSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!manualInput.trim()) return;
    const text = manualInput.trim();
    setLiveTranscript(text);
    setManualInput('');
    await executeIntent(text);
  };

  const confirmPendingAction = async (overrideAction?: PendingConfirmation) => {
    clearInstantTimer();
    const action = overrideAction || pendingConfirm;
    if (!action) return;
    setPendingConfirm(null);

    if (action.kind === 'CALL') {
      const res = await novaNative.callContact(action.contactName, action.phoneNumber);
      if (res.matched) {
        respond(`در حال تماس با ${res.name || action.contactName}...`);
        showIsland(`تماس با ${res.name || action.contactName}`);
      } else {
        respond('تماس برقرار نشد.');
      }
      return;
    }

    if (action.kind === 'SMS') {
      const res = await novaNative.sendSms(action.contactName, action.body, {
        number: action.phoneNumber,
        sendDirect: true,
      });
      if (res.sentDirect) {
        respond(`پیامک به ${res.name || action.contactName} ارسال شد.`);
      } else {
        respond(`صفحه پیامک برای ${res.name || action.contactName} باز شد.`);
      }
      return;
    }

    if (action.kind === 'APP_MSG' && action.app) {
      const launched = await novaNative.sendAppMessage(
        action.app,
        action.phoneNumber,
        action.body
      );
      if (launched) {
        respond(`پیام در ${action.app} آماده ارسال شد.`);
      } else {
        respond('امکان باز کردن پیام‌رسان وجود ندارد.');
      }
    }
  };

  const phaseLabel =
    phase === 'listening'
      ? 'در حال شنیدن...'
      : phase === 'thinking'
        ? 'در حال پردازش...'
        : phase === 'speaking'
          ? 'پاسخ NOVA'
          : phase === 'confirm'
            ? 'نیاز به تأیید'
            : 'آماده';

  return (
    <>
      {isOpen && <div className="nova-assistant-aura" aria-hidden="true" />}
      <div className="dynamic-island-wrap">
        <AnimatePresence mode="wait">
          {isOpen ? (
            <motion.div
              key="assistant-expanded"
              className="assistant-island-expanded liquid-glass-refract"
              initial={{ opacity: 0, scale: 0.88, y: -16 }}
              animate={{ opacity: 1, scale: 1, y: 0 }}
              exit={{ opacity: 0, scale: 0.9, y: -12 }}
              transition={{ type: 'spring', stiffness: 420, damping: 30, mass: 0.8 }}
            >
              <div className="assistant-top-row">
                <div className="nova-brand-row">
                  <Sparkles size={16} color="var(--emerald-primary)" />
                  <span style={{ fontWeight: 800, fontSize: '0.88rem' }}>دستیار NOVA</span>
                  <span className="assistant-state-badge">{phaseLabel}</span>
                </div>
              <div style={{ display: 'flex', gap: 6 }}>
                <motion.button
                  whileTap={{ scale: 0.8 }}
                  className="icon-btn"
                  style={{ width: 30, height: 30 }}
                  onClick={() => {
                    soundEngine.tap();
                    setMode((m) => (m === 'VOICE' ? 'TEXT' : 'VOICE'));
                  }}
                  title="تغییر بین صوت و متن"
                >
                  {mode === 'VOICE' ? <Keyboard size={14} /> : <Mic size={14} />}
                </motion.button>
                <motion.button
                  whileTap={{ scale: 0.8, rotate: 90 }}
                  className="icon-btn"
                  style={{ width: 30, height: 30 }}
                  onClick={() => {
                    recognizerRef.current?.stop();
                    setIsListening(false);
                    onClose();
                  }}
                >
                  <X size={14} />
                </motion.button>
              </div>
            </div>

            <div className="assistant-transcript-box">
              {liveTranscript ? (
                <p className="transcript-live">«{liveTranscript}»</p>
              ) : (
                <p className="transcript-hint">
                  {isListening
                    ? 'گوش میدم... بگو: «سلام»، «ساعت چنده؟»، «تلگرام رو باز کن» یا «یادم بنداز...»'
                    : 'دکمه میکروفون رو بزن یا دستورت رو بنویس'}
                </p>
              )}
              {replyText && (
                <motion.div
                  initial={{ opacity: 0, y: 8, scale: 0.95 }}
                  animate={{ opacity: 1, y: 0, scale: 1 }}
                  className="assistant-reply"
                >
                  <Volume2 size={14} color="var(--emerald-primary)" />
                  <span>{replyText}</span>
                </motion.div>
              )}

              {agentSteps.length > 0 && (
                <div style={{ display: 'flex', flexWrap: 'wrap', gap: 5 }}>
                  {agentSteps.map((st, idx) => (
                    <span key={idx} className="assistant-state-badge" style={{ fontSize: '0.68rem' }}>
                      {st}
                    </span>
                  ))}
                </div>
              )}

              {/* کارت غنی اطلاعات زنده (آب‌وهوا، دانشنامه، قیمت‌ها) */}
              {richCard && (
                <motion.div
                  initial={{ opacity: 0, y: 8 }}
                  animate={{ opacity: 1, y: 0 }}
                  className="assistant-confirm-card"
                  style={{ maxHeight: 150, overflowY: 'auto' }}
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                    <strong style={{ fontSize: '0.84rem', color: 'var(--gold-metallic)' }}>{richCard.title}</strong>
                    <span style={{ fontSize: '0.68rem', color: 'var(--text-muted)' }}>{richCard.source}</span>
                  </div>
                  <p style={{ fontSize: '0.78rem', color: 'var(--text-primary)', lineHeight: 1.6 }}>
                    {richCard.summary}
                  </p>
                  <button
                    className="prio-pill active"
                    style={{ alignSelf: 'flex-start', display: 'inline-flex', alignItems: 'center', gap: 5 }}
                    onClick={() => window.open(richCard.url, '_blank')}
                  >
                    <Globe size={12} />
                    <span>مشاهده کامل</span>
                  </button>
                </motion.div>
              )}

              {/* دروازه تأیید امن برای تماس و پیامک/پیام‌رسان */}
              {pendingConfirm && (
                <motion.div
                  initial={{ opacity: 0, y: 8 }}
                  animate={{ opacity: 1, y: 0 }}
                  className="assistant-confirm-card"
                >
                  <div className="assistant-confirm-meta">
                    <strong>
                      {pendingConfirm.kind === 'CALL'
                        ? 'تماس تلفنی'
                        : pendingConfirm.kind === 'SMS'
                          ? 'ارسال پیامک'
                          : `ارسال پیام (${pendingConfirm.app})`}
                    </strong>
                    <span>
                      مخاطب: {pendingConfirm.contactName}
                      {pendingConfirm.phoneNumber ? ` (${pendingConfirm.phoneNumber})` : ''}
                    </span>
                    {pendingConfirm.kind !== 'CALL' && (
                      pendingConfirm.editing ? (
                        <input
                          className="quick-input"
                          style={{ marginTop: 4 }}
                          value={pendingConfirm.body}
                          onChange={(e) =>
                            setPendingConfirm((prev) =>
                              prev ? { ...prev, body: e.target.value } : null
                            )
                          }
                        />
                      ) : (
                        <span>متن: «{pendingConfirm.body || 'بدون متن'}»</span>
                      )
                    )}
                  </div>
                  <div className="assistant-confirm-actions">
                    <button
                      className="btn-emerald"
                      style={{ padding: '8px 12px', fontSize: '0.8rem' }}
                      onClick={() => void confirmPendingAction()}
                    >
                      تأیید و ارسال
                    </button>
                    {pendingConfirm.kind !== 'CALL' && (
                      <button
                        className="btn-ghost"
                        style={{ padding: '8px 10px', fontSize: '0.78rem' }}
                        onClick={() =>
                          setPendingConfirm((prev) =>
                            prev ? { ...prev, editing: !prev.editing } : null
                          )
                        }
                      >
                        {pendingConfirm.editing ? 'ذخیره' : 'ویرایش'}
                      </button>
                    )}
                    <button
                      className="btn-ghost"
                      style={{ padding: '8px 10px', fontSize: '0.78rem' }}
                      onClick={() => {
                        clearInstantTimer();
                        setPendingConfirm(null);
                        setPhase('idle');
                        respond('لغو شد.');
                      }}
                    >
                      لغو
                    </button>
                  </div>
                </motion.div>
              )}

              {/* گزینه‌های هوشمند وقتی دستور مبهم است (مثل سیری و جمنای) */}
              {fallbackRaw && (
                <div style={{ display: 'flex', gap: 8, marginTop: 6 }}>
                  <button
                    className="prio-pill active"
                    style={{ display: 'inline-flex', alignItems: 'center', gap: 5 }}
                    onClick={() => {
                      window.open(`https://www.google.com/search?q=${encodeURIComponent(fallbackRaw)}`, '_blank');
                      setFallbackRaw(null);
                    }}
                  >
                    <Globe size={13} />
                    <span>جستجو در گوگل</span>
                  </button>
                  <button
                    className="prio-pill"
                    style={{ display: 'inline-flex', alignItems: 'center', gap: 5 }}
                    onClick={async () => {
                      await createTask({ title: fallbackRaw, priority: 'MEDIUM', scheduledAt: null });
                      setFallbackRaw(null);
                      respond(`«${fallbackRaw}» به عنوان تسک ثبت شد.`);
                    }}
                  >
                    <PlusCircle size={13} />
                    <span>ثبت به عنوان تسک</span>
                  </button>
                </div>
              )}
            </div>

            {mode === 'VOICE' ? (
              <div className="assistant-voice-stage">
                {isListening && (
                  <div className="voice-waves">
                    {[0, 1, 2, 3, 4].map((i) => (
                      <motion.span
                        key={i}
                        className="wave-bar"
                        animate={{ scaleY: [0.3, 1.5, 0.4] }}
                        transition={{
                          repeat: Infinity,
                          duration: 0.55,
                          delay: i * 0.09,
                          ease: 'easeInOut',
                        }}
                      />
                    ))}
                  </div>
                )}

                <motion.button
                  whileHover={{ scale: 1.08 }}
                  whileTap={{ scale: 0.82 }}
                  className={`assistant-mic-orb ${isListening ? 'listening' : ''}`}
                  onClick={toggleListening}
                >
                  <Mic size={22} />
                </motion.button>
              </div>
            ) : (
              <form className="quick-add-row" onSubmit={handleManualSubmit}>
                <input
                  autoFocus
                  className="quick-input"
                  placeholder="هر چی می‌خوای بگو یا بپرس..."
                  value={manualInput}
                  onChange={(e) => setManualInput(e.target.value)}
                />
                <motion.button whileTap={{ scale: 0.82 }} type="submit" className="quick-submit">
                  <Send size={16} />
                </motion.button>
              </form>
            )}
          </motion.div>
        ) : islandMessage ? (
          <motion.div
            key="island-toast"
            initial={{ opacity: 0, y: -16, scale: 0.88 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: -12, scale: 0.9 }}
            transition={{ type: 'spring', stiffness: 440, damping: 28, mass: 0.75 }}
            className="dynamic-island liquid-glass-refract"
          >
            <Sparkles size={15} color="var(--emerald-primary)" />
            <span>{islandMessage}</span>
          </motion.div>
        ) : mediaStatus.active ? (
          <motion.div
            key="island-music"
            initial={{ opacity: 0, y: -14, scale: 0.9 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: -12, scale: 0.9 }}
            transition={{ type: 'spring', stiffness: 420, damping: 28 }}
            className={musicExpanded ? 'assistant-island-expanded liquid-glass-refract' : 'music-island-pill liquid-glass-refract'}
            onClick={() => {
              if (!musicExpanded) setMusicExpanded(true);
            }}
          >
            {musicExpanded ? (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                <div className="assistant-top-row">
                  <div className="nova-brand-row">
                    <Music size={16} color="var(--emerald-primary)" />
                    <span style={{ fontWeight: 700, fontSize: '0.84rem' }}>در حال پخش</span>
                  </div>
                  <button
                    className="icon-btn"
                    style={{ width: 28, height: 28 }}
                    onClick={(e) => {
                      e.stopPropagation();
                      setMusicExpanded(false);
                    }}
                  >
                    <X size={13} />
                  </button>
                </div>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
                  <strong style={{ fontSize: '0.9rem' }}>{mediaStatus.title || 'موزیک'}</strong>
                  {mediaStatus.artist && (
                    <span style={{ fontSize: '0.75rem', color: 'var(--text-secondary)' }}>
                      {mediaStatus.artist}
                    </span>
                  )}
                </div>
                <div style={{ display: 'flex', justifyContent: 'center', gap: 14 }}>
                  <button
                    className="icon-btn"
                    onClick={(e) => {
                      e.stopPropagation();
                      void novaNative.controlMedia('previous');
                    }}
                  >
                    <SkipForward size={16} />
                  </button>
                  <button
                    className="assistant-mic-orb"
                    style={{ width: 42, height: 42 }}
                    onClick={(e) => {
                      e.stopPropagation();
                      void novaNative.controlMedia(mediaStatus.isPlaying ? 'pause' : 'play');
                    }}
                  >
                    {mediaStatus.isPlaying ? <Pause size={18} /> : <Play size={18} />}
                  </button>
                  <button
                    className="icon-btn"
                    onClick={(e) => {
                      e.stopPropagation();
                      void novaNative.controlMedia('next');
                    }}
                  >
                    <SkipBack size={16} />
                  </button>
                </div>
              </div>
            ) : (
              <>
                <Music size={14} color="var(--emerald-primary)" />
                <span
                  style={{
                    fontSize: '0.76rem',
                    fontWeight: 600,
                    overflow: 'hidden',
                    textOverflow: 'ellipsis',
                    whiteSpace: 'nowrap',
                  }}
                >
                  {mediaStatus.title || 'موزیک'}
                </span>
                {mediaStatus.isPlaying && (
                  <div className="music-eq">
                    {[0, 1, 2].map((i) => (
                      <motion.span
                        key={i}
                        className="music-eq-bar"
                        animate={{ scaleY: [0.35, 1, 0.45] }}
                        transition={{ repeat: Infinity, duration: 0.6, delay: i * 0.14 }}
                      />
                    ))}
                  </div>
                )}
              </>
            )}
          </motion.div>
        ) : null}
      </AnimatePresence>
      </div>
    </>
  );
}
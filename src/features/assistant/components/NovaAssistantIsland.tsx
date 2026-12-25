import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import { Button, Glass, Input, Spinner } from 'glisse';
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
import { SquircleCard } from '../../../design-system/components/SquircleCard';
import { UnifiedVoiceOrb } from '../../../design-system/components/UnifiedVoiceOrb';
import { ShimmerTranscript } from '../../../design-system/components/ShimmerTranscript';
import { islandSpring } from '../../../design-system/motion';
import { useNovaStore } from '../../../app/store';
import {
  fetchLiveSummary,
  findBestMatchingTask,
  isSpeechSupported,
  parseConfirmationReply,
  parsePersianCommand,
  speakPersian,
  type LiveRichResult,
} from '../../../platform/speech/voiceAssistant';
import { voiceSessionManager } from '../../../platform/speech/voiceSessionManager';
import { resolveContextualFollowUp } from '../../../platform/speech/voicePipeline';
import {
  executeBatteryTool,
  executeBrightnessTool,
  executeClipboardTool,
  executeConnectivityTool,
  executeGlobalAccessibilityTool,
  executeLatestOtpTool,
  executeNotificationsTool,
  executePlanOverdueRescheduleTool,
  executeReadUnreadSmsTool,
  executeRecallMemoryTool,
  executeRingerTool,
  executeRoutineTool,
  executeSaveContactTool,
  executeSaveMemoryTool,
  executeSosAlertTool,
  executeSosCallTool,
} from '../../../platform/mcp/novaMcpRegistry';
import type { Task } from '../../../domain/entities/Task';
import { runNovaAgentBrain } from '../../../platform/ai/novaBrain';
import { formatJalaliDate, formatLocalTime, nowUtcIso } from '../../../core/utils/date';
import { soundEngine } from '../../../platform/audio/soundEngine';
import { haptics } from '../../../platform/haptics/haptics';
import { novaNative, type MediaStatus, type SocialAppType } from '../../../platform/android/novaNative';
import { getUserSettings, subscribeUserSettings } from '../../../platform/settings/userSettings';
import { recordLearnedIntentExample } from '../../../platform/nlu/personalLearning';
import { formatMoneyRial, useFinanceStore } from '../../finance/financeStore';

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
    updateTask,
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
  const [rmsLevel, setRmsLevel] = useState(0);
  const [liveTranscript, setLiveTranscript] = useState('');
  const [replyText, setReplyText] = useState('');
  const [fallbackRaw, setFallbackRaw] = useState<string | null>(null);
  const [richCard, setRichCard] = useState<LiveRichResult | null>(null);
  const [agentSteps, setAgentSteps] = useState<string[]>([]);
  const [pendingConfirm, setPendingConfirm] = useState<PendingConfirmation | null>(null);
  const [assistantActionPill, setAssistantActionPill] = useState<{ label: string; onClick: () => void } | null>(null);
  const [overdueProposals, setOverdueProposals] = useState<Array<{ task: Task; newScheduledAt: string }> | null>(null);
  const [manualInput, setManualInput] = useState('');
  const [mediaStatus, setMediaStatus] = useState<MediaStatus>({ active: false });
  const [musicExpanded, setMusicExpanded] = useState(false);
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
    setAssistantActionPill(null);
    setOverdueProposals(null);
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
        if (intent.durationMinutes && intent.durationMinutes > 0) {
          respond(`باشه، «${intent.title}» رو برای بازه ${intent.durationMinutes} دقیقه‌ای ثبت کردم.`);
        } else if (intent.ambiguousTime) {
          respond(`باشه، «${intent.title}» رو برای ساعت ۹ صبح ثبت کردم. اگه ساعت دیگه‌ای مدنظرته بگو.`);
        } else {
          respond(`باشه، «${intent.title}» رو برات ثبت کردم.`);
        }
        break;
      }

      case 'RESCHEDULE_OVERDUE': {
        const res = executePlanOverdueRescheduleTool(tasks);
        if (res.updates.length > 0) {
          setOverdueProposals(res.updates);
        }
        respond(res.reply);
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
          setActivePage('PROJECTS_FOCUS');
          respond(`رفتیم بخش پروژه‌ها و تمرکز برای ${intent.minutes} دقیقه فوکوس.`);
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
        respond(intent.detailText ?? `جوابش میشه ${intent.result.toLocaleString('fa-IR')}.`);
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
          respond('باز کردن مستقیم برنامه‌ها فقط در نسخه اندروید فعال است.');
          break;
        }
        const appNameMap: Record<string, string> = {
          chatgpt: 'چت جی پی تی',
          duolingo: 'دولینگو',
          files: 'فایل',
          gallery: 'گالری',
        };
        const appTarget = appNameMap[intent.macroName] ?? intent.macroName;
        const launched = await novaNative.launchApp(appTarget);
        respond(launched ? `برنامه ${appTarget} باز شد.` : `برنامه ${appTarget} روی گوشی پیدا نشد.`);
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
        const res = await executeRoutineTool(intent.routineId, () => setActivePage('PROJECTS_FOCUS'));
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
        const lower = intent.actionName.toLowerCase();
        if (/سکوت|سایلنت/.test(lower)) {
          const r = await executeRingerTool('silent');
          respond(r.reply);
        } else if (/ویبره|لرزش/.test(lower)) {
          const r = await executeRingerTool('vibrate');
          respond(r.reply);
        } else if (/عادی|زنگ دار|با صدا/.test(lower)) {
          const r = await executeRingerTool('normal');
          respond(r.reply);
        } else {
          respond(`دستور سیستمی «${intent.actionName}» ثبت شد.`);
        }
        break;
      }

      case 'FINANCE_LOG': {
        const fin = useFinanceStore.getState();
        await fin.addManualTransaction({
          direction: intent.direction,
          category: intent.category,
          amountRial: intent.amountRial,
          note: intent.note,
        });
        const latestTx = useFinanceStore.getState().transactions[0];
        if (latestTx) {
          setAssistantActionPill({
            label: 'لغو این تراکنش',
            onClick: () => {
              useFinanceStore.getState().deleteTransaction(latestTx.id);
              setAssistantActionPill(null);
              respond('تراکنش لغو شد.');
            },
          });
        }
        respond(
          `${intent.direction === 'credit' ? 'درآمد' : 'هزینه'} ${formatMoneyRial(intent.amountRial, fin.displayCurrency)} ثبت شد.`
        );
        break;
      }

      case 'FINANCE_OPEN_SMS_REVIEW': {
        const fin = useFinanceStore.getState();
        const totalBalance = fin.accounts.reduce((s, a) => s + a.balanceRial, 0);
        respond(
          `خلاصه حساب‌های بانکی: ${fin.accounts.length} حساب با مجموع موجودی ${formatMoneyRial(totalBalance, fin.displayCurrency)} و ${fin.transactions.length} تراکنش ثبت‌شده.`
        );
        break;
      }

      case 'FINANCE_SPLIT': {
        const fin = useFinanceStore.getState();
        const perPersonRial = Math.round(intent.totalRial / Math.max(2, intent.peopleCount));
        respond(
          `سهم هر نفر از ${formatMoneyRial(intent.totalRial, fin.displayCurrency)} بین ${intent.peopleCount} نفر می‌شود ${formatMoneyRial(perPersonRial, fin.displayCurrency)}.`
        );
        break;
      }

      case 'READ_UNREAD_SMS': {
        const res = await executeReadUnreadSmsTool();
        respond(res.reply);
        break;
      }

      case 'READ_LATEST_OTP': {
        const res = await executeLatestOtpTool();
        respond(res.reply);
        break;
      }

      case 'FINANCE_SUMMARY': {
        const fin = useFinanceStore.getState();
        const total = fin.accounts.reduce((s, a) => s + a.balanceRial, 0);
        const spent = fin.transactions
          .filter((t) => t.direction === 'debit')
          .reduce((s, t) => s + t.amountRial, 0);
        respond(`موجودی کل ${formatMoneyRial(total, fin.displayCurrency)} و مجموع هزینه‌ها ${formatMoneyRial(spent, fin.displayCurrency)} است.`);
        break;
      }

      case 'FINANCE_INSTALLMENTS': {
        const fin = useFinanceStore.getState();
        const openPlans = fin.installments.filter((p) => p.paidInstallments < p.totalInstallments);
        if (openPlans.length === 0) {
          respond('فعلاً قسط فعالی ثبت نشده است.');
        } else {
          respond(
            `اقساط فعال: ${openPlans
              .map((p) => `${p.title} (${formatMoneyRial(p.installmentAmountRial, fin.displayCurrency)})`)
              .join('، ')}`
          );
        }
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

      case 'CLARIFY_INTENT': {
        const memHit = executeRecallMemoryTool(intent.raw);
        if (memHit) {
          respond(memHit.reply);
          break;
        }
        setFallbackRaw(intent.raw);
        respond('منظورت کدومه؟ می‌تونی بگی تو گوگل/دانشنامه بگردم یا به عنوان کار ثبتش کنم:');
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
        voiceSessionManager.stop('ISLAND_OVERLAY');
        setIsListening(false);
        setPhase(pendingConfirmRef.current ? 'confirm' : 'idle');
      }, 6500);
    }

    const started = voiceSessionManager.start('ISLAND_OVERLAY', {
      onCaptureStarted: () => {
        setPhase('listening');
      },
      onRmsLevel: (rms) => {
        setRmsLevel(rms);
      },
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

    if (started) {
      setIsListening(true);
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

  // وضعیت پخش‌کننده زنده موزیک در Dynamic Island (فقط با فعال‌سازی اختیاری کاربر)
  const [musicIslandEnabled, setMusicIslandEnabled] = useState<boolean>(
    () => getUserSettings().musicIslandEnabled
  );

  useEffect(() => {
    return subscribeUserSettings((s) => {
      setMusicIslandEnabled(s.musicIslandEnabled);
    });
  }, []);

  useEffect(() => {
    if (!musicIslandEnabled || !novaNative.isAvailable()) {
      setMediaStatus({ active: false });
      return;
    }
    void novaNative.getMediaStatus().then(setMediaStatus);
    const unsub = novaNative.addMediaStateListener(setMediaStatus);
    const interval = window.setInterval(() => {
      void novaNative.getMediaStatus().then(setMediaStatus);
    }, 5000);
    return () => {
      unsub();
      window.clearInterval(interval);
    };
  }, [musicIslandEnabled]);

  // اجرای دستورات ارسالی از صفحه چت یا کتابچه قابلیت‌ها
  useEffect(() => {
    if (externalCommand?.text) {
      setLiveTranscript(externalCommand.text);
      void executeIntent(externalCommand.text);
    }
  }, [externalCommand?.id]);

  const toggleListening = () => {
    if (isListening) {
      voiceSessionManager.stop('ISLAND_OVERLAY');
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
          ? 'پاسخ نوا'
          : phase === 'confirm'
            ? 'نیاز به تأیید'
            : 'آماده';

  return (
    <div
      style={{
        position: 'fixed',
        top: 'calc(max(var(--safe-top), var(--nova-cutout-top, 0px)) + 8px)',
        left: '50%',
        transform: 'translateX(-50%)',
        zIndex: 'var(--z-island, 60)' as unknown as number,
        width: isOpen || (musicIslandEnabled && musicExpanded) ? 'min(94vw, 420px)' : 'auto',
        pointerEvents: isOpen || islandMessage || (musicIslandEnabled && mediaStatus.active) ? 'auto' : 'none',
      }}
    >
      <AnimatePresence mode="wait">
        {isOpen ? (
          <motion.div
            key="assistant-expanded"
            initial={{ opacity: 0, scale: 0.9, y: -14 }}
            animate={{ opacity: 1, scale: 1, y: 0 }}
            exit={{ opacity: 0, scale: 0.92, y: -10 }}
            transition={islandSpring}
          >
            <Glass
              variant="regular"
              className="nova-legible-glass"
              style={{
                borderRadius: 28,
                padding: 16,
                display: 'flex',
                flexDirection: 'column',
                gap: 12,
                boxShadow:
                  isOverlayMode && isListening
                    ? '0 0 0 1.5px rgba(16,185,129,0.55), 0 18px 42px rgba(0,0,0,0.55)'
                    : '0 18px 42px rgba(0,0,0,0.55)',
              }}
            >
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <Sparkles size={16} strokeWidth={1.5} color="var(--accent-primary)" />
                  <span style={{ fontWeight: 800, fontSize: '0.88rem' }}>دستیار نوا</span>
                  <span className="nova-badge">{phaseLabel}</span>
                </div>
                <div style={{ display: 'flex', gap: 6 }}>
                  <Button
                    variant="glass"
                    size="sm"
                    icon={mode === 'VOICE' ? <Keyboard size={14} strokeWidth={1.5} /> : <Mic size={14} strokeWidth={1.5} />}
                    aria-label="تغییر بین صوت و متن"
                    onClick={() => {
                      soundEngine.tap();
                      setMode((m) => (m === 'VOICE' ? 'TEXT' : 'VOICE'));
                    }}
                  />
                  <Button
                    variant="glass"
                    size="sm"
                    icon={<X size={14} strokeWidth={1.5} />}
                    aria-label="بستن دستیار"
                    onClick={() => {
                      voiceSessionManager.stop('ISLAND_OVERLAY');
                      setIsListening(false);
                      onClose();
                    }}
                  />
                </div>
              </div>

              <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                {liveTranscript ? (
                  <ShimmerTranscript text={liveTranscript} />
                ) : (
                  <p style={{ fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
                    {isListening
                      ? 'گوش میدم... بگو: «سلام»، «ساعت چنده؟»، «تلگرام رو باز کن» یا «یادم بنداز...»'
                      : 'دکمه میکروفون رو بزن یا دستورت رو بنویس'}
                  </p>
                )}

                {replyText && (
                  <div style={{ display: 'flex', alignItems: 'flex-start', gap: 6, fontSize: '0.84rem', color: 'var(--text-primary)' }}>
                    <Volume2 size={15} strokeWidth={1.5} color="var(--accent-primary)" style={{ marginTop: 3, flexShrink: 0 }} />
                    <span>{replyText}</span>
                  </div>
                )}

                {agentSteps.length > 0 && (
                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: 5 }}>
                    {agentSteps.map((st, idx) => (
                      <span key={idx} className="nova-badge" style={{ fontSize: '0.68rem' }}>
                        {st}
                      </span>
                    ))}
                  </div>
                )}

                {richCard && (
                  <SquircleCard gold style={{ padding: 12, maxHeight: 165, overflowY: 'auto' }}>
                    <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                        <strong style={{ fontSize: '0.84rem', color: 'var(--luxury-gold)' }}>{richCard.title}</strong>
                        <span style={{ fontSize: '0.68rem', color: 'var(--text-muted)' }}>{richCard.source}</span>
                      </div>
                      <p style={{ fontSize: '0.78rem', color: 'var(--text-primary)', lineHeight: 1.6 }}>
                        {richCard.summary}
                      </p>
                      <Button
                        variant="glass"
                        size="sm"
                        icon={<Globe size={12} strokeWidth={1.5} />}
                        onClick={() => window.open(richCard.url, '_blank')}
                      >
                        مشاهده کامل
                      </Button>
                    </div>
                  </SquircleCard>
                )}

                {pendingConfirm && (
                  <SquircleCard gold style={{ padding: 12 }}>
                    <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                      <strong style={{ fontSize: '0.86rem' }}>
                        {pendingConfirm.kind === 'CALL'
                          ? 'تماس تلفنی'
                          : pendingConfirm.kind === 'SMS'
                            ? 'ارسال پیامک'
                            : `ارسال پیام (${pendingConfirm.app})`}
                      </strong>
                      <span style={{ fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
                        مخاطب: {pendingConfirm.contactName}
                        {pendingConfirm.phoneNumber ? ` (${pendingConfirm.phoneNumber})` : ''}
                      </span>
                      {pendingConfirm.kind !== 'CALL' &&
                        (pendingConfirm.editing ? (
                          <Input
                            size="md"
                            value={pendingConfirm.body}
                            onValueChange={(v) =>
                              setPendingConfirm((prev) => (prev ? { ...prev, body: v } : null))
                            }
                          />
                        ) : (
                          <span style={{ fontSize: '0.8rem' }}>متن: «{pendingConfirm.body || 'بدون متن'}»</span>
                        ))}

                      <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                        <Button variant="filled" size="sm" onClick={() => void confirmPendingAction()}>
                          تأیید و ارسال
                        </Button>
                        {pendingConfirm.kind !== 'CALL' && (
                          <Button
                            variant="glass"
                            size="sm"
                            onClick={() =>
                              setPendingConfirm((prev) => (prev ? { ...prev, editing: !prev.editing } : null))
                            }
                          >
                            {pendingConfirm.editing ? 'ذخیره' : 'ویرایش'}
                          </Button>
                        )}
                        <Button
                          variant="glass"
                          destructive
                          size="sm"
                          onClick={() => {
                            clearInstantTimer();
                            setPendingConfirm(null);
                            setPhase('idle');
                            respond('لغو شد.');
                          }}
                        >
                          لغو
                        </Button>
                      </div>
                    </div>
                  </SquircleCard>
                )}

                {assistantActionPill && (
                  <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                    <Button variant="filled" size="sm" onClick={assistantActionPill.onClick}>
                      {assistantActionPill.label}
                    </Button>
                  </div>
                )}

                {overdueProposals && overdueProposals.length > 0 && (
                  <SquircleCard gold style={{ padding: 12 }}>
                    <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                      <strong style={{ fontSize: '0.84rem' }}>زمان‌بندی مجدد {overdueProposals.length} کار عقب‌افتاده</strong>
                      {overdueProposals.slice(0, 3).map((u) => {
                        const d = new Date(u.newScheduledAt);
                        return (
                          <span key={u.task.id} style={{ fontSize: '0.76rem', color: 'var(--text-secondary)' }}>
                            «{u.task.title}» ← ساعت {String(d.getHours()).padStart(2, '0')}:{String(d.getMinutes()).padStart(2, '0')}
                          </span>
                        );
                      })}
                      <div style={{ display: 'flex', gap: 8 }}>
                        <Button
                          variant="filled"
                          tint="#10B981"
                          size="sm"
                          onClick={async () => {
                            for (const u of overdueProposals) {
                              await updateTask({ id: u.task.id, scheduledAt: u.newScheduledAt });
                            }
                            setOverdueProposals(null);
                            respond('تمام کارهای عقب‌افتاده زمان‌بندی مجدد شدند.');
                          }}
                        >
                          اعمال زمان‌بندی جدید
                        </Button>
                        <Button variant="glass" size="sm" onClick={() => setOverdueProposals(null)}>
                          انصراف
                        </Button>
                      </div>
                    </div>
                  </SquircleCard>
                )}

                {fallbackRaw && (
                  <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                    <Button
                      variant="filled"
                      size="sm"
                      icon={<Globe size={13} strokeWidth={1.5} />}
                      onClick={() => {
                        recordLearnedIntentExample(fallbackRaw, 'knowledge');
                        window.open(`https://www.google.com/search?q=${encodeURIComponent(fallbackRaw)}`, '_blank');
                        setFallbackRaw(null);
                      }}
                    >
                      جستجو در گوگل
                    </Button>
                    <Button
                      variant="glass"
                      size="sm"
                      icon={<PlusCircle size={13} strokeWidth={1.5} />}
                      onClick={async () => {
                        recordLearnedIntentExample(fallbackRaw, 'task_create');
                        await createTask({ title: fallbackRaw, priority: 'MEDIUM', scheduledAt: null });
                        setFallbackRaw(null);
                        respond(`«${fallbackRaw}» به عنوان تسک ثبت شد.`);
                      }}
                    >
                      ثبت به عنوان تسک
                    </Button>
                  </div>
                )}
              </div>

              {mode === 'VOICE' ? (
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 14, paddingTop: 4 }}>
                  <UnifiedVoiceOrb
                    state={
                      isListening
                        ? 'listening'
                        : phase === 'thinking'
                          ? 'processing'
                          : phase === 'speaking'
                            ? 'speaking'
                            : 'idle'
                    }
                    rms={rmsLevel}
                    size={54}
                    onPress={toggleListening}
                    ariaLabel={isListening ? 'توقف شنیدن' : 'شروع شنیدن'}
                  />
                  {phase === 'thinking' && <Spinner />}
                </div>
              ) : (
                <form onSubmit={handleManualSubmit} style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  <div style={{ flex: 1 }}>
                    <Input
                      autoFocus
                      size="lg"
                      placeholder="هر چی می‌خوای بگو یا بپرس..."
                      value={manualInput}
                      onValueChange={setManualInput}
                    />
                  </div>
                  <Button
                    type="submit"
                    variant="filled"
                    size="lg"
                    className="nova-circle-action"
                    icon={<Send size={16} strokeWidth={1.5} className="rtl-mirror" />}
                    aria-label="ارسال"
                  />
                </form>
              )}
            </Glass>
          </motion.div>
        ) : islandMessage ? (
          <motion.div
            key="island-toast"
            initial={{ opacity: 0, y: -14, scale: 0.9 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: -10, scale: 0.92 }}
            transition={islandSpring}
          >
            <Glass
              variant="regular"
              style={{
                borderRadius: 9999,
                padding: '8px 16px',
                display: 'inline-flex',
                alignItems: 'center',
                gap: 8,
                fontSize: '0.82rem',
                fontWeight: 700,
              }}
            >
              <Sparkles size={15} strokeWidth={1.5} color="var(--accent-primary)" />
              <span>{islandMessage}</span>
            </Glass>
          </motion.div>
        ) : musicIslandEnabled && mediaStatus.active ? (
          <motion.div
            key="island-music"
            initial={{ opacity: 0, y: -12, scale: 0.92 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: -10, scale: 0.92 }}
            transition={islandSpring}
            onClick={() => {
              if (!musicExpanded) setMusicExpanded(true);
            }}
          >
            <Glass
              variant="regular"
              interactive={!musicExpanded}
              style={{
                borderRadius: musicExpanded ? 24 : 9999,
                padding: musicExpanded ? 14 : '7px 14px',
                display: 'flex',
                flexDirection: musicExpanded ? 'column' : 'row',
                alignItems: musicExpanded ? 'stretch' : 'center',
                gap: 10,
                maxWidth: musicExpanded ? undefined : 250,
              }}
            >
              {musicExpanded ? (
                <>
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                      <Music size={15} strokeWidth={1.5} color="var(--accent-primary)" />
                      <span style={{ fontWeight: 700, fontSize: '0.82rem' }}>در حال پخش</span>
                    </div>
                    <Button
                      variant="glass"
                      size="sm"
                      icon={<X size={13} strokeWidth={1.5} />}
                      aria-label="بستن کنترل پخش"
                      onClick={(e) => {
                        e.stopPropagation();
                        setMusicExpanded(false);
                      }}
                    />
                  </div>
                  <div style={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
                    <strong style={{ fontSize: '0.9rem' }}>{mediaStatus.title || 'موزیک'}</strong>
                    {mediaStatus.artist && (
                      <span style={{ fontSize: '0.75rem', color: 'var(--text-secondary)' }}>{mediaStatus.artist}</span>
                    )}
                  </div>
                  <div style={{ display: 'flex', justifyContent: 'center', gap: 12 }}>
                    <Button
                      variant="glass"
                      size="md"
                      icon={<SkipForward size={16} strokeWidth={1.5} />}
                      aria-label="قبلی"
                      onClick={(e) => {
                        e.stopPropagation();
                        void novaNative.controlMedia('previous');
                      }}
                    />
                    <Button
                      variant="filled"
                      size="lg"
                      className="nova-circle-action"
                      icon={mediaStatus.isPlaying ? <Pause size={18} strokeWidth={1.5} /> : <Play size={18} strokeWidth={1.5} />}
                      aria-label={mediaStatus.isPlaying ? 'توقف' : 'پخش'}
                      onClick={(e) => {
                        e.stopPropagation();
                        void novaNative.controlMedia(mediaStatus.isPlaying ? 'pause' : 'play');
                      }}
                    />
                    <Button
                      variant="glass"
                      size="md"
                      icon={<SkipBack size={16} strokeWidth={1.5} />}
                      aria-label="بعدی"
                      onClick={(e) => {
                        e.stopPropagation();
                        void novaNative.controlMedia('next');
                      }}
                    />
                  </div>
                </>
              ) : (
                <>
                  <Music size={14} strokeWidth={1.5} color="var(--accent-primary)" />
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
                </>
              )}
            </Glass>
          </motion.div>
        ) : null}
      </AnimatePresence>
    </div>
  );
}
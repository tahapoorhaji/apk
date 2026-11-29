import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import { Globe, Keyboard, Mic, PlusCircle, Send, Sparkles, Volume2, X } from 'lucide-react';
import { useNovaStore } from '../../../app/store';
import {
  createPersianRecognizer,
  findBestMatchingTask,
  isSpeechSupported,
  parsePersianCommand,
  speakPersian,
  type PersianRecognizerHandle,
} from '../../../platform/speech/voiceAssistant';
import { formatJalaliDate, formatLocalTime, nowUtcIso } from '../../../core/utils/date';
import { soundEngine } from '../../../platform/audio/soundEngine';
import { haptics } from '../../../platform/haptics/haptics';
import { novaNative } from '../../../platform/android/novaNative';

interface NovaAssistantIslandProps {
  isOpen: boolean;
  isOverlayMode?: boolean;
  onClose: () => void;
}

export function NovaAssistantIsland({ isOpen, isOverlayMode = false, onClose }: NovaAssistantIslandProps) {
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
  } = useNovaStore();

  const [mode, setMode] = useState<'VOICE' | 'TEXT'>('VOICE');
  const [isListening, setIsListening] = useState(false);
  const [liveTranscript, setLiveTranscript] = useState('');
  const [replyText, setReplyText] = useState('');
  const [fallbackRaw, setFallbackRaw] = useState<string | null>(null);
  const [manualInput, setManualInput] = useState('');
  const recognizerRef = useRef<PersianRecognizerHandle | null>(null);
  const autoStartedRef = useRef(false);

  const respond = (msg: string) => {
    setReplyText(msg);
    speakPersian(msg);
  };

  const executeIntent = async (spokenText: string) => {
    setFallbackRaw(null);
    const intent = parsePersianCommand(spokenText);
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
        respond(`باشه، «${intent.title}» رو برات ثبت کردم.`);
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
            const res = await novaNative.callContact(intent.name);
            if (res.matched) {
              respond(`در حال تماس با ${res.name}...`);
              showIsland(`تماس با ${res.name}`);
            } else {
              respond(`مخاطبی به اسم «${intent.name}» پیدا نکردم.`);
            }
          } catch {
            respond('دسترسی مخاطبین یا تماس داده نشد.');
          }
        } else {
          respond(`در حال آماده‌سازی تماس با «${intent.name}»...`);
          showIsland(`تماس با ${intent.name}`);
          window.location.href = 'tel:';
        }
        break;
      }

      case 'SEND_SMS': {
        if (novaNative.isAvailable()) {
          try {
            const res = await novaNative.sendSms(intent.recipient, intent.body);
            respond(`صفحه پیامک برای ${res.name || intent.recipient || 'مخاطب'} باز شد.`);
          } catch {
            respond('امکان باز کردن پیامک وجود ندارد.');
          }
        } else {
          respond(`در حال باز کردن پیامک برای ${intent.recipient || 'مخاطب'}...`);
          const bodyParam = intent.body ? `?body=${encodeURIComponent(intent.body)}` : '';
          window.location.href = `sms:${bodyParam}`;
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

      case 'WEB_SEARCH': {
        const url =
          intent.engine === 'youtube'
            ? `https://www.youtube.com/results?search_query=${encodeURIComponent(intent.query)}`
            : `https://www.google.com/search?q=${encodeURIComponent(intent.query)}`;
        respond(`دارم دنبال «${intent.query}» می‌گردم...`);
        window.open(url, '_blank');
        break;
      }

      case 'KNOWLEDGE_QUERY': {
        respond(`دارم جواب «${intent.query}» رو تو گوگل برات میارم...`);
        window.open(`https://www.google.com/search?q=${encodeURIComponent(intent.query)}`, '_blank');
        break;
      }

      case 'SYSTEM_ACTION': {
        respond(`دستور سیستمی «${intent.actionName}» شناسایی شد (در نسخه APK به تنظیمات اندروید وصل می‌شود).`);
        break;
      }

      case 'WEATHER': {
        respond('برای آب‌وهوای زنده اینترنت لازمه؛ می‌خوای تو گوگل برات بیارم؟');
        setFallbackRaw('آب و هوای امروز');
        break;
      }

      case 'FALLBACK': {
        setFallbackRaw(intent.raw);
        respond('دقیق متوجه نشدم چیکار کنم؛ تو گوگل بگردم یا به عنوان تسک ثبتش کنم؟');
        break;
      }
    }
  };

  const startListeningFlow = useCallback(() => {
    if (!isSpeechSupported()) {
      setMode('TEXT');
      setReplyText('مرورگر این دستگاه از میکروفون وب پشتیبانی نمی‌کند؛ اینجا تایپ کن.');
      return;
    }

    setLiveTranscript('');
    setReplyText('');
    setFallbackRaw(null);
    soundEngine.tap();
    void haptics.light();

    const rec = createPersianRecognizer({
      onInterim: (txt) => setLiveTranscript(txt),
      onFinal: (txt) => {
        setLiveTranscript(txt);
        setIsListening(false);
        void executeIntent(txt);
      },
      onError: (err) => {
        setReplyText(err);
        setIsListening(false);
      },
      onEnd: () => setIsListening(false),
    });

    if (rec) {
      recognizerRef.current = rec;
      setIsListening(true);
      rec.start();
    }
  }, [tasks, gamification, isOverlayMode]);

  const toggleListening = () => {
    if (isListening) {
      recognizerRef.current?.stop();
      setIsListening(false);
      return;
    }
    startListeningFlow();
  };

  // شروع خودکار گوش دادن هنگام احضار به عنوان دستیار پیش‌فرض اندروید (Overlay Mode)
  useEffect(() => {
    if (isOpen && isOverlayMode && !autoStartedRef.current) {
      autoStartedRef.current = true;
      const t = window.setTimeout(() => {
        startListeningFlow();
      }, 180);
      return () => window.clearTimeout(t);
    }
    if (!isOpen) {
      autoStartedRef.current = false;
    }
  }, [isOpen, isOverlayMode, startListeningFlow]);

  const handleManualSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!manualInput.trim()) return;
    const text = manualInput.trim();
    setLiveTranscript(text);
    setManualInput('');
    await executeIntent(text);
  };

  return (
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
        ) : null}
      </AnimatePresence>
    </div>
  );
}
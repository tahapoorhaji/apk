import { useEffect, useRef, useState, type FormEvent } from 'react';
import { motion } from 'motion/react';
import { Button, Glass } from 'glisse';
import { Globe, Mic, Send, Sparkles, X } from 'lucide-react';
import { useNovaStore } from '../../../app/store';
import { soundEngine } from '../../../platform/audio/soundEngine';
import {
  createPersianRecognizer,
  isSpeechSupported,
  type PersianRecognizerHandle,
} from '../../../platform/speech/voiceAssistant';
import { toast } from 'sonner';

interface NovaHubPageProps {
  onOpenDrawer: () => void;
  onRunCommand: (text: string) => void;
  onOpenVoice: () => void;
}

const QUICK_CHIPS = [
  'ساعت چنده؟',
  'شارژ گوشیم چنده؟',
  'موزیک پلی کن',
  'حالت مطالعه',
  'برنامه امروز چیه؟',
];

const WAVE_BAR_COUNT = 12;

export function NovaHubPage({ onRunCommand }: NovaHubPageProps) {
  const { chatMessages } = useNovaStore();
  const [input, setInput] = useState('');
  const [keyboardOffset, setKeyboardOffset] = useState(0);
  const [isRecording, setIsRecording] = useState(false);
  const [liveTranscript, setLiveTranscript] = useState('');
  const [waveTick, setWaveTick] = useState(0);

  const bottomRef = useRef<HTMLDivElement | null>(null);
  const recognizerRef = useRef<PersianRecognizerHandle | null>(null);
  const transcriptRef = useRef('');

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [chatMessages.length]);

  useEffect(() => {
    const vv = window.visualViewport;
    if (!vv) return;
    const update = () => {
      const off = Math.max(0, Math.round(window.innerHeight - vv.height - vv.offsetTop));
      setKeyboardOffset(off > 80 ? off : 0);
    };
    vv.addEventListener('resize', update);
    vv.addEventListener('scroll', update);
    return () => {
      vv.removeEventListener('resize', update);
      vv.removeEventListener('scroll', update);
    };
  }, []);

  useEffect(() => {
    if (!isRecording) return;
    const id = window.setInterval(() => setWaveTick((t) => t + 1), 90);
    return () => window.clearInterval(id);
  }, [isRecording]);

  useEffect(() => {
    return () => {
      recognizerRef.current?.stop();
    };
  }, []);

  const stopRecognizer = () => {
    recognizerRef.current?.stop();
    recognizerRef.current = null;
    setIsRecording(false);
  };

  const startInlineVoice = () => {
    if (!isSpeechSupported()) {
      toast.error('تشخیص گفتار روی این دستگاه در دسترس نیست.');
      return;
    }
    soundEngine.tap();
    transcriptRef.current = '';
    setLiveTranscript('');
    setIsRecording(true);

    recognizerRef.current = createPersianRecognizer({
      onInterim: (text) => {
        transcriptRef.current = text;
        setLiveTranscript(text);
      },
      onFinal: (text) => {
        stopRecognizer();
        const clean = text.trim();
        if (clean) {
          onRunCommand(clean);
        }
      },
      onError: (msg) => {
        stopRecognizer();
        if (msg) toast.error(msg);
      },
      onEnd: () => {
        setIsRecording(false);
      },
    });
  };

  const cancelInlineVoice = () => {
    soundEngine.tap();
    transcriptRef.current = '';
    setLiveTranscript('');
    stopRecognizer();
  };

  const sendInlineVoiceNow = () => {
    soundEngine.tap();
    const pending = transcriptRef.current.trim();
    stopRecognizer();
    setLiveTranscript('');
    if (pending) {
      onRunCommand(pending);
    }
  };

  const handleSubmit = (e: FormEvent) => {
    e.preventDefault();
    if (!input.trim()) return;
    const txt = input.trim();
    setInput('');
    soundEngine.tap();
    onRunCommand(txt);
  };

  return (
    <div className="nova-shell" style={{ paddingBottom: 155, paddingTop: 4 }}>
      {/* تایم‌لاین مکالمه هوشمند */}
      <div className="hub-timeline">
        {chatMessages.map((m) => (
          <motion.div
            key={m.id}
            initial={{ opacity: 0, y: 10, scale: 0.97 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            transition={{ type: 'spring', stiffness: 420, damping: 30 }}
            className={`hub-bubble ${m.role === 'user' ? 'user' : 'nova'}`}
          >
            {m.role === 'nova' && (
              <div style={{ display: 'flex', alignItems: 'center', gap: 5, marginBottom: 4 }}>
                <Sparkles size={13} strokeWidth={1.5} color="var(--accent-primary)" />
                <span style={{ fontSize: '0.72rem', fontWeight: 700, color: 'var(--accent-primary)' }}>
                  نوا
                </span>
              </div>
            )}

            <p style={{ fontSize: '0.9rem', lineHeight: 1.7 }}>{m.text}</p>

            {m.steps && m.steps.length > 0 && (
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: 5, marginTop: 8 }}>
                {m.steps.map((st, idx) => (
                  <span key={idx} className="assistant-state-badge" style={{ fontSize: '0.68rem' }}>
                    {st}
                  </span>
                ))}
              </div>
            )}

            {m.card && (
              <div className="obsidian-card-gold" style={{ marginTop: 10, padding: 12, display: 'flex', flexDirection: 'column', gap: 8 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <strong style={{ fontSize: '0.84rem', color: 'var(--luxury-gold)' }}>{m.card.title}</strong>
                  <span style={{ fontSize: '0.68rem', color: 'var(--text-muted)' }}>{m.card.source}</span>
                </div>
                <p style={{ fontSize: '0.8rem', color: 'var(--text-primary)', lineHeight: 1.65 }}>
                  {m.card.fullText || m.card.summary}
                </p>
                <Button
                  variant="glass"
                  size="sm"
                  icon={<Globe size={12} strokeWidth={1.5} />}
                  onClick={() => window.open(m.card!.url, '_blank')}
                >
                  مشاهده منبع
                </Button>
              </div>
            )}
          </motion.div>
        ))}
        <div ref={bottomRef} />
      </div>

      {/* نوار فرمان شیشه‌ای شناور در پایین */}
      <div
        className="hub-command-dock"
        style={
          keyboardOffset > 0
            ? { transform: `translate3d(-50%, -${keyboardOffset}px, 0)` }
            : undefined
        }
      >
        {!isRecording && (
          <div className="hub-chips-row">
            {QUICK_CHIPS.map((chip) => (
              <Button
                key={chip}
                variant="glass"
                size="sm"
                style={{ whiteSpace: 'nowrap', flexShrink: 0 }}
                onClick={() => {
                  soundEngine.tap();
                  onRunCommand(chip);
                }}
              >
                {chip}
              </Button>
            ))}
          </div>
        )}

        <Glass
          variant="regular"
          style={{
            borderRadius: 28,
            padding: 6,
            width: '100%',
          }}
        >
          {isRecording ? (
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                gap: 10,
                minHeight: 44,
              }}
            >
              <Button
                type="button"
                variant="glass"
                destructive
                size="lg"
                className="nova-circle-action"
                icon={<X size={18} strokeWidth={1.5} />}
                aria-label="لغو ضبط صدا"
                onClick={cancelInlineVoice}
              />

              <div
                style={{
                  flex: 1,
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  gap: 4,
                  minWidth: 0,
                }}
              >
                <div style={{ display: 'flex', alignItems: 'center', gap: 3, height: 24 }}>
                  {Array.from({ length: WAVE_BAR_COUNT }, (_, idx) => {
                    const phase = Math.sin((waveTick + idx * 1.3) * 0.65);
                    const scale = 0.28 + Math.abs(phase) * 0.72;
                    return (
                      <span
                        key={idx}
                        className="nova-wave-bar"
                        style={{ transform: `scaleY(${scale.toFixed(2)})` }}
                      />
                    );
                  })}
                </div>
                <span
                  style={{
                    fontSize: '0.78rem',
                    color: 'var(--text-secondary)',
                    whiteSpace: 'nowrap',
                    overflow: 'hidden',
                    textOverflow: 'ellipsis',
                    maxWidth: '100%',
                  }}
                >
                  {liveTranscript || 'در حال شنیدن...'}
                </span>
              </div>

              <Button
                type="button"
                variant="filled"
                size="lg"
                className="nova-circle-action"
                icon={<Send size={16} strokeWidth={1.5} className="rtl-mirror" />}
                aria-label="ارسال فرمان صوتی"
                onClick={sendInlineVoiceNow}
              />
            </div>
          ) : (
            <form
              onSubmit={handleSubmit}
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: 8,
                width: '100%',
              }}
            >
              <Button
                type="button"
                variant="filled"
                size="lg"
                className="nova-circle-action"
                icon={<Mic size={18} strokeWidth={1.5} />}
                aria-label="شروع ضبط صدا"
                onClick={startInlineVoice}
              />

              <input
                className="quick-input"
                style={{
                  flex: 1,
                  minWidth: 0,
                  background: 'transparent',
                  border: 'none',
                  padding: '8px 6px',
                  fontSize: '0.9rem',
                  outline: 'none',
                }}
                placeholder="هر دستوری داری بگو یا بنویس..."
                value={input}
                onChange={(e) => setInput(e.target.value)}
              />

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
      </div>
    </div>
  );
}

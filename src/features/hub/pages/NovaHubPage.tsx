import { useEffect, useRef, useState, type FormEvent } from 'react';
import { motion } from 'motion/react';
import { Button, Glass } from 'glisse';
import { Globe, Mic, Sparkles, X } from 'lucide-react';
import { LivingSendIcon } from '../../../design-system/icons/LivingIcons';
import { toast } from 'sonner';
import { useNovaStore } from '../../../app/store';
import { soundEngine } from '../../../platform/audio/soundEngine';
import { voiceSessionManager } from '../../../platform/speech/voiceSessionManager';
import { SquircleCard } from '../../../design-system/components/SquircleCard';
import { InlineVoiceWaveform } from '../components/InlineVoiceWaveform';
import { UnifiedVoiceOrb, type VoiceOrbState } from '../../../design-system/components/UnifiedVoiceOrb';
import { ShimmerTranscript } from '../../../design-system/components/ShimmerTranscript';
import { snappySpring } from '../../../design-system/motion';

interface NovaHubPageProps {
  onRunCommand: (text: string) => void;
}

const QUICK_CHIPS = [
  'ساعت چنده؟',
  'شارژ گوشیم چنده؟',
  'موزیک پلی کن',
  'حالت مطالعه',
  'برنامه امروز چیه؟',
];

export function NovaHubPage({ onRunCommand }: NovaHubPageProps) {
  const { chatMessages, chatDraft, setChatDraft } = useNovaStore();
  const [keyboardOffset, setKeyboardOffset] = useState(0);
  const [isRecording, setIsRecording] = useState(false);
  const [orbState, setOrbState] = useState<VoiceOrbState>('idle');
  const [rmsLevel, setRmsLevel] = useState(0);
  const [liveTranscript, setLiveTranscript] = useState('');

  const bottomRef = useRef<HTMLDivElement | null>(null);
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
    return () => {
      voiceSessionManager.stop('CHAT_INLINE');
    };
  }, []);

  const startInlineVoice = () => {
    if (!voiceSessionManager.isSupported()) {
      toast.error('تشخیص گفتار روی این دستگاه در دسترس نیست.');
      return;
    }
    soundEngine.tap();
    transcriptRef.current = '';
    setLiveTranscript('');
    setIsRecording(true);
    setOrbState('arming');
    setRmsLevel(0);

    voiceSessionManager.start('CHAT_INLINE', {
      onCaptureStarted: () => {
        setOrbState('listening');
      },
      onRmsLevel: (rms) => {
        setRmsLevel(rms);
      },
      onInterim: (text) => {
        transcriptRef.current = text;
        setLiveTranscript(text);
        setOrbState('listening');
      },
      onFinal: (text) => {
        setIsRecording(false);
        setOrbState('processing');
        setRmsLevel(0);
        const clean = text.trim();
        if (clean) {
          onRunCommand(clean);
        }
        window.setTimeout(() => setOrbState('idle'), 500);
      },
      onError: (msg) => {
        setIsRecording(false);
        setOrbState('error');
        setRmsLevel(0);
        if (msg) toast.error(msg);
        window.setTimeout(() => setOrbState('idle'), 900);
      },
      onEnd: () => {
        setIsRecording(false);
        setRmsLevel(0);
        setOrbState((prev) => (prev === 'error' || prev === 'processing' ? prev : 'idle'));
      },
    });
  };

  const cancelInlineVoice = () => {
    soundEngine.tap();
    transcriptRef.current = '';
    setLiveTranscript('');
    setIsRecording(false);
    voiceSessionManager.stop('CHAT_INLINE');
  };

  const sendInlineVoiceNow = () => {
    soundEngine.tap();
    const pending = transcriptRef.current.trim();
    setIsRecording(false);
    setLiveTranscript('');
    voiceSessionManager.stop('CHAT_INLINE');
    if (pending) {
      onRunCommand(pending);
    }
  };

  const handleSubmit = (e: FormEvent) => {
    e.preventDefault();
    if (!chatDraft.trim()) return;
    const txt = chatDraft.trim();
    setChatDraft('');
    soundEngine.tap();
    onRunCommand(txt);
  };

  return (
    <div
      className="nova-page-shell nova-pan-y"
      style={{ paddingBottom: isRecording ? 96 : 138 }}
    >
      <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
        {chatMessages.map((m) => {
          const isUser = m.role === 'user';
          return (
            <motion.div
              key={m.id}
              initial={{ opacity: 0, y: 8 }}
              animate={{ opacity: 1, y: 0 }}
              transition={snappySpring}
              style={{
                alignSelf: isUser ? 'flex-start' : 'flex-end',
                maxWidth: '88%',
              }}
            >
              <SquircleCard
                gold={!isUser && Boolean(m.card)}
                style={{
                  padding: '11px 14px',
                  background: isUser ? 'rgba(16, 185, 129, 0.14)' : undefined,
                }}
              >
                {!isUser && (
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
                      <span key={idx} className="nova-badge" style={{ fontSize: '0.68rem' }}>
                        {st}
                      </span>
                    ))}
                  </div>
                )}

                {m.card && (
                  <div
                    style={{
                      marginTop: 10,
                      padding: 10,
                      borderRadius: 12,
                      background: 'rgba(255,255,255,0.03)',
                      border: '1px solid var(--luxury-gold-border)',
                      display: 'flex',
                      flexDirection: 'column',
                      gap: 8,
                    }}
                  >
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
              </SquircleCard>
            </motion.div>
          );
        })}
        <div ref={bottomRef} />
      </div>

      {/* Floating Bottom Glisse Composer */}
      <div
        style={{
          position: 'fixed',
          left: '50%',
          bottom: 'calc(12px + var(--safe-bottom))',
          width: 'min(94vw, 650px)',
          zIndex: 35,
          display: 'flex',
          flexDirection: 'column',
          gap: 8,
          transform:
            keyboardOffset > 0
              ? `translate3d(-50%, -${keyboardOffset}px, 0)`
              : 'translate3d(-50%, 0, 0)',
          transition: 'transform 0.2s ease',
        }}
      >
        {!isRecording && (
          <div data-qa-overflow-ok="true" className="nova-scroll-fade" style={{ display: 'flex', gap: 6, paddingBottom: 2 }}>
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
                  alignItems: 'center',
                  gap: 8,
                  minWidth: 0,
                }}
              >
                <UnifiedVoiceOrb state={orbState} rms={rmsLevel} size={38} onPress={sendInlineVoiceNow} />
                <div style={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column', gap: 2 }}>
                  <InlineVoiceWaveform />
                  <ShimmerTranscript text={liveTranscript} placeholder="در حال شنیدن..." />
                </div>
              </div>

              <Button
                type="button"
                variant="filled"
                size="lg"
                className="nova-circle-action"
                icon={<LivingSendIcon active={Boolean(chatDraft.trim())} size={16} />}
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
                value={chatDraft}
                onChange={(e) => setChatDraft(e.target.value)}
              />

              <Button
                type="submit"
                variant="filled"
                size="lg"
                className="nova-circle-action"
                icon={<LivingSendIcon active={Boolean(chatDraft.trim())} size={16} />}
                aria-label="ارسال"
              />
            </form>
          )}
        </Glass>
      </div>
    </div>
  );
}

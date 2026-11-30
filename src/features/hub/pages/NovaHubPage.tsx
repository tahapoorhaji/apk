import { useEffect, useRef, useState, type FormEvent } from 'react';
import { motion } from 'motion/react';
import { Globe, Menu, Mic, Send, Sparkles } from 'lucide-react';
import { useNovaStore } from '../../../app/store';
import { soundEngine } from '../../../platform/audio/soundEngine';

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

export function NovaHubPage({ onOpenDrawer, onRunCommand, onOpenVoice }: NovaHubPageProps) {
  const { chatMessages } = useNovaStore();
  const [input, setInput] = useState('');
  const [keyboardOffset, setKeyboardOffset] = useState(0);
  const bottomRef = useRef<HTMLDivElement | null>(null);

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

  const handleSubmit = (e: FormEvent) => {
    e.preventDefault();
    if (!input.trim()) return;
    const txt = input.trim();
    setInput('');
    soundEngine.tap();
    onRunCommand(txt);
  };

  return (
    <div className="nova-shell" style={{ paddingBottom: 155 }}>
      {/* نوار بالای مینیمال */}
      <header className="hub-topbar">
        <motion.button
          whileTap={{ scale: 0.88 }}
          className="icon-btn"
          onClick={() => {
            soundEngine.tap();
            onOpenDrawer();
          }}
          title="منوی سیستم عامل"
        >
          <Menu size={18} />
        </motion.button>

        <div className="nova-brand-row" style={{ gap: 6 }}>
          <span className="hub-status-dot" />
          <span className="nova-brand-title" style={{ fontSize: '1.05rem' }}>NOVA OS</span>
        </div>
      </header>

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
                <Sparkles size={13} color="var(--emerald-primary)" />
                <span style={{ fontSize: '0.72rem', fontWeight: 700, color: 'var(--emerald-primary)' }}>
                  NOVA
                </span>
              </div>
            )}

            <p style={{ fontSize: '0.88rem', lineHeight: 1.65 }}>{m.text}</p>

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
              <div className="assistant-confirm-card" style={{ marginTop: 8 }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                  <strong style={{ fontSize: '0.82rem', color: 'var(--gold-metallic)' }}>{m.card.title}</strong>
                  <span style={{ fontSize: '0.68rem', color: 'var(--text-muted)' }}>{m.card.source}</span>
                </div>
                <p style={{ fontSize: '0.78rem', color: 'var(--text-primary)', lineHeight: 1.6 }}>
                  {m.card.fullText || m.card.summary}
                </p>
                <button
                  className="prio-pill active"
                  style={{ alignSelf: 'flex-start', display: 'inline-flex', alignItems: 'center', gap: 5 }}
                  onClick={() => window.open(m.card!.url, '_blank')}
                >
                  <Globe size={12} />
                  <span>مشاهده منبع</span>
                </button>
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
        <div className="hub-chips-row">
          {QUICK_CHIPS.map((chip) => (
            <button
              key={chip}
              className="prio-pill"
              style={{ whiteSpace: 'nowrap', flexShrink: 0 }}
              onClick={() => {
                soundEngine.tap();
                onRunCommand(chip);
              }}
            >
              {chip}
            </button>
          ))}
        </div>

        <form className="hub-command-bar liquid-glass-refract" onSubmit={handleSubmit}>
          <motion.button
            type="button"
            whileTap={{ scale: 0.86 }}
            className="nav-voice-center"
            style={{ width: 42, height: 42, flexShrink: 0 }}
            onClick={onOpenVoice}
            title="صحبت با NOVA"
          >
            <Mic size={18} />
          </motion.button>

          <input
            className="quick-input"
            style={{ background: 'transparent', border: 'none', padding: '8px 6px' }}
            placeholder="هر دستوری داری بگو یا بنویس..."
            value={input}
            onChange={(e) => setInput(e.target.value)}
          />

          <motion.button
            whileTap={{ scale: 0.86 }}
            type="submit"
            className="quick-submit"
            style={{ width: 40, height: 40, flexShrink: 0 }}
            title="ارسال"
          >
            <Send size={16} />
          </motion.button>
        </form>
      </div>
    </div>
  );
}

import { useEffect, useState } from 'react';

interface ShimmerTranscriptProps {
  text: string;
  placeholder?: string;
}

export function ShimmerTranscript({ text, placeholder = 'در حال شنیدن...' }: ShimmerTranscriptProps) {
  const [glowing, setGlowing] = useState(false);

  useEffect(() => {
    if (!text) return;
    setGlowing(true);
    const id = window.setTimeout(() => setGlowing(false), 200);
    return () => window.clearTimeout(id);
  }, [text]);

  if (!text) {
    return (
      <span style={{ fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
        {placeholder}
      </span>
    );
  }

  return (
    <span
      style={{
        fontSize: '0.84rem',
        fontWeight: 700,
        color: glowing ? '#67E8F9' : 'var(--text-primary)',
        textShadow: glowing ? '0 0 12px rgba(16, 185, 129, 0.72)' : 'none',
        transition: 'color 200ms ease, text-shadow 200ms ease, opacity 180ms ease',
        whiteSpace: 'nowrap',
        overflow: 'hidden',
        textOverflow: 'ellipsis',
        maxWidth: '100%',
        display: 'block',
      }}
    >
      «{text}»
    </span>
  );
}

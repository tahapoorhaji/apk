const BLOCKED_SCHEMES = /^(javascript|file|content|intent|data|vbscript):/i;
const BIDI_SPOOF_CHARS = /[\u202A-\u202E\u2066-\u2069]/g;

export function sanitizeExternalUrl(rawUrl: string): string | null {
  if (!rawUrl || typeof rawUrl !== 'string') return null;
  const trimmed = rawUrl.replace(BIDI_SPOOF_CHARS, '').trim();
  if (!trimmed || BLOCKED_SCHEMES.test(trimmed)) return null;
  try {
    const parsed = new URL(trimmed);
    if (parsed.protocol !== 'https:' && parsed.protocol !== 'http:') {
      return null;
    }
    return parsed.toString();
  } catch {
    return null;
  }
}

export function sanitizeUntrustedText(rawText: string): string {
  if (!rawText || typeof rawText !== 'string') return '';
  return rawText.replace(BIDI_SPOOF_CHARS, '').replace(/\u0000/g, '').trim();
}

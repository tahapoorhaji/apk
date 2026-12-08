import { novaNative } from '../android/novaNative';

const SETTINGS_KEY = 'nova_user_settings_v1';
const AI_KEY_SECRET = 'nova_ai_api_key';

export type SttMode = 'auto' | 'vosk';
export type ThemeMode = 'dark' | 'light' | 'system';

export interface EmergencyContact {
  name: string;
  number: string;
}

export interface AiBrainConfig {
  provider: 'none' | 'gemini' | 'openai_compat';
  apiKey: string;
  baseUrl: string;
  model: string;
}

export interface GlassOpticsConfig {
  frost: number;
  bend: number;
  dispersion: number;
  depth: number;
  zoom: number;
}

export const DEFAULT_GLASS_OPTICS: GlassOpticsConfig = {
  frost: 1.2,
  bend: 1.5,
  dispersion: 0.85,
  depth: 0.32,
  zoom: 1.08,
};

export interface UserSettings {
  themeMode: ThemeMode;
  musicIslandEnabled: boolean;
  hapticsEnabled: boolean;
  reducedAnimations: boolean;
  liquidGlassRefraction: boolean;
  glassOptics: GlassOpticsConfig;
  preferOfflineStt: boolean;
  sttMode: SttMode;
  instantMode: boolean;
  continuousMode: boolean;
  emergencyPrimary: EmergencyContact | null;
  emergencyContacts: EmergencyContact[];
  sosMessage: string;
  contactAliases: Record<string, string>;
  aiBrain: AiBrainConfig;
}

const DEFAULT_SETTINGS: UserSettings = {
  themeMode: 'dark',
  musicIslandEnabled: false,
  hapticsEnabled: true,
  reducedAnimations: false,
  liquidGlassRefraction: true,
  glassOptics: DEFAULT_GLASS_OPTICS,
  preferOfflineStt: false,
  sttMode: 'auto',
  instantMode: false,
  continuousMode: true,
  emergencyPrimary: null,
  emergencyContacts: [],
  sosMessage: 'وضعیت اضطراری! لطفاً فوری با من تماس بگیرید.',
  contactAliases: {},
  aiBrain: {
    provider: 'none',
    apiKey: '',
    baseUrl: 'https://api.openai.com/v1',
    model: 'gemini-2.5-flash',
  },
};

type Listener = (settings: UserSettings) => void;
const listeners = new Set<Listener>();

export function getUserSettings(): UserSettings {
  if (typeof window === 'undefined') return DEFAULT_SETTINGS;
  try {
    const raw = window.localStorage.getItem(SETTINGS_KEY);
    if (!raw) return DEFAULT_SETTINGS;
    return {
      ...DEFAULT_SETTINGS,
      ...JSON.parse(raw),
      glassOptics: { ...DEFAULT_GLASS_OPTICS, ...(JSON.parse(raw).glassOptics || {}) },
    };
  } catch {
    return DEFAULT_SETTINGS;
  }
}

export function resolveEffectiveTheme(mode: ThemeMode): 'dark' | 'light' {
  if (mode === 'system' && typeof window !== 'undefined' && window.matchMedia) {
    return window.matchMedia('(prefers-color-scheme: light)').matches ? 'light' : 'dark';
  }
  return mode === 'light' ? 'light' : 'dark';
}

export function applyThemeToRoot(mode: ThemeMode): 'dark' | 'light' {
  const effective = resolveEffectiveTheme(mode);
  if (typeof document !== 'undefined') {
    document.documentElement.setAttribute('data-theme', effective);
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) {
      meta.setAttribute('content', effective === 'light' ? '#F4F6FA' : '#07090d');
    }
  }
  return effective;
}

export function applyGlassOpticsToRoot(optics: GlassOpticsConfig, enabled: boolean): void {
  if (typeof document === 'undefined') return;
  const root = document.documentElement;
  root.dataset.glisseRefraction = enabled ? 'on' : 'off';
  root.style.setProperty('--lg-blur', `${optics.frost}px`);
  root.style.setProperty('--lg-glass-bend', String(optics.bend));
  root.style.setProperty('--lg-glass-dispersion', String(optics.dispersion));
  root.style.setProperty('--lg-glass-depth', String(optics.depth));
  root.style.setProperty('--lg-glass-zoom', String(optics.zoom));
}

export function updateUserSettings(patch: Partial<UserSettings>): UserSettings {
  const next = { ...getUserSettings(), ...patch };
  const isNative = novaNative.isAvailable();
  if (isNative && patch.aiBrain?.apiKey !== undefined) {
    void novaNative.saveSecureSecret(AI_KEY_SECRET, patch.aiBrain.apiKey.trim());
  }
  const toPersist: UserSettings = isNative
    ? { ...next, aiBrain: { ...next.aiBrain, apiKey: '' } }
    : next;
  try {
    window.localStorage.setItem(SETTINGS_KEY, JSON.stringify(toPersist));
  } catch {
    // Ignore storage quota errors
  }
  listeners.forEach((fn) => fn(next));
  return next;
}

export async function getSecureAiApiKey(): Promise<string> {
  const local = getUserSettings().aiBrain.apiKey.trim();
  if (!novaNative.isAvailable()) return local;
  const vaulted = (await novaNative.getSecureSecret(AI_KEY_SECRET)).trim();
  if (!vaulted && local) {
    await novaNative.saveSecureSecret(AI_KEY_SECRET, local);
    return local;
  }
  return vaulted || local;
}

export async function setSecureAiApiKey(apiKey: string): Promise<void> {
  const cur = getUserSettings();
  updateUserSettings({ aiBrain: { ...cur.aiBrain, apiKey: apiKey.trim() } });
}

export function subscribeUserSettings(listener: Listener): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

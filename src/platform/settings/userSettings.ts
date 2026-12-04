const SETTINGS_KEY = 'nova_user_settings_v1';

export type SttMode = 'auto' | 'vosk';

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
  try {
    window.localStorage.setItem(SETTINGS_KEY, JSON.stringify(next));
  } catch {
    // Ignore storage quota errors
  }
  listeners.forEach((fn) => fn(next));
  return next;
}

export function subscribeUserSettings(listener: Listener): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

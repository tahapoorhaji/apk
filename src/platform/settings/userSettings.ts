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

export interface UserSettings {
  hapticsEnabled: boolean;
  reducedAnimations: boolean;
  liquidGlassRefraction: boolean;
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
    return { ...DEFAULT_SETTINGS, ...JSON.parse(raw) };
  } catch {
    return DEFAULT_SETTINGS;
  }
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

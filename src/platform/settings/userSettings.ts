const SETTINGS_KEY = 'nova_user_settings_v1';

export type SttMode = 'auto' | 'vosk';

export interface UserSettings {
  hapticsEnabled: boolean;
  reducedAnimations: boolean;
  preferOfflineStt: boolean;
  sttMode: SttMode;
  instantMode: boolean;
  wakeWordEnabled: boolean;
}

const DEFAULT_SETTINGS: UserSettings = {
  hapticsEnabled: true,
  reducedAnimations: false,
  preferOfflineStt: false,
  sttMode: 'auto',
  instantMode: false,
  wakeWordEnabled: false,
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

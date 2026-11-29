import { Capacitor, registerPlugin, type PluginListenerHandle } from '@capacitor/core';

export interface SpeechTextEvent {
  text: string;
}

export interface SpeechErrorEvent {
  code: number;
  message: string;
}

export interface SpeechStateEvent {
  state: 'ready' | 'listening' | 'processing' | 'ended';
}

export interface CallContactResult {
  matched: boolean;
  name?: string;
  number?: string;
  mode?: 'call' | 'dial';
}

export interface SendSmsResult {
  launched: boolean;
  matched: boolean;
  name?: string;
  number?: string;
}

export interface LaunchAppResult {
  launched: boolean;
  appLabel?: string;
  packageName?: string;
}

export interface FlashlightResult {
  enabled: boolean;
}

export interface AssistModeResult {
  isAssist: boolean;
}

export type SystemPanelType = 'wifi' | 'internet' | 'volume' | 'bluetooth' | 'settings';

export interface NovaNativePlugin {
  startListening(options?: { preferOffline?: boolean }): Promise<void>;
  stopListening(): Promise<void>;
  speak(options: { text: string }): Promise<void>;
  stopSpeaking(): Promise<void>;
  callContact(options: { name: string }): Promise<CallContactResult>;
  sendSms(options: { recipient?: string; body?: string }): Promise<SendSmsResult>;
  launchApp(options: { appName: string }): Promise<LaunchAppResult>;
  setAlarm(options: { hour: number; minute: number; message?: string }): Promise<void>;
  setTimer(options: { seconds: number; message?: string }): Promise<void>;
  toggleFlashlight(options?: { enabled?: boolean }): Promise<FlashlightResult>;
  openSystemPanel(options: { panel: SystemPanelType }): Promise<void>;
  closeAssistOverlay(): Promise<void>;
  isAssistMode(): Promise<AssistModeResult>;

  addListener(
    eventName: 'speechPartial',
    listenerFunc: (event: SpeechTextEvent) => void
  ): Promise<PluginListenerHandle>;
  addListener(
    eventName: 'speechResult',
    listenerFunc: (event: SpeechTextEvent) => void
  ): Promise<PluginListenerHandle>;
  addListener(
    eventName: 'speechError',
    listenerFunc: (event: SpeechErrorEvent) => void
  ): Promise<PluginListenerHandle>;
  addListener(
    eventName: 'speechState',
    listenerFunc: (event: SpeechStateEvent) => void
  ): Promise<PluginListenerHandle>;
}

const NovaNative = registerPlugin<NovaNativePlugin>('NovaNative');

export const isAndroidNative = (): boolean =>
  Capacitor.isNativePlatform() && Capacitor.getPlatform() === 'android';

export const novaNative = {
  isAvailable: isAndroidNative,

  async startListening(preferOffline = false): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.startListening({ preferOffline });
  },

  async stopListening(): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.stopListening();
  },

  async speak(text: string): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.speak({ text });
  },

  async stopSpeaking(): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.stopSpeaking();
  },

  async callContact(name: string): Promise<CallContactResult> {
    if (!isAndroidNative()) return { matched: false };
    return NovaNative.callContact({ name });
  },

  async sendSms(recipient: string, body: string): Promise<SendSmsResult> {
    if (!isAndroidNative()) return { launched: false, matched: false };
    return NovaNative.sendSms({ recipient, body });
  },

  async launchApp(appName: string): Promise<LaunchAppResult> {
    if (!isAndroidNative()) return { launched: false };
    return NovaNative.launchApp({ appName });
  },

  async setAlarm(hour: number, minute: number, message = 'آلارم NOVA'): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.setAlarm({ hour, minute, message });
  },

  async setTimer(seconds: number, message = 'تایمر NOVA'): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.setTimer({ seconds, message });
  },

  async toggleFlashlight(enabled?: boolean): Promise<FlashlightResult> {
    if (!isAndroidNative()) return { enabled: false };
    return NovaNative.toggleFlashlight(enabled === undefined ? {} : { enabled });
  },

  async openSystemPanel(panel: SystemPanelType): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.openSystemPanel({ panel });
  },

  async closeAssistOverlay(): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.closeAssistOverlay();
  },

  async isAssistMode(): Promise<boolean> {
    if (!isAndroidNative()) return false;
    try {
      const res = await NovaNative.isAssistMode();
      return Boolean(res?.isAssist);
    } catch {
      return false;
    }
  },

  addSpeechListeners(handlers: {
    onPartial: (text: string) => void;
    onResult: (text: string) => void;
    onError: (message: string) => void;
    onState?: (state: SpeechStateEvent['state']) => void;
  }): () => void {
    if (!isAndroidNative()) return () => {};
    let active = true;
    const handles: PluginListenerHandle[] = [];

    const register = async () => {
      const h1 = await NovaNative.addListener('speechPartial', (e) => {
        if (active && e?.text) handlers.onPartial(e.text);
      });
      const h2 = await NovaNative.addListener('speechResult', (e) => {
        if (active && e?.text) handlers.onResult(e.text);
      });
      const h3 = await NovaNative.addListener('speechError', (e) => {
        if (active) handlers.onError(e?.message || 'خطا در تشخیص گفتار');
      });
      const h4 = await NovaNative.addListener('speechState', (e) => {
        if (active && handlers.onState && e?.state) handlers.onState(e.state);
      });
      if (!active) {
        await Promise.all([h1.remove(), h2.remove(), h3.remove(), h4.remove()]);
      } else {
        handles.push(h1, h2, h3, h4);
      }
    };

    void register();

    return () => {
      active = false;
      for (const h of handles) {
        void h.remove();
      }
    };
  },
};

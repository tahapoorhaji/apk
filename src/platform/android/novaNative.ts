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
  provider?: string;
}

export interface ModelDownloadProgressEvent {
  progress: number;
  downloadedBytes: number;
  totalBytes: number;
  status: 'connecting' | 'downloading' | 'extracting' | 'ready';
}

export interface OfflineModelStatus {
  voskInstalled: boolean;
  voskSizeMb: number;
  sherpaTtsInstalled: boolean;
  sherpaTtsSizeMb: number;
  hasPersianTts: boolean;
  ttsEngine: string;
}

export interface ContactLookupResult {
  matched: boolean;
  name?: string;
  number?: string;
  permissionDenied?: boolean;
}

export interface CallContactResult {
  matched: boolean;
  name?: string;
  number?: string;
  mode?: 'call' | 'dial';
}

export interface SendSmsResult {
  launched: boolean;
  sentDirect?: boolean;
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

export type SystemPanelType = 'wifi' | 'internet' | 'volume' | 'bluetooth' | 'settings' | 'tts';
export type SocialAppType = 'whatsapp' | 'telegram' | 'eitaa';

export interface NovaNativePlugin {
  startListening(options?: { preferOffline?: boolean; sttMode?: 'auto' | 'vosk' }): Promise<{ provider?: string }>;
  stopListening(): Promise<void>;
  startWakeWord(): Promise<void>;
  stopWakeWord(): Promise<void>;
  getOfflineModelStatus(): Promise<OfflineModelStatus>;
  downloadVoskPersianModel(): Promise<{ success: boolean; message: string }>;
  deleteOfflineModels(): Promise<{ deleted: boolean }>;
  downloadPersianTtsModel(options?: { voice?: 'amir' | 'gyro' }): Promise<{ success: boolean; message: string }>;
  deletePersianTtsModel(): Promise<{ deleted: boolean }>;
  speak(options: { text: string }): Promise<void>;
  stopSpeaking(): Promise<void>;
  lookupContact(options: { name: string }): Promise<ContactLookupResult>;
  callContact(options: { name: string; number?: string }): Promise<CallContactResult>;
  sendSms(options: {
    recipient?: string;
    number?: string;
    body?: string;
    sendDirect?: boolean;
  }): Promise<SendSmsResult>;
  sendAppMessage(options: {
    app: SocialAppType;
    number?: string;
    body?: string;
  }): Promise<{ launched: boolean }>;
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
  addListener(
    eventName: 'modelDownloadProgress',
    listenerFunc: (event: ModelDownloadProgressEvent) => void
  ): Promise<PluginListenerHandle>;
  addListener(
    eventName: 'ttsDownloadProgress',
    listenerFunc: (event: ModelDownloadProgressEvent) => void
  ): Promise<PluginListenerHandle>;
  addListener(
    eventName: 'wakeWordDetected',
    listenerFunc: (event: { phrase: string }) => void
  ): Promise<PluginListenerHandle>;
}

const NovaNative = registerPlugin<NovaNativePlugin>('NovaNative');

export const isAndroidNative = (): boolean =>
  Capacitor.isNativePlatform() && Capacitor.getPlatform() === 'android';

export const novaNative = {
  isAvailable: isAndroidNative,

  async startListening(options?: { preferOffline?: boolean; sttMode?: 'auto' | 'vosk' }): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.startListening(options ?? { preferOffline: false, sttMode: 'auto' });
  },

  async stopListening(): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.stopListening();
  },

  async startWakeWord(): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.startWakeWord();
  },

  async stopWakeWord(): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.stopWakeWord();
  },

  async getOfflineModelStatus(): Promise<OfflineModelStatus> {
    if (!isAndroidNative()) {
      return {
        voskInstalled: false,
        voskSizeMb: 0,
        sherpaTtsInstalled: false,
        sherpaTtsSizeMb: 0,
        hasPersianTts: false,
        ttsEngine: 'web-speech',
      };
    }
    return NovaNative.getOfflineModelStatus();
  },

  async downloadVoskPersianModel(): Promise<{ success: boolean; message: string }> {
    if (!isAndroidNative()) {
      return { success: false, message: 'فقط روی اندروید در دسترس است.' };
    }
    return NovaNative.downloadVoskPersianModel();
  },

  async deleteOfflineModels(): Promise<boolean> {
    if (!isAndroidNative()) return false;
    const res = await NovaNative.deleteOfflineModels();
    return Boolean(res?.deleted);
  },

  async downloadPersianTtsModel(voice: 'amir' | 'gyro' = 'amir'): Promise<{ success: boolean; message: string }> {
    if (!isAndroidNative()) {
      return { success: false, message: 'فقط روی اندروید در دسترس است.' };
    }
    return NovaNative.downloadPersianTtsModel({ voice });
  },

  async deletePersianTtsModel(): Promise<boolean> {
    if (!isAndroidNative()) return false;
    const res = await NovaNative.deletePersianTtsModel();
    return Boolean(res?.deleted);
  },

  async speak(text: string): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.speak({ text });
  },

  async stopSpeaking(): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.stopSpeaking();
  },

  async lookupContact(name: string): Promise<ContactLookupResult> {
    if (!isAndroidNative()) return { matched: false };
    return NovaNative.lookupContact({ name });
  },

  async callContact(name: string, number?: string): Promise<CallContactResult> {
    if (!isAndroidNative()) return { matched: false };
    return NovaNative.callContact({ name, number });
  },

  async sendSms(
    recipient: string,
    body: string,
    options?: { number?: string; sendDirect?: boolean }
  ): Promise<SendSmsResult> {
    if (!isAndroidNative()) return { launched: false, matched: false };
    return NovaNative.sendSms({
      recipient,
      body,
      number: options?.number,
      sendDirect: options?.sendDirect ?? false,
    });
  },

  async sendAppMessage(app: SocialAppType, number: string, body: string): Promise<boolean> {
    if (!isAndroidNative()) return false;
    const res = await NovaNative.sendAppMessage({ app, number, body });
    return Boolean(res?.launched);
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

  addModelProgressListener(handler: (ev: ModelDownloadProgressEvent) => void): () => void {
    if (!isAndroidNative()) return () => {};
    let active = true;
    let handle: PluginListenerHandle | null = null;
    void NovaNative.addListener('modelDownloadProgress', (ev) => {
      if (active) handler(ev);
    }).then((h) => {
      if (active) handle = h;
      else void h.remove();
    });
    return () => {
      active = false;
      void handle?.remove();
    };
  },

  addTtsProgressListener(handler: (ev: ModelDownloadProgressEvent) => void): () => void {
    if (!isAndroidNative()) return () => {};
    let active = true;
    let handle: PluginListenerHandle | null = null;
    void NovaNative.addListener('ttsDownloadProgress', (ev) => {
      if (active) handler(ev);
    }).then((h) => {
      if (active) handle = h;
      else void h.remove();
    });
    return () => {
      active = false;
      void handle?.remove();
    };
  },

  addWakeWordListener(handler: (phrase: string) => void): () => void {
    if (!isAndroidNative()) return () => {};
    let active = true;
    let handle: PluginListenerHandle | null = null;
    void NovaNative.addListener('wakeWordDetected', (ev) => {
      if (active) handler(ev?.phrase || 'نوا');
    }).then((h) => {
      if (active) handle = h;
      else void h.remove();
    });
    return () => {
      active = false;
      void handle?.remove();
    };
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

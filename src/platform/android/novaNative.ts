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

export interface ContactCandidate {
  name: string;
  number: string;
  score: number;
}

export interface ContactLookupResult {
  matched: boolean;
  found?: boolean;
  name?: string;
  number?: string;
  score?: number;
  candidates?: ContactCandidate[];
  permissionDenied?: boolean;
}

export interface CallContactResult {
  matched: boolean;
  found?: boolean;
  name?: string;
  number?: string;
  mode?: 'call' | 'dial';
  candidates?: ContactCandidate[];
}

export interface DiscoveredMessenger {
  id: string;
  packageName: string;
  label: string;
  appVersion: string;
  status: 'verified' | 'available' | 'declared';
  requiresConfirmation?: boolean;
}

export interface DiscoveredCapabilities {
  scannedAt: number;
  messengers: DiscoveredMessenger[];
  aiApps: Array<{ id: string; packageName: string; label: string; appVersion: string; status: string }>;
  mediaServices: Array<{ packageName: string; label: string; status: string }>;
  verifiedLinks: Array<{ url: string; status: string }>;
  shortcuts: Array<{ packageName: string; id: string; label: string }>;
}

export interface ModelPackageInfo {
  id: string;
  type: 'stt' | 'tts';
  label: string;
  description: string;
  sizeMb: number;
  installed: boolean;
  active: boolean;
  actualSizeMb: number;
}

export interface ModelPackagesStatus {
  baseDir: string;
  activeSttModelId: string;
  activeTtsVoiceId: string;
  models: ModelPackageInfo[];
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

export interface ContactEntry {
  name: string;
  number: string;
}

export type VolumeAction = 'up' | 'down' | 'mute' | 'unmute' | 'set';
export type MediaAction = 'next' | 'previous' | 'play_pause' | 'play' | 'pause';
export type RingerModeType = 'silent' | 'vibrate' | 'normal' | 'dnd_on' | 'dnd_off';

export interface TtsDiagnostics {
  aarVersion?: string;
  installed?: boolean;
  modelPath?: string;
  modelSizeBytes?: number;
  tokensPath?: string;
  tokensSizeBytes?: number;
  dataDir?: string;
  phontabExists?: boolean;
  phontabSizeBytes?: number;
  sampleRate?: number;
  lastSampleCount?: number;
  lastError?: string;
}

export interface MediaStatus {
  active: boolean;
  title?: string;
  artist?: string;
  isPlaying?: boolean;
  packageName?: string;
  source?: 'external' | 'local';
}

export interface PermissionsStatus {
  microphone: boolean;
  contacts: boolean;
  sms: boolean;
  phone: boolean;
  location: boolean;
  accessibility: boolean;
  notifications: boolean;
  postNotifications?: boolean;
  bluetooth?: boolean;
  exactAlarm?: boolean;
}

export type SystemPanelType =
  | 'wifi'
  | 'internet'
  | 'volume'
  | 'bluetooth'
  | 'settings'
  | 'tts'
  | 'accessibility'
  | 'notifications'
  | 'exact_alarm';
export type SocialAppType = string;
export type PersianTtsVoice = 'amir' | 'gyro' | 'ganji';

export interface SmsPermissionState {
  readSms: boolean;
  sendSms: boolean;
  receiveSms: boolean;
  roleSms: boolean;
}

export interface ActiveSimInfo {
  subId: number;
  subscriptionId: number;
  slotIndex: number;
  displayLabel: string;
  displayName: string;
  carrierName: string;
}

export interface SmsThreadItem {
  threadId: string;
  address: string;
  displayName: string;
  snippet: string;
  date: number;
  unread: boolean;
  unreadCount?: number;
  subId?: number;
  subscriptionId: number;
  channel: 'sms' | 'nova';
}

export interface SmsMessageItem {
  id: string;
  address: string;
  body: string;
  date: number;
  type?: number;
  status?: number;
  outgoing: boolean;
  subId?: number;
  subscriptionId: number;
  channel: 'sms' | 'nova';
}

export interface NovaNativePlugin {
  startListening(options?: { preferOffline?: boolean; sttMode?: 'auto' | 'vosk' }): Promise<{ provider?: string }>;
  stopListening(): Promise<void>;
  speak(options: { text: string; turnId?: number }): Promise<void>;
  stopSpeaking(): Promise<void>;
  releaseAudioSession(): Promise<void>;
  getTtsDiagnostics(): Promise<TtsDiagnostics>;
  getVoiceDiagnostics(): Promise<{
    state?: string;
    provider?: string;
    micStartLatencyMs?: number;
    tapToFirstPcmMs?: number;
    permLatencyMs?: number;
    focusLatencyMs?: number;
    firstPartialLatencyMs?: number;
    finalLatencyMs?: number;
    recoveryCount?: number;
    lastError?: string;
  }>;
  testMicHealth(): Promise<{
    ok: boolean;
    sampleRate?: number;
    samplesRead?: number;
    rms?: number;
    peak?: number;
    aecAvailable?: boolean;
    nsAvailable?: boolean;
    message: string;
  }>;
  getMediaStatus(): Promise<MediaStatus>;
  getPermissionsStatus(): Promise<PermissionsStatus>;
  requestPermission(options: { alias: string }): Promise<{ granted: boolean }>;
  getContacts(): Promise<{ contacts: ContactEntry[]; permissionDenied?: boolean }>;
  saveContact(options: { name: string; number: string }): Promise<{
    saved: boolean;
    name?: string;
    number?: string;
    permissionDenied?: boolean;
  }>;
  getLocation(): Promise<{ available: boolean; lat?: number; lng?: number }>;
  getBatteryStatus(): Promise<{ level: number; charging: boolean }>;
  clipboardAction(options: { action: 'read' | 'write'; text?: string }): Promise<{ ok: boolean; text?: string }>;
  setRingerMode(options: { mode: RingerModeType }): Promise<{ ok?: boolean; needsPermission?: boolean }>;
  setBrightness(options: { action: 'up' | 'down' | 'set'; percent?: number }): Promise<{
    ok?: boolean;
    percent?: number;
    needsPermission?: boolean;
  }>;
  getSmsPermissionState(): Promise<SmsPermissionState>;
  requestSmsPermissions(): Promise<SmsPermissionState>;
  getActiveSims(): Promise<{ sims: ActiveSimInfo[] }>;
  getSmsThreads(options?: { limit?: number; offset?: number }): Promise<{ threads: SmsThreadItem[] }>;
  getThreadMessages(options: { threadId: string; beforeDateMs?: number; limit?: number }): Promise<{ messages: SmsMessageItem[] }>;
  sendSmsWithSim(options: { subscriptionId?: number; destination: string; body: string }): Promise<{ sentDirect: boolean; launched: boolean; message?: SmsMessageItem }>;
  getNotifications(): Promise<{ connected: boolean; notifications: string }>;
  clearNotifications(): Promise<void>;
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
  controlVolume(options: { action: VolumeAction; percent?: number; stream?: 'music' | 'ring' }): Promise<{ percent: number }>;
  controlMedia(options: { action: MediaAction }): Promise<{ ok?: boolean; via?: string; needsNotificationAccess?: boolean }>;
  toggleConnectivity(options: {
    target: 'wifi' | 'bluetooth' | 'data';
    enabled: boolean;
  }): Promise<{ ok?: boolean; automated?: boolean }>;
  accessibilityAction(options: {
    action: 'status' | 'dump' | 'click' | 'input' | 'global' | 'scroll';
    text?: string;
    sendLabel?: string;
    globalAction?: 'back' | 'home' | 'recents' | 'notifications' | 'quick_settings' | 'screenshot' | 'lock';
    direction?: 'up' | 'down';
  }): Promise<{ enabled: boolean; ok?: boolean; tree?: string }>;
  setAlarm(options: { hour: number; minute: number; message?: string }): Promise<void>;
  setTimer(options: { seconds: number; message?: string }): Promise<void>;
  addCalendarEvent(options: { title: string; startMs: number }): Promise<{ launched: boolean }>;
  runUiMacro(options: { macroName: string; query?: string }): Promise<{ ok: boolean; message?: string; needsAccessibility?: boolean }>;
  discoverDeviceCapabilities(options?: { forceRefresh?: boolean }): Promise<DiscoveredCapabilities>;
  findContactAppActions(options: { name: string; number: string }): Promise<{ videoApp: string | null }>;
  getModelPackagesStatus(): Promise<ModelPackagesStatus>;
  selectModelPackage(options: { type: 'stt' | 'tts'; modelId: string }): Promise<{ ok: boolean; message?: string }>;
  downloadModelPackage(options: { type: 'stt' | 'tts'; modelId: string }): Promise<{ success: boolean; message: string }>;
  deleteModelPackage(options: { type: 'stt' | 'tts'; modelId: string }): Promise<{ deleted: boolean }>;
  toggleFlashlight(options?: { enabled?: boolean }): Promise<FlashlightResult>;
  openSystemPanel(options: { panel: SystemPanelType }): Promise<void>;
  saveSecureSecret(options: { key: string; value: string }): Promise<{ ok: boolean }>;
  getSecureSecret(options: { key: string }): Promise<{ value: string }>;
  getStorageBreakdown(): Promise<{
    sttBytes: number;
    ttsBytes: number;
    cacheBytes: number;
    filesBytes: number;
    totalBytes: number;
  }>;
  clearSafeCache(): Promise<{ ok: boolean; freedBytes: number }>;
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
    eventName: 'captureStarted',
    listenerFunc: (event: { timestampNs?: number; sampleRate?: number }) => void
  ): Promise<PluginListenerHandle>;
  addListener(
    eventName: 'speechLevel',
    listenerFunc: (event: { rms?: number }) => void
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
    eventName: 'ttsState',
    listenerFunc: (event: { state: 'speaking' | 'ended'; turnId?: number }) => void
  ): Promise<PluginListenerHandle>;
  addListener(
    eventName: 'ttsError',
    listenerFunc: (event: { message: string; turnId?: number }) => void
  ): Promise<PluginListenerHandle>;
  addListener(
    eventName: 'mediaState',
    listenerFunc: (event: MediaStatus) => void
  ): Promise<PluginListenerHandle>;
  addListener(
    eventName: 'smsReceived',
    listenerFunc: (event: { address: string; body: string; date: number }) => void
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

  async addCalendarEvent(options: { title: string; startMs: number }): Promise<boolean> {
    if (!isAndroidNative()) return false;
    const res = await NovaNative.addCalendarEvent(options);
    return Boolean(res?.launched);
  },

  async runUiMacro(options: {
    macroName: string;
    query?: string;
  }): Promise<{ ok: boolean; message?: string; needsAccessibility?: boolean }> {
    if (!isAndroidNative()) return { ok: false, message: 'فقط روی اندروید در دسترس است.' };
    return NovaNative.runUiMacro(options);
  },

  async discoverDeviceCapabilities(forceRefresh = false): Promise<DiscoveredCapabilities> {
    if (!isAndroidNative()) {
      return {
        scannedAt: Date.now(),
        messengers: [],
        aiApps: [],
        mediaServices: [],
        verifiedLinks: [],
        shortcuts: [],
      };
    }
    return NovaNative.discoverDeviceCapabilities({ forceRefresh });
  },

  async findContactAppActions(name: string, number: string): Promise<{ videoApp: string | null }> {
    if (!isAndroidNative()) return { videoApp: null };
    return NovaNative.findContactAppActions({ name, number });
  },

  async getModelPackagesStatus(): Promise<ModelPackagesStatus> {
    if (!isAndroidNative()) {
      return {
        baseDir: '',
        activeSttModelId: 'vosk-fa-0.42',
        activeTtsVoiceId: 'piper-amir',
        models: [],
      };
    }
    return NovaNative.getModelPackagesStatus();
  },

  async selectModelPackage(type: 'stt' | 'tts', modelId: string): Promise<{ ok: boolean; message?: string }> {
    if (!isAndroidNative()) return { ok: false, message: 'فقط روی اندروید در دسترس است.' };
    return NovaNative.selectModelPackage({ type, modelId });
  },

  async downloadModelPackage(type: 'stt' | 'tts', modelId: string): Promise<{ success: boolean; message: string }> {
    if (!isAndroidNative()) return { success: false, message: 'فقط روی اندروید در دسترس است.' };
    return NovaNative.downloadModelPackage({ type, modelId });
  },

  async deleteModelPackage(type: 'stt' | 'tts', modelId: string): Promise<boolean> {
    if (!isAndroidNative()) return false;
    const res = await NovaNative.deleteModelPackage({ type, modelId });
    return Boolean(res?.deleted);
  },

  async speak(text: string, turnId?: number): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.speak(turnId === undefined ? { text } : { text, turnId });
  },

  async stopSpeaking(): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.stopSpeaking();
  },

  async releaseAudioSession(): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.releaseAudioSession();
  },

  async getTtsDiagnostics(): Promise<TtsDiagnostics> {
    if (!isAndroidNative()) return {};
    return NovaNative.getTtsDiagnostics();
  },

  async getVoiceDiagnostics() {
    if (!isAndroidNative()) return {};
    return NovaNative.getVoiceDiagnostics();
  },

  async testMicHealth() {
    if (!isAndroidNative()) {
      return { ok: false, message: 'تست سخت‌افزار میکروفون فقط روی اندروید در دسترس است.' };
    }
    return NovaNative.testMicHealth();
  },

  async getMediaStatus(): Promise<MediaStatus> {
    if (!isAndroidNative()) return { active: false };
    return NovaNative.getMediaStatus();
  },

  async getPermissionsStatus(): Promise<PermissionsStatus> {
    if (!isAndroidNative()) {
      return {
        microphone: false,
        contacts: false,
        sms: false,
        phone: false,
        location: false,
        accessibility: false,
        notifications: false,
      };
    }
    return NovaNative.getPermissionsStatus();
  },

  async requestPermission(alias: string): Promise<{ granted: boolean }> {
    if (!isAndroidNative()) return { granted: false };
    return NovaNative.requestPermission({ alias });
  },

  async getContacts(): Promise<ContactEntry[]> {
    if (!isAndroidNative()) return [];
    const res = await NovaNative.getContacts();
    return res?.contacts ?? [];
  },

  async saveContact(name: string, number: string) {
    if (!isAndroidNative()) return { saved: false };
    return NovaNative.saveContact({ name, number });
  },

  async getLocation() {
    if (!isAndroidNative()) return { available: false };
    return NovaNative.getLocation();
  },

  async getBatteryStatus() {
    if (!isAndroidNative()) return { level: -1, charging: false };
    return NovaNative.getBatteryStatus();
  },

  async clipboardAction(action: 'read' | 'write', text?: string) {
    if (!isAndroidNative()) return { ok: false, text: '' };
    return NovaNative.clipboardAction(text === undefined ? { action } : { action, text });
  },

  async setRingerMode(mode: RingerModeType) {
    if (!isAndroidNative()) return { ok: false };
    return NovaNative.setRingerMode({ mode });
  },

  async setBrightness(action: 'up' | 'down' | 'set', percent?: number) {
    if (!isAndroidNative()) return { ok: false };
    return NovaNative.setBrightness(percent === undefined ? { action } : { action, percent });
  },

  async getNotifications(): Promise<{ connected: boolean; items: { app: string; title: string; text: string }[] }> {
    if (!isAndroidNative()) return { connected: false, items: [] };
    const res = await NovaNative.getNotifications();
    let items: { app: string; title: string; text: string }[] = [];
    try {
      items = JSON.parse(res.notifications || '[]');
    } catch {
      items = [];
    }
    return { connected: Boolean(res?.connected), items };
  },

  async clearNotifications(): Promise<void> {
    if (!isAndroidNative()) return;
    await NovaNative.clearNotifications();
  },

  async controlVolume(
    action: VolumeAction,
    percent?: number,
    stream: 'music' | 'ring' = 'music'
  ): Promise<{ percent: number }> {
    if (!isAndroidNative()) return { percent: 50 };
    return NovaNative.controlVolume(percent === undefined ? { action, stream } : { action, percent, stream });
  },

  async controlMedia(action: MediaAction) {
    if (!isAndroidNative()) return { ok: false };
    return NovaNative.controlMedia({ action });
  },

  async toggleConnectivity(target: 'wifi' | 'bluetooth' | 'data', enabled: boolean) {
    if (!isAndroidNative()) return { ok: false };
    return NovaNative.toggleConnectivity({ target, enabled });
  },

  async accessibilityAction(options: {
    action: 'status' | 'dump' | 'click' | 'input' | 'global' | 'scroll';
    text?: string;
    sendLabel?: string;
    globalAction?: 'back' | 'home' | 'recents' | 'notifications' | 'quick_settings' | 'screenshot' | 'lock';
    direction?: 'up' | 'down';
  }): Promise<{ enabled: boolean; ok?: boolean; tree?: string }> {
    if (!isAndroidNative()) return { enabled: false };
    return NovaNative.accessibilityAction(options);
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

  async getSmsPermissionState(): Promise<SmsPermissionState> {
    if (!isAndroidNative()) {
      return { readSms: false, sendSms: false, receiveSms: false, roleSms: false };
    }
    return NovaNative.getSmsPermissionState();
  },

  async requestSmsPermissions(): Promise<SmsPermissionState> {
    if (!isAndroidNative()) {
      return { readSms: false, sendSms: false, receiveSms: false, roleSms: false };
    }
    return NovaNative.requestSmsPermissions();
  },

  async getActiveSims(): Promise<ActiveSimInfo[]> {
    if (!isAndroidNative()) return [];
    const res = await NovaNative.getActiveSims();
    return res?.sims ?? [];
  },

  async getSmsThreads(limit = 40, offset = 0): Promise<SmsThreadItem[]> {
    if (!isAndroidNative()) return [];
    const res = await NovaNative.getSmsThreads({ limit, offset });
    return res?.threads ?? [];
  },

  async getThreadMessages(threadId: string, beforeDateMs = 0, limit = 50): Promise<SmsMessageItem[]> {
    if (!isAndroidNative()) return [];
    const res = await NovaNative.getThreadMessages({ threadId, beforeDateMs, limit });
    return res?.messages ?? [];
  },

  async sendSmsWithSim(subscriptionId: number, destination: string, body: string): Promise<{ sentDirect: boolean; launched: boolean; message?: SmsMessageItem }> {
    if (!isAndroidNative()) return { sentDirect: false, launched: false };
    return NovaNative.sendSmsWithSim({ subscriptionId, destination, body });
  },

  addSmsReceivedListener(handler: (ev: { address: string; body: string; date: number }) => void): () => void {
    if (!isAndroidNative()) return () => {};
    let active = true;
    let handle: PluginListenerHandle | null = null;
    void NovaNative.addListener('smsReceived', (ev) => {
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

  async saveSecureSecret(key: string, value: string): Promise<boolean> {
    if (!isAndroidNative()) return false;
    const res = await NovaNative.saveSecureSecret({ key, value });
    return Boolean(res?.ok);
  },

  async getSecureSecret(key: string): Promise<string> {
    if (!isAndroidNative()) return '';
    const res = await NovaNative.getSecureSecret({ key });
    return res?.value ?? '';
  },

  async getStorageBreakdown() {
    if (!isAndroidNative()) {
      return { sttBytes: 0, ttsBytes: 0, cacheBytes: 0, filesBytes: 0, totalBytes: 0 };
    }
    return NovaNative.getStorageBreakdown();
  },

  async clearSafeCache() {
    if (!isAndroidNative()) return { ok: false, freedBytes: 0 };
    return NovaNative.clearSafeCache();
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

  addTtsPlaybackListeners(handlers: {
    onState?: (state: 'speaking' | 'ended', turnId?: number) => void;
    onError?: (message: string, turnId?: number) => void;
  }): () => void {
    if (!isAndroidNative()) return () => {};
    let active = true;
    const handles: PluginListenerHandle[] = [];
    const reg = async () => {
      const h1 = await NovaNative.addListener('ttsState', (ev) => {
        if (active && handlers.onState && ev?.state) handlers.onState(ev.state, ev.turnId);
      });
      const h2 = await NovaNative.addListener('ttsError', (ev) => {
        if (active && handlers.onError && ev?.message) handlers.onError(ev.message, ev.turnId);
      });
      if (!active) {
        await Promise.all([h1.remove(), h2.remove()]);
      } else {
        handles.push(h1, h2);
      }
    };
    void reg();
    return () => {
      active = false;
      for (const h of handles) void h.remove();
    };
  },

  addMediaStateListener(handler: (status: MediaStatus) => void): () => void {
    if (!isAndroidNative()) return () => {};
    let active = true;
    let handle: PluginListenerHandle | null = null;
    void NovaNative.addListener('mediaState', (ev) => {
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

  bindFastSpeechHandlers(handlers: {
    onPartial: (text: string) => void;
    onResult: (text: string) => void;
    onError: (message: string) => void;
    onState?: (state: SpeechStateEvent['state']) => void;
    onCaptureStarted?: () => void;
    onRmsLevel?: (rms: number) => void;
  }): () => void {
    const win = window as unknown as {
      __novaSharedSpeechBound?: boolean;
      __novaActiveSpeechHandlers?: typeof handlers | null;
    };
    win.__novaActiveSpeechHandlers = handlers;
    if (!win.__novaSharedSpeechBound && isAndroidNative()) {
      win.__novaSharedSpeechBound = true;
      void NovaNative.addListener('speechPartial', (e) => {
        if (e?.text) win.__novaActiveSpeechHandlers?.onPartial(e.text);
      });
      void NovaNative.addListener('speechResult', (e) => {
        if (e?.text) win.__novaActiveSpeechHandlers?.onResult(e.text);
      });
      void NovaNative.addListener('speechError', (e) => {
        win.__novaActiveSpeechHandlers?.onError(e?.message || 'خطا در تشخیص گفتار');
      });
      void NovaNative.addListener('speechState', (e) => {
        if (e?.state) win.__novaActiveSpeechHandlers?.onState?.(e.state);
      });
      void NovaNative.addListener('captureStarted', () => {
        win.__novaActiveSpeechHandlers?.onCaptureStarted?.();
      });
      void NovaNative.addListener('speechLevel', (e) => {
        if (typeof e?.rms === 'number') win.__novaActiveSpeechHandlers?.onRmsLevel?.(e.rms);
      });
    }
    return () => {
      if (win.__novaActiveSpeechHandlers === handlers) {
        win.__novaActiveSpeechHandlers = null;
      }
    };
  },

  async addSpeechListenersReady(handlers: {
    onPartial: (text: string) => void;
    onResult: (text: string) => void;
    onError: (message: string) => void;
    onState?: (state: SpeechStateEvent['state']) => void;
    onCaptureStarted?: () => void;
    onRmsLevel?: (rms: number) => void;
  }): Promise<() => void> {
    if (!isAndroidNative()) return () => {};
    let active = true;
    const handles = await Promise.all([
      NovaNative.addListener('speechPartial', (e) => {
        if (active && e?.text) handlers.onPartial(e.text);
      }),
      NovaNative.addListener('speechResult', (e) => {
        if (active && e?.text) handlers.onResult(e.text);
      }),
      NovaNative.addListener('speechError', (e) => {
        if (active) handlers.onError(e?.message || 'خطا در تشخیص گفتار');
      }),
      NovaNative.addListener('speechState', (e) => {
        if (active && handlers.onState && e?.state) handlers.onState(e.state);
      }),
      NovaNative.addListener('captureStarted', () => {
        if (active && handlers.onCaptureStarted) handlers.onCaptureStarted();
      }),
      NovaNative.addListener('speechLevel', (e) => {
        if (active && handlers.onRmsLevel && typeof e?.rms === 'number') handlers.onRmsLevel(e.rms);
      }),
    ]);

    return () => {
      active = false;
      for (const h of handles) {
        void h.remove();
      }
    };
  },

  addSpeechListeners(handlers: {
    onPartial: (text: string) => void;
    onResult: (text: string) => void;
    onError: (message: string) => void;
    onState?: (state: SpeechStateEvent['state']) => void;
    onCaptureStarted?: () => void;
    onRmsLevel?: (rms: number) => void;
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
      const h5 = await NovaNative.addListener('captureStarted', () => {
        if (active && handlers.onCaptureStarted) handlers.onCaptureStarted();
      });
      const h6 = await NovaNative.addListener('speechLevel', (e) => {
        if (active && handlers.onRmsLevel && typeof e?.rms === 'number') handlers.onRmsLevel(e.rms);
      });
      if (!active) {
        await Promise.all([h1.remove(), h2.remove(), h3.remove(), h4.remove(), h5.remove(), h6.remove()]);
      } else {
        handles.push(h1, h2, h3, h4, h5, h6);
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

import { createPersianRecognizer, isSpeechSupported, type PersianRecognizerHandle } from './voiceAssistant';

export type VoiceConsumerId = 'CHAT_INLINE' | 'ISLAND_OVERLAY';

export interface VoiceSessionCallbacks {
  onInterim: (text: string) => void;
  onFinal: (text: string) => void;
  onError: (msg: string) => void;
  onEnd: () => void;
  onCaptureStarted?: () => void;
  onRmsLevel?: (rms: number) => void;
}

class VoiceSessionManager {
  private activeConsumer: VoiceConsumerId | null = null;
  private activeHandle: PersianRecognizerHandle | null = null;
  private sessionSeq = 0;

  isSupported(): boolean {
    return isSpeechSupported();
  }

  isActiveFor(consumer: VoiceConsumerId): boolean {
    return this.activeConsumer === consumer && this.activeHandle !== null;
  }

  start(consumer: VoiceConsumerId, callbacks: VoiceSessionCallbacks): boolean {
    if (!isSpeechSupported()) {
      callbacks.onError('تشخیص گفتار روی این دستگاه در دسترس نیست.');
      callbacks.onEnd();
      return false;
    }

    this.stop();
    const seq = ++this.sessionSeq;
    this.activeConsumer = consumer;

    const handle = createPersianRecognizer({
      onInterim: (text) => {
        if (this.sessionSeq === seq && this.activeConsumer === consumer) {
          callbacks.onInterim(text);
        }
      },
      onFinal: (text) => {
        if (this.sessionSeq === seq && this.activeConsumer === consumer) {
          this.activeHandle = null;
          this.activeConsumer = null;
          callbacks.onFinal(text);
        }
      },
      onError: (msg) => {
        if (this.sessionSeq === seq && this.activeConsumer === consumer) {
          this.activeHandle = null;
          this.activeConsumer = null;
          callbacks.onError(msg);
        }
      },
      onEnd: () => {
        if (this.sessionSeq === seq && this.activeConsumer === consumer) {
          this.activeHandle = null;
          this.activeConsumer = null;
          callbacks.onEnd();
        }
      },
      onCaptureStarted: () => {
        if (this.sessionSeq === seq && this.activeConsumer === consumer) {
          callbacks.onCaptureStarted?.();
        }
      },
      onRmsLevel: (rms) => {
        if (this.sessionSeq === seq && this.activeConsumer === consumer) {
          callbacks.onRmsLevel?.(rms);
        }
      },
    });

    if (!handle) {
      this.activeConsumer = null;
      callbacks.onError('امکان راه‌اندازی میکروفون وجود ندارد.');
      callbacks.onEnd();
      return false;
    }

    this.activeHandle = handle;
    handle.start();
    return true;
  }

  stop(consumer?: VoiceConsumerId): void {
    if (consumer && this.activeConsumer !== consumer) return;
    this.sessionSeq++;
    const h = this.activeHandle;
    this.activeHandle = null;
    this.activeConsumer = null;
    h?.stop();
  }
}

export const voiceSessionManager = new VoiceSessionManager();

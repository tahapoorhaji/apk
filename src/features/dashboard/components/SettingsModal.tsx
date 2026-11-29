import { useEffect, useState } from 'react';
import { motion } from 'motion/react';
import { Download, Settings, Trash2, Volume2, X } from 'lucide-react';
import { novaNative, type OfflineModelStatus } from '../../../platform/android/novaNative';
import { speakPersian } from '../../../platform/speech/voiceAssistant';
import {
  getUserSettings,
  updateUserSettings,
  type UserSettings,
} from '../../../platform/settings/userSettings';

interface SettingsModalProps {
  onClose: () => void;
}

export function SettingsModal({ onClose }: SettingsModalProps) {
  const [settings, setSettings] = useState<UserSettings>(() => getUserSettings());
  const [modelStatus, setModelStatus] = useState<OfflineModelStatus | null>(null);
  const [downloading, setDownloading] = useState(false);
  const [progress, setProgress] = useState(0);
  const [statusMessage, setStatusMessage] = useState('');

  const refreshStatus = async () => {
    const s = await novaNative.getOfflineModelStatus();
    setModelStatus(s);
  };

  useEffect(() => {
    void refreshStatus();
    const unsub = novaNative.addModelProgressListener((ev) => {
      setProgress(ev.progress);
      if (ev.status === 'extracting') setStatusMessage('در حال استخراج فایل‌های مدل...');
      else if (ev.status === 'downloading') setStatusMessage(`در حال دانلود (${ev.progress}%)...`);
      else if (ev.status === 'ready') {
        setStatusMessage('مدل آفلاین فارسی با موفقیت نصب شد.');
        setDownloading(false);
        void refreshStatus();
      }
    });
    return unsub;
  }, []);

  const handleDownloadVosk = async () => {
    if (!novaNative.isAvailable()) {
      setStatusMessage('دانلود مدل آفلاین فقط روی نسخه اندروید فعال است.');
      return;
    }
    setDownloading(true);
    setProgress(0);
    setStatusMessage('در حال اتصال به سرور...');
    try {
      const res = await novaNative.downloadVoskPersianModel();
      setStatusMessage(res.message);
    } catch (e) {
      setStatusMessage(e instanceof Error ? e.message : 'خطا در دانلود مدل');
    } finally {
      setDownloading(false);
      void refreshStatus();
    }
  };

  const handleDeleteVosk = async () => {
    await novaNative.deleteOfflineModels();
    setStatusMessage('مدل آفلاین حذف شد.');
    await refreshStatus();
  };

  const toggleSetting = (key: keyof UserSettings) => {
    const next = updateUserSettings({ [key]: !settings[key] });
    setSettings(next);
  };

  return (
    <motion.div
      className="modal-overlay"
      initial={{ opacity: 0 }}
      animate={{ opacity: 1 }}
      exit={{ opacity: 0 }}
      onClick={onClose}
    >
      <motion.div
        className="modal-card liquid-glass-refract"
        initial={{ opacity: 0, scale: 0.92, y: 16 }}
        animate={{ opacity: 1, scale: 1, y: 0 }}
        exit={{ opacity: 0, scale: 0.94, y: 12 }}
        onClick={(e) => e.stopPropagation()}
        style={{ maxHeight: '86vh', overflowY: 'auto' }}
      >
        <div className="modal-header">
          <div className="nova-brand-row">
            <Settings size={18} color="var(--emerald-primary)" />
            <span className="modal-title">تنظیمات و مدل‌های آفلاین</span>
          </div>
          <button className="icon-btn" onClick={onClose}>
            <X size={16} />
          </button>
        </div>

        {/* 1. Vosk Offline STT */}
        <div className="surface-card" style={{ padding: 14, gap: 10 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <strong style={{ fontSize: '0.88rem' }}>تشخیص گفتار ۱۰۰٪ آفلاین (Vosk فارسی)</strong>
            <span className="assistant-state-badge">
              {modelStatus?.voskInstalled ? `نصب‌شده (${modelStatus.voskSizeMb} MB)` : 'نصب‌نشده'}
            </span>
          </div>
          <p style={{ fontSize: '0.78rem', color: 'var(--text-secondary)', lineHeight: 1.6 }}>
            مدل سبک فارسی (~۵۳ مگابایت) برای کارکرد دستیار صوتی بدون نیاز به اینترنت.
          </p>

          {downloading && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
              <div className="nova-progress-track">
                <div
                  className="nova-progress-fill"
                  style={{ width: `${Math.max(4, progress)}%`, transition: 'width 200ms ease' }}
                />
              </div>
              <span style={{ fontSize: '0.74rem', color: 'var(--emerald-primary)' }}>{statusMessage}</span>
            </div>
          )}

          {!downloading && statusMessage && (
            <span style={{ fontSize: '0.75rem', color: 'var(--gold-metallic)' }}>{statusMessage}</span>
          )}

          <div style={{ display: 'flex', gap: 8 }}>
            <button
              className="btn-emerald"
              style={{ padding: '9px 12px', fontSize: '0.82rem' }}
              disabled={downloading}
              onClick={() => void handleDownloadVosk()}
            >
              <Download size={15} />
              <span>{modelStatus?.voskInstalled ? 'بروزرسانی مدل' : 'دانلود مدل فارسی (~53MB)'}</span>
            </button>
            {modelStatus?.voskInstalled && (
              <button
                className="icon-btn danger"
                style={{ width: 40, height: 40 }}
                onClick={() => void handleDeleteVosk()}
                title="حذف مدل"
              >
                <Trash2 size={16} />
              </button>
            )}
          </div>
        </div>

        {/* 2. Offline Persian TTS */}
        <div className="surface-card" style={{ padding: 14, gap: 10 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <strong style={{ fontSize: '0.88rem' }}>موتور گفتار فارسی (TTS)</strong>
            <span className="assistant-state-badge">
              {modelStatus?.hasPersianTts ? 'صدای فارسی فعال' : 'پیش‌فرض سیستم'}
            </span>
          </div>
          <p style={{ fontSize: '0.78rem', color: 'var(--text-secondary)', lineHeight: 1.6 }}>
            موتور فعلی: {modelStatus?.ttsEngine || 'پیش‌فرض اندروید'} — برای صدای فارسی آفلاین با کیفیت بالا می‌توانید موتورهای Sherpa-ONNX (مدل‌های fa_IR-amir / fa_IR-gyro) یا eSpeak-NG را در تنظیمات TTS گوشی فعال کنید.
          </p>
          <div style={{ display: 'flex', gap: 8 }}>
            <button
              className="btn-gold-outline"
              style={{ flex: 1, padding: '9px 12px', fontSize: '0.82rem' }}
              onClick={() => speakPersian('سلام! من دستیار هوشمند نوا هستم و آماده‌ام.')}
            >
              <Volume2 size={15} />
              <span>تست صدای فارسی</span>
            </button>
            {novaNative.isAvailable() && (
              <button
                className="btn-ghost"
                style={{ fontSize: '0.8rem' }}
                onClick={() => void novaNative.openSystemPanel('tts')}
              >
                تنظیمات TTS
              </button>
            )}
          </div>
        </div>

        {/* 3. UX & Performance Toggles */}
        <div className="surface-card" style={{ padding: 14, gap: 10 }}>
          <strong style={{ fontSize: '0.88rem' }}>تجربه کاربری و عملکرد</strong>
          <label style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: '0.84rem', cursor: 'pointer' }}>
            <span>لرزش لمسی (Haptics)</span>
            <input
              type="checkbox"
              checked={settings.hapticsEnabled}
              onChange={() => toggleSetting('hapticsEnabled')}
            />
          </label>
          <label style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: '0.84rem', cursor: 'pointer' }}>
            <span>کاهش انیمیشن‌ها (Reduced Motion)</span>
            <input
              type="checkbox"
              checked={settings.reducedAnimations}
              onChange={() => toggleSetting('reducedAnimations')}
            />
          </label>
        </div>
      </motion.div>
    </motion.div>
  );
}

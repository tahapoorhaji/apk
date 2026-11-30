import { useEffect, useState } from 'react';
import { motion } from 'motion/react';
import { Brain, CheckCircle2, Download, Mic, Settings, ShieldAlert, Trash2, Volume2, X, XCircle, Zap } from 'lucide-react';
import {
  novaNative,
  type OfflineModelStatus,
  type PermissionsStatus,
  type PersianTtsVoice,
  type TtsDiagnostics,
} from '../../../platform/android/novaNative';
import { speakPersian } from '../../../platform/speech/voiceAssistant';
import {
  getUserSettings,
  updateUserSettings,
  type SttMode,
  type UserSettings,
} from '../../../platform/settings/userSettings';

interface SettingsModalProps {
  onClose: () => void;
}

export function SettingsModal({ onClose }: SettingsModalProps) {
  const [settings, setSettings] = useState<UserSettings>(() => getUserSettings());
  const [modelStatus, setModelStatus] = useState<OfflineModelStatus | null>(null);

  const [downloadingStt, setDownloadingStt] = useState(false);
  const [sttProgress, setSttProgress] = useState(0);
  const [sttMessage, setSttMessage] = useState('');

  const [downloadingTts, setDownloadingTts] = useState(false);
  const [ttsProgress, setTtsProgress] = useState(0);
  const [ttsMessage, setTtsMessage] = useState('');
  const [ttsVoice, setTtsVoice] = useState<PersianTtsVoice>('amir');
  const [ttsDiag, setTtsDiag] = useState<TtsDiagnostics | null>(null);
  const [perms, setPerms] = useState<PermissionsStatus | null>(null);

  const refreshStatus = async () => {
    const [s, p] = await Promise.all([
      novaNative.getOfflineModelStatus(),
      novaNative.getPermissionsStatus(),
    ]);
    setModelStatus(s);
    setPerms(p);
  };

  useEffect(() => {
    void refreshStatus();
    const unsubStt = novaNative.addModelProgressListener((ev) => {
      setSttProgress(ev.progress);
      if (ev.status === 'extracting') setSttMessage('در حال استخراج مدل گفتار...');
      else if (ev.status === 'downloading') setSttMessage(`در حال دانلود (${ev.progress}%)...`);
      else if (ev.status === 'ready') {
        setSttMessage('مدل آفلاین فارسی با موفقیت نصب شد.');
        setDownloadingStt(false);
        void refreshStatus();
      }
    });
    const unsubTts = novaNative.addTtsProgressListener((ev) => {
      setTtsProgress(ev.progress);
      if (ev.status === 'extracting') setTtsMessage('در حال استخراج صدای فارسی...');
      else if (ev.status === 'downloading') setTtsMessage(`در حال دانلود صدا (${ev.progress}%)...`);
      else if (ev.status === 'ready') {
        setTtsMessage('صدای فارسی آفلاین آماده است!');
        setDownloadingTts(false);
        void refreshStatus();
      }
    });
    const unsubTtsPlayback = novaNative.addTtsPlaybackListeners({
      onError: (msg) => setTtsMessage(msg),
    });
    return () => {
      unsubStt();
      unsubTts();
      unsubTtsPlayback();
    };
  }, []);

  const handleDownloadVosk = async () => {
    if (!novaNative.isAvailable()) {
      setSttMessage('دانلود مدل آفلاین فقط روی نسخه اندروید فعال است.');
      return;
    }
    setDownloadingStt(true);
    setSttProgress(0);
    setSttMessage('در حال اتصال به سرور...');
    try {
      const res = await novaNative.downloadVoskPersianModel();
      setSttMessage(res.message);
    } catch (e) {
      setSttMessage(e instanceof Error ? e.message : 'خطا در دانلود مدل');
    } finally {
      setDownloadingStt(false);
      void refreshStatus();
    }
  };

  const handleDeleteVosk = async () => {
    await novaNative.deleteOfflineModels();
    setSttMessage('مدل Vosk حذف شد.');
    await refreshStatus();
  };

  const handleDownloadTts = async () => {
    if (!novaNative.isAvailable()) {
      setTtsMessage('دانلود صدای فارسی فقط روی نسخه اندروید فعال است.');
      return;
    }
    setDownloadingTts(true);
    setTtsProgress(0);
    setTtsMessage('در حال اتصال به سرور...');
    try {
      const res = await novaNative.downloadPersianTtsModel(ttsVoice);
      setTtsMessage(res.message);
    } catch (e) {
      setTtsMessage(e instanceof Error ? e.message : 'خطا در دانلود صدا');
    } finally {
      setDownloadingTts(false);
      void refreshStatus();
    }
  };

  const handleDeleteTts = async () => {
    await novaNative.deletePersianTtsModel();
    setTtsDiag(null);
    setTtsMessage('صدای آفلاین حذف شد.');
    await refreshStatus();
  };

  const handleTestTtsWithDiagnostics = async () => {
    speakPersian('سلام! من دستیار هوشمند نوا هستم و صدای فارسی من فعال است.');
    if (novaNative.isAvailable()) {
      window.setTimeout(async () => {
        const diag = await novaNative.getTtsDiagnostics();
        setTtsDiag(diag);
      }, 750);
    }
  };

  const toggleSetting = (
    key: 'hapticsEnabled' | 'reducedAnimations' | 'instantMode' | 'continuousMode'
  ) => {
    const next = updateUserSettings({ [key]: !settings[key] });
    setSettings(next);
  };

  const setSttMode = (sttMode: SttMode) => {
    const next = updateUserSettings({ sttMode });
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
            <Settings size={18} color="var(--gold-metallic)" />
            <span className="modal-title">تنظیمات و موتورهای هوشمند</span>
          </div>
          <button className="icon-btn" onClick={onClose}>
            <X size={16} />
          </button>
        </div>

        {/* 1. Hybrid STT Mode & Vosk Offline STT */}
        <div className="surface-card" style={{ padding: 14, gap: 10 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <strong style={{ fontSize: '0.88rem', display: 'flex', alignItems: 'center', gap: 6 }}>
              <Mic size={15} color="var(--emerald-primary)" />
              تشخیص گفتار (STT هیبریدی)
            </strong>
            <span className="assistant-state-badge">
              {modelStatus?.voskInstalled ? `Vosk (${modelStatus.voskSizeMb} MB)` : 'سیستمی'}
            </span>
          </div>

          <div style={{ display: 'flex', gap: 6 }}>
            <button
              className={`prio-pill ${settings.sttMode === 'auto' ? 'active' : ''}`}
              style={{ flex: 1 }}
              onClick={() => setSttMode('auto')}
            >
              هوشمند (آنلاین/آفلاین گوشی)
            </button>
            <button
              className={`prio-pill ${settings.sttMode === 'vosk' ? 'active' : ''}`}
              style={{ flex: 1 }}
              onClick={() => setSttMode('vosk')}
            >
              Vosk ۱۰۰٪ آفلاین
            </button>
          </div>

          {downloadingStt && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
              <div className="nova-progress-track">
                <div
                  className="nova-progress-fill"
                  style={{ width: `${Math.max(4, sttProgress)}%`, transition: 'width 200ms ease' }}
                />
              </div>
              <span style={{ fontSize: '0.74rem', color: 'var(--emerald-primary)' }}>{sttMessage}</span>
            </div>
          )}

          {!downloadingStt && sttMessage && (
            <span style={{ fontSize: '0.75rem', color: 'var(--gold-metallic)' }}>{sttMessage}</span>
          )}

          <div style={{ display: 'flex', gap: 8 }}>
            <button
              className="btn-emerald"
              style={{ padding: '9px 12px', fontSize: '0.8rem' }}
              disabled={downloadingStt}
              onClick={() => void handleDownloadVosk()}
            >
              <Download size={15} />
              <span>{modelStatus?.voskInstalled ? 'بروزرسانی Vosk' : 'دانلود مدل Vosk فارسی (~53MB)'}</span>
            </button>
            {modelStatus?.voskInstalled && (
              <button
                className="icon-btn danger"
                style={{ width: 38, height: 38 }}
                onClick={() => void handleDeleteVosk()}
                title="حذف مدل Vosk"
              >
                <Trash2 size={15} />
              </button>
            )}
          </div>
        </div>

        {/* 2. Built-in Offline Persian TTS (Sherpa-ONNX Piper) */}
        <div className="surface-card" style={{ padding: 14, gap: 10 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <strong style={{ fontSize: '0.88rem', display: 'flex', alignItems: 'center', gap: 6 }}>
              <Volume2 size={15} color="var(--gold-metallic)" />
              صدای فارسی داخلی آفلاین
            </strong>
            <span className="assistant-state-badge">
              {modelStatus?.sherpaTtsInstalled
                ? `نصب‌شده (${modelStatus.sherpaTtsSizeMb} MB)`
                : modelStatus?.hasPersianTts
                  ? 'TTS گوشی'
                  : 'نیاز به دانلود'}
            </span>
          </div>

          <div style={{ display: 'flex', gap: 6 }}>
            <button
              className={`prio-pill ${ttsVoice === 'amir' ? 'active' : ''}`}
              style={{ flex: 1 }}
              onClick={() => setTtsVoice('amir')}
            >
              امیر
            </button>
            <button
              className={`prio-pill ${ttsVoice === 'gyro' ? 'active' : ''}`}
              style={{ flex: 1 }}
              onClick={() => setTtsVoice('gyro')}
            >
              جایرو
            </button>
            <button
              className={`prio-pill ${ttsVoice === 'ganji' ? 'active' : ''}`}
              style={{ flex: 1 }}
              onClick={() => setTtsVoice('ganji')}
            >
              گنجی ادبی
            </button>
          </div>

          {downloadingTts && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
              <div className="nova-progress-track">
                <div
                  className="nova-progress-fill"
                  style={{ width: `${Math.max(4, ttsProgress)}%`, transition: 'width 200ms ease' }}
                />
              </div>
              <span style={{ fontSize: '0.74rem', color: 'var(--gold-metallic)' }}>{ttsMessage}</span>
            </div>
          )}

          {!downloadingTts && ttsMessage && (
            <span style={{ fontSize: '0.75rem', color: 'var(--gold-metallic)' }}>{ttsMessage}</span>
          )}

          <div style={{ display: 'flex', gap: 8 }}>
            <button
              className="btn-emerald"
              style={{ padding: '9px 12px', fontSize: '0.8rem' }}
              disabled={downloadingTts}
              onClick={() => void handleDownloadTts()}
            >
              <Download size={15} />
              <span>
                {modelStatus?.sherpaTtsInstalled
                  ? 'تغییر / بروزرسانی صدا'
                  : 'دانلود صدای فارسی آفلاین'}
              </span>
            </button>
            <button
              className="btn-gold-outline"
              style={{ padding: '9px 10px', fontSize: '0.76rem' }}
              onClick={() => void handleTestTtsWithDiagnostics()}
            >
              تست صدا + گزارش فنی
            </button>
            {modelStatus?.sherpaTtsInstalled && (
              <button
                className="icon-btn danger"
                style={{ width: 38, height: 38 }}
                onClick={() => void handleDeleteTts()}
                title="حذف صدای آفلاین"
              >
                <Trash2 size={15} />
              </button>
            )}
          </div>

          {ttsDiag && (
            <div
              dir="ltr"
              style={{
                fontSize: '0.7rem',
                color: 'var(--text-secondary)',
                background: 'rgba(0,0,0,0.32)',
                padding: '8px 10px',
                borderRadius: 10,
                lineHeight: 1.5,
              }}
            >
              <div>aar: {ttsDiag.aarVersion || '1.12.21'} | installed: {String(ttsDiag.installed)} | sr: {ttsDiag.sampleRate}Hz | samples: {ttsDiag.lastSampleCount}</div>
              <div>onnx: {ttsDiag.modelSizeBytes ?? 0}B | phontab: {String(ttsDiag.phontabExists)} ({ttsDiag.phontabSizeBytes ?? 0}B)</div>
              {ttsDiag.lastError && <div style={{ color: 'var(--danger)' }}>err: {ttsDiag.lastError}</div>}
            </div>
          )}
        </div>

        {/* 2b. Emergency SOS & System Permissions */}
        <div className="surface-card" style={{ padding: 14, gap: 10 }}>
          <strong style={{ fontSize: '0.88rem', display: 'flex', alignItems: 'center', gap: 6 }}>
            <ShieldAlert size={15} color="var(--danger)" />
            حالت اضطراری (SOS) و دسترسی‌های سیستم
          </strong>
          <div style={{ fontSize: '0.76rem', color: 'var(--text-secondary)' }}>
            مخاطب اضطراری اصلی:{' '}
            {settings.emergencyPrimary
              ? `${settings.emergencyPrimary.name} (${settings.emergencyPrimary.number})`
              : 'تعیین نشده (از بخش مخاطبین انتخاب کنید)'}
          </div>
          <input
            className="modal-field"
            style={{ fontSize: '0.8rem', padding: '8px 10px' }}
            placeholder="متن پیام اضطراری SOS..."
            value={settings.sosMessage}
            onChange={(e) => setSettings(updateUserSettings({ sosMessage: e.target.value }))}
          />
          {novaNative.isAvailable() && (
            <>
              {perms && (
                <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6 }}>
                  {(
                    [
                      ['میکروفون', perms.microphone],
                      ['مخاطبین', perms.contacts],
                      ['پیامک', perms.sms],
                      ['موقعیت', perms.location],
                      ['دسترسی‌پذیری', perms.accessibility],
                      ['اعلان‌ها', perms.notifications],
                    ] as const
                  ).map(([label, ok]) => (
                    <span
                      key={label}
                      className="meta-chip"
                      style={{
                        display: 'inline-flex',
                        alignItems: 'center',
                        gap: 4,
                        borderColor: ok ? 'rgba(16,185,129,0.4)' : 'rgba(239,68,68,0.4)',
                        color: ok ? 'var(--emerald-primary)' : '#fca5a5',
                      }}
                    >
                      {ok ? <CheckCircle2 size={11} /> : <XCircle size={11} />}
                      {label}
                    </span>
                  ))}
                </div>
              )}
              <div style={{ display: 'flex', gap: 6 }}>
                <button
                  className="btn-ghost"
                  style={{ flex: 1, fontSize: '0.74rem', padding: '7px 8px' }}
                  onClick={() => void novaNative.openSystemPanel('accessibility')}
                >
                  تنظیمات دسترسی‌پذیری
                </button>
                <button
                  className="btn-ghost"
                  style={{ flex: 1, fontSize: '0.74rem', padding: '7px 8px' }}
                  onClick={() => void novaNative.openSystemPanel('notifications')}
                >
                  دسترسی اعلان‌ها
                </button>
              </div>
            </>
          )}
        </div>

        {/* 2c. Phase 7 Hybrid AI Brain */}
        <div className="surface-card" style={{ padding: 14, gap: 10 }}>
          <strong style={{ fontSize: '0.88rem', display: 'flex', alignItems: 'center', gap: 6 }}>
            <Brain size={15} color="var(--emerald-primary)" />
            مغز هوش مصنوعی (AI Brain — فاز ۷)
          </strong>
          <div style={{ display: 'flex', gap: 6 }}>
            {(['none', 'gemini', 'openai_compat'] as const).map((prov) => (
              <button
                key={prov}
                className={`prio-pill ${settings.aiBrain.provider === prov ? 'active' : ''}`}
                style={{ flex: 1 }}
                onClick={() =>
                  setSettings(
                    updateUserSettings({
                      aiBrain: {
                        ...settings.aiBrain,
                        provider: prov,
                        model:
                          prov === 'gemini'
                            ? 'gemini-2.5-flash'
                            : prov === 'openai_compat'
                              ? 'gpt-4o-mini'
                              : settings.aiBrain.model,
                      },
                    })
                  )
                }
              >
                {prov === 'none' ? 'خاموش' : prov === 'gemini' ? 'Gemini' : 'OpenAI / Ollama'}
              </button>
            ))}
          </div>

          {settings.aiBrain.provider !== 'none' && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              {settings.aiBrain.provider === 'openai_compat' && (
                <input
                  className="modal-field"
                  dir="ltr"
                  style={{ fontSize: '0.78rem', padding: '7px 10px' }}
                  placeholder="Base URL (e.g. https://api.openai.com/v1 or http://localhost:11434/v1)"
                  value={settings.aiBrain.baseUrl}
                  onChange={(e) =>
                    setSettings(
                      updateUserSettings({
                        aiBrain: { ...settings.aiBrain, baseUrl: e.target.value },
                      })
                    )
                  }
                />
              )}
              <input
                className="modal-field"
                dir="ltr"
                type="password"
                style={{ fontSize: '0.78rem', padding: '7px 10px' }}
                placeholder="API Key..."
                value={settings.aiBrain.apiKey}
                onChange={(e) =>
                  setSettings(
                    updateUserSettings({
                      aiBrain: { ...settings.aiBrain, apiKey: e.target.value },
                    })
                  )
                }
              />
              <input
                className="modal-field"
                dir="ltr"
                style={{ fontSize: '0.78rem', padding: '7px 10px' }}
                placeholder="Model name (e.g. gemini-2.5-flash)"
                value={settings.aiBrain.model}
                onChange={(e) =>
                  setSettings(
                    updateUserSettings({
                      aiBrain: { ...settings.aiBrain, model: e.target.value },
                    })
                  )
                }
              />
            </div>
          )}
        </div>

        {/* 3. Instant Mode, Continuous Loop & UX */}
        <div className="surface-card" style={{ padding: 14, gap: 10 }}>
          <strong style={{ fontSize: '0.88rem', display: 'flex', alignItems: 'center', gap: 6 }}>
            <Zap size={15} color="var(--gold-metallic)" />
            هوشمندی بدون دخالت دست و عملکرد
          </strong>

          <label style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: '0.83rem', cursor: 'pointer' }}>
            <span>حالت اجرای فوری (تماس و پیامک بی‌درنگ)</span>
            <input
              type="checkbox"
              checked={settings.instantMode}
              onChange={() => toggleSetting('instantMode')}
            />
          </label>

          <label style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: '0.83rem', cursor: 'pointer' }}>
            <span>مکالمه پیوسته (بازشدن خودکار میکروفون بعد از پاسخ)</span>
            <input
              type="checkbox"
              checked={settings.continuousMode}
              onChange={() => toggleSetting('continuousMode')}
            />
          </label>

          <label style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: '0.83rem', cursor: 'pointer' }}>
            <span>لرزش لمسی (Haptics)</span>
            <input
              type="checkbox"
              checked={settings.hapticsEnabled}
              onChange={() => toggleSetting('hapticsEnabled')}
            />
          </label>

          <label style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: '0.83rem', cursor: 'pointer' }}>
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

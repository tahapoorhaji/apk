import { useCallback, useEffect, useState } from 'react';
import {
  CheckCircle2,
  Cpu,
  Download,
  HardDrive,
  Mic,
  Trash2,
  Volume2,
} from 'lucide-react';
import {
  novaNative,
  type ModelDownloadProgressEvent,
  type ModelPackageInfo,
} from '../../../platform/android/novaNative';
import { speakPersian } from '../../../platform/speech/voiceAssistant';

export function ModelManagerPage() {
  const [models, setModels] = useState<ModelPackageInfo[]>([]);
  const [baseDir, setBaseDir] = useState('');
  const [busyId, setBusyId] = useState<string | null>(null);
  const [progress, setProgress] = useState<ModelDownloadProgressEvent | null>(null);
  const [statusMsg, setStatusMsg] = useState<string | null>(null);

  const loadStatus = useCallback(async () => {
    const res = await novaNative.getModelPackagesStatus();
    setModels(res.models || []);
    setBaseDir(res.baseDir || '');
  }, []);

  useEffect(() => {
    void loadStatus();
  }, [loadStatus]);

  useEffect(() => {
    const offStt = novaNative.addModelProgressListener((ev) => setProgress(ev));
    const offTts = novaNative.addTtsProgressListener((ev) => setProgress(ev));
    return () => {
      offStt();
      offTts();
    };
  }, []);

  const handleSelect = async (m: ModelPackageInfo) => {
    setBusyId(m.id);
    setStatusMsg(null);
    const res = await novaNative.selectModelPackage(m.type, m.id);
    setStatusMsg(res.message || 'مدل فعال شد.');
    await loadStatus();
    setBusyId(null);
  };

  const handleDownload = async (m: ModelPackageInfo) => {
    setBusyId(m.id);
    setProgress({ progress: 0, downloadedBytes: 0, totalBytes: 0, status: 'connecting' });
    setStatusMsg(`در حال دانلود ${m.label}...`);
    try {
      const res = await novaNative.downloadModelPackage(m.type, m.id);
      setStatusMsg(res.message);
    } catch (err) {
      setStatusMsg(err instanceof Error ? err.message : 'خطا در دانلود مدل');
    } finally {
      setProgress(null);
      setBusyId(null);
      await loadStatus();
    }
  };

  const handleDelete = async (m: ModelPackageInfo) => {
    setBusyId(m.id);
    await novaNative.deleteModelPackage(m.type, m.id);
    setStatusMsg(`${m.label} حذف شد.`);
    await loadStatus();
    setBusyId(null);
  };

  const sttModels = models.filter((m) => m.type === 'stt');
  const ttsModels = models.filter((m) => m.type === 'tts');

  const renderSection = (title: string, icon: typeof Mic, items: ModelPackageInfo[]) => {
    const Icon = icon;
    return (
      <section className="liquid-glass-refract" style={{ padding: 16, borderRadius: 20, marginBottom: 14 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 12 }}>
          <Icon size={18} color="var(--emerald-primary)" />
          <h3 style={{ margin: 0, fontSize: '0.96rem', fontWeight: 800 }}>{title}</h3>
        </div>

        <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          {items.map((m) => {
            const isBusy = busyId === m.id;
            return (
              <div
                key={m.id}
                style={{
                  padding: 12,
                  borderRadius: 14,
                  background: m.active ? 'rgba(16,185,129,0.12)' : 'rgba(255,255,255,0.04)',
                  border: m.active
                    ? '1px solid rgba(16,185,129,0.45)'
                    : '1px solid rgba(255,255,255,0.08)',
                  display: 'flex',
                  flexDirection: 'column',
                  gap: 8,
                }}
              >
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                  <div>
                    <div style={{ fontWeight: 700, fontSize: '0.88rem' }}>{m.label}</div>
                    <div style={{ fontSize: '0.75rem', color: 'var(--text-muted)', marginTop: 2 }}>
                      {m.description} · {m.installed ? `${m.actualSizeMb || m.sizeMb} MB نصب‌شده` : `~${m.sizeMb} MB`}
                    </div>
                  </div>
                  {m.active && (
                    <span
                      style={{
                        display: 'inline-flex',
                        alignItems: 'center',
                        gap: 4,
                        padding: '4px 10px',
                        borderRadius: 999,
                        background: 'rgba(16,185,129,0.2)',
                        color: 'var(--emerald-primary)',
                        fontSize: '0.74rem',
                        fontWeight: 700,
                      }}
                    >
                      <CheckCircle2 size={13} />
                      فعال
                    </span>
                  )}
                </div>

                {isBusy && progress && (
                  <div style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
                    <div style={{ height: 6, borderRadius: 999, background: 'rgba(255,255,255,0.08)', overflow: 'hidden' }}>
                      <div
                        style={{
                          width: `${Math.min(100, Math.max(4, progress.progress))}%`,
                          height: '100%',
                          background: 'var(--emerald-primary)',
                          transition: 'width 0.2s ease',
                        }}
                      />
                    </div>
                    <span style={{ fontSize: '0.72rem', color: 'var(--text-secondary)' }}>
                      {progress.status === 'extracting' ? 'در حال استخراج...' : `${progress.progress}%`}
                    </span>
                  </div>
                )}

                <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
                  {!m.installed ? (
                    <button
                      type="button"
                      className="btn-primary"
                      disabled={busyId !== null}
                      onClick={() => void handleDownload(m)}
                      style={{ display: 'inline-flex', alignItems: 'center', gap: 6, padding: '6px 12px', fontSize: '0.78rem' }}
                    >
                      <Download size={14} />
                      دانلود ({m.sizeMb} MB)
                    </button>
                  ) : (
                    <>
                      {!m.active && (
                        <button
                          type="button"
                          className="btn-glass"
                          disabled={busyId !== null}
                          onClick={() => void handleSelect(m)}
                          style={{ padding: '6px 12px', fontSize: '0.78rem', color: 'var(--emerald-primary)', fontWeight: 700 }}
                        >
                          نصب‌شده · انتخاب فوری
                        </button>
                      )}
                      {m.type === 'tts' && (
                        <button
                          type="button"
                          className="btn-glass"
                          onClick={() => speakPersian('سلام! صدای فارسی نوا آماده به کار است.')}
                          style={{ display: 'inline-flex', alignItems: 'center', gap: 5, padding: '6px 10px', fontSize: '0.76rem' }}
                        >
                          <Volume2 size={13} />
                          تست صدا
                        </button>
                      )}
                      <button
                        type="button"
                        className="btn-glass"
                        disabled={busyId !== null}
                        onClick={() => void handleDelete(m)}
                        style={{ display: 'inline-flex', alignItems: 'center', gap: 4, padding: '6px 10px', fontSize: '0.76rem', color: 'var(--danger)' }}
                      >
                        <Trash2 size={13} />
                        حذف
                      </button>
                    </>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      </section>
    );
  };

  return (
    <div style={{ maxWidth: 680, margin: '0 auto', padding: '16px 14px 80px' }}>
      <div
        className="liquid-glass-refract"
        style={{ padding: 14, borderRadius: 18, marginBottom: 14, display: 'flex', alignItems: 'center', gap: 10 }}
      >
        <HardDrive size={18} color="var(--gold-metallic)" />
        <div style={{ fontSize: '0.78rem', color: 'var(--text-secondary)', lineHeight: 1.5 }}>
          مدل‌های دانلودشده به‌صورت پایدار ذخیره می‌شوند و با تغییر صدا یا آپدیت برنامه پاک نمی‌شوند.
          {baseDir && (
            <div style={{ fontSize: '0.68rem', color: 'var(--text-muted)', direction: 'ltr', textAlign: 'right', marginTop: 2 }}>
              {baseDir}
            </div>
          )}
        </div>
      </div>

      {statusMsg && (
        <div
          style={{
            padding: '10px 14px',
            borderRadius: 12,
            background: 'rgba(16,185,129,0.14)',
            border: '1px solid rgba(16,185,129,0.3)',
            fontSize: '0.82rem',
            marginBottom: 12,
          }}
        >
          {statusMsg}
        </div>
      )}

      {!novaNative.isAvailable() && (
        <div style={{ padding: 14, borderRadius: 14, background: 'rgba(255,255,255,0.04)', fontSize: '0.82rem', marginBottom: 14 }}>
          <Cpu size={15} style={{ verticalAlign: 'middle', marginLeft: 6 }} />
          مدیریت مدل‌های آفلاین فقط روی اپلیکیشن اندروید فعال است.
        </div>
      )}

      {renderSection('مدل‌های شنیدار آفلاین (STT)', Mic, sttModels)}
      {renderSection('صداهای فارسی آفلاین (TTS)', Volume2, ttsModels)}
    </div>
  );
}

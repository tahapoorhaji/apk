import { useCallback, useEffect, useRef, useState } from 'react';
import { Button, Glass, Input, Progress, SegmentedControl, Select, Switch } from 'glisse';
import {
  Brain,
  CheckCircle2,
  Cpu,
  Download,
  HardDrive,
  Mic,
  Shield,
  Trash2,
  Upload,
  Volume2,
  XCircle,
} from 'lucide-react';
import { toast } from 'sonner';
import {
  novaNative,
  type ModelDownloadProgressEvent,
  type ModelPackageInfo,
  type PermissionsStatus,
  type TtsDiagnostics,
} from '../../../platform/android/novaNative';
import {
  getUserSettings,
  updateUserSettings,
  type SttMode,
  type UserSettings,
} from '../../../platform/settings/userSettings';
import { speakPersian } from '../../../platform/speech/voiceAssistant';
import { memoryRoutineStore, type NovaMemoryItem } from '../../../data/repositories/MemoryRoutineStore';
import { useNovaStore } from '../../../app/store';

interface SettingsPageProps {
  initialSection?: 'general' | 'ai' | 'models';
}

export function SettingsPage({ initialSection = 'general' }: SettingsPageProps) {
  const { exportBackup, importBackup } = useNovaStore();
  const [section, setSection] = useState<'general' | 'ai' | 'models'>(initialSection);
  const [settings, setSettings] = useState<UserSettings>(() => getUserSettings());
  const [perms, setPerms] = useState<PermissionsStatus | null>(null);
  const [memories, setMemories] = useState<NovaMemoryItem[]>(() => memoryRoutineStore.getMemories());

  // Models state
  const [models, setModels] = useState<ModelPackageInfo[]>([]);
  const [baseDir, setBaseDir] = useState('');
  const [busyId, setBusyId] = useState<string | null>(null);
  const [progress, setProgress] = useState<ModelDownloadProgressEvent | null>(null);
  const [ttsDiag, setTtsDiag] = useState<TtsDiagnostics | null>(null);
  const fileRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    setSection(initialSection);
  }, [initialSection]);

  const refreshAll = useCallback(async () => {
    const [p, m] = await Promise.all([
      novaNative.getPermissionsStatus(),
      novaNative.getModelPackagesStatus(),
    ]);
    setPerms(p);
    setModels(m.models || []);
    setBaseDir(m.baseDir || '');
  }, []);

  useEffect(() => {
    void refreshAll();
    const offStt = novaNative.addModelProgressListener((ev) => setProgress(ev));
    const offTts = novaNative.addTtsProgressListener((ev) => setProgress(ev));
    return () => {
      offStt();
      offTts();
    };
  }, [refreshAll]);

  const updateField = <K extends keyof UserSettings>(key: K, val: UserSettings[K]) => {
    const next = updateUserSettings({ [key]: val });
    setSettings(next);
    if (key === 'liquidGlassRefraction') {
      document.documentElement.dataset.glisseRefraction = val ? 'on' : 'off';
    }
  };

  const handleTestVoice = async () => {
    speakPersian('سلام! صدای فارسی نوا با کیفیت بالا آماده به کار است.');
    if (novaNative.isAvailable()) {
      const diag = await novaNative.getTtsDiagnostics();
      setTtsDiag(diag);
    }
  };

  const handleSelectModel = async (m: ModelPackageInfo) => {
    setBusyId(m.id);
    const res = await novaNative.selectModelPackage(m.type, m.id);
    toast.success(res.message || 'مدل فعال شد.');
    await refreshAll();
    setBusyId(null);
  };

  const handleDownloadModel = async (m: ModelPackageInfo) => {
    setBusyId(m.id);
    setProgress({ progress: 0, downloadedBytes: 0, totalBytes: 0, status: 'connecting' });
    try {
      const res = await novaNative.downloadModelPackage(m.type, m.id);
      toast.success(res.message);
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'خطا در دانلود مدل');
    } finally {
      setProgress(null);
      setBusyId(null);
      await refreshAll();
    }
  };

  const handleDeleteModel = async (m: ModelPackageInfo) => {
    setBusyId(m.id);
    await novaNative.deleteModelPackage(m.type, m.id);
    toast(`${m.label} حذف شد.`);
    await refreshAll();
    setBusyId(null);
  };

  const renderPermissionRow = (label: string, ok: boolean | undefined, onFix?: () => void) => (
    <div
      key={label}
      className="obsidian-card"
      style={{
        padding: '10px 12px',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'space-between',
        gap: 10,
      }}
    >
      <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
        {ok ? (
          <CheckCircle2 size={16} strokeWidth={1.5} color="var(--accent-primary)" />
        ) : (
          <XCircle size={16} strokeWidth={1.5} color="var(--danger)" />
        )}
        <span style={{ fontSize: '0.84rem', fontWeight: 600 }}>{label}</span>
      </div>
      {!ok && onFix && (
        <Button variant="glass" size="sm" onClick={onFix}>
          فعال‌سازی
        </Button>
      )}
    </div>
  );

  return (
    <div style={{ maxWidth: 680, margin: '0 auto', padding: '10px 14px 40px', display: 'flex', flexDirection: 'column', gap: 14 }}>
      <SegmentedControl
        aria-label="بخش‌های تنظیمات"
        size="lg"
        value={section}
        onValueChange={(v) => setSection(v as 'general' | 'ai' | 'models')}
        items={[
          { value: 'general', label: 'عمومی و مجوزها' },
          { value: 'ai', label: 'مغز هوش مصنوعی' },
          { value: 'models', label: 'مدل‌های آفلاین' },
        ]}
      />

      {section === 'general' && (
        <>
          <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 14 }}>
            <span style={{ fontWeight: 800, fontSize: '0.94rem' }}>تجربه کاربری و رفتار دستیار</span>

            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <div>
                <div style={{ fontSize: '0.86rem', fontWeight: 700 }}>حالت فوری (Instant Mode)</div>
                <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>اجرای تماس و پیام بدون تاییدیه اضافه</div>
              </div>
              <Switch
                aria-label="حالت فوری"
                checked={settings.instantMode}
                onCheckedChange={(v) => updateField('instantMode', v)}
              />
            </div>

            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <div>
                <div style={{ fontSize: '0.86rem', fontWeight: 700 }}>مکالمه پیوسته</div>
                <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>شنیدن خودکار دستور بعدی پس از پاسخ</div>
              </div>
              <Switch
                aria-label="مکالمه پیوسته"
                checked={settings.continuousMode}
                onCheckedChange={(v) => updateField('continuousMode', v)}
              />
            </div>

            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <div>
                <div style={{ fontSize: '0.86rem', fontWeight: 700 }}>بازخورد لمسی (Haptics)</div>
                <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>لرزش ظریف هنگام لمس کنترل‌ها</div>
              </div>
              <Switch
                aria-label="بازخورد لمسی"
                checked={settings.hapticsEnabled}
                onCheckedChange={(v) => updateField('hapticsEnabled', v)}
              />
            </div>

            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <div>
                <div style={{ fontSize: '0.86rem', fontWeight: 700 }}>شیشه مایع زنده (Liquid Glass)</div>
                <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>شکست نور زنده اپل (خاموش برای گوشی‌های ضعیف‌تر)</div>
              </div>
              <Switch
                aria-label="شیشه مایع زنده"
                checked={settings.liquidGlassRefraction}
                onCheckedChange={(v) => updateField('liquidGlassRefraction', v)}
              />
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 6, marginTop: 4 }}>
              <span style={{ fontSize: '0.82rem', fontWeight: 700, color: 'var(--text-secondary)' }}>موتور تشخیص گفتار (STT)</span>
              <SegmentedControl
                aria-label="انتخاب موتور STT"
                size="md"
                value={settings.sttMode}
                onValueChange={(v) => updateField('sttMode', v as SttMode)}
                items={[
                  { value: 'auto', label: 'هوشمند (هیبریدی)' },
                  { value: 'vosk', label: '۱۰۰٪ آفلاین (Vosk)' },
                ]}
              />
            </div>
          </Glass>

          <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <Shield size={18} strokeWidth={1.5} color="var(--accent-primary)" />
                <span style={{ fontWeight: 800, fontSize: '0.94rem' }}>مجوزهای اندروید</span>
              </div>
              {novaNative.isAvailable() && (
                <Button variant="glass" size="sm" onClick={() => void novaNative.openSystemPanel('settings').then(() => refreshAll())}>
                  تنظیمات سیستم
                </Button>
              )}
            </div>
            {renderPermissionRow('میکروفون', perms?.microphone, () => void novaNative.openSystemPanel('settings'))}
            {renderPermissionRow('مخاطبین', perms?.contacts, () => void novaNative.openSystemPanel('settings'))}
            {renderPermissionRow('تماس مستقیم', perms?.phone, () => void novaNative.openSystemPanel('settings'))}
            {renderPermissionRow('پیامک مستقیم', perms?.sms, () => void novaNative.openSystemPanel('settings'))}
            {renderPermissionRow('سرویس دسترسی‌پذیری (ماکرو و وای‌فای)', perms?.accessibility, () =>
              void novaNative.openSystemPanel('accessibility')
            )}
            {renderPermissionRow('دسترسی اعلان‌ها و مدیا', perms?.notifications, () =>
              void novaNative.openSystemPanel('notifications')
            )}
          </Glass>

          <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 10 }}>
            <span style={{ fontWeight: 800, fontSize: '0.94rem' }}>پشتیبان‌گیری و بازیابی (JSON)</span>
            <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap' }}>
              <Button variant="glass" size="lg" icon={<Download size={16} strokeWidth={1.5} />} onClick={() => void exportBackup()}>
                خروجی بکاپ
              </Button>
              <Button
                variant="glass"
                size="lg"
                icon={<Upload size={16} strokeWidth={1.5} />}
                onClick={() => fileRef.current?.click()}
              >
                بازیابی فایل
              </Button>
              <input
                ref={fileRef}
                type="file"
                accept="application/json"
                style={{ display: 'none' }}
                onChange={(e) => {
                  const file = e.target.files?.[0];
                  if (file) void importBackup(file);
                }}
              />
            </div>
          </Glass>
        </>
      )}

      {section === 'ai' && (
        <>
          <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 12 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <Brain size={18} strokeWidth={1.5} color="var(--luxury-gold)" />
              <span style={{ fontWeight: 800, fontSize: '0.94rem' }}>پیکربندی مغز هوش مصنوعی</span>
            </div>

            <Select
              aria-label="ارائه‌دهنده هوش مصنوعی"
              size="lg"
              value={settings.aiBrain.provider}
              onValueChange={(v) =>
                updateField('aiBrain', {
                  ...settings.aiBrain,
                  provider: v as UserSettings['aiBrain']['provider'],
                })
              }
              items={[
                { value: 'none', label: 'آفلاین خالص (بدون API)' },
                { value: 'gemini', label: 'Google Gemini' },
                { value: 'openai_compat', label: 'OpenAI / OpenRouter / Ollama' },
              ]}
            />

            {settings.aiBrain.provider !== 'none' && (
              <>
                <Input
                  size="lg"
                  type="password"
                  placeholder="کلید API (API Key)"
                  value={settings.aiBrain.apiKey}
                  onValueChange={(v) => updateField('aiBrain', { ...settings.aiBrain, apiKey: v })}
                />
                {settings.aiBrain.provider === 'openai_compat' && (
                  <Input
                    size="lg"
                    placeholder="Base URL (مثلاً https://api.openai.com/v1)"
                    value={settings.aiBrain.baseUrl}
                    onValueChange={(v) => updateField('aiBrain', { ...settings.aiBrain, baseUrl: v })}
                  />
                )}
                <Input
                  size="lg"
                  placeholder="نام مدل (مثلاً gemini-2.5-flash)"
                  value={settings.aiBrain.model}
                  onValueChange={(v) => updateField('aiBrain', { ...settings.aiBrain, model: v })}
                />
              </>
            )}

            <Button
              variant="filled"
              size="lg"
              onClick={() => toast.success('تنظیمات هوش مصنوعی ذخیره شد.')}
            >
              ذخیره تنظیمات مغز AI
            </Button>
          </Glass>

          <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 10 }}>
            <span style={{ fontWeight: 800, fontSize: '0.94rem' }}>حافظه‌های شخصی ذخیره‌شده ({memories.length})</span>
            {memories.length === 0 ? (
              <span style={{ fontSize: '0.82rem', color: 'var(--text-muted)' }}>
                هنوز موردی ذخیره نشده. مثلاً بگو: «یادت باشه رمز وای‌فای خونه ۱۲۳۴ است».
              </span>
            ) : (
              memories.map((m) => (
                <div
                  key={m.id}
                  className="obsidian-card"
                  style={{ padding: '10px 12px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}
                >
                  <div>
                    <div style={{ fontWeight: 700, fontSize: '0.84rem' }}>{m.key}</div>
                    <div style={{ fontSize: '0.78rem', color: 'var(--text-secondary)' }}>{m.value}</div>
                  </div>
                  <Button
                    variant="glass"
                    destructive
                    size="sm"
                    icon={<Trash2 size={14} strokeWidth={1.5} />}
                    aria-label="حذف حافظه"
                    onClick={() => {
                      memoryRoutineStore.deleteMemory(m.id);
                      setMemories(memoryRoutineStore.getMemories());
                    }}
                  />
                </div>
              ))
            )}
          </Glass>
        </>
      )}

      {section === 'models' && (
        <>
          <div className="obsidian-card-gold" style={{ padding: 14, display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10, flexWrap: 'wrap' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
              <HardDrive size={18} strokeWidth={1.5} color="var(--luxury-gold)" />
              <div>
                <div style={{ fontSize: '0.84rem', fontWeight: 700 }}>ذخیره‌سازی پایدار مدل‌ها</div>
                <div style={{ fontSize: '0.7rem', color: 'var(--text-muted)', direction: 'ltr', textAlign: 'right' }}>
                  {baseDir || 'اندروید · حافظه اختصاصی پایدار'}
                </div>
              </div>
            </div>
            <Button
              variant="filled"
              size="md"
              icon={<Volume2 size={15} strokeWidth={1.5} />}
              onClick={() => void handleTestVoice()}
            >
              تست صدا + گزارش فنی
            </Button>
          </div>

          {ttsDiag && (
            <div className="obsidian-card" style={{ padding: 12, fontSize: '0.74rem', direction: 'ltr', color: 'var(--text-secondary)' }}>
              AAR: {ttsDiag.aarVersion} | Rate: {ttsDiag.sampleRate}Hz | Samples: {ttsDiag.lastSampleCount} | Err: {ttsDiag.lastError || 'none'}
            </div>
          )}

          {(['stt', 'tts'] as const).map((type) => {
            const list = models.filter((m) => m.type === type);
            return (
              <Glass key={type} variant="regular" style={{ borderRadius: 24, padding: 16, display: 'flex', flexDirection: 'column', gap: 10 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  {type === 'stt' ? <Mic size={17} strokeWidth={1.5} color="var(--accent-primary)" /> : <Cpu size={17} strokeWidth={1.5} color="var(--luxury-gold)" />}
                  <span style={{ fontWeight: 800, fontSize: '0.94rem' }}>
                    {type === 'stt' ? 'مدل‌های شنیدار آفلاین (STT)' : 'صداهای فارسی آفلاین (TTS)'}
                  </span>
                </div>

                {list.map((m) => {
                  const isBusy = busyId === m.id;
                  return (
                    <div key={m.id} className="obsidian-card" style={{ padding: 12, display: 'flex', flexDirection: 'column', gap: 8 }}>
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                        <div>
                          <div style={{ fontWeight: 700, fontSize: '0.88rem' }}>{m.label}</div>
                          <div style={{ fontSize: '0.74rem', color: 'var(--text-muted)' }}>
                            {m.description} · {m.installed ? `${m.actualSizeMb || m.sizeMb} MB` : `~${m.sizeMb} MB`}
                          </div>
                        </div>
                        {m.active && (
                          <span
                            style={{
                              padding: '3px 10px',
                              borderRadius: 9999,
                              background: 'var(--accent-primary-muted)',
                              color: 'var(--accent-primary)',
                              fontSize: '0.72rem',
                              fontWeight: 700,
                            }}
                          >
                            فعال
                          </span>
                        )}
                      </div>

                      {isBusy && progress && (
                        <Progress aria-label="پیشرفت دانلود" value={progress.progress} max={100} />
                      )}

                      <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                        {!m.installed ? (
                          <Button
                            variant="filled"
                            size="sm"
                            loading={isBusy}
                            disabled={busyId !== null}
                            icon={<Download size={14} strokeWidth={1.5} />}
                            onClick={() => void handleDownloadModel(m)}
                          >
                            دانلود
                          </Button>
                        ) : (
                          <>
                            {!m.active && (
                              <Button
                                variant="glass"
                                size="sm"
                                disabled={busyId !== null}
                                onClick={() => void handleSelectModel(m)}
                              >
                                انتخاب فوری
                              </Button>
                            )}
                            <Button
                              variant="glass"
                              destructive
                              size="sm"
                              disabled={busyId !== null}
                              icon={<Trash2 size={14} strokeWidth={1.5} />}
                              aria-label="حذف مدل"
                              onClick={() => void handleDeleteModel(m)}
                            />
                          </>
                        )}
                      </div>
                    </div>
                  );
                })}
              </Glass>
            );
          })}
        </>
      )}
    </div>
  );
}

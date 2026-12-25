import { useCallback, useEffect, useRef, useState } from 'react';
import { App as CapApp } from '@capacitor/app';
import { Button, Dialog, Glass, Input, Progress, Slider, Switch } from 'glisse';
import { NovaSegmentedControl } from '../../../design-system/components/NovaSegmentedControl';
import { NovaMenuSelect } from '../../../design-system/components/NovaMenuSelect';
import {
  Brain,
  CheckCircle2,
  Cpu,
  Download,
  HardDrive,
  Mic,
  Palette,
  RotateCcw,
  Shield,
  Sparkles,
  Trash2,
  Upload,
  Volume2,
  XCircle,
} from 'lucide-react';
import { LivingTrashIcon } from '../../../design-system/icons/LivingIcons';
import { toast } from 'sonner';
import {
  novaNative,
  type ModelDownloadProgressEvent,
  type ModelPackageInfo,
  type PermissionsStatus,
  type TtsDiagnostics,
} from '../../../platform/android/novaNative';
import {
  applyGlassOpticsToRoot,
  applyThemeToRoot,
  DEFAULT_GLASS_OPTICS,
  getSecureAiApiKey,
  getUserSettings,
  setSecureAiApiKey,
  updateUserSettings,
  type GlassOpticsConfig,
  type SttMode,
  type ThemeMode,
  type UserSettings,
} from '../../../platform/settings/userSettings';
import { speakPersian } from '../../../platform/speech/voiceAssistant';
import { memoryRoutineStore, type NovaMemoryItem } from '../../../data/repositories/MemoryRoutineStore';
import { useNovaStore } from '../../../app/store';
import { SquircleCard } from '../../../design-system/components/SquircleCard';
import { clearPersonalLearning, getPersonalLearningSnapshot } from '../../../platform/nlu/personalLearning';

type SettingsSection = 'voice' | 'theme' | 'permissions' | 'storage';

interface SettingsPageProps {
  initialSection?: SettingsSection | 'general' | 'ai' | 'models';
}

function formatMb(bytes: number): string {
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

function mapInitialSection(s?: SettingsPageProps['initialSection']): SettingsSection {
  if (s === 'models' || s === 'storage') return 'storage';
  if (s === 'theme') return 'theme';
  if (s === 'permissions') return 'permissions';
  return 'voice';
}

export function SettingsPage({ initialSection = 'voice' }: SettingsPageProps) {
  const { exportBackup, importBackup } = useNovaStore();
  const [section, setSection] = useState<SettingsSection>(() => mapInitialSection(initialSection));
  const [settings, setSettings] = useState<UserSettings>(() => getUserSettings());
  const [apiKeyDraft, setApiKeyDraft] = useState('');
  const [perms, setPerms] = useState<PermissionsStatus | null>(null);
  const [memories, setMemories] = useState<NovaMemoryItem[]>(() => memoryRoutineStore.getMemories());
  const [, setLearningTick] = useState(0);

  const [models, setModels] = useState<ModelPackageInfo[]>([]);
  const [baseDir, setBaseDir] = useState('');
  const [busyId, setBusyId] = useState<string | null>(null);
  const [progress, setProgress] = useState<ModelDownloadProgressEvent | null>(null);
  const [ttsDiag, setTtsDiag] = useState<TtsDiagnostics | null>(null);
  const [micHealth, setMicHealth] = useState<{
    ok: boolean;
    sampleRate?: number;
    rms?: number;
    aecAvailable?: boolean;
    nsAvailable?: boolean;
    message: string;
  } | null>(null);
  const [voiceDiag, setVoiceDiag] = useState<{
    state?: string;
    provider?: string;
    micStartLatencyMs?: number;
    tapToFirstPcmMs?: number;
    permLatencyMs?: number;
    focusLatencyMs?: number;
    firstPartialLatencyMs?: number;
    finalLatencyMs?: number;
  } | null>(null);
  const [storageInfo, setStorageInfo] = useState<{
    sttBytes: number;
    ttsBytes: number;
    cacheBytes: number;
    filesBytes: number;
    totalBytes: number;
  } | null>(null);
  const [deleteConfirmModel, setDeleteConfirmModel] = useState<ModelPackageInfo | null>(null);
  const fileRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    setSection(mapInitialSection(initialSection));
  }, [initialSection]);

  useEffect(() => {
    void getSecureAiApiKey().then((k) => {
      if (k) setApiKeyDraft(k);
    });
  }, []);

  const refreshAll = useCallback(async () => {
    const [p, m, st, vd] = await Promise.all([
      novaNative.getPermissionsStatus(),
      novaNative.getModelPackagesStatus(),
      novaNative.getStorageBreakdown(),
      novaNative.getVoiceDiagnostics(),
    ]);
    setPerms(p);
    setModels(m.models || []);
    setBaseDir(m.baseDir || '');
    setStorageInfo(st);
    setVoiceDiag(vd);
  }, []);

  useEffect(() => {
    void refreshAll();
    const onFocusOrVisible = () => {
      if (document.visibilityState === 'visible') {
        void refreshAll();
      }
    };
    window.addEventListener('focus', onFocusOrVisible);
    document.addEventListener('visibilitychange', onFocusOrVisible);
    let appHandle: { remove: () => Promise<void> } | null = null;
    if (novaNative.isAvailable()) {
      void CapApp.addListener('appStateChange', ({ isActive }) => {
        if (isActive) void refreshAll();
      }).then((h) => {
        appHandle = h;
      });
    }
    const offStt = novaNative.addModelProgressListener((ev) => setProgress(ev));
    const offTts = novaNative.addTtsProgressListener((ev) => setProgress(ev));
    return () => {
      window.removeEventListener('focus', onFocusOrVisible);
      document.removeEventListener('visibilitychange', onFocusOrVisible);
      void appHandle?.remove();
      offStt();
      offTts();
    };
  }, [refreshAll]);

  const updateField = <K extends keyof UserSettings>(key: K, val: UserSettings[K]) => {
    const next = updateUserSettings({ [key]: val });
    setSettings(next);
    applyThemeToRoot(next.themeMode);
    applyGlassOpticsToRoot(next.glassOptics, next.liquidGlassRefraction);
  };

  const updateOptic = (key: keyof GlassOpticsConfig, val: number) => {
    const next = updateUserSettings({
      glassOptics: { ...settings.glassOptics, [key]: val },
    });
    setSettings(next);
    applyGlassOpticsToRoot(next.glassOptics, next.liquidGlassRefraction);
  };

  const resetOptics = () => {
    const next = updateUserSettings({ glassOptics: DEFAULT_GLASS_OPTICS, liquidGlassRefraction: true });
    setSettings(next);
    applyGlassOpticsToRoot(next.glassOptics, next.liquidGlassRefraction);
    toast.success('تنظیمات اپتیک شیشه به پیش‌فرض بازنشانی شد.');
  };

  const handleTestVoice = async () => {
    speakPersian('سلام! صدای فارسی نوا با کیفیت بالا آماده به کار است.');
    if (novaNative.isAvailable()) {
      const diag = await novaNative.getTtsDiagnostics();
      setTtsDiag(diag);
    }
  };

  const handleTestMic = async () => {
    const res = await novaNative.testMicHealth();
    setMicHealth(res);
    const vd = await novaNative.getVoiceDiagnostics();
    setVoiceDiag(vd);
    if (res.ok) toast.success(res.message);
    else toast.error(res.message);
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

  const handleClearCache = async () => {
    const res = await novaNative.clearSafeCache();
    toast.success(`کش امن پاک شد (${formatMb(res.freedBytes)} آزاد شد).`);
    await refreshAll();
  };

  const renderPermissionRow = (label: string, ok: boolean | undefined, onFix?: () => void) => (
    <SquircleCard key={label} style={{ padding: '10px 12px' }}>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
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
    </SquircleCard>
  );

  return (
    <div className="nova-page-shell nova-pan-y">
      <NovaSegmentedControl
        aria-label="بخش‌های تنظیمات"
        size="lg"
        value={section}
        onValueChange={(v) => setSection(v as SettingsSection)}
        items={[
          { value: 'voice', label: 'دستیار و صدا' },
          { value: 'theme', label: 'ظاهر و تم' },
          { value: 'permissions', label: 'دسترسی‌ها' },
          { value: 'storage', label: 'حافظه و مدل‌ها' },
        ]}
      />

      {section === 'voice' && (
        <>
          <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <Mic size={17} strokeWidth={1.5} color="var(--accent-primary)" />
              <span style={{ fontWeight: 800, fontSize: '0.94rem' }}>دستیار و صدا</span>
            </div>

            <div className="setting-row">
              <div>
                <div style={{ fontSize: '0.86rem', fontWeight: 700 }}>حالت فوری (Instant Mode)</div>
                <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>اجرای تماس و پیام بدون تاییدیه اضافه</div>
              </div>
              <div className="setting-row-switch">
                <Switch
                  aria-label="حالت فوری"
                  checked={settings.instantMode}
                  onCheckedChange={(v) => updateField('instantMode', v)}
                />
              </div>
            </div>

            <div className="setting-row">
              <div>
                <div style={{ fontSize: '0.86rem', fontWeight: 700 }}>مکالمه پیوسته</div>
                <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>شنیدن خودکار دستور بعدی پس از پاسخ</div>
              </div>
              <div className="setting-row-switch">
                <Switch
                  aria-label="مکالمه پیوسته"
                  checked={settings.continuousMode}
                  onCheckedChange={(v) => updateField('continuousMode', v)}
                />
              </div>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
              <span style={{ fontSize: '0.82rem', fontWeight: 700, color: 'var(--text-secondary)' }}>موتور تشخیص گفتار (STT)</span>
              <NovaSegmentedControl
                aria-label="انتخاب موتور STT"
                size="md"
                value={settings.sttMode}
                onValueChange={(v) => updateField('sttMode', v as SttMode)}
                items={[
                  { value: 'auto', label: 'هیبریدی' },
                  { value: 'vosk', label: 'آفلاین' },
                ]}
              />
            </div>

            <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
              <Button variant="filled" size="md" icon={<Mic size={15} strokeWidth={1.5} />} onClick={() => void handleTestMic()}>
                تست سلامت میکروفون
              </Button>
              <Button variant="glass" size="md" icon={<Volume2 size={15} strokeWidth={1.5} />} onClick={() => void handleTestVoice()}>
                تست صدا
              </Button>
            </div>

            {micHealth && (
              <SquircleCard style={{ padding: 12 }}>
                <div style={{ fontSize: '0.76rem', color: 'var(--text-secondary)' }}>
                  {micHealth.message}
                  {micHealth.ok && (
                    <div style={{ direction: 'ltr', marginTop: 4 }}>
                      Rate: {micHealth.sampleRate}Hz · RMS: {micHealth.rms} · AEC: {micHealth.aecAvailable ? 'on' : 'off'} · NS: {micHealth.nsAvailable ? 'on' : 'off'}
                    </div>
                  )}
                </div>
              </SquircleCard>
            )}

            {voiceDiag && voiceDiag.micStartLatencyMs !== undefined && voiceDiag.micStartLatencyMs >= 0 && (
              <div style={{ fontSize: '0.74rem', direction: 'ltr', color: 'var(--text-muted)' }}>
                State: {voiceDiag.state} | Provider: {voiceDiag.provider} | Tap-&gt;PCM: {voiceDiag.tapToFirstPcmMs ?? voiceDiag.micStartLatencyMs}ms (Perm: {voiceDiag.permLatencyMs ?? 0}ms · Focus: {voiceDiag.focusLatencyMs ?? 0}ms)
              </div>
            )}

            {ttsDiag && (
              <div style={{ fontSize: '0.74rem', direction: 'ltr', color: 'var(--text-muted)' }}>
                TTS AAR: {ttsDiag.aarVersion} | Rate: {ttsDiag.sampleRate}Hz | Err: {ttsDiag.lastError || 'none'}
              </div>
            )}
          </Glass>

          <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 12 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <Brain size={18} strokeWidth={1.5} color="var(--accent-primary)" />
              <span style={{ fontWeight: 800, fontSize: '0.94rem' }}>هوش مصنوعی ابری (اختیاری)</span>
            </div>
            <NovaMenuSelect
              aria-label="سرویس‌دهنده AI"
              value={settings.aiBrain.provider}
              onValueChange={(v) =>
                updateField('aiBrain', {
                  ...settings.aiBrain,
                  provider: v as UserSettings['aiBrain']['provider'],
                })
              }
              items={[
                { value: 'none', label: 'فقط مغز محلی و آفلاین نوا' },
                { value: 'gemini', label: 'Google Gemini API' },
                { value: 'openai_compat', label: 'OpenAI / OpenRouter / Ollama' },
              ]}
            />
            {settings.aiBrain.provider !== 'none' && (
              <>
                <Input
                  size="lg"
                  type="password"
                  placeholder="کلید API (ذخیره امن در Keystore)"
                  value={apiKeyDraft}
                  onValueChange={(v) => {
                    setApiKeyDraft(v);
                    void setSecureAiApiKey(v);
                  }}
                />
                {settings.aiBrain.provider === 'openai_compat' && (
                  <Input
                    size="lg"
                    placeholder="آدرس Endpoint (مثلاً https://api.openai.com/v1)"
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
          </Glass>

          <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 10 }}>
            <span style={{ fontWeight: 800, fontSize: '0.94rem' }}>حافظه‌های شخصی ({memories.length})</span>
            {memories.length === 0 ? (
              <span style={{ fontSize: '0.82rem', color: 'var(--text-muted)' }}>
                هنوز موردی ذخیره نشده. مثلاً بگو: «یادت باشه رمز وای‌فای خونه ۱۲۳۴ است».
              </span>
            ) : (
              memories.map((m) => (
                <SquircleCard key={m.id} style={{ padding: '10px 12px' }}>
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
                    <div>
                      <div style={{ fontWeight: 700, fontSize: '0.84rem' }}>{m.key}</div>
                      <div style={{ fontSize: '0.78rem', color: 'var(--text-secondary)' }}>{m.value}</div>
                    </div>
                    <button
                      type="button"
                      className="nova-row-action danger"
                      aria-label="حذف حافظه"
                      onClick={() => {
                        memoryRoutineStore.deleteMemory(m.id);
                        setMemories(memoryRoutineStore.getMemories());
                      }}
                    >
                      <LivingTrashIcon size={14} />
                    </button>
                  </div>
                </SquircleCard>
              ))
            )}
          </Glass>

          <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
              <span style={{ fontWeight: 800, fontSize: '0.94rem' }}>یادگیری شخصی (NLU)</span>
              <Button
                variant="glass"
                destructive
                size="sm"
                onClick={() => {
                  clearPersonalLearning();
                  setLearningTick((t) => t + 1);
                  toast.success('حافظه یادگیری شخصی پاک شد');
                }}
              >
                پاک‌سازی یادگیری
              </Button>
            </div>
            {(() => {
              const snap = getPersonalLearningSnapshot();
              return (
                <div style={{ fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
                  الگوهای آموخته‌شده: <b>{snap.examples.length}</b> · واژگان: <b>{snap.lexicon.length}</b> · عادت‌ها: <b>{snap.habits.length}</b>
                </div>
              );
            })()}
          </Glass>
        </>
      )}

      {section === 'theme' && (
        <>
          <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <Palette size={17} strokeWidth={1.5} color="var(--accent-primary)" />
              <span style={{ fontWeight: 800, fontSize: '0.94rem' }}>ظاهر و تم</span>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
              <span style={{ fontSize: '0.82rem', fontWeight: 700, color: 'var(--text-secondary)' }}>حالت رنگ</span>
              <NovaSegmentedControl
                aria-label="حالت تم"
                size="md"
                value={settings.themeMode}
                onValueChange={(v) => updateField('themeMode', v as ThemeMode)}
                items={[
                  { value: 'dark', label: 'تیره' },
                  { value: 'light', label: 'روشن' },
                  { value: 'system', label: 'سیستم' },
                ]}
              />
            </div>

            <div className="setting-row">
              <div>
                <div style={{ fontSize: '0.86rem', fontWeight: 700 }}>نمایش موسیقی در جزیره پویا</div>
                <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>فقط با فعال‌سازی اختیاری و دسترسی اعلان‌ها</div>
              </div>
              <div className="setting-row-switch">
                <Switch
                  aria-label="کپسول موسیقی"
                  checked={settings.musicIslandEnabled}
                  onCheckedChange={(v) => updateField('musicIslandEnabled', v)}
                />
              </div>
            </div>

            <div className="setting-row">
              <div>
                <div style={{ fontSize: '0.86rem', fontWeight: 700 }}>بازخورد لمسی (Haptics)</div>
                <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>لرزش ظریف هنگام لمس کنترل‌ها</div>
              </div>
              <div className="setting-row-switch">
                <Switch
                  aria-label="بازخورد لمسی"
                  checked={settings.hapticsEnabled}
                  onCheckedChange={(v) => updateField('hapticsEnabled', v)}
                />
              </div>
            </div>

            <div className="setting-row">
              <div>
                <div style={{ fontSize: '0.86rem', fontWeight: 700 }}>کاهش انیمیشن‌ها</div>
                <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>مناسب برای سرعت بیشتر و صرفه‌جویی در باتری</div>
              </div>
              <div className="setting-row-switch">
                <Switch
                  aria-label="کاهش انیمیشن‌ها"
                  checked={settings.reducedAnimations}
                  onCheckedChange={(v) => updateField('reducedAnimations', v)}
                />
              </div>
            </div>
          </Glass>

          <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 12 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 8 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <Sparkles size={17} strokeWidth={1.5} color="var(--accent-primary)" />
                <span style={{ fontWeight: 800, fontSize: '0.94rem' }}>اپتیک شیشه مایع (Liquid Glass)</span>
              </div>
              <Button variant="glass" size="sm" icon={<RotateCcw size={13} strokeWidth={1.5} />} onClick={resetOptics}>
                بازنشانی
              </Button>
            </div>

            <div className="setting-row">
              <span style={{ fontSize: '0.84rem', fontWeight: 700 }}>شیشه مایع زنده (WebGL2)</span>
              <div className="setting-row-switch">
                <Switch
                  aria-label="شیشه مایع زنده"
                  checked={settings.liquidGlassRefraction}
                  onCheckedChange={(v) => updateField('liquidGlassRefraction', v)}
                />
              </div>
            </div>

            {settings.liquidGlassRefraction && (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                <div>
                  <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
                    <span>ماتی (Frost)</span>
                    <span>{settings.glassOptics.frost.toFixed(1)}px</span>
                  </div>
                  <Slider aria-label="ماتی شیشه" min={0} max={6} step={0.1} value={settings.glassOptics.frost} onValueChange={(v) => updateOptic('frost', v)} />
                </div>
                <div>
                  <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
                    <span>شکست نور (Bend)</span>
                    <span>{settings.glassOptics.bend.toFixed(2)}</span>
                  </div>
                  <Slider aria-label="شکست نور شیشه" min={0} max={2.5} step={0.05} value={settings.glassOptics.bend} onValueChange={(v) => updateOptic('bend', v)} />
                </div>
              </div>
            )}
          </Glass>
        </>
      )}

      {section === 'permissions' && (
        <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 10 }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <Shield size={18} strokeWidth={1.5} color="var(--accent-primary)" />
              <span style={{ fontWeight: 800, fontSize: '0.94rem' }}>مرکز دسترسی‌ها</span>
            </div>
            <div style={{ display: 'flex', gap: 6 }}>
              {novaNative.isAvailable() && (
                <>
                  <Button variant="glass" size="sm" onClick={() => void refreshAll()}>
                    بروزرسانی
                  </Button>
                  <Button variant="glass" size="sm" onClick={() => void novaNative.openSystemPanel('settings')}>
                    تنظیمات برنامه
                  </Button>
                </>
              )}
            </div>
          </div>

          {renderPermissionRow('میکروفون (فرمان صوتی)', perms?.microphone, () =>
            void novaNative.requestPermission('microphone').then(() => refreshAll())
          )}
          {renderPermissionRow('مخاطبین (جستجو و تماس)', perms?.contacts, () =>
            void novaNative.requestPermission('contacts').then(() => refreshAll())
          )}
          {renderPermissionRow('پیامک (خواندن و ارسال)', perms?.sms, () =>
            void novaNative.requestPermission('sms').then(() => refreshAll())
          )}
          {renderPermissionRow('موقعیت مکانی (آب‌وهوا و SOS)', perms?.location, () =>
            void novaNative.requestPermission('location').then(() => refreshAll())
          )}
          {renderPermissionRow('نمایش اعلان‌ها (Android 13+)', perms?.postNotifications, () =>
            void novaNative.requestPermission('post_notifications').then(() => refreshAll())
          )}
          {renderPermissionRow('بلوتوث و هندزفری (Android 12+)', perms?.bluetooth, () =>
            void novaNative.requestPermission('bluetooth').then(() => refreshAll())
          )}
          {renderPermissionRow('آلارم دقیق (یادآورها)', perms?.exactAlarm, () =>
            void novaNative.openSystemPanel('exact_alarm')
          )}
          {renderPermissionRow('شنونده اعلان‌ها (کپسول موسیقی)', perms?.notifications, () =>
            void novaNative.openSystemPanel('notifications')
          )}
          {renderPermissionRow('سرویس دسترسی‌پذیری (اختیاری)', perms?.accessibility, () =>
            void novaNative.openSystemPanel('accessibility')
          )}
        </Glass>
      )}

      {section === 'storage' && (
        <>
          <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <HardDrive size={18} strokeWidth={1.5} color="var(--luxury-gold)" />
                <span style={{ fontWeight: 800, fontSize: '0.94rem' }}>مدیریت حافظه و مدل‌های آفلاین</span>
              </div>
              {novaNative.isAvailable() && (
                <Button variant="glass" size="sm" icon={<Trash2 size={14} />} onClick={() => void handleClearCache()}>
                  پاک‌سازی کش امن
                </Button>
              )}
            </div>
            {storageInfo && (
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 8, fontSize: '0.78rem' }}>
                <SquircleCard style={{ padding: 10 }}>مدل‌های STT: <b>{formatMb(storageInfo.sttBytes)}</b></SquircleCard>
                <SquircleCard style={{ padding: 10 }}>مدل‌های TTS: <b>{formatMb(storageInfo.ttsBytes)}</b></SquircleCard>
                <SquircleCard style={{ padding: 10 }}>کش موقت: <b>{formatMb(storageInfo.cacheBytes)}</b></SquircleCard>
                <SquircleCard style={{ padding: 10 }}>کل داده برنامه: <b>{formatMb(storageInfo.totalBytes)}</b></SquircleCard>
              </div>
            )}
            <div style={{ fontSize: '0.7rem', color: 'var(--text-muted)', direction: 'ltr', textAlign: 'right' }}>
              {baseDir || 'اندروید · حافظه اختصاصی پایدار'}
            </div>
          </Glass>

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
                    <SquircleCard key={m.id} style={{ padding: 12 }}>
                      <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                          <div>
                            <div style={{ fontWeight: 700, fontSize: '0.88rem' }}>{m.label}</div>
                            <div style={{ fontSize: '0.74rem', color: 'var(--text-muted)' }}>
                              {m.description} · {m.installed ? `${m.actualSizeMb || m.sizeMb} MB` : `~${m.sizeMb} MB`}
                            </div>
                          </div>
                          {m.active && <span className="nova-badge">فعال</span>}
                        </div>

                        {isBusy && progress && <Progress aria-label="پیشرفت دانلود" value={progress.progress} max={100} />}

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
                                <Button variant="glass" size="sm" disabled={busyId !== null} onClick={() => void handleSelectModel(m)}>
                                  انتخاب فوری
                                </Button>
                              )}
                              <Button
                                variant="glass"
                                destructive
                                size="sm"
                                disabled={busyId !== null}
                                icon={<LivingTrashIcon size={14} />}
                                aria-label="حذف مدل"
                                onClick={() => setDeleteConfirmModel(m)}
                              />
                            </>
                          )}
                        </div>
                      </div>
                    </SquircleCard>
                  );
                })}
              </Glass>
            );
          })}

          <Glass variant="regular" style={{ borderRadius: 24, padding: 18, display: 'flex', flexDirection: 'column', gap: 10 }}>
            <span style={{ fontWeight: 800, fontSize: '0.94rem' }}>پشتیبان‌گیری و بازیابی</span>
            <div style={{ display: 'flex', gap: 8 }}>
              <Button variant="glass" size="md" icon={<Download size={15} strokeWidth={1.5} />} onClick={() => void exportBackup()}>
                خروجی بکاپ
              </Button>
              <Button variant="glass" size="md" icon={<Upload size={15} strokeWidth={1.5} />} onClick={() => fileRef.current?.click()}>
                بازیابی فایل
              </Button>
              <input
                ref={fileRef}
                type="file"
                accept=".json"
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

      <Dialog
        open={Boolean(deleteConfirmModel)}
        onOpenChange={(open) => {
          if (!open) setDeleteConfirmModel(null);
        }}
        title="حذف مدل آفلاین؟"
        description={deleteConfirmModel ? `فایل‌های «${deleteConfirmModel.label}» از حافظه دستگاه حذف می‌شوند.` : undefined}
        actions={
          <>
            <Button variant="glass" onClick={() => setDeleteConfirmModel(null)}>
              انصراف
            </Button>
            <Button
              destructive
              onClick={() => {
                if (deleteConfirmModel) void handleDeleteModel(deleteConfirmModel);
                setDeleteConfirmModel(null);
              }}
            >
              حذف کن
            </Button>
          </>
        }
      />
    </div>
  );
}

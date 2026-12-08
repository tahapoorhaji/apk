package com.nova.lifeos;

import android.Manifest;
import android.app.NotificationManager;
import android.bluetooth.BluetoothAdapter;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentProviderOperation;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.location.Location;
import android.location.LocationManager;
import android.media.AudioManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.SystemClock;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.telephony.SmsManager;
import android.view.KeyEvent;

import androidx.core.content.ContextCompat;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

import com.nova.lifeos.mcp.CapabilityDiscovery;
import com.nova.lifeos.voice.AndroidSpeechProvider;
import com.nova.lifeos.voice.AndroidTtsProvider;
import com.nova.lifeos.voice.NovaAudioRouter;
import com.nova.lifeos.voice.NovaMusicPlayer;
import com.nova.lifeos.voice.SherpaSttProvider;
import com.nova.lifeos.voice.SherpaTtsModelManager;
import com.nova.lifeos.voice.SherpaTtsProvider;
import com.nova.lifeos.voice.SpeechRecognitionProvider;
import com.nova.lifeos.voice.TtsProvider;
import com.nova.lifeos.voice.VoiceSessionController;
import com.nova.lifeos.voice.VoskModelManager;
import com.nova.lifeos.voice.VoskSpeechProvider;
import com.nova.lifeos.sms.NovaSmsReceiver;
import com.nova.lifeos.sms.SmsRepository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@CapacitorPlugin(
    name = "NovaNative",
    permissions = {
        @Permission(strings = { Manifest.permission.RECORD_AUDIO }, alias = "microphone"),
        @Permission(strings = { Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS }, alias = "contacts"),
        @Permission(strings = { Manifest.permission.CALL_PHONE }, alias = "phone"),
        @Permission(strings = { Manifest.permission.SEND_SMS, Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS }, alias = "sms"),
        @Permission(strings = { Manifest.permission.READ_PHONE_STATE }, alias = "phone_state"),
        @Permission(strings = { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }, alias = "location"),
        @Permission(strings = { Manifest.permission.POST_NOTIFICATIONS }, alias = "post_notifications"),
        @Permission(strings = { Manifest.permission.BLUETOOTH_CONNECT }, alias = "bluetooth")
    }
)
public class NovaNativePlugin extends Plugin {

    private SpeechRecognitionProvider activeSpeechProvider;
    private VoskSpeechProvider voskProvider;
    private SherpaSttProvider sherpaSttProvider;
    private AndroidSpeechProvider androidSpeechProvider;
    private SherpaTtsProvider sherpaTtsProvider;
    private AndroidTtsProvider androidTtsProvider;
    private NovaAudioRouter audioRouter;
    private VoiceSessionController voiceController;
    private NovaMusicPlayer musicPlayer;
    private long latestTurnId = 0L;
    private boolean torchEnabled = false;

    private static final Map<String, String[]> APP_ALIASES = new HashMap<>();

    static {
        APP_ALIASES.put("تلگرام", new String[]{"telegram", "org.telegram.messenger"});
        APP_ALIASES.put("واتساپ", new String[]{"whatsapp", "com.whatsapp"});
        APP_ALIASES.put("اینستاگرام", new String[]{"instagram", "com.instagram.android"});
        APP_ALIASES.put("اینستا", new String[]{"instagram", "com.instagram.android"});
        APP_ALIASES.put("یوتیوب", new String[]{"youtube", "com.google.android.youtube"});
        APP_ALIASES.put("اسپاتیفای", new String[]{"spotify", "com.spotify.music"});
        APP_ALIASES.put("دولینگو", new String[]{"duolingo", "com.duolingo"});
        APP_ALIASES.put("کروم", new String[]{"chrome", "com.android.chrome"});
        APP_ALIASES.put("دوربین", new String[]{"camera", "دوربین"});
        APP_ALIASES.put("گالری", new String[]{"gallery", "photos", "گالری", "تصاویر"});
        APP_ALIASES.put("تقویم", new String[]{"calendar", "تقویم"});
        APP_ALIASES.put("ساعت", new String[]{"clock", "alarm", "ساعت"});
        APP_ALIASES.put("تنظیمات", new String[]{"settings", "تنظیمات"});
        APP_ALIASES.put("تلفن", new String[]{"phone", "dialer", "تلفن", "شماره گیر"});
        APP_ALIASES.put("پیامک", new String[]{"messages", "messaging", "sms", "پیام"});
        APP_ALIASES.put("جیمیل", new String[]{"gmail", "com.google.android.gm"});
        APP_ALIASES.put("نقشه", new String[]{"maps", "neshan", "balad", "نقشه", "نشان", "بلد"});
        APP_ALIASES.put("اسنپ", new String[]{"snapp", "اسنپ"});
        APP_ALIASES.put("دیجیکالا", new String[]{"digikala", "دیجی کالا", "دیجیکالا"});
        APP_ALIASES.put("بله", new String[]{"bale", "بله"});
        APP_ALIASES.put("ایتا", new String[]{"eitaa", "ir.eitaa.messenger", "ایتا"});
        APP_ALIASES.put("روبیکا", new String[]{"rubika", "روبیکا"});
        APP_ALIASES.put("شاد", new String[]{"shad", "شاد"});
        APP_ALIASES.put("ماشین حساب", new String[]{"calculator", "ماشین حساب"});
        APP_ALIASES.put("فایل", new String[]{"files", "file manager", "فایل"});
    }

    @Override
    public void load() {
        super.load();
        TtsProvider.PlaybackListener ttsListener = new TtsProvider.PlaybackListener() {
            @Override
            public void onStart(long turnId) {
                JSObject ev = new JSObject();
                ev.put("state", "speaking");
                ev.put("turnId", turnId);
                notifyListeners("ttsState", ev);
            }

            @Override
            public void onComplete(long turnId) {
                JSObject ev = new JSObject();
                ev.put("state", "ended");
                ev.put("turnId", turnId);
                notifyListeners("ttsState", ev);
            }

            @Override
            public void onError(long turnId, String message) {
                JSObject err = new JSObject();
                err.put("message", message);
                err.put("turnId", turnId);
                notifyListeners("ttsError", err);

                JSObject ev = new JSObject();
                ev.put("state", "ended");
                ev.put("turnId", turnId);
                notifyListeners("ttsState", ev);
            }
        };

        androidTtsProvider = new AndroidTtsProvider(getContext());
        androidTtsProvider.setPlaybackListener(ttsListener);
        sherpaTtsProvider = new SherpaTtsProvider(getContext());
        sherpaTtsProvider.setPlaybackListener(ttsListener);
        sherpaTtsProvider.warmUp();

        voskProvider = new VoskSpeechProvider(getContext());
        voskProvider.warmUpModel();
        sherpaSttProvider = new SherpaSttProvider(getContext());
        androidSpeechProvider = new AndroidSpeechProvider(getContext());
        audioRouter = new NovaAudioRouter(getContext());
        voiceController = new VoiceSessionController(getContext(), audioRouter);
        musicPlayer = new NovaMusicPlayer(getContext());
        musicPlayer.setListener(info -> notifyListeners("mediaState", info));
        NovaSmsReceiver.setEventBridge(payload -> notifyListeners("smsReceived", payload));
    }

    @Override
    protected void handleOnPause() {
        if (voiceController != null) {
            voiceController.onHostPause();
        }
        super.handleOnPause();
    }

    @Override
    protected void handleOnDestroy() {
        NovaSmsReceiver.setEventBridge(null);
        try {
            if (voiceController != null) voiceController.releaseAll();
            if (audioRouter != null) audioRouter.releaseRouting();
            if (musicPlayer != null) musicPlayer.releasePlayer();
            if (voskProvider != null) voskProvider.destroy();
            if (sherpaSttProvider != null) sherpaSttProvider.destroy();
            if (androidSpeechProvider != null) androidSpeechProvider.destroy();
            if (sherpaTtsProvider != null) sherpaTtsProvider.shutdown();
            if (androidTtsProvider != null) androidTtsProvider.shutdown();
        } catch (Throwable ignored) {}
        super.handleOnDestroy();
    }

    private TtsProvider getActiveTts() {
        return SherpaTtsModelManager.isInstalled(getContext()) ? sherpaTtsProvider : androidTtsProvider;
    }

    // ==================== 1. Decoupled Offline/Online Speech Recognition ====================

    @PluginMethod
    public void startListening(PluginCall call) {
        if (getPermissionState("microphone") != PermissionState.GRANTED) {
            requestPermissionForAlias("microphone", call, "micPermsCallback");
            return;
        }
        startSpeechInternal(call);
    }

    @PermissionCallback
    private void micPermsCallback(PluginCall call) {
        if (getPermissionState("microphone") == PermissionState.GRANTED) {
            startSpeechInternal(call);
        } else {
            call.reject("دسترسی میکروفون داده نشد.");
        }
    }

    private void startSpeechInternal(PluginCall call) {
        try {
            latestTurnId++;
            String sttMode = call.getString("sttMode", "auto");
            boolean preferOffline = call.getBoolean("preferOffline", false);
            String activeSttId = VoskModelManager.getActiveModelId(getContext());
            boolean offlineReady = VoskModelManager.isModelInstalled(getContext(), activeSttId);
            boolean useOffline = "vosk".equalsIgnoreCase(sttMode) && offlineReady;

            SpeechRecognitionProvider primary;
            SpeechRecognitionProvider fallback = androidSpeechProvider;
            if (useOffline) {
                primary = (VoskModelManager.MODEL_SHENAVA.equals(activeSttId) && sherpaSttProvider != null)
                    ? sherpaSttProvider
                    : voskProvider;
            } else {
                primary = androidSpeechProvider;
                fallback = offlineReady ? voskProvider : null;
            }
            activeSpeechProvider = primary;

            String providerName = voiceController.startListening(
                primary,
                fallback,
                preferOffline,
                this::notifyListeners
            );

            JSObject ret = new JSObject();
            ret.put("provider", providerName);
            call.resolve(ret);
        } catch (Throwable t) {
            VoskSpeechProvider.lastNativeError = "startSpeechInternal: " + t.getClass().getSimpleName() + ": " + t.getMessage();
            JSObject data = new JSObject();
            data.put("code", -5);
            data.put("message", "خطا در شروع میکروفون: " + t.getMessage());
            notifyListeners("speechError", data);
            call.reject("خطا در شروع میکروفون: " + t.getMessage());
        }
    }

    @PluginMethod
    public void stopListening(PluginCall call) {
        if (voiceController != null) {
            voiceController.stopListening();
        } else if (activeSpeechProvider != null) {
            activeSpeechProvider.stop();
        }
        JSObject data = new JSObject();
        data.put("state", "ended");
        notifyListeners("speechState", data);
        call.resolve();
    }

    // ==================== 2. Offline Model Manager ====================

    @PluginMethod
    public void getModelPackagesStatus(PluginCall call) {
        Context ctx = getContext();
        String activeStt = VoskModelManager.getActiveModelId(ctx);
        String activeTts = SherpaTtsModelManager.getActiveVoiceId(ctx);

        JSArray models = new JSArray();
        models.put(buildModelPkg(
            VoskModelManager.MODEL_FA_042, "stt",
            "شنیدار فارسی سریع (Vosk 0.42)",
            "سبک و بسیار سریع برای دستورات روزمره آفلاین",
            47,
            VoskModelManager.isModelInstalled(ctx, VoskModelManager.MODEL_FA_042),
            VoskModelManager.MODEL_FA_042.equals(activeStt),
            VoskModelManager.getInstalledSizeMb(ctx, VoskModelManager.MODEL_FA_042)
        ));
        models.put(buildModelPkg(
            VoskModelManager.MODEL_FA_05, "stt",
            "شنیدار فارسی دقیق (Vosk 0.5)",
            "دقت بالاتر برای جملات طولانی و اسامی فارسی",
            60,
            VoskModelManager.isModelInstalled(ctx, VoskModelManager.MODEL_FA_05),
            VoskModelManager.MODEL_FA_05.equals(activeStt),
            VoskModelManager.getInstalledSizeMb(ctx, VoskModelManager.MODEL_FA_05)
        ));
        models.put(buildModelPkg(
            VoskModelManager.MODEL_SHENAVA, "stt",
            "شنوا کوچیک INT8 + Silero VAD (اختیاری)",
            "مدل فشرده NeMo CTC int8 (۱۲۶ مگابایت)",
            126,
            VoskModelManager.isModelInstalled(ctx, VoskModelManager.MODEL_SHENAVA),
            VoskModelManager.MODEL_SHENAVA.equals(activeStt),
            VoskModelManager.getInstalledSizeMb(ctx, VoskModelManager.MODEL_SHENAVA)
        ));
        models.put(buildModelPkg(
            SherpaTtsModelManager.VOICE_AMIR, "tts",
            "صدای امیر (Amir Medium)",
            "صدای مردانه طبیعی و استاندارد فارسی",
            63,
            SherpaTtsModelManager.isInstalled(ctx, SherpaTtsModelManager.VOICE_AMIR),
            SherpaTtsModelManager.VOICE_AMIR.equals(activeTts),
            SherpaTtsModelManager.getInstalledSizeMb(ctx, SherpaTtsModelManager.VOICE_AMIR)
        ));
        models.put(buildModelPkg(
            SherpaTtsModelManager.VOICE_GYRO, "tts",
            "صدای ژیرو (Gyro Medium)",
            "صدای شفاف و پرانرژی فارسی",
            63,
            SherpaTtsModelManager.isInstalled(ctx, SherpaTtsModelManager.VOICE_GYRO),
            SherpaTtsModelManager.VOICE_GYRO.equals(activeTts),
            SherpaTtsModelManager.getInstalledSizeMb(ctx, SherpaTtsModelManager.VOICE_GYRO)
        ));
        models.put(buildModelPkg(
            SherpaTtsModelManager.VOICE_GANJI, "tts",
            "صدای گنجی ادبی (Ganji Adabi)",
            "لحن گرم و کتابی مناسب خواندن متون و اخبار",
            63,
            SherpaTtsModelManager.isInstalled(ctx, SherpaTtsModelManager.VOICE_GANJI),
            SherpaTtsModelManager.VOICE_GANJI.equals(activeTts),
            SherpaTtsModelManager.getInstalledSizeMb(ctx, SherpaTtsModelManager.VOICE_GANJI)
        ));

        JSObject ret = new JSObject();
        ret.put("baseDir", VoskModelManager.getNovaModelsBaseDir(ctx).getAbsolutePath());
        ret.put("activeSttModelId", activeStt);
        ret.put("activeTtsVoiceId", activeTts);
        ret.put("models", models);
        call.resolve(ret);
    }

    private JSObject buildModelPkg(
        String id, String type, String label, String description,
        int sizeMb, boolean installed, boolean active, double actualSizeMb
    ) {
        JSObject obj = new JSObject();
        obj.put("id", id);
        obj.put("type", type);
        obj.put("label", label);
        obj.put("description", description);
        obj.put("sizeMb", sizeMb);
        obj.put("installed", installed);
        obj.put("active", active);
        obj.put("actualSizeMb", actualSizeMb);
        return obj;
    }

    @PluginMethod
    public void selectModelPackage(PluginCall call) {
        String type = call.getString("type", "tts");
        String modelId = call.getString("modelId", "");
        Context ctx = getContext();
        boolean ok;
        if ("stt".equalsIgnoreCase(type)) {
            ok = VoskModelManager.setActiveModelId(ctx, modelId);
            if (ok && voskProvider != null) {
                voskProvider.warmUpModel();
            }
        } else {
            ok = SherpaTtsModelManager.setActiveVoiceId(ctx, modelId);
            if (ok && sherpaTtsProvider != null) {
                sherpaTtsProvider.warmUp();
            }
        }
        JSObject ret = new JSObject();
        ret.put("ok", ok);
        ret.put("message", ok ? "مدل با موفقیت بدون دانلود مجدد فعال شد." : "این مدل هنوز نصب نشده است.");
        call.resolve(ret);
    }

    @PluginMethod
    public void downloadModelPackage(PluginCall call) {
        String type = call.getString("type", "tts");
        String modelId = call.getString("modelId", "");
        Context ctx = getContext();
        if ("stt".equalsIgnoreCase(type)) {
            VoskModelManager.downloadAndInstall(ctx, modelId, new VoskModelManager.DownloadCallback() {
                @Override
                public void onProgress(int percent, long downloadedBytes, long totalBytes, String status) {
                    JSObject ev = new JSObject();
                    ev.put("progress", percent);
                    ev.put("downloadedBytes", downloadedBytes);
                    ev.put("totalBytes", totalBytes);
                    ev.put("status", status);
                    notifyListeners("modelDownloadProgress", ev);
                }

                @Override
                public void onComplete(boolean success, String message) {
                    if (success && voskProvider != null) {
                        VoskSpeechProvider.clearCachedModel();
                        voskProvider.warmUpModel();
                    }
                    JSObject ret = new JSObject();
                    ret.put("success", success);
                    ret.put("message", message);
                    if (success) call.resolve(ret);
                    else call.reject(message);
                }
            });
        } else {
            SherpaTtsModelManager.downloadAndInstall(ctx, modelId, new SherpaTtsModelManager.DownloadCallback() {
                @Override
                public void onProgress(int percent, long downloadedBytes, long totalBytes, String status) {
                    JSObject ev = new JSObject();
                    ev.put("progress", percent);
                    ev.put("downloadedBytes", downloadedBytes);
                    ev.put("totalBytes", totalBytes);
                    ev.put("status", status);
                    notifyListeners("ttsDownloadProgress", ev);
                }

                @Override
                public void onComplete(boolean success, String message) {
                    if (success && sherpaTtsProvider != null) {
                        sherpaTtsProvider.warmUp();
                    }
                    JSObject ret = new JSObject();
                    ret.put("success", success);
                    ret.put("message", message);
                    if (success) call.resolve(ret);
                    else call.reject(message);
                }
            });
        }
    }

    @PluginMethod
    public void deleteModelPackage(PluginCall call) {
        String type = call.getString("type", "tts");
        String modelId = call.getString("modelId", "");
        Context ctx = getContext();
        boolean deleted;
        if ("stt".equalsIgnoreCase(type)) {
            deleted = VoskModelManager.deleteModel(ctx, modelId);
        } else {
            deleted = SherpaTtsModelManager.deleteModel(ctx, modelId);
        }
        JSObject ret = new JSObject();
        ret.put("deleted", deleted);
        call.resolve(ret);
    }

    // ==================== 3. Text-to-Speech ====================

    @PluginMethod
    public void speak(PluginCall call) {
        String text = call.getString("text", "");
        long turnId = call.getInt("turnId", (int) (++latestTurnId));
        latestTurnId = turnId;
        TtsProvider tts = getActiveTts();
        if (tts != null && text != null && !text.trim().isEmpty()) {
            if (voiceController != null) {
                voiceController.speak(tts, text, turnId);
            } else {
                if (audioRouter != null) audioRouter.routeToHandsfreeIfConnected();
                tts.speak(text, turnId);
            }
        }
        call.resolve();
    }

    @PluginMethod
    public void stopSpeaking(PluginCall call) {
        latestTurnId++;
        if (voiceController != null) {
            voiceController.stopSpeaking();
        } else {
            if (sherpaTtsProvider != null) sherpaTtsProvider.stop();
            if (androidTtsProvider != null) androidTtsProvider.stop();
        }
        call.resolve();
    }

    @PluginMethod
    public void releaseAudioSession(PluginCall call) {
        if (voiceController != null) {
            voiceController.releaseAll();
        } else if (audioRouter != null) {
            audioRouter.releaseRouting();
        }
        call.resolve();
    }

    @PluginMethod
    public void getVoiceDiagnostics(PluginCall call) {
        if (voiceController != null) {
            call.resolve(voiceController.getDiagnostics());
        } else {
            call.resolve(new JSObject());
        }
    }

    @PluginMethod
    public void testMicHealth(PluginCall call) {
        if (voiceController == null) {
            JSObject res = new JSObject();
            res.put("ok", false);
            res.put("message", "کنترلر صوتی آماده نیست.");
            call.resolve(res);
            return;
        }
        new Thread(() -> call.resolve(voiceController.testMicHealth()), "nova-mic-health").start();
    }

    @PluginMethod
    public void getTtsDiagnostics(PluginCall call) {
        if (sherpaTtsProvider != null) {
            call.resolve(sherpaTtsProvider.getDiagnostics());
        } else {
            call.resolve(new JSObject());
        }
    }

    // ==================== 4. Contacts Lookup & Safe Calling / Messaging ====================

    @PluginMethod
    public void lookupContact(PluginCall call) {
        if (getPermissionState("contacts") != PermissionState.GRANTED) {
            requestPermissionForAlias("contacts", call, "contactsLookupCallback");
            return;
        }
        executeLookupContact(call);
    }

    @PermissionCallback
    private void contactsLookupCallback(PluginCall call) {
        if (getPermissionState("contacts") == PermissionState.GRANTED) {
            executeLookupContact(call);
        } else {
            JSObject ret = new JSObject();
            ret.put("matched", false);
            ret.put("permissionDenied", true);
            call.resolve(ret);
        }
    }

    private void executeLookupContact(PluginCall call) {
        String query = call.getString("name", "");
        ContactMatch match = findBestContact(query);
        JSObject ret = new JSObject();
        if (match == null) {
            ret.put("matched", false);
            ret.put("found", false);
            JSArray candidates = new JSArray();
            for (ContactMatch c : findTopContactCandidates(query, 3)) {
                JSObject item = new JSObject();
                item.put("name", c.name);
                item.put("number", c.number);
                item.put("score", c.score);
                candidates.put(item);
            }
            ret.put("candidates", candidates);
        } else {
            ret.put("matched", true);
            ret.put("found", true);
            ret.put("name", match.name);
            ret.put("number", match.number);
            ret.put("score", match.score);
        }
        call.resolve(ret);
    }

    @PluginMethod
    public void callContact(PluginCall call) {
        String directNumber = call.getString("number", "");
        if (directNumber != null && !directNumber.trim().isEmpty()) {
            String name = call.getString("name", directNumber);
            proceedWithPhonePermission(call, name, directNumber.trim());
            return;
        }

        if (getPermissionState("contacts") != PermissionState.GRANTED) {
            requestPermissionForAlias("contacts", call, "contactsForCallCallback");
            return;
        }
        executeCallContact(call);
    }

    @PermissionCallback
    private void contactsForCallCallback(PluginCall call) {
        if (getPermissionState("contacts") == PermissionState.GRANTED) {
            executeCallContact(call);
        } else {
            call.reject("دسترسی مخاطبین داده نشد.");
        }
    }

    private void executeCallContact(PluginCall call) {
        String query = call.getString("name", "");
        ContactMatch match = findBestContact(query);
        if (match == null) {
            JSObject ret = new JSObject();
            ret.put("matched", false);
            ret.put("found", false);
            JSArray candidates = new JSArray();
            for (ContactMatch c : findTopContactCandidates(query, 3)) {
                JSObject item = new JSObject();
                item.put("name", c.name);
                item.put("number", c.number);
                item.put("score", c.score);
                candidates.put(item);
            }
            ret.put("candidates", candidates);
            call.resolve(ret);
            return;
        }
        proceedWithPhonePermission(call, match.name, match.number);
    }

    private void proceedWithPhonePermission(PluginCall call, String name, String number) {
        boolean hasCallPerm = ContextCompat.checkSelfPermission(getContext(), Manifest.permission.CALL_PHONE)
            == PackageManager.PERMISSION_GRANTED;
        // در رهاسازی ۱، پیش‌فرض شماره‌گیری امن (ACTION_DIAL) است تا بدون نیاز اجباری به CALL_PHONE کار کند
        launchPhoneIntent(call, name, number, hasCallPerm);
    }

    private void launchPhoneIntent(PluginCall call, String name, String number, boolean directCall) {
        Intent intent = new Intent(directCall ? Intent.ACTION_CALL : Intent.ACTION_DIAL);
        intent.setData(Uri.parse("tel:" + Uri.encode(number)));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(intent);

        JSObject ret = new JSObject();
        ret.put("matched", true);
        ret.put("name", name);
        ret.put("number", number);
        ret.put("mode", directCall ? "call" : "dial");
        call.resolve(ret);
    }

    @PluginMethod
    public void sendSms(PluginCall call) {
        boolean sendDirect = call.getBoolean("sendDirect", false);
        String number = call.getString("number", "");
        String recipient = call.getString("recipient", "");

        if ((number == null || number.isEmpty()) && !recipient.isEmpty()
            && !recipient.matches("^[+0-9\\s-]+$")
            && getPermissionState("contacts") != PermissionState.GRANTED) {
            requestPermissionForAlias("contacts", call, "contactsForSmsCallback");
            return;
        }

        if (sendDirect && getPermissionState("sms") != PermissionState.GRANTED) {
            requestPermissionForAlias("sms", call, "smsPermissionCallback");
            return;
        }

        executeSendSms(call);
    }

    @PermissionCallback
    private void contactsForSmsCallback(PluginCall call) {
        if (call.getBoolean("sendDirect", false) && getPermissionState("sms") != PermissionState.GRANTED) {
            requestPermissionForAlias("sms", call, "smsPermissionCallback");
            return;
        }
        executeSendSms(call);
    }

    @PermissionCallback
    private void smsPermissionCallback(PluginCall call) {
        executeSendSms(call);
    }

    private void executeSendSms(PluginCall call) {
        String targetNumber = call.getString("number", "");
        String recipient = call.getString("recipient", "");
        String body = call.getString("body", "");
        boolean sendDirect = call.getBoolean("sendDirect", false);
        String targetName = recipient;

        if ((targetNumber == null || targetNumber.trim().isEmpty()) && recipient != null && !recipient.trim().isEmpty()) {
            if (recipient.matches("^[+0-9\\s-]+$")) {
                targetNumber = recipient.trim();
            } else if (getPermissionState("contacts") == PermissionState.GRANTED) {
                ContactMatch match = findBestContact(recipient);
                if (match != null) {
                    targetNumber = match.number;
                    targetName = match.name;
                }
            }
        }

        if (sendDirect && targetNumber != null && !targetNumber.isEmpty() && body != null && !body.isEmpty()
            && ContextCompat.checkSelfPermission(getContext(), Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
            try {
                SmsManager smsManager = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                    ? getContext().getSystemService(SmsManager.class)
                    : null;
                if (smsManager == null) smsManager = SmsManager.getDefault();
                ArrayList<String> parts = smsManager.divideMessage(body);
                if (parts.size() > 1) {
                    smsManager.sendMultipartTextMessage(targetNumber, null, parts, null, null);
                } else {
                    smsManager.sendTextMessage(targetNumber, null, body, null, null);
                }
                JSObject ret = new JSObject();
                ret.put("launched", true);
                ret.put("sentDirect", true);
                ret.put("matched", true);
                ret.put("name", targetName);
                ret.put("number", targetNumber);
                call.resolve(ret);
                return;
            } catch (Exception ignored) {
                // Fallback to ACTION_SENDTO below
            }
        }

        Intent intent = new Intent(Intent.ACTION_SENDTO);
        intent.setData(Uri.parse("smsto:" + Uri.encode(targetNumber != null ? targetNumber : "")));
        if (body != null && !body.isEmpty()) {
            intent.putExtra("sms_body", body);
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(intent);

        JSObject ret = new JSObject();
        ret.put("launched", true);
        ret.put("sentDirect", false);
        ret.put("matched", targetNumber != null && !targetNumber.isEmpty());
        ret.put("name", targetName);
        ret.put("number", targetNumber != null ? targetNumber : "");
        call.resolve(ret);
    }

    @PluginMethod
    public void sendAppMessage(PluginCall call) {
        String app = call.getString("app", "whatsapp");
        String number = call.getString("number", "");
        String body = call.getString("body", "");

        NovaMessengerDispatcher.DispatchResult res =
            NovaMessengerDispatcher.dispatch(getContext(), app, number, body);
        JSObject ret = new JSObject();
        ret.put("launched", res.launched);
        ret.put("packageName", res.packageName);
        ret.put("label", res.label);
        call.resolve(ret);
    }

    // ==================== 5. Bilingual Phonetic Installed App Launcher ====================

    @PluginMethod
    public void launchApp(PluginCall call) {
        String query = call.getString("appName", "");
        String normQuery = normalizeText(query);
        if (normQuery.isEmpty()) {
            JSObject ret = new JSObject();
            ret.put("launched", false);
            call.resolve(ret);
            return;
        }

        PackageManager pm = getContext().getPackageManager();
        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(mainIntent, 0);

        List<String> searchTerms = new ArrayList<>();
        searchTerms.add(normQuery);

        String phoneticLatin = transliteratePersianToLatin(normQuery);
        if (!phoneticLatin.isEmpty()) {
            searchTerms.add(phoneticLatin);
        }

        for (Map.Entry<String, String[]> entry : APP_ALIASES.entrySet()) {
            if (normQuery.contains(normalizeText(entry.getKey()))) {
                for (String alias : entry.getValue()) {
                    searchTerms.add(normalizeText(alias));
                }
            }
        }

        ResolveInfo bestApp = null;
        String bestLabel = "";
        double bestScore = 0;

        for (ResolveInfo info : apps) {
            CharSequence labelSeq = info.loadLabel(pm);
            String rawLabel = labelSeq != null ? labelSeq.toString() : "";
            String normLabel = normalizeText(rawLabel);
            String pkg = info.activityInfo != null ? info.activityInfo.packageName.toLowerCase(Locale.ROOT) : "";

            for (String term : searchTerms) {
                double score = scoreBilingualMatch(term, normLabel);
                if (pkg.contains(term) && term.length() >= 3) {
                    score = Math.max(score, 0.90);
                }
                if (score > bestScore) {
                    bestScore = score;
                    bestApp = info;
                    bestLabel = rawLabel;
                }
            }
        }

        if (bestApp != null && bestScore >= 0.48 && bestApp.activityInfo != null) {
            Intent launch = pm.getLaunchIntentForPackage(bestApp.activityInfo.packageName);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(launch);
                JSObject ret = new JSObject();
                ret.put("launched", true);
                ret.put("appLabel", bestLabel);
                ret.put("packageName", bestApp.activityInfo.packageName);
                call.resolve(ret);
                return;
            }
        }

        JSObject ret = new JSObject();
        ret.put("launched", false);
        call.resolve(ret);
    }

    // ==================== 6. System Controls & Native Intents ====================

    @PluginMethod
    public void getContacts(PluginCall call) {
        if (getPermissionState("contacts") != PermissionState.GRANTED) {
            requestPermissionForAlias("contacts", call, "contactsListCallback");
            return;
        }
        executeGetContacts(call);
    }

    @PermissionCallback
    private void contactsListCallback(PluginCall call) {
        if (getPermissionState("contacts") == PermissionState.GRANTED) {
            executeGetContacts(call);
        } else {
            JSObject ret = new JSObject();
            ret.put("contacts", new JSArray());
            ret.put("permissionDenied", true);
            call.resolve(ret);
        }
    }

    private void executeGetContacts(PluginCall call) {
        JSArray arr = new JSArray();
        Set<String> seen = new HashSet<>();
        Cursor cursor = getContext().getContentResolver().query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            new String[]{
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            },
            null,
            null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
        );
        if (cursor != null) {
            try {
                int nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME);
                int numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
                while (cursor.moveToNext()) {
                    String name = nameIdx >= 0 ? cursor.getString(nameIdx) : null;
                    String number = numIdx >= 0 ? cursor.getString(numIdx) : null;
                    if (name == null || number == null || number.trim().isEmpty()) continue;
                    String normPhone = number.replaceAll("[^0-9+]", "");
                    if (normPhone.isEmpty()) continue;
                    if (seen.add(normPhone)) {
                        JSObject item = new JSObject();
                        item.put("name", name.trim());
                        item.put("number", number.trim());
                        arr.put(item);
                    }
                }
            } finally {
                cursor.close();
            }
        }
        JSObject ret = new JSObject();
        ret.put("contacts", arr);
        call.resolve(ret);
    }

    @PluginMethod
    public void saveContact(PluginCall call) {
        if (ContextCompat.checkSelfPermission(getContext(), Manifest.permission.WRITE_CONTACTS)
            != PackageManager.PERMISSION_GRANTED) {
            requestPermissionForAlias("contacts", call, "saveContactCallback");
            return;
        }
        executeSaveContact(call);
    }

    @PermissionCallback
    private void saveContactCallback(PluginCall call) {
        if (ContextCompat.checkSelfPermission(getContext(), Manifest.permission.WRITE_CONTACTS)
            == PackageManager.PERMISSION_GRANTED) {
            executeSaveContact(call);
        } else {
            JSObject ret = new JSObject();
            ret.put("saved", false);
            ret.put("permissionDenied", true);
            call.resolve(ret);
        }
    }

    private void executeSaveContact(PluginCall call) {
        String name = call.getString("name", "").trim();
        String number = call.getString("number", "").trim();
        if (name.isEmpty() || number.isEmpty()) {
            JSObject ret = new JSObject();
            ret.put("saved", false);
            call.resolve(ret);
            return;
        }

        try {
            ArrayList<ContentProviderOperation> ops = new ArrayList<>();
            ops.add(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                .build());
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
                .build());
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, number)
                .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
                .build());

            getContext().getContentResolver().applyBatch(ContactsContract.AUTHORITY, ops);
            JSObject ret = new JSObject();
            ret.put("saved", true);
            ret.put("name", name);
            ret.put("number", number);
            call.resolve(ret);
        } catch (Exception e) {
            JSObject ret = new JSObject();
            ret.put("saved", false);
            call.resolve(ret);
        }
    }

    @PluginMethod
    public void getLocation(PluginCall call) {
        boolean hasFine = ContextCompat.checkSelfPermission(getContext(), Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED;
        boolean hasCoarse = ContextCompat.checkSelfPermission(getContext(), Manifest.permission.ACCESS_COARSE_LOCATION)
            == PackageManager.PERMISSION_GRANTED;
        if (!hasFine && !hasCoarse) {
            requestPermissionForAlias("location", call, "locationCallback");
            return;
        }
        resolveLastLocation(call);
    }

    @PermissionCallback
    private void locationCallback(PluginCall call) {
        boolean hasFine = ContextCompat.checkSelfPermission(getContext(), Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED;
        boolean hasCoarse = ContextCompat.checkSelfPermission(getContext(), Manifest.permission.ACCESS_COARSE_LOCATION)
            == PackageManager.PERMISSION_GRANTED;
        if (hasFine || hasCoarse) {
            resolveLastLocation(call);
        } else {
            JSObject ret = new JSObject();
            ret.put("available", false);
            call.resolve(ret);
        }
    }

    private void resolveLastLocation(PluginCall call) {
        try {
            LocationManager lm = (LocationManager) getContext().getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) {
                JSObject ret = new JSObject();
                ret.put("available", false);
                call.resolve(ret);
                return;
            }
            Location loc = null;
            try {
                loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            } catch (SecurityException ignored) {}
            if (loc == null) {
                try {
                    loc = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                } catch (SecurityException ignored) {}
            }
            JSObject ret = new JSObject();
            if (loc != null) {
                ret.put("available", true);
                ret.put("lat", loc.getLatitude());
                ret.put("lng", loc.getLongitude());
            } else {
                ret.put("available", false);
            }
            call.resolve(ret);
        } catch (Exception e) {
            JSObject ret = new JSObject();
            ret.put("available", false);
            call.resolve(ret);
        }
    }

    // ==================== 6. System, Media & Accessibility MCP ====================

    @PluginMethod
    public void controlVolume(PluginCall call) {
        AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
        if (am == null) {
            call.reject("سرویس صدا در دسترس نیست");
            return;
        }
        String action = call.getString("action", "up");
        String streamName = call.getString("stream", "music");
        int stream = "ring".equals(streamName) ? AudioManager.STREAM_RING : AudioManager.STREAM_MUSIC;
        int maxVol = am.getStreamMaxVolume(stream);
        int currVol = am.getStreamVolume(stream);
        int step = Math.max(1, maxVol / 5); // گام ۲۰ درصدی

        switch (action) {
            case "up":
                am.setStreamVolume(stream, Math.min(maxVol, currVol + step), AudioManager.FLAG_SHOW_UI);
                break;
            case "down":
                am.setStreamVolume(stream, Math.max(0, currVol - step), AudioManager.FLAG_SHOW_UI);
                break;
            case "mute":
                am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI);
                break;
            case "unmute":
                am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI);
                break;
            case "set": {
                int pct = Math.max(0, Math.min(100, call.getInt("percent", 50)));
                int target = Math.round((pct / 100.0f) * maxVol);
                am.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI);
                break;
            }
            default:
                break;
        }

        int updated = am.getStreamVolume(stream);
        int updatedPct = maxVol > 0 ? Math.round((updated * 100.0f) / maxVol) : 0;
        JSObject ret = new JSObject();
        ret.put("percent", updatedPct);
        ret.put("previous", currVol);
        call.resolve(ret);
    }

    @PluginMethod
    public void controlMedia(PluginCall call) {
        String action = call.getString("action", "play_pause");

        // روش اول: کنترل مستقیم MediaSessionManager (پشتیبانی کامل از Spotify و همه پلیرها)
        boolean handled = NovaNotificationListener.controlActiveMedia(getContext(), action);
        if (handled) {
            JSObject ret = new JSObject();
            ret.put("ok", true);
            ret.put("via", "media_session");
            notifyListeners("mediaState", NovaNotificationListener.getActiveMediaMetadata(getContext()));
            call.resolve(ret);
            return;
        }

        // روش دوم: پخش‌کننده داخلی NOVA روی فایل‌های صوتی گوشی
        if (musicPlayer != null && musicPlayer.control(action)) {
            JSObject ret = new JSObject();
            ret.put("ok", true);
            ret.put("via", "local_player");
            call.resolve(ret);
            return;
        }

        // روش پشتیبان: ارسال کلیدهای سخت‌افزاری مدیا
        AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
            int keyCode;
            switch (action) {
                case "next":
                    keyCode = KeyEvent.KEYCODE_MEDIA_NEXT;
                    break;
                case "previous":
                    keyCode = KeyEvent.KEYCODE_MEDIA_PREVIOUS;
                    break;
                default:
                    keyCode = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
                    break;
            }
            long now = SystemClock.uptimeMillis();
            am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0));
            am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0));
        }

        JSObject ret = new JSObject();
        ret.put("ok", true);
        ret.put("via", "key_event");
        ret.put("needsNotificationAccess", !NovaNotificationListener.isConnected());
        call.resolve(ret);
    }

    @PluginMethod
    public void getMediaStatus(PluginCall call) {
        JSObject ext = NovaNotificationListener.getActiveMediaMetadata(getContext());
        if (ext.optBoolean("active", false)) {
            call.resolve(ext);
            return;
        }
        if (musicPlayer != null) {
            call.resolve(musicPlayer.getCurrentTrackInfo());
            return;
        }
        JSObject empty = new JSObject();
        empty.put("active", false);
        call.resolve(empty);
    }

    @PluginMethod
    public void getPermissionsStatus(PluginCall call) {
        JSObject ret = new JSObject();
        ret.put("microphone", getPermissionState("microphone") == PermissionState.GRANTED);
        ret.put("contacts", getPermissionState("contacts") == PermissionState.GRANTED);
        ret.put("sms", getPermissionState("sms") == PermissionState.GRANTED);
        ret.put("phone", getPermissionState("phone") == PermissionState.GRANTED);
        boolean fineLoc = ContextCompat.checkSelfPermission(getContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean coarseLoc = ContextCompat.checkSelfPermission(getContext(), Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        ret.put("location", fineLoc || coarseLoc);
        ret.put("accessibility", NovaAccessibilityService.isServiceConnected());
        ret.put("notifications", NovaNotificationListener.isConnected());

        boolean postNotif = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
            || ContextCompat.checkSelfPermission(getContext(), Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        boolean bt = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
            || ContextCompat.checkSelfPermission(getContext(), Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        boolean exactAlarm = true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            android.app.AlarmManager am = (android.app.AlarmManager) getContext().getSystemService(Context.ALARM_SERVICE);
            exactAlarm = am != null && am.canScheduleExactAlarms();
        }
        ret.put("postNotifications", postNotif);
        ret.put("bluetooth", bt);
        ret.put("exactAlarm", exactAlarm);
        call.resolve(ret);
    }

    @PluginMethod
    public void requestPermission(PluginCall call) {
        String alias = call.getString("alias", "");
        if ("post_notifications".equals(alias) && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            JSObject ret = new JSObject();
            ret.put("granted", true);
            call.resolve(ret);
            return;
        }
        if ("bluetooth".equals(alias) && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            JSObject ret = new JSObject();
            ret.put("granted", true);
            call.resolve(ret);
            return;
        }
        if (getPermissionState(alias) == PermissionState.GRANTED) {
            JSObject ret = new JSObject();
            ret.put("granted", true);
            call.resolve(ret);
            return;
        }
        call.getData().put("_reqAlias", alias);
        requestPermissionForAlias(alias, call, "genericPermCallback");
    }

    @PermissionCallback
    private void genericPermCallback(PluginCall call) {
        String alias = call.getString("_reqAlias", "");
        JSObject ret = new JSObject();
        ret.put("granted", getPermissionState(alias) == PermissionState.GRANTED);
        call.resolve(ret);
    }

    @PluginMethod
    public void toggleConnectivity(PluginCall call) {
        String target = call.getString("target", "wifi");
        boolean enabled = Boolean.TRUE.equals(call.getBoolean("enabled", true));
        JSObject ret = new JSObject();

        if ("bluetooth".equals(target)) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                try {
                    BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                    if (adapter != null) {
                        boolean ok = enabled ? adapter.enable() : adapter.disable();
                        if (ok) {
                            ret.put("ok", true);
                            ret.put("automated", true);
                            call.resolve(ret);
                            return;
                        }
                    }
                } catch (SecurityException ignored) {}
            }
            if (NovaAccessibilityService.isServiceConnected()) {
                NovaAccessibilityService.armToggleMacro(enabled, new String[]{"Bluetooth", "بلوتوث"});
                ret.put("automated", true);
            }
            Intent intent = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);
            ret.put("ok", true);
            call.resolve(ret);
            return;
        }

        if ("wifi".equals(target)) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                try {
                    WifiManager wm = (WifiManager) getContext().getApplicationContext()
                        .getSystemService(Context.WIFI_SERVICE);
                    if (wm != null && wm.setWifiEnabled(enabled)) {
                        ret.put("ok", true);
                        ret.put("automated", true);
                        call.resolve(ret);
                        return;
                    }
                } catch (Exception ignored) {}
            }
            if (NovaAccessibilityService.isServiceConnected()) {
                NovaAccessibilityService.armToggleMacro(enabled, new String[]{"Wi-Fi", "Wi‑Fi", "وای‌فای", "وایفای"});
                ret.put("automated", true);
            }
            Intent intent = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? new Intent(Settings.Panel.ACTION_WIFI)
                : new Intent(Settings.ACTION_WIFI_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);
            ret.put("ok", true);
            call.resolve(ret);
            return;
        }

        // Mobile Data
        if (NovaAccessibilityService.isServiceConnected()) {
            NovaAccessibilityService.armToggleMacro(enabled,
                new String[]{"Mobile data", "داده تلفن همراه", "اینترنت همراه", "داده"});
            ret.put("automated", true);
        }
        Intent intent = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            ? new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            : new Intent(Settings.ACTION_DATA_ROAMING_SETTINGS);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(intent);
        ret.put("ok", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void accessibilityAction(PluginCall call) {
        String action = call.getString("action", "status");
        JSObject ret = new JSObject();
        boolean enabled = NovaAccessibilityService.isServiceConnected();
        ret.put("enabled", enabled);

        if ("status".equals(action)) {
            call.resolve(ret);
            return;
        }
        if (!enabled) {
            ret.put("ok", false);
            call.resolve(ret);
            return;
        }

        switch (action) {
            case "dump":
                ret.put("ok", true);
                ret.put("tree", NovaAccessibilityService.dumpScreenTreeJson());
                break;
            case "click": {
                String text = call.getString("text", "");
                ret.put("ok", NovaAccessibilityService.clickNodeByText(text));
                break;
            }
            case "input": {
                String text = call.getString("text", "");
                String sendLabel = call.getString("sendLabel", "");
                ret.put("ok", NovaAccessibilityService.inputTextAndSend(text, sendLabel));
                break;
            }
            case "global": {
                String globalAction = call.getString("globalAction", "");
                ret.put("ok", NovaAccessibilityService.performGlobal(globalAction));
                break;
            }
            case "scroll": {
                String dir = call.getString("direction", "down");
                ret.put("ok", NovaAccessibilityService.scrollScreen(!"up".equalsIgnoreCase(dir)));
                break;
            }
            default:
                ret.put("ok", false);
                break;
        }
        call.resolve(ret);
    }

    @PluginMethod
    public void getBatteryStatus(PluginCall call) {
        Intent batteryStatus = getContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = -1;
        boolean charging = false;
        if (batteryStatus != null) {
            int rawLevel = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (rawLevel >= 0 && scale > 0) {
                level = Math.round((rawLevel * 100.0f) / scale);
            }
            int status = batteryStatus.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL;
        }
        JSObject ret = new JSObject();
        ret.put("level", level);
        ret.put("charging", charging);
        call.resolve(ret);
    }

    @PluginMethod
    public void clipboardAction(PluginCall call) {
        ClipboardManager cm = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) {
            call.reject("کلیپبورد در دسترس نیست");
            return;
        }
        String action = call.getString("action", "read");
        JSObject ret = new JSObject();
        if ("write".equals(action)) {
            String text = call.getString("text", "");
            cm.setPrimaryClip(ClipData.newPlainText("NOVA", text));
            ret.put("ok", true);
            ret.put("text", text);
        } else {
            String txt = "";
            if (cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence seq = cm.getPrimaryClip().getItemAt(0).coerceToText(getContext());
                if (seq != null) txt = seq.toString();
            }
            ret.put("ok", true);
            ret.put("text", txt);
        }
        call.resolve(ret);
    }

    @PluginMethod
    public void setRingerMode(PluginCall call) {
        String mode = call.getString("mode", "normal");
        AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
        NotificationManager nm = (NotificationManager) getContext().getSystemService(Context.NOTIFICATION_SERVICE);

        if ("dnd_on".equals(mode) || "dnd_off".equals(mode)) {
            if (nm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                if (!nm.isNotificationPolicyAccessGranted()) {
                    Intent intent = new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    getContext().startActivity(intent);
                    JSObject ret = new JSObject();
                    ret.put("needsPermission", true);
                    call.resolve(ret);
                    return;
                }
                nm.setInterruptionFilter("dnd_on".equals(mode)
                    ? NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    : NotificationManager.INTERRUPTION_FILTER_ALL);
            }
            JSObject ret = new JSObject();
            ret.put("ok", true);
            call.resolve(ret);
            return;
        }

        if (am != null) {
            try {
                if ("silent".equals(mode)) am.setRingerMode(AudioManager.RINGER_MODE_SILENT);
                else if ("vibrate".equals(mode)) am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
                else am.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
            } catch (SecurityException e) {
                Intent intent = new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(intent);
                JSObject ret = new JSObject();
                ret.put("needsPermission", true);
                call.resolve(ret);
                return;
            }
        }
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void setBrightness(PluginCall call) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(getContext())) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
            intent.setData(Uri.parse("package:" + getContext().getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);
            JSObject ret = new JSObject();
            ret.put("needsPermission", true);
            call.resolve(ret);
            return;
        }

        try {
            int curr = Settings.System.getInt(getContext().getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
            String action = call.getString("action", "set");
            int target;
            if ("up".equals(action)) {
                target = Math.min(255, curr + 50);
            } else if ("down".equals(action)) {
                target = Math.max(15, curr - 50);
            } else {
                int pct = Math.max(5, Math.min(100, call.getInt("percent", 50)));
                target = Math.round((pct / 100.0f) * 255);
            }
            Settings.System.putInt(getContext().getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(getContext().getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, target);

            JSObject ret = new JSObject();
            ret.put("ok", true);
            ret.put("percent", Math.round((target * 100.0f) / 255));
            call.resolve(ret);
        } catch (Exception e) {
            JSObject ret = new JSObject();
            ret.put("ok", false);
            call.resolve(ret);
        }
    }

    @PluginMethod
    public void getNotifications(PluginCall call) {
        JSObject ret = new JSObject();
        ret.put("connected", NovaNotificationListener.isConnected());
        ret.put("notifications", NovaNotificationListener.getRecentJson());
        call.resolve(ret);
    }

    @PluginMethod
    public void clearNotifications(PluginCall call) {
        NovaNotificationListener.clearAll();
        call.resolve();
    }

    @PluginMethod
    public void setAlarm(PluginCall call) {
        int hour = call.getInt("hour", 8);
        int minute = call.getInt("minute", 0);
        String message = call.getString("message", "آلارم NOVA");

        Intent intent = new Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, Math.max(0, Math.min(23, hour)))
            .putExtra(AlarmClock.EXTRA_MINUTES, Math.max(0, Math.min(59, minute)))
            .putExtra(AlarmClock.EXTRA_MESSAGE, message)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(intent);
        call.resolve();
    }

    @PluginMethod
    public void setTimer(PluginCall call) {
        int seconds = call.getInt("seconds", 60);
        String message = call.getString("message", "تایمر NOVA");

        Intent intent = new Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, Math.max(1, seconds))
            .putExtra(AlarmClock.EXTRA_MESSAGE, message)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(intent);
        call.resolve();
    }

    @PluginMethod
    public void toggleFlashlight(PluginCall call) {
        try {
            CameraManager camManager = (CameraManager) getContext().getSystemService(Context.CAMERA_SERVICE);
            if (camManager == null) {
                call.reject("سرویس دوربین در دسترس نیست");
                return;
            }
            String targetCameraId = null;
            for (String id : camManager.getCameraIdList()) {
                Boolean hasFlash = camManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(hasFlash)) {
                    targetCameraId = id;
                    break;
                }
            }
            if (targetCameraId == null) {
                call.reject("چراغ قوه روی این دستگاه پیدا نشد");
                return;
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                call.reject("تغییر وضعیت چراغ قوه نیازمند اندروید ۶ یا بالاتر است");
                return;
            }
            Boolean explicitState = call.getBoolean("enabled");
            boolean nextState = explicitState != null ? explicitState : !torchEnabled;
            camManager.setTorchMode(targetCameraId, nextState);
            torchEnabled = nextState;

            JSObject ret = new JSObject();
            ret.put("enabled", torchEnabled);
            call.resolve(ret);
        } catch (Exception e) {
            call.reject("امکان تغییر وضعیت چراغ قوه وجود ندارد");
        }
    }

    @PluginMethod
    public void openSystemPanel(PluginCall call) {
        String panel = call.getString("panel", "settings");
        Intent intent;
        if ("tts".equals(panel)) {
            intent = new Intent("com.android.settings.TTS_SETTINGS");
        } else if ("accessibility".equals(panel)) {
            intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        } else if ("notifications".equals(panel)) {
            intent = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
        } else if ("exact_alarm".equals(panel) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            intent = new Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.fromParts("package", getContext().getPackageName(), null)
            );
        } else if ("settings".equals(panel)) {
            intent = new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getContext().getPackageName(), null)
            );
            if (intent.resolveActivity(getContext().getPackageManager()) == null) {
                intent = new Intent(Settings.ACTION_SETTINGS);
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            switch (panel) {
                case "wifi":
                    intent = new Intent(Settings.Panel.ACTION_WIFI);
                    break;
                case "internet":
                    intent = new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY);
                    break;
                case "volume":
                    intent = new Intent(Settings.Panel.ACTION_VOLUME);
                    break;
                case "bluetooth":
                    intent = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
                    break;
                default:
                    intent = new Intent(Settings.ACTION_SETTINGS);
                    break;
            }
        } else {
            switch (panel) {
                case "wifi":
                case "internet":
                    intent = new Intent(Settings.ACTION_WIFI_SETTINGS);
                    break;
                case "bluetooth":
                    intent = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
                    break;
                case "volume":
                    intent = new Intent(Settings.ACTION_SOUND_SETTINGS);
                    break;
                default:
                    intent = new Intent(Settings.ACTION_SETTINGS);
                    break;
            }
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(intent);
        call.resolve();
    }

    // ==================== 7. Assist Overlay Control ====================

    @PluginMethod
    public void closeAssistOverlay(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            if (getActivity() instanceof AssistActivity) {
                getActivity().moveTaskToBack(true);
                getActivity().overridePendingTransition(0, android.R.anim.fade_out);
            }
            call.resolve();
        });
    }

    @PluginMethod
    public void isAssistMode(PluginCall call) {
        JSObject ret = new JSObject();
        ret.put("isAssist", getActivity() instanceof AssistActivity);
        call.resolve(ret);
    }

    // ==================== Helpers: Contacts, Phonetics & Fuzzy Matching ====================

    private static class ContactMatch {
        final String name;
        final String number;
        final double score;
        ContactMatch(String name, String number, double score) {
            this.name = name;
            this.number = number;
            this.score = score;
        }
    }

    private List<ContactMatch> findTopContactCandidates(String query, int limit) {
        String normQuery = normalizeText(query);
        List<ContactMatch> list = new ArrayList<>();
        if (normQuery.isEmpty()) return list;

        Cursor cursor = getContext().getContentResolver().query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            new String[]{
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            },
            null,
            null,
            null
        );
        if (cursor == null) return list;

        try {
            int nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME);
            int numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
            while (cursor.moveToNext()) {
                String name = nameIdx >= 0 ? cursor.getString(nameIdx) : null;
                String number = numIdx >= 0 ? cursor.getString(numIdx) : null;
                if (name == null || number == null || number.trim().isEmpty()) continue;

                double score = scoreBilingualMatch(normQuery, normalizeText(name));
                if (score >= 0.35) {
                    list.add(new ContactMatch(name, number.trim(), score));
                }
            }
        } finally {
            cursor.close();
        }

        java.util.Collections.sort(list, (a, b) -> Double.compare(b.score, a.score));
        if (list.size() > limit) {
            return list.subList(0, limit);
        }
        return list;
    }

    private ContactMatch findBestContact(String query) {
        List<ContactMatch> top = findTopContactCandidates(query, 1);
        if (top.isEmpty()) return null;
        ContactMatch best = top.get(0);
        // Strict threshold prevents false positive matches like unrelated contacts
        return best.score >= 0.62 ? best : null;
    }

    @PluginMethod
    public void discoverDeviceCapabilities(PluginCall call) {
        boolean force = call.getBoolean("forceRefresh", false);
        call.resolve(CapabilityDiscovery.discover(getContext(), force));
    }

    @PluginMethod
    public void findContactAppActions(PluginCall call) {
        String name = call.getString("name", "");
        String number = call.getString("number", "");
        call.resolve(CapabilityDiscovery.findContactAppActions(getContext(), name, number));
    }

    @PluginMethod
    public void runUiMacro(PluginCall call) {
        String macroName = call.getString("macroName", "");
        String query = call.getString("query", "");
        NovaUiMacroEngine.MacroLaunchResult res = NovaUiMacroEngine.launchMacro(getContext(), macroName, query);
        JSObject ret = new JSObject();
        ret.put("ok", res.ok);
        ret.put("needsAccessibility", res.needsAccessibility);
        ret.put("message", res.message);
        call.resolve(ret);
    }

    @PluginMethod
    public void addCalendarEvent(PluginCall call) {
        String title = call.getString("title", "");
        long startMs = call.getDouble("startMs", (double) System.currentTimeMillis()).longValue();
        if (title == null || title.trim().isEmpty()) {
            call.reject("عنوان رویداد خالی است.");
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_INSERT)
                .setData(CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, title.trim())
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMs + 3600_000L)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);
            JSObject ret = new JSObject();
            ret.put("launched", true);
            call.resolve(ret);
        } catch (Exception e) {
            call.reject("خطا در باز کردن تقویم اندروید: " + e.getMessage());
        }
    }

    private String transliteratePersianToLatin(String input) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case 'ا': case 'آ': case 'أ': case 'إ': sb.append('a'); break;
                case 'ب': sb.append('b'); break;
                case 'پ': sb.append('p'); break;
                case 'ت': case 'ط': sb.append('t'); break;
                case 'ث': case 'س': case 'ص': sb.append('s'); break;
                case 'ج': sb.append('j'); break;
                case 'چ': sb.append("ch"); break;
                case 'ح': case 'ه': sb.append('h'); break;
                case 'خ': sb.append("kh"); break;
                case 'د': sb.append('d'); break;
                case 'ذ': case 'ز': case 'ض': case 'ظ': sb.append('z'); break;
                case 'ر': sb.append('r'); break;
                case 'ژ': sb.append("zh"); break;
                case 'ش': sb.append("sh"); break;
                case 'غ': case 'ق': sb.append("gh"); break;
                case 'ف': sb.append('f'); break;
                case 'ک': sb.append('k'); break;
                case 'گ': sb.append('g'); break;
                case 'ل': sb.append('l'); break;
                case 'م': sb.append('m'); break;
                case 'ن': sb.append('n'); break;
                case 'و': sb.append('o'); break;
                case 'ی': sb.append('i'); break;
                case 'ع': break;
                default:
                    if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == ' ') {
                        sb.append(c);
                    }
                    break;
            }
        }
        return sb.toString().replaceAll("\\s+", " ").trim();
    }

    private String normalizeText(String input) {
        if (input == null) return "";
        String s = input
            .replaceAll("[\u064B-\u065F\u0670]", "")
            .replace('ي', 'ی')
            .replace('ك', 'ک')
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ة', 'ه')
            .replace('\u200c', ' ');

        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '۰' && c <= '۹') {
                sb.append((char) ('0' + (c - '۰')));
            } else if (c >= '٠' && c <= '٩') {
                sb.append((char) ('0' + (c - '٠')));
            } else {
                sb.append(c);
            }
        }
        return sb.toString().replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    private double scoreBilingualMatch(String query, String target) {
        if (query.isEmpty() || target.isEmpty()) return 0;
        if (query.equals(target)) return 1.0;
        if (target.contains(query) || query.contains(target)) return 0.9;

        // جبران افتادن مصوت/حرف اول در Vosk (مثلاً «سی» -> «اسی» / «آسی»)
        String qNoLead = stripLeadingVowel(query);
        String tNoLead = stripLeadingVowel(target);
        if (!qNoLead.isEmpty() && qNoLead.equals(tNoLead)) return 0.88;

        double dice = diceSimilarity(query, target);
        double lev = levenshteinSimilarity(query.replace(" ", ""), target.replace(" ", ""));
        double levNoLead = levenshteinSimilarity(qNoLead.replace(" ", ""), tNoLead.replace(" ", ""));

        // برای نام‌های کوتاه (۲ تا ۴ حرفی) فاصله لوناشتاین <= ۱ امتیاز بالا می‌گیرد
        int rawDist = levenshteinDistance(query.replace(" ", ""), target.replace(" ", ""));
        double shortBonus = (query.length() >= 2 && query.length() <= 4 && rawDist <= 1) ? 0.82 : 0;

        String[] tokens = query.split(" ");
        int tokenHits = 0;
        for (String t : tokens) {
            if (t.length() > 1 && target.contains(t)) tokenHits++;
        }
        double tokenScore = tokens.length > 0 ? (double) tokenHits / tokens.length : 0;
        return Math.max(Math.max(Math.max(dice, lev), Math.max(levNoLead * 0.92, shortBonus)), tokenScore * 0.85);
    }

    private String stripLeadingVowel(String s) {
        if (s == null || s.isEmpty()) return "";
        char c = s.charAt(0);
        if (c == 'ا' || c == 'آ' || c == 'ع' || c == 'a' || c == 'e' || c == 'o') {
            return s.substring(1).trim();
        }
        return s;
    }

    private int levenshteinDistance(String a, String b) {
        int n = a.length();
        int m = b.length();
        if (n == 0) return m;
        if (m == 0) return n;
        int[] prev = new int[m + 1];
        int[] curr = new int[m + 1];
        for (int j = 0; j <= m; j++) prev[j] = j;
        for (int i = 1; i <= n; i++) {
            curr[0] = i;
            for (int j = 1; j <= m; j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev;
            prev = curr;
            curr = tmp;
        }
        return prev[m];
    }

    private double levenshteinSimilarity(String a, String b) {
        int n = a.length();
        int m = b.length();
        if (n == 0 || m == 0) return 0;
        int dist = levenshteinDistance(a, b);
        return 1.0 - ((double) dist / Math.max(n, m));
    }

    private double diceSimilarity(String a, String b) {
        String s1 = a.replace(" ", "");
        String s2 = b.replace(" ", "");
        if (s1.length() < 2 || s2.length() < 2) {
            return s1.equals(s2) ? 1.0 : 0.0;
        }
        Set<String> bg1 = new HashSet<>();
        Set<String> bg2 = new HashSet<>();
        for (int i = 0; i < s1.length() - 1; i++) bg1.add(s1.substring(i, i + 2));
        for (int i = 0; i < s2.length() - 1; i++) bg2.add(s2.substring(i, i + 2));
        int overlap = 0;
        for (String g : bg1) {
            if (bg2.contains(g)) overlap++;
        }
        return (2.0 * overlap) / (bg1.size() + bg2.size());
    }

    // ==================== 10. Real Android SMS & Dual-SIM Bridge ====================

    @PluginMethod
    public void getSmsPermissionState(PluginCall call) {
        call.resolve(SmsRepository.getSmsPermissionState(getContext()));
    }

    @PluginMethod
    public void requestSmsPermissions(PluginCall call) {
        requestPermissionForAlias("sms", call, "onSmsPermissionResult");
    }

    @com.getcapacitor.annotation.PermissionCallback
    private void onSmsPermissionResult(PluginCall call) {
        call.resolve(SmsRepository.getSmsPermissionState(getContext()));
    }

    @PluginMethod
    public void getActiveSims(PluginCall call) {
        JSObject ret = new JSObject();
        ret.put("sims", SmsRepository.getActiveSims(getContext()));
        call.resolve(ret);
    }

    @PluginMethod
    public void getSmsThreads(PluginCall call) {
        int limit = call.getInt("limit", 40);
        int offset = call.getInt("offset", 0);
        JSObject ret = new JSObject();
        ret.put("threads", SmsRepository.getSmsThreads(getContext(), limit, offset));
        call.resolve(ret);
    }

    @PluginMethod
    public void getThreadMessages(PluginCall call) {
        String threadId = call.getString("threadId", "");
        long beforeDateMs = call.getLong("beforeDateMs", 0L);
        int limit = call.getInt("limit", 50);
        JSObject ret = new JSObject();
        ret.put("messages", SmsRepository.getThreadMessages(getContext(), threadId, beforeDateMs, limit));
        call.resolve(ret);
    }

    @PluginMethod
    public void sendSmsWithSim(PluginCall call) {
        int subscriptionId = call.getInt("subscriptionId", -1);
        String destination = call.getString("destination", "");
        String body = call.getString("body", "");
        try {
            call.resolve(SmsRepository.sendSmsWithSim(getContext(), subscriptionId, destination, body));
        } catch (IllegalArgumentException badInput) {
            call.reject(badInput.getMessage());
        }
    }

    // ==================== 8. Secure Vault & Storage Management ====================

    @PluginMethod
    public void saveSecureSecret(PluginCall call) {
        String key = call.getString("key", "");
        String value = call.getString("value", "");
        if (key == null || key.trim().isEmpty()) {
            call.reject("کلید نامعتبر است.");
            return;
        }
        try {
            if (value == null || value.isEmpty()) {
                getContext().getApplicationContext()
                    .getSharedPreferences("nova_keystore_vault_v1", Context.MODE_PRIVATE)
                    .edit()
                    .remove(key)
                    .apply();
            } else {
                com.nova.lifeos.security.NovaKeystoreVault.putSecret(getContext(), key, value);
            }
            JSObject ret = new JSObject();
            ret.put("ok", true);
            call.resolve(ret);
        } catch (Exception e) {
            call.reject("خطا در ذخیره امن کلید: " + e.getMessage());
        }
    }

    @PluginMethod
    public void getSecureSecret(PluginCall call) {
        String key = call.getString("key", "");
        String val = (key != null && !key.isEmpty())
            ? com.nova.lifeos.security.NovaKeystoreVault.getSecret(getContext(), key)
            : null;
        JSObject ret = new JSObject();
        ret.put("value", val != null ? val : "");
        call.resolve(ret);
    }

    @PluginMethod
    public void getStorageBreakdown(PluginCall call) {
        Context ctx = getContext();
        java.io.File modelsRoot = new java.io.File(ctx.getNoBackupFilesDir(), "nova-models");
        long sttBytes = dirSize(new java.io.File(modelsRoot, "stt"));
        long ttsBytes = dirSize(new java.io.File(modelsRoot, "tts"));
        long cacheBytes = dirSize(ctx.getCacheDir()) + dirSize(ctx.getCodeCacheDir());
        long filesBytes = dirSize(ctx.getFilesDir());
        JSObject ret = new JSObject();
        ret.put("sttBytes", sttBytes);
        ret.put("ttsBytes", ttsBytes);
        ret.put("cacheBytes", cacheBytes);
        ret.put("filesBytes", filesBytes);
        ret.put("totalBytes", sttBytes + ttsBytes + cacheBytes + filesBytes);
        call.resolve(ret);
    }

    @PluginMethod
    public void clearSafeCache(PluginCall call) {
        Context ctx = getContext();
        long before = dirSize(ctx.getCacheDir()) + dirSize(ctx.getCodeCacheDir());
        deleteChildren(ctx.getCacheDir());
        deleteChildren(ctx.getCodeCacheDir());
        java.io.File oldVad = new java.io.File(new java.io.File(new java.io.File(ctx.getNoBackupFilesDir(), "nova-models"), "stt/" + VoskModelManager.MODEL_SHENAVA), "silero_vad.onnx");
        if (oldVad.exists()) oldVad.delete();
        cleanModelTempFiles(new java.io.File(ctx.getNoBackupFilesDir(), "nova-models"));
        long after = dirSize(ctx.getCacheDir()) + dirSize(ctx.getCodeCacheDir());
        JSObject ret = new JSObject();
        ret.put("ok", true);
        ret.put("freedBytes", Math.max(0L, before - after));
        call.resolve(ret);
    }

    private static long dirSize(java.io.File f) {
        if (f == null || !f.exists()) return 0L;
        if (f.isFile()) return f.length();
        long total = 0L;
        java.io.File[] children = f.listFiles();
        if (children != null) {
            for (java.io.File c : children) total += dirSize(c);
        }
        return total;
    }

    private static void deleteChildren(java.io.File dir) {
        if (dir == null || !dir.isDirectory()) return;
        java.io.File[] children = dir.listFiles();
        if (children == null) return;
        for (java.io.File c : children) {
            if (c.isDirectory()) deleteChildren(c);
            c.delete();
        }
    }

    private static void cleanModelTempFiles(java.io.File dir) {
        if (dir == null || !dir.isDirectory()) return;
        java.io.File[] children = dir.listFiles();
        if (children == null) return;
        for (java.io.File c : children) {
            String name = c.getName();
            if (name.endsWith(".zip") || name.endsWith(".tar.bz2") || name.endsWith("_extract")) {
                if (c.isDirectory()) deleteChildren(c);
                c.delete();
            } else if (c.isDirectory()) {
                cleanModelTempFiles(c);
            }
        }
    }
}

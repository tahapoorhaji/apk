package com.nova.lifeos;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;

import androidx.core.content.ContextCompat;

import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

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
        @Permission(strings = { Manifest.permission.READ_CONTACTS }, alias = "contacts"),
        @Permission(strings = { Manifest.permission.CALL_PHONE }, alias = "phone")
    }
)
public class NovaNativePlugin extends Plugin {

    private SpeechRecognizer speechRecognizer;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private String pendingTtsText = null;
    private boolean torchEnabled = false;

    private static final Map<String, String[]> APP_ALIASES = new HashMap<>();

    static {
        APP_ALIASES.put("تلگرام", new String[]{"telegram", "org.telegram.messenger", "تلگرام"});
        APP_ALIASES.put("واتساپ", new String[]{"whatsapp", "com.whatsapp", "واتساپ"});
        APP_ALIASES.put("اینستاگرام", new String[]{"instagram", "com.instagram.android", "اینستاگرام"});
        APP_ALIASES.put("اینستا", new String[]{"instagram", "com.instagram.android"});
        APP_ALIASES.put("یوتیوب", new String[]{"youtube", "com.google.android.youtube", "یوتیوب"});
        APP_ALIASES.put("اسپاتیفای", new String[]{"spotify", "com.spotify.music"});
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
        APP_ALIASES.put("ایتا", new String[]{"eitaa", "ایتا"});
        APP_ALIASES.put("روبیکا", new String[]{"rubika", "روبیکا"});
        APP_ALIASES.put("شاد", new String[]{"shad", "شاد"});
        APP_ALIASES.put("ماشین حساب", new String[]{"calculator", "ماشین حساب"});
        APP_ALIASES.put("فایل", new String[]{"files", "file manager", "فایل"});
    }

    @Override
    public void load() {
        super.load();
        initTts();
    }

    @Override
    protected void handleOnDestroy() {
        if (speechRecognizer != null) {
            speechRecognizer.destroy();
            speechRecognizer = null;
        }
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
        super.handleOnDestroy();
    }

    private void initTts() {
        if (tts != null) return;
        tts = new TextToSpeech(getContext(), status -> {
            if (status == TextToSpeech.SUCCESS) {
                int res = tts.setLanguage(new Locale("fa", "IR"));
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(Locale.getDefault());
                }
                tts.setSpeechRate(1.04f);
                ttsReady = true;
                if (pendingTtsText != null) {
                    String txt = pendingTtsText;
                    pendingTtsText = null;
                    tts.speak(txt, TextToSpeech.QUEUE_FLUSH, null, "nova_tts_" + System.currentTimeMillis());
                }
            }
        });
    }

    // ==================== 1. Native Speech Recognition (fa-IR) ====================

    @PluginMethod
    public void startListening(PluginCall call) {
        if (getPermissionState("microphone") != PermissionState.GRANTED) {
            requestPermissionForAlias("microphone", call, "micPermsCallback");
            return;
        }
        startSpeechRecognizer(call);
    }

    @PermissionCallback
    private void micPermsCallback(PluginCall call) {
        if (getPermissionState("microphone") == PermissionState.GRANTED) {
            startSpeechRecognizer(call);
        } else {
            call.reject("دسترسی میکروفون داده نشد.");
        }
    }

    private void startSpeechRecognizer(PluginCall call) {
        final boolean preferOffline = call.getBoolean("preferOffline", false);
        getActivity().runOnUiThread(() -> {
            if (!SpeechRecognizer.isRecognitionAvailable(getContext())) {
                call.reject("سرویس تشخیص گفتار روی این دستگاه فعال نیست.");
                return;
            }

            if (speechRecognizer != null) {
                speechRecognizer.destroy();
                speechRecognizer = null;
            }

            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(getContext());
            speechRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                    emitSpeechState("ready");
                }

                @Override
                public void onBeginningOfSpeech() {
                    emitSpeechState("listening");
                }

                @Override
                public void onRmsChanged(float rmsdB) {}

                @Override
                public void onBufferReceived(byte[] buffer) {}

                @Override
                public void onEndOfSpeech() {
                    emitSpeechState("processing");
                }

                @Override
                public void onError(int error) {
                    JSObject data = new JSObject();
                    data.put("code", error);
                    data.put("message", mapSpeechError(error));
                    notifyListeners("speechError", data);
                    emitSpeechState("ended");
                }

                @Override
                public void onResults(Bundle results) {
                    ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty()) {
                        JSObject data = new JSObject();
                        data.put("text", matches.get(0));
                        notifyListeners("speechResult", data);
                    }
                    emitSpeechState("ended");
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                    ArrayList<String> partial = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (partial != null && !partial.isEmpty()) {
                        JSObject data = new JSObject();
                        data.put("text", partial.get(0));
                        notifyListeners("speechPartial", data);
                    }
                }

                @Override
                public void onEvent(int eventType, Bundle params) {}
            });

            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR");
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "fa-IR");
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
            if (preferOffline) {
                intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
            }

            speechRecognizer.startListening(intent);
            call.resolve();
        });
    }

    @PluginMethod
    public void stopListening(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            if (speechRecognizer != null) {
                speechRecognizer.stopListening();
            }
            emitSpeechState("ended");
            call.resolve();
        });
    }

    private void emitSpeechState(String state) {
        JSObject data = new JSObject();
        data.put("state", state);
        notifyListeners("speechState", data);
    }

    private String mapSpeechError(int code) {
        switch (code) {
            case SpeechRecognizer.ERROR_AUDIO:
                return "خطا در دریافت صدا از میکروفون";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "دسترسی میکروفون داده نشده";
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return "برای تشخیص گفتار نیاز به اینترنت یا بسته زبان آفلاین است";
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return "صدایی شنیده نشد، دوباره امتحان کن";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                return "موتور تشخیص صدا مشغول است";
            default:
                return "خطا در تشخیص گفتار";
        }
    }

    // ==================== 2. Native Text-to-Speech ====================

    @PluginMethod
    public void speak(PluginCall call) {
        String text = call.getString("text", "");
        if (text == null || text.trim().isEmpty()) {
            call.resolve();
            return;
        }
        if (tts == null) initTts();
        if (ttsReady) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nova_tts_" + System.currentTimeMillis());
        } else {
            pendingTtsText = text;
        }
        call.resolve();
    }

    @PluginMethod
    public void stopSpeaking(PluginCall call) {
        if (tts != null) {
            tts.stop();
        }
        call.resolve();
    }

    // ==================== 3. Contacts Lookup & Direct Call ====================

    @PluginMethod
    public void callContact(PluginCall call) {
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
            call.resolve(ret);
            return;
        }

        boolean hasCallPerm = ContextCompat.checkSelfPermission(getContext(), Manifest.permission.CALL_PHONE)
            == PackageManager.PERMISSION_GRANTED;

        if (!hasCallPerm && getPermissionState("phone") != PermissionState.GRANTED) {
            // Request CALL_PHONE; if denied, callback falls back to ACTION_DIAL
            call.getData().put("_resolvedNumber", match.number);
            call.getData().put("_resolvedName", match.name);
            requestPermissionForAlias("phone", call, "phoneCallCallback");
            return;
        }

        launchPhoneIntent(call, match.name, match.number, hasCallPerm);
    }

    @PermissionCallback
    private void phoneCallCallback(PluginCall call) {
        String number = call.getString("_resolvedNumber", "");
        String name = call.getString("_resolvedName", "");
        boolean hasCallPerm = getPermissionState("phone") == PermissionState.GRANTED;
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

    // ==================== 4. Contacts Lookup & Direct SMS ====================

    @PluginMethod
    public void sendSms(PluginCall call) {
        String recipient = call.getString("recipient", "");
        if (!recipient.isEmpty() && !recipient.matches("^[+0-9\\s-]+$")
            && getPermissionState("contacts") != PermissionState.GRANTED) {
            requestPermissionForAlias("contacts", call, "contactsForSmsCallback");
            return;
        }
        executeSendSms(call);
    }

    @PermissionCallback
    private void contactsForSmsCallback(PluginCall call) {
        executeSendSms(call);
    }

    private void executeSendSms(PluginCall call) {
        String recipient = call.getString("recipient", "");
        String body = call.getString("body", "");
        String targetNumber = "";
        String targetName = recipient;

        if (recipient != null && !recipient.trim().isEmpty()) {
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

        Intent intent = new Intent(Intent.ACTION_SENDTO);
        intent.setData(Uri.parse("smsto:" + Uri.encode(targetNumber)));
        if (body != null && !body.isEmpty()) {
            intent.putExtra("sms_body", body);
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(intent);

        JSObject ret = new JSObject();
        ret.put("launched", true);
        ret.put("matched", !targetNumber.isEmpty());
        ret.put("name", targetName);
        ret.put("number", targetNumber);
        call.resolve(ret);
    }

    // ==================== 5. Universal Installed App Launcher ====================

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
                double score = scoreMatch(term, normLabel);
                if (pkg.contains(term) && term.length() >= 3) {
                    score = Math.max(score, 0.88);
                }
                if (score > bestScore) {
                    bestScore = score;
                    bestApp = info;
                    bestLabel = rawLabel;
                }
            }
        }

        if (bestApp != null && bestScore >= 0.45 && bestApp.activityInfo != null) {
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
    public void setAlarm(PluginCall call) {
        int hour = call.getInt("hour", 8);
        int minute = call.getInt("minute", 0);
        String message = call.getString("message", "آلارم NOVA");

        Intent intent = new Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, Math.max(0, Math.min(23, hour)))
            .putExtra(AlarmClock.EXTRA_MINUTES, Math.max(0, Math.min(59, minute)))
            .putExtra(AlarmClock.EXTRA_MESSAGE, message)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false);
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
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
                getActivity().finish();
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

    // ==================== Helpers: Contacts & Persian Fuzzy Matching ====================

    private static class ContactMatch {
        final String name;
        final String number;
        ContactMatch(String name, String number) {
            this.name = name;
            this.number = number;
        }
    }

    private ContactMatch findBestContact(String query) {
        String normQuery = normalizeText(query);
        if (normQuery.isEmpty()) return null;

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
        if (cursor == null) return null;

        ContactMatch best = null;
        double bestScore = 0;

        try {
            int nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME);
            int numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
            while (cursor.moveToNext()) {
                String name = nameIdx >= 0 ? cursor.getString(nameIdx) : null;
                String number = numIdx >= 0 ? cursor.getString(numIdx) : null;
                if (name == null || number == null || number.trim().isEmpty()) continue;

                double score = scoreMatch(normQuery, normalizeText(name));
                if (score > bestScore) {
                    bestScore = score;
                    best = new ContactMatch(name, number.trim());
                }
            }
        } finally {
            cursor.close();
        }

        return bestScore >= 0.38 ? best : null;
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

    private double scoreMatch(String query, String target) {
        if (query.isEmpty() || target.isEmpty()) return 0;
        if (query.equals(target)) return 1.0;
        if (target.contains(query) || query.contains(target)) return 0.9;

        double dice = diceSimilarity(query, target);
        String[] tokens = query.split(" ");
        int tokenHits = 0;
        for (String t : tokens) {
            if (t.length() > 1 && target.contains(t)) tokenHits++;
        }
        double tokenScore = tokens.length > 0 ? (double) tokenHits / tokens.length : 0;
        return Math.max(dice, tokenScore * 0.85);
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
}

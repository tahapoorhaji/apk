package com.nova.lifeos.voice;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.RecognitionListener;
import org.vosk.android.SpeechService;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class VoskSpeechProvider implements SpeechRecognitionProvider {

    private final Context context;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    // کش کردن مدل در حافظه برای شروع زیر ۳۰۰ میلی‌ثانیه
    private static volatile Model cachedModel;
    private static final Object MODEL_LOCK = new Object();

    private SpeechService speechService;
    private volatile boolean active = false;

    public VoskSpeechProvider(Context context) {
        this.context = context.getApplicationContext();
    }

    @Override
    public String getProviderName() {
        return "vosk-offline";
    }

    public void warmUpModel() {
        if (cachedModel != null || !VoskModelManager.isModelInstalled(context)) return;
        executor.execute(() -> {
            synchronized (MODEL_LOCK) {
                if (cachedModel == null && VoskModelManager.isModelInstalled(context)) {
                    try {
                        cachedModel = new Model(VoskModelManager.getVoskModelDir(context).getAbsolutePath());
                    } catch (Exception ignored) {}
                }
            }
        });
    }

    public static synchronized void clearCachedModel() {
        synchronized (MODEL_LOCK) {
            if (cachedModel != null) {
                try {
                    cachedModel.close();
                } catch (Exception ignored) {}
                cachedModel = null;
            }
        }
    }

    @Override
    public void start(boolean preferOffline, Listener listener) {
        stopInternal();
        active = true;
        listener.onState("ready");

        File modelDir = VoskModelManager.getVoskModelDir(context);
        if (!VoskModelManager.isModelInstalled(context)) {
            listener.onError(-1, "مدل آفلاین فارسی نصب نشده است.");
            listener.onState("ended");
            return;
        }

        executor.execute(() -> {
            try {
                synchronized (MODEL_LOCK) {
                    if (cachedModel == null) {
                        cachedModel = new Model(modelDir.getAbsolutePath());
                    }
                }
                if (!active || cachedModel == null) return;

                Recognizer recognizer = new Recognizer(cachedModel, 16000.0f);
                speechService = new SpeechService(recognizer, 16000.0f);
                speechService.startListening(new RecognitionListener() {
                    @Override
                    public void onPartialResult(String hypothesis) {
                        String txt = extractField(hypothesis, "partial");
                        if (!txt.isEmpty()) {
                            mainHandler.post(() -> listener.onPartial(txt));
                        }
                    }

                    @Override
                    public void onResult(String hypothesis) {
                        String txt = extractField(hypothesis, "text");
                        if (!txt.isEmpty()) {
                            stopInternal();
                            mainHandler.post(() -> {
                                listener.onResult(txt);
                                listener.onState("ended");
                            });
                        }
                    }

                    @Override
                    public void onFinalResult(String hypothesis) {
                        String txt = extractField(hypothesis, "text");
                        stopInternal();
                        mainHandler.post(() -> {
                            if (!txt.isEmpty()) {
                                listener.onResult(txt);
                            } else {
                                listener.onError(-2, "صدایی شنیده نشد، دوباره امتحان کن");
                            }
                            listener.onState("ended");
                        });
                    }

                    @Override
                    public void onError(Exception exception) {
                        stopInternal();
                        mainHandler.post(() -> {
                            listener.onError(-3, "خطا در تشخیص گفتار آفلاین");
                            listener.onState("ended");
                        });
                    }

                    @Override
                    public void onTimeout() {
                        stopInternal();
                        mainHandler.post(() -> {
                            listener.onError(-4, "صدایی شنیده نشد، دوباره امتحان کن");
                            listener.onState("ended");
                        });
                    }
                });

                mainHandler.post(() -> listener.onState("listening"));
            } catch (Exception e) {
                stopInternal();
                mainHandler.post(() -> {
                    listener.onError(-5, "خطا در بارگذاری مدل آفلاین فارسی");
                    listener.onState("ended");
                });
            }
        });
    }

    @Override
    public void stop() {
        stopInternal();
    }

    private void stopInternal() {
        active = false;
        if (speechService != null) {
            try {
                speechService.stop();
                speechService.shutdown();
            } catch (Exception ignored) {}
            speechService = null;
        }
    }

    @Override
    public void destroy() {
        stopInternal();
        executor.shutdownNow();
    }

    private String extractField(String json, String field) {
        if (json == null || json.isEmpty()) return "";
        try {
            JSONObject obj = new JSONObject(json);
            return obj.optString(field, "").trim();
        } catch (Exception e) {
            return "";
        }
    }
}

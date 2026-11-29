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

    private static final long AUTO_FINALIZE_SILENCE_MS = 1500L;
    private static final long NO_SPEECH_TIMEOUT_MS = 6500L;

    private final Context context;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private static volatile Model cachedModel;
    private static final Object MODEL_LOCK = new Object();

    private SpeechService speechService;
    private Recognizer activeRecognizer;
    private volatile boolean active = false;
    private volatile boolean hasDetectedSpeech = false;
    private volatile long sessionStartMs = 0L;
    private volatile long lastPartialChangeMs = 0L;
    private volatile String lastPartialText = "";
    private Listener activeListener;

    private final Runnable endpointWatchdog = new Runnable() {
        @Override
        public void run() {
            if (!active) return;
            long now = System.currentTimeMillis();
            if (hasDetectedSpeech) {
                if (now - lastPartialChangeMs >= AUTO_FINALIZE_SILENCE_MS) {
                    finalizeNow();
                    return;
                }
            } else {
                if (now - sessionStartMs >= NO_SPEECH_TIMEOUT_MS) {
                    Listener l = activeListener;
                    stopInternal();
                    if (l != null) {
                        l.onError(-4, "صدایی شنیده نشد، دوباره امتحان کن");
                        l.onState("ended");
                    }
                    return;
                }
            }
            mainHandler.postDelayed(this, 220L);
        }
    };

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

    public static void clearCachedModel() {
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
        hasDetectedSpeech = false;
        lastPartialText = "";
        sessionStartMs = System.currentTimeMillis();
        lastPartialChangeMs = sessionStartMs;
        activeListener = listener;
        listener.onState("ready");

        File modelDir = VoskModelManager.getVoskModelDir(context);
        if (!VoskModelManager.isModelInstalled(context)) {
            active = false;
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

                activeRecognizer = new Recognizer(cachedModel, 16000.0f);
                speechService = new SpeechService(activeRecognizer, 16000.0f);
                speechService.startListening(new RecognitionListener() {
                    @Override
                    public void onPartialResult(String hypothesis) {
                        if (!active) return;
                        String txt = extractField(hypothesis, "partial");
                        if (!txt.isEmpty()) {
                            hasDetectedSpeech = true;
                            if (!txt.equals(lastPartialText)) {
                                lastPartialText = txt;
                                lastPartialChangeMs = System.currentTimeMillis();
                            }
                            mainHandler.post(() -> {
                                if (active && activeListener != null) activeListener.onPartial(txt);
                            });
                        }
                    }

                    @Override
                    public void onResult(String hypothesis) {
                        if (!active) return;
                        String txt = extractField(hypothesis, "text");
                        if (!txt.isEmpty()) {
                            Listener l = activeListener;
                            stopInternal();
                            mainHandler.post(() -> {
                                if (l != null) {
                                    l.onResult(txt);
                                    l.onState("ended");
                                }
                            });
                        }
                    }

                    @Override
                    public void onFinalResult(String hypothesis) {
                        if (!active) return;
                        String txt = extractField(hypothesis, "text");
                        if (txt.isEmpty()) txt = lastPartialText;
                        final String resolved = txt;
                        Listener l = activeListener;
                        stopInternal();
                        mainHandler.post(() -> {
                            if (l != null) {
                                if (!resolved.isEmpty()) {
                                    l.onResult(resolved);
                                } else {
                                    l.onError(-2, "صدایی شنیده نشد، دوباره امتحان کن");
                                }
                                l.onState("ended");
                            }
                        });
                    }

                    @Override
                    public void onError(Exception exception) {
                        if (!active) return;
                        Listener l = activeListener;
                        stopInternal();
                        mainHandler.post(() -> {
                            if (l != null) {
                                l.onError(-3, "خطا در تشخیص گفتار آفلاین");
                                l.onState("ended");
                            }
                        });
                    }

                    @Override
                    public void onTimeout() {
                        if (!active) return;
                        finalizeNow();
                    }
                });

                mainHandler.post(() -> {
                    if (active && activeListener != null) {
                        activeListener.onState("listening");
                        mainHandler.removeCallbacks(endpointWatchdog);
                        mainHandler.postDelayed(endpointWatchdog, 250L);
                    }
                });
            } catch (Exception e) {
                Listener l = activeListener;
                stopInternal();
                mainHandler.post(() -> {
                    if (l != null) {
                        l.onError(-5, "خطا در بارگذاری مدل آفلاین فارسی");
                        l.onState("ended");
                    }
                });
            }
        });
    }

    private void finalizeNow() {
        if (!active) return;
        String finalTxt = "";
        try {
            if (activeRecognizer != null) {
                finalTxt = extractField(activeRecognizer.getFinalResult(), "text");
            }
        } catch (Exception ignored) {}
        if (finalTxt.isEmpty()) {
            finalTxt = lastPartialText;
        }
        final String resolved = finalTxt.trim();
        Listener l = activeListener;
        stopInternal();
        mainHandler.post(() -> {
            if (l != null) {
                if (!resolved.isEmpty()) {
                    l.onResult(resolved);
                } else {
                    l.onError(-4, "صدایی شنیده نشد، دوباره امتحان کن");
                }
                l.onState("ended");
            }
        });
    }

    @Override
    public void stop() {
        if (active && hasDetectedSpeech && !lastPartialText.isEmpty()) {
            finalizeNow();
        } else {
            Listener l = activeListener;
            stopInternal();
            if (l != null) l.onState("ended");
        }
    }

    private void stopInternal() {
        active = false;
        mainHandler.removeCallbacks(endpointWatchdog);
        if (speechService != null) {
            try {
                speechService.stop();
                speechService.shutdown();
            } catch (Exception ignored) {}
            speechService = null;
        }
        activeRecognizer = null;
        activeListener = null;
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

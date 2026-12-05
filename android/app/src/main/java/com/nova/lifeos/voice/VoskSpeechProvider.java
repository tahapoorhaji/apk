package com.nova.lifeos.voice;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class VoskSpeechProvider implements SpeechRecognitionProvider {

    private static final int SAMPLE_RATE = 16000;
    private static final long AUTO_FINALIZE_SILENCE_MS = 1500L;
    private static final long RMS_SILENCE_MS = 1300L;
    private static final long NO_SPEECH_TIMEOUT_MS = 6500L;
    private static final long MAX_UTTERANCE_MS = 20000L;

    private final Context context;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private static volatile Model cachedModel;
    private static final Object MODEL_LOCK = new Object();

    private volatile boolean active = false;
    private volatile boolean hasDetectedSpeech = false;
    private volatile long sessionStartMs = 0L;
    private volatile long lastPartialChangeMs = 0L;
    private volatile long lastRmsAboveFloorMs = 0L;
    private volatile String lastPartialText = "";
    private Recognizer activeRecognizer;
    private Listener activeListener;

    private final Runnable endpointWatchdog = new Runnable() {
        @Override
        public void run() {
            if (!active) return;
            long now = System.currentTimeMillis();
            if (now - sessionStartMs >= MAX_UTTERANCE_MS) {
                if (hasDetectedSpeech && !lastPartialText.isEmpty()) {
                    finalizeNow();
                } else {
                    Listener l = activeListener;
                    stopInternal();
                    if (l != null) {
                        l.onError(-4, "زمان ضبط به پایان رسید");
                        l.onState("ended");
                    }
                }
                return;
            }
            if (hasDetectedSpeech) {
                boolean partialStale = (now - lastPartialChangeMs >= AUTO_FINALIZE_SILENCE_MS);
                boolean rmsSilent = (now - lastRmsAboveFloorMs >= RMS_SILENCE_MS) && !lastPartialText.isEmpty();
                if (partialStale || rmsSilent) {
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
            mainHandler.postDelayed(this, 200L);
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
        lastRmsAboveFloorMs = sessionStartMs;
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
            AudioRecord record = null;
            NoiseSuppressor ns = null;
            AutomaticGainControl agc = null;
            AcousticEchoCanceler aec = null;

            try {
                synchronized (MODEL_LOCK) {
                    if (cachedModel == null) {
                        cachedModel = new Model(modelDir.getAbsolutePath());
                    }
                }
                if (!active || cachedModel == null) return;

                activeRecognizer = new Recognizer(cachedModel, (float) SAMPLE_RATE);

                int minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                );
                int bufSize = Math.max(minBuf * 2, 4096);

                record = createAudioRecord(bufSize);
                if (record == null || record.getState() != AudioRecord.STATE_INITIALIZED) {
                    throw new IllegalStateException("میکروفون آماده نشد.");
                }

                int sessionId = record.getAudioSessionId();
                if (NoiseSuppressor.isAvailable()) {
                    ns = NoiseSuppressor.create(sessionId);
                    if (ns != null) ns.setEnabled(true);
                }
                if (AutomaticGainControl.isAvailable()) {
                    agc = AutomaticGainControl.create(sessionId);
                    if (agc != null) agc.setEnabled(true);
                }
                if (AcousticEchoCanceler.isAvailable()) {
                    aec = AcousticEchoCanceler.create(sessionId);
                    if (aec != null) aec.setEnabled(true);
                }

                record.startRecording();
                mainHandler.post(() -> {
                    if (active && activeListener != null) {
                        activeListener.onState("listening");
                        mainHandler.removeCallbacks(endpointWatchdog);
                        mainHandler.postDelayed(endpointWatchdog, 220L);
                    }
                });

                short[] buffer = new short[1600]; // 100ms chunks at 16kHz
                double ambientRmsSum = 0;
                int ambientChunks = 0;
                double adaptiveThreshold = 350.0;

                while (active) {
                    int read = record.read(buffer, 0, buffer.length);
                    if (read <= 0) continue;

                    double rms = computeRms(buffer, read);
                    if (ambientChunks < 3) {
                        ambientRmsSum += rms;
                        ambientChunks++;
                        if (ambientChunks == 3) {
                            double floor = ambientRmsSum / 3.0;
                            adaptiveThreshold = Math.max(floor * 2.1, 300.0);
                        }
                    } else if (rms > adaptiveThreshold) {
                        hasDetectedSpeech = true;
                        lastRmsAboveFloorMs = System.currentTimeMillis();
                    }

                    if (activeRecognizer == null) break;
                    boolean isFinal = activeRecognizer.acceptWaveForm(buffer, read);
                    if (isFinal) {
                        String txt = extractField(activeRecognizer.getResult(), "text");
                        if (!txt.isEmpty()) {
                            Listener l = activeListener;
                            stopInternal();
                            mainHandler.post(() -> {
                                if (l != null) {
                                    l.onResult(txt);
                                    l.onState("ended");
                                }
                            });
                            break;
                        }
                    } else {
                        String partial = extractField(activeRecognizer.getPartialResult(), "partial");
                        if (!partial.isEmpty()) {
                            hasDetectedSpeech = true;
                            if (!partial.equals(lastPartialText)) {
                                lastPartialText = partial;
                                lastPartialChangeMs = System.currentTimeMillis();
                            }
                            mainHandler.post(() -> {
                                if (active && activeListener != null) activeListener.onPartial(partial);
                            });
                        }
                    }
                }
            } catch (Throwable t) {
                if (active) {
                    Listener l = activeListener;
                    stopInternal();
                    mainHandler.post(() -> {
                        if (l != null) {
                            l.onError(-5, "خطا در تشخیص گفتار آفلاین");
                            l.onState("ended");
                        }
                    });
                }
            } finally {
                if (ns != null) try { ns.release(); } catch (Exception ignored) {}
                if (agc != null) try { agc.release(); } catch (Exception ignored) {}
                if (aec != null) try { aec.release(); } catch (Exception ignored) {}
                if (record != null) {
                    try {
                        record.stop();
                        record.release();
                    } catch (Exception ignored) {}
                }
            }
        });
    }

    private AudioRecord createAudioRecord(int bufSize) {
        int[] sources = {
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC
        };
        for (int src : sources) {
            try {
                AudioRecord rec = new AudioRecord(
                    src,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                );
                if (rec.getState() == AudioRecord.STATE_INITIALIZED) {
                    return rec;
                }
                rec.release();
            } catch (SecurityException se) {
                throw se;
            } catch (Exception ignored) {}
        }
        return null;
    }

    private double computeRms(short[] buf, int len) {
        long sum = 0;
        for (int i = 0; i < len; i++) {
            long s = buf[i];
            sum += s * s;
        }
        return Math.sqrt(sum / (double) Math.max(1, len));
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
        if (activeRecognizer != null) {
            try {
                activeRecognizer.reset();
            } catch (Exception ignored) {}
            activeRecognizer = null;
        }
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

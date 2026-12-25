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
    private static final long AUTO_FINALIZE_SILENCE_MS = 1600L;
    private static final long NO_SPEECH_TIMEOUT_MS = 7000L;
    private static final long MAX_UTTERANCE_MS = 20000L;

    private final Context context;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private static volatile Model cachedModel;
    private static final Object MODEL_LOCK = new Object();
    public static volatile String lastNativeError = "";

    private volatile boolean active = false;
    private volatile boolean stopRequested = false;
    private volatile boolean cancelRequested = false;
    private volatile boolean hasDetectedSpeech = false;
    private volatile long sessionStartMs = 0L;
    private volatile long lastPartialChangeMs = 0L;
    private volatile String lastPartialText = "";
    private volatile Listener activeListener;
    private final PersianEndpointEngine endpointEngine = new PersianEndpointEngine();

    private final Runnable endpointWatchdog = new Runnable() {
        @Override
        public void run() {
            if (!active) return;
            long now = System.currentTimeMillis();
            if (now - sessionStartMs >= MAX_UTTERANCE_MS) {
                stopRequested = true;
                return;
            }
            if (hasDetectedSpeech) {
                if (endpointEngine.shouldCommit(now) || now - lastPartialChangeMs >= 3000L) {
                    stopRequested = true;
                    return;
                }
            } else {
                if (now - sessionStartMs >= NO_SPEECH_TIMEOUT_MS) {
                    cancelRequested = true;
                    stopRequested = true;
                    return;
                }
            }
            mainHandler.postDelayed(this, 120L);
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
                    } catch (Throwable t) {
                        recordError("warmUpModel", t);
                    }
                }
            }
        });
    }

    public static void clearCachedModel() {
        synchronized (MODEL_LOCK) {
            if (cachedModel != null) {
                try {
                    cachedModel.close();
                } catch (Throwable ignored) {}
                cachedModel = null;
            }
        }
    }

    private static void recordError(String where, Throwable t) {
        StringBuilder sb = new StringBuilder();
        sb.append(where).append(": ").append(t.getClass().getSimpleName()).append(": ").append(t.getMessage());
        StackTraceElement[] st = t.getStackTrace();
        for (int i = 0; i < Math.min(3, st.length); i++) {
            sb.append(" | ").append(st[i].getClassName()).append(".").append(st[i].getMethodName()).append(":").append(st[i].getLineNumber());
        }
        lastNativeError = sb.toString();
    }

    @Override
    public void start(boolean preferOffline, Listener listener) {
        // Signal any previous session to stop cleanly on the single executor thread
        stopRequested = true;
        cancelRequested = true;
        mainHandler.removeCallbacks(endpointWatchdog);

        active = true;
        stopRequested = false;
        cancelRequested = false;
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
            AudioRecord record = null;
            Recognizer recognizer = null;
            NoiseSuppressor ns = null;
            AutomaticGainControl agc = null;
            AcousticEchoCanceler aec = null;

            try {
                int minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                );
                int bufSize = Math.max(minBuf * 2, 4096);

                // Start AudioRecord IMMEDIATELY (<50ms) before recognizer/model bind so zero words are lost
                record = NativeVoiceEngine.acquireAudioRecord(bufSize);
                if (record == null || record.getState() != AudioRecord.STATE_INITIALIZED) {
                    record = createAudioRecord(bufSize);
                }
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
                sessionStartMs = System.currentTimeMillis();
                lastPartialChangeMs = sessionStartMs;
                endpointEngine.reset(sessionStartMs);

                mainHandler.post(() -> {
                    Listener l = activeListener;
                    if (active && !stopRequested && l != null) {
                        l.onState("listening");
                        mainHandler.removeCallbacks(endpointWatchdog);
                        mainHandler.postDelayed(endpointWatchdog, 120L);
                    }
                });

                // Bind Vosk model & Recognizer in parallel while PCM frames are captured cleanly
                final java.util.concurrent.atomic.AtomicReference<Recognizer> recRef = new java.util.concurrent.atomic.AtomicReference<>(null);
                final java.util.concurrent.atomic.AtomicReference<Throwable> bindErrRef = new java.util.concurrent.atomic.AtomicReference<>(null);
                final java.util.concurrent.CountDownLatch bindLatch = new java.util.concurrent.CountDownLatch(1);
                Thread binder = new Thread(() -> {
                    try {
                        synchronized (MODEL_LOCK) {
                            if (cachedModel == null) {
                                cachedModel = new Model(modelDir.getAbsolutePath());
                            }
                        }
                        if (active && !stopRequested && cachedModel != null) {
                            recRef.set(new Recognizer(cachedModel, (float) SAMPLE_RATE));
                        }
                    } catch (Throwable t) {
                        bindErrRef.set(t);
                    } finally {
                        bindLatch.countDown();
                    }
                }, "nova-vosk-bind");
                binder.start();

                java.util.ArrayList<short[]> preBindRing = new java.util.ArrayList<>(24);

                short[] buffer = new short[1600]; // 100ms chunks
                double ambientRmsSum = 0;
                int ambientChunks = 0;
                int postChimeSkipChunks = 3; // 300ms guard after ready chime before noise calibration
                double adaptiveThreshold = 420.0;
                int sustainedVoiceChunks = 0;
                String finalEmitted = "";
                boolean firstFrameNotified = false;
                long lastRmsEmitMs = 0L;

                while (active && !stopRequested) {
                    int read = record.read(buffer, 0, buffer.length);
                    if (read <= 0) continue;

                    long now = System.currentTimeMillis();
                    if (!firstFrameNotified) {
                        firstFrameNotified = true;
                        NativeVoiceEngine.triggerFirstFrameFeedback(context);
                        final long tsNs = System.nanoTime();
                        mainHandler.post(() -> {
                            Listener l = activeListener;
                            if (active && !stopRequested && l != null) {
                                l.onCaptureStarted(tsNs, SAMPLE_RATE);
                            }
                        });
                    }

                    double rms = computeRms(buffer, read);
                    if (now - lastRmsEmitMs >= 80L) {
                        lastRmsEmitMs = now;
                        final float normRms = (float) Math.min(1.0, rms / 2600.0);
                        mainHandler.post(() -> {
                            Listener l = activeListener;
                            if (active && !stopRequested && l != null) {
                                l.onRmsLevel(normRms);
                            }
                        });
                    }

                    if (postChimeSkipChunks > 0) {
                        postChimeSkipChunks--;
                    } else if (ambientChunks < 4) {
                        ambientRmsSum += rms;
                        ambientChunks++;
                        if (ambientChunks == 4) {
                            double floor = ambientRmsSum / 4.0;
                            adaptiveThreshold = Math.max(floor * 2.4, 380.0);
                        }
                    } else if (rms > adaptiveThreshold) {
                        sustainedVoiceChunks++;
                        if (sustainedVoiceChunks >= 3) {
                            hasDetectedSpeech = true;
                            endpointEngine.onSpeechEnergy(now);
                        }
                    } else {
                        sustainedVoiceChunks = 0;
                    }

                    if (recognizer == null) {
                        if (bindErrRef.get() != null) {
                            throw bindErrRef.get();
                        }
                        if (bindLatch.getCount() == 0) {
                            recognizer = recRef.get();
                            if (recognizer != null && !preBindRing.isEmpty()) {
                                for (short[] chunk : preBindRing) {
                                    recognizer.acceptWaveForm(chunk, chunk.length);
                                }
                                preBindRing.clear();
                            }
                        } else {
                            if (preBindRing.size() < 40) {
                                preBindRing.add(java.util.Arrays.copyOf(buffer, read));
                            }
                            continue;
                        }
                    }
                    if (recognizer == null) continue;

                    boolean isFinal = recognizer.acceptWaveForm(buffer, read);
                    if (isFinal) {
                        String txt = extractField(recognizer.getResult(), "text");
                        if (!txt.isEmpty()) {
                            finalEmitted = txt;
                            break;
                        }
                    } else {
                        String partial = extractField(recognizer.getPartialResult(), "partial");
                        if (!partial.isEmpty()) {
                            hasDetectedSpeech = true;
                            endpointEngine.onPartialText(partial, now);
                            if (!partial.equals(lastPartialText)) {
                                lastPartialText = partial;
                                lastPartialChangeMs = now;
                            }
                            final String partialCopy = partial;
                            mainHandler.post(() -> {
                                Listener l = activeListener;
                                if (active && !stopRequested && l != null) {
                                    l.onPartial(partialCopy);
                                }
                            });
                        }
                    }
                }

                // Flush final result STRICTLY on this same executor thread (zero JNI race!)
                if (finalEmitted.isEmpty() && !cancelRequested) {
                    if (recognizer == null) {
                        try {
                            bindLatch.await(1500L, java.util.concurrent.TimeUnit.MILLISECONDS);
                            recognizer = recRef.get();
                            if (recognizer != null && !preBindRing.isEmpty()) {
                                for (short[] chunk : preBindRing) {
                                    recognizer.acceptWaveForm(chunk, chunk.length);
                                }
                                preBindRing.clear();
                            }
                        } catch (Throwable ignored) {}
                    }
                    if (recognizer != null) {
                        try {
                            finalEmitted = extractField(recognizer.getFinalResult(), "text");
                        } catch (Throwable ignored) {}
                    }
                    if (finalEmitted.isEmpty()) {
                        finalEmitted = lastPartialText;
                    }
                }

                final String resolved = finalEmitted.trim();
                final boolean wasCancelled = cancelRequested;
                final Listener l = activeListener;
                active = false;
                activeListener = null;

                mainHandler.post(() -> {
                    mainHandler.removeCallbacks(endpointWatchdog);
                    if (l != null) {
                        if (!resolved.isEmpty()) {
                            l.onResult(resolved);
                        } else if (wasCancelled || !hasDetectedSpeech) {
                            l.onError(-4, "صدایی شنیده نشد، دوباره امتحان کن");
                        }
                        l.onState("ended");
                    }
                });
            } catch (Throwable t) {
                recordError("VoskSpeechProvider", t);
                final Listener l = activeListener;
                active = false;
                activeListener = null;
                mainHandler.post(() -> {
                    mainHandler.removeCallbacks(endpointWatchdog);
                    if (l != null) {
                        l.onError(-5, "خطا در تشخیص گفتار آفلاین: " + t.getMessage());
                        l.onState("ended");
                    }
                });
            } finally {
                mainHandler.removeCallbacks(endpointWatchdog);
                if (recognizer != null) {
                    try { recognizer.close(); } catch (Throwable ignored) {}
                }
                if (ns != null) try { ns.release(); } catch (Throwable ignored) {}
                if (agc != null) try { agc.release(); } catch (Throwable ignored) {}
                if (aec != null) try { aec.release(); } catch (Throwable ignored) {}
                if (record != null) {
                    try {
                        record.stop();
                    } catch (Throwable ignored) {}
                    try {
                        record.release();
                    } catch (Throwable ignored) {}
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
            } catch (Throwable ignored) {}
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

    @Override
    public void stop() {
        // Request stop; executor thread flushes getFinalResult() safely without JNI race
        cancelRequested = false;
        stopRequested = true;
    }

    @Override
    public void destroy() {
        cancelRequested = true;
        stopRequested = true;
        active = false;
        mainHandler.removeCallbacks(endpointWatchdog);
        executor.shutdownNow();
    }

    private String extractField(String json, String field) {
        if (json == null || json.isEmpty()) return "";
        try {
            JSONObject obj = new JSONObject(json);
            return obj.optString(field, "").trim();
        } catch (Throwable e) {
            return "";
        }
    }
}

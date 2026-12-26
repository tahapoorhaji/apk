package com.nova.lifeos.voice;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Hardened offline Vosk Persian STT provider:
 *  - Per-run monotonic session token (zero stop/start race across overlapping runs!).
 *  - Creates Recognizer strictly inside MODEL_LOCK (zero JNI use-after-free crash!).
 *  - Immediate AudioRecord capture (<50ms) with pre-bind ring buffer.
 *  - Chime frames excluded from calibration & preBindRing.
 *  - Uses SystemClock.elapsedRealtime() and respects PersianEndpointEngine cleanly.
 */
public class VoskSpeechProvider implements SpeechRecognitionProvider {

    private static final int SAMPLE_RATE = 16000;
    private static final long NO_SPEECH_TIMEOUT_MS = 7000L;
    private static final long MAX_UTTERANCE_MS = 20000L;
    private static final int MAX_CONSECUTIVE_READ_ERRORS = 12;

    private final Context context;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "nava-vosk-stt");
        t.setPriority(Thread.MAX_PRIORITY - 1);
        return t;
    });
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private static volatile Model cachedModel;
    private static final Object MODEL_LOCK = new Object();
    public static volatile String lastNativeError = "";

    private final AtomicLong runSeq = new AtomicLong(0L);
    private volatile AtomicBoolean currentStop;
    private volatile AtomicBoolean currentCancel;
    private final PersianEndpointEngine endpointEngine = new PersianEndpointEngine();

    public VoskSpeechProvider(Context context) {
        this.context = context.getApplicationContext();
    }

    @Override
    public String getProviderName() {
        return "vosk-offline";
    }

    public void warmUpModel() {
        if (cachedModel != null || !VoskModelManager.isModelInstalled(context)) return;
        File dir = VoskModelManager.getVoskModelDir(context);
        if (!dir.exists()) return;
        executor.execute(() -> {
            synchronized (MODEL_LOCK) {
                if (cachedModel == null && new File(dir, "am").exists()) {
                    try {
                        cachedModel = new Model(dir.getAbsolutePath());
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
                try { cachedModel.close(); } catch (Throwable ignored) {}
                cachedModel = null;
            }
        }
    }

    private static void recordError(String where, Throwable t) {
        lastNativeError = where + ": " + t.getClass().getSimpleName() + ": " + t.getMessage();
    }

    @Override
    public void start(boolean preferOffline, final Listener listener) {
        stop();

        final long myToken = runSeq.incrementAndGet();
        final AtomicBoolean stopFlag = new AtomicBoolean(false);
        final AtomicBoolean cancelFlag = new AtomicBoolean(false);
        currentStop = stopFlag;
        currentCancel = cancelFlag;

        final File modelDir = VoskModelManager.getVoskModelDir(context);
        final boolean hasVosk = new File(modelDir, "am").exists() && new File(modelDir, "conf").exists();
        listener.onState("ready");

        if (!hasVosk) {
            listener.onError(-1, "مدل آفلاین فارسی (Vosk) نصب نشده است.");
            listener.onState("ended");
            return;
        }

        executor.execute(() -> {
            if (runSeq.get() != myToken || stopFlag.get()) return;

            AudioRecord record = null;
            Recognizer recognizer = null;
            NoiseSuppressor ns = null;
            AutomaticGainControl agc = null;
            AcousticEchoCanceler aec = null;

            final AtomicReference<Recognizer> recRef = new AtomicReference<>(null);
            final AtomicReference<Throwable> bindErrRef = new AtomicReference<>(null);
            final CountDownLatch bindLatch = new CountDownLatch(1);
            Thread binder = null;

            try {
                int minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
                );
                int bufSize = Math.max(minBuf * 2, 4096);
                record = NativeVoiceEngine.acquireAudioRecord(bufSize);
                if (record == null || record.getState() != AudioRecord.STATE_INITIALIZED) {
                    throw new IllegalStateException("میکروفون آماده نشد.");
                }

                int audioSessionId = record.getAudioSessionId();
                if (NoiseSuppressor.isAvailable()) {
                    ns = NoiseSuppressor.create(audioSessionId);
                    if (ns != null) ns.setEnabled(true);
                }
                if (AutomaticGainControl.isAvailable()) {
                    agc = AutomaticGainControl.create(audioSessionId);
                    if (agc != null) agc.setEnabled(true);
                }
                if (AcousticEchoCanceler.isAvailable()) {
                    aec = AcousticEchoCanceler.create(audioSessionId);
                    if (aec != null) aec.setEnabled(true);
                }

                record.startRecording();
                final long startMs = SystemClock.elapsedRealtime();
                endpointEngine.reset(startMs);

                mainHandler.post(() -> {
                    if (runSeq.get() == myToken && !stopFlag.get()) {
                        listener.onState("listening");
                    }
                });

                // Bind Vosk model & Recognizer safely under MODEL_LOCK while capturing PCM
                binder = new Thread(() -> {
                    try {
                        synchronized (MODEL_LOCK) {
                            if (cachedModel == null) {
                                cachedModel = new Model(modelDir.getAbsolutePath());
                            }
                            if (runSeq.get() == myToken && !stopFlag.get() && cachedModel != null) {
                                recRef.set(new Recognizer(cachedModel, (float) SAMPLE_RATE));
                            }
                        }
                    } catch (Throwable t) {
                        bindErrRef.set(t);
                    } finally {
                        bindLatch.countDown();
                    }
                }, "nava-vosk-bind");
                binder.start();

                ArrayList<short[]> preBindRing = new ArrayList<>(32);
                short[] buffer = new short[1600]; // 100ms chunks
                double ambientRmsSum = 0.0;
                int ambientChunks = 0;
                int postChimeSkipChunks = 3; // exclude 300ms ready chime from calibration & ASR
                double adaptiveThreshold = 420.0;
                int sustainedVoiceChunks = 0;
                boolean hasDetectedSpeech = false;
                String lastPartialText = "";
                String finalEmitted = "";
                boolean firstFrameNotified = false;
                long lastRmsEmitMs = 0L;
                int readErrors = 0;

                while (runSeq.get() == myToken && !stopFlag.get()) {
                    int read = record.read(buffer, 0, buffer.length);
                    if (read <= 0) {
                        readErrors++;
                        if (readErrors >= MAX_CONSECUTIVE_READ_ERRORS) {
                            throw new IllegalStateException("خطا در خواندن فریم‌های میکروفون (" + read + ")");
                        }
                        try { Thread.sleep(15L); } catch (InterruptedException ignored) { break; }
                        continue;
                    }
                    readErrors = 0;

                    long now = SystemClock.elapsedRealtime();
                    if (!firstFrameNotified) {
                        firstFrameNotified = true;
                        NativeVoiceEngine.triggerFirstFrameFeedback(context);
                        final long tsNs = System.nanoTime();
                        mainHandler.post(() -> {
                            if (runSeq.get() == myToken && !stopFlag.get()) {
                                listener.onCaptureStarted(tsNs, SAMPLE_RATE);
                            }
                        });
                    }

                    double rms = computeRms(buffer, read);
                    if (now - lastRmsEmitMs >= 60L) {
                        lastRmsEmitMs = now;
                        final float normRms = (float) Math.min(1.0, rms / 2400.0);
                        mainHandler.post(() -> {
                            if (runSeq.get() == myToken && !stopFlag.get()) {
                                listener.onRmsLevel(normRms);
                            }
                        });
                    }

                    // Guard chime bleed from both ambient noise floor and ASR input
                    if (postChimeSkipChunks > 0) {
                        postChimeSkipChunks--;
                        continue;
                    }

                    if (ambientChunks < 3) {
                        ambientRmsSum += rms;
                        ambientChunks++;
                        if (ambientChunks == 3) {
                            adaptiveThreshold = Math.max((ambientRmsSum / 3.0) * 2.3, 360.0);
                        }
                    } else if (rms > adaptiveThreshold) {
                        sustainedVoiceChunks++;
                        if (sustainedVoiceChunks >= 2) {
                            hasDetectedSpeech = true;
                            endpointEngine.onSpeechEnergy(now);
                        }
                    } else {
                        sustainedVoiceChunks = 0;
                    }

                    if (now - startMs >= MAX_UTTERANCE_MS) {
                        break;
                    }
                    if (!hasDetectedSpeech && (now - startMs >= NO_SPEECH_TIMEOUT_MS)) {
                        cancelFlag.set(true);
                        break;
                    }
                    if (hasDetectedSpeech && endpointEngine.shouldCommit(now)) {
                        break;
                    }

                    if (recognizer == null) {
                        Throwable bindErr = bindErrRef.get();
                        if (bindErr != null) throw bindErr;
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
                                preBindRing.add(Arrays.copyOf(buffer, read));
                            }
                            continue;
                        }
                    }
                    if (recognizer == null) continue;

                    boolean isFinal = recognizer.acceptWaveForm(buffer, read);
                    if (isFinal) {
                        String txt = extractField(recognizer.getResult(), "text");
                        if (!txt.isEmpty()) {
                            finalEmitted = finalEmitted.isEmpty() ? txt : (finalEmitted + " " + txt);
                            lastPartialText = finalEmitted;
                            endpointEngine.onPartialText(finalEmitted, now);
                            final String partialCopy = finalEmitted;
                            mainHandler.post(() -> {
                                if (runSeq.get() == myToken && !stopFlag.get()) {
                                    listener.onPartial(partialCopy);
                                }
                            });
                            if (endpointEngine.shouldCommit(now)) {
                                break;
                            }
                        }
                    } else {
                        String partial = extractField(recognizer.getPartialResult(), "partial");
                        if (!partial.isEmpty()) {
                            hasDetectedSpeech = true;
                            String combined = finalEmitted.isEmpty() ? partial : (finalEmitted + " " + partial);
                            endpointEngine.onPartialText(combined, now);
                            if (!combined.equals(lastPartialText)) {
                                lastPartialText = combined;
                                final String partialCopy = combined;
                                mainHandler.post(() -> {
                                    if (runSeq.get() == myToken && !stopFlag.get()) {
                                        listener.onPartial(partialCopy);
                                    }
                                });
                            }
                        }
                    }
                }

                if (!cancelFlag.get() && runSeq.get() == myToken) {
                    if (recognizer == null) {
                        try {
                            bindLatch.await(1500L, TimeUnit.MILLISECONDS);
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
                            String tail = extractField(recognizer.getFinalResult(), "text");
                            if (!tail.isEmpty()) {
                                finalEmitted = finalEmitted.isEmpty() ? tail : (finalEmitted + " " + tail);
                            }
                        } catch (Throwable ignored) {}
                    }
                    if (finalEmitted.isEmpty()) {
                        finalEmitted = lastPartialText;
                    }
                }

                final String resolved = finalEmitted.trim();
                final boolean wasCancelled = cancelFlag.get();
                final boolean detected = hasDetectedSpeech;
                mainHandler.post(() -> {
                    if (runSeq.get() != myToken) return;
                    if (!resolved.isEmpty()) {
                        listener.onResult(resolved);
                    } else if (wasCancelled || !detected) {
                        listener.onError(-4, "صدایی شنیده نشد، دوباره امتحان کن");
                    }
                    listener.onState("ended");
                });
            } catch (Throwable t) {
                recordError("VoskSpeechProvider", t);
                mainHandler.post(() -> {
                    if (runSeq.get() != myToken) return;
                    listener.onError(-5, "خطا در تشخیص گفتار آفلاین: " + t.getMessage());
                    listener.onState("ended");
                });
            } finally {
                stopFlag.set(true);
                if (binder != null) {
                    try { binder.join(1000L); } catch (InterruptedException ignored) {}
                }
                Recognizer bound = recognizer != null ? recognizer : recRef.get();
                if (bound != null) {
                    try { bound.close(); } catch (Throwable ignored) {}
                }
                if (ns != null) try { ns.release(); } catch (Throwable ignored) {}
                if (agc != null) try { agc.release(); } catch (Throwable ignored) {}
                if (aec != null) try { aec.release(); } catch (Throwable ignored) {}
                if (record != null) {
                    try { record.stop(); } catch (Throwable ignored) {}
                    try { record.release(); } catch (Throwable ignored) {}
                }
            }
        });
    }

    private double computeRms(short[] buf, int len) {
        long sum = 0L;
        for (int i = 0; i < len; i++) {
            long s = buf[i];
            sum += s * s;
        }
        return Math.sqrt(sum / (double) Math.max(1, len));
    }

    @Override
    public void stop() {
        AtomicBoolean s = currentStop;
        if (s != null) s.set(true);
    }

    @Override
    public void destroy() {
        runSeq.incrementAndGet();
        AtomicBoolean c = currentCancel;
        if (c != null) c.set(true);
        stop();
        executor.shutdownNow();
    }

    private String extractField(String json, String field) {
        if (json == null || json.isEmpty()) return "";
        try {
            return new JSONObject(json).optString(field, "").trim();
        } catch (Throwable e) {
            return "";
        }
    }
}

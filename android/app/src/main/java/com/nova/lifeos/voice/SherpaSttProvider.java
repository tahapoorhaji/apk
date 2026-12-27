package com.nova.lifeos.voice;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.core.content.ContextCompat;

import com.k2fsa.sherpa.onnx.FeatureConfig;
import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizerResult;
import com.k2fsa.sherpa.onnx.OfflineStream;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Hardened Shenava-Koochik INT8 offline Persian STT provider:
 *  - Per-run monotonic session token (zero stop/start race!).
 *  - Immediate AudioRecord capture (<50-80ms) before recognizer warmup finishes.
 *  - Emits onCaptureStarted() + onRmsLevel().
 *  - Wraps OfflineStream in try/finally (zero C++ memory leak!).
 *  - Synchronizes recognizer access under MODEL_LOCK.
 */
public class SherpaSttProvider implements SpeechRecognitionProvider {

    private static final int SAMPLE_RATE = 16000;
    // Aligned with PersianEndpointEngine.TrailingClass.AMBIGUOUS.graceMs (1600ms) so Vosk and Shenava behave consistently.
    private static final long SILENCE_FINALIZE_MS = PersianEndpointEngine.TrailingClass.AMBIGUOUS.graceMs;
    private static final long NO_SPEECH_TIMEOUT_MS = 6500L;
    private static final long MAX_UTTERANCE_MS = 18000L;
    private static final int MAX_CONSECUTIVE_READ_ERRORS = 12;

    private final Context context;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> new Thread(r, "nava-shenava-stt"));
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private static volatile OfflineRecognizer cachedRecognizer;
    private static final Object MODEL_LOCK = new Object();

    private final AtomicLong runSeq = new AtomicLong(0L);
    private volatile AtomicBoolean currentStop;
    private volatile AtomicBoolean currentCancel;
    private volatile String lastNativeError = "";

    public SherpaSttProvider(Context context) {
        this.context = context.getApplicationContext();
    }

    public String getLastNativeError() {
        return lastNativeError;
    }

    @Override
    public String getProviderName() {
        return "shenava-koochik-int8";
    }

    public static void clearCachedModel() {
        synchronized (MODEL_LOCK) {
            if (cachedRecognizer != null) {
                try { cachedRecognizer.release(); } catch (Throwable ignored) {}
                cachedRecognizer = null;
            }
        }
    }

    private OfflineRecognizer ensureRecognizerLocked() {
        if (cachedRecognizer != null) return cachedRecognizer;
        File dir = VoskModelManager.getModelDir(context, VoskModelManager.MODEL_SHENAVA);
        File onnx = new File(dir, "model.int8.onnx");
        File tokens = new File(dir, "tokens.txt");
        if (!onnx.exists() || onnx.length() <= 50_000_000L || !tokens.exists() || tokens.length() <= 5_000L) {
            lastNativeError = "فایل‌های مدل شنوا کوچیک ناقص یا نصب نشده‌اند.";
            throw new IllegalStateException(lastNativeError);
        }

        OfflineNemoEncDecCtcModelConfig nemo = new OfflineNemoEncDecCtcModelConfig();
        nemo.setModel(onnx.getAbsolutePath());

        OfflineModelConfig modelConfig = new OfflineModelConfig();
        modelConfig.setNemo(nemo);
        modelConfig.setTokens(tokens.getAbsolutePath());
        modelConfig.setNumThreads(2);
        modelConfig.setDebug(false);
        modelConfig.setProvider("cpu");

        FeatureConfig featConfig = new FeatureConfig();
        featConfig.setSampleRate(SAMPLE_RATE);
        featConfig.setFeatureDim(80);

        OfflineRecognizerConfig config = new OfflineRecognizerConfig();
        config.setFeatConfig(featConfig);
        config.setModelConfig(modelConfig);
        config.setDecodingMethod("greedy_search");

        lastNativeError = "";
        cachedRecognizer = new OfflineRecognizer(null, config);
        return cachedRecognizer;
    }

    public void warmUpModel() {
        if (cachedRecognizer != null || !VoskModelManager.isModelInstalled(context, VoskModelManager.MODEL_SHENAVA)) {
            return;
        }
        executor.execute(() -> {
            synchronized (MODEL_LOCK) {
                try {
                    ensureRecognizerLocked();
                } catch (Throwable t) {
                    lastNativeError = t.getClass().getSimpleName() + ": " + (t.getMessage() != null ? t.getMessage() : "load failed");
                }
            }
        });
    }

    @Override
    public void start(boolean preferOffline, final Listener listener) {
        stop();
        final long myToken = runSeq.incrementAndGet();
        final AtomicBoolean stopFlag = new AtomicBoolean(false);
        final AtomicBoolean cancelFlag = new AtomicBoolean(false);
        currentStop = stopFlag;
        currentCancel = cancelFlag;

        listener.onState("ready");

        if (!VoskModelManager.isModelInstalled(context, VoskModelManager.MODEL_SHENAVA)) {
            listener.onError(-1, "مدل شنوا کوچیک کامل نصب نشده است. لطفاً دوباره دانلود کنید.");
            listener.onState("ended");
            return;
        }

        // Kick off warmup in parallel while AudioRecord starts immediately
        if (cachedRecognizer == null) {
            Thread warm = new Thread(() -> {
                synchronized (MODEL_LOCK) {
                    try {
                        ensureRecognizerLocked();
                    } catch (Throwable t) {
                        lastNativeError = t.getClass().getSimpleName() + ": " + (t.getMessage() != null ? t.getMessage() : "load failed");
                    }
                }
            }, "nava-shenava-warm");
            warm.start();
        }

        executor.execute(() -> {
            if (runSeq.get() != myToken || stopFlag.get()) return;

            AudioRecord record = null;
            NoiseSuppressor ns = null;
            AutomaticGainControl agc = null;
            AcousticEchoCanceler aec = null;

            try {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    throw new SecurityException("مجوز میکروفون داده نشده است.");
                }

                int minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
                );
                int bufSize = Math.max(minBuf * 2, 4096);
                record = NativeVoiceEngine.acquireAudioRecord(bufSize);
                if (record == null || record.getState() != AudioRecord.STATE_INITIALIZED) {
                    throw new IllegalStateException("میکروفون آماده نشد.");
                }

                int sid = record.getAudioSessionId();
                if (NoiseSuppressor.isAvailable()) {
                    ns = NoiseSuppressor.create(sid);
                    if (ns != null) ns.setEnabled(true);
                }
                if (AutomaticGainControl.isAvailable()) {
                    agc = AutomaticGainControl.create(sid);
                    if (agc != null) agc.setEnabled(true);
                }
                if (AcousticEchoCanceler.isAvailable()) {
                    aec = AcousticEchoCanceler.create(sid);
                    if (aec != null) aec.setEnabled(true);
                }

                record.startRecording();
                mainHandler.post(() -> {
                    if (runSeq.get() == myToken && !stopFlag.get()) {
                        listener.onState("listening");
                    }
                });

                short[] chunk = new short[1600];
                ByteArrayOutputStream pcmBytes = new ByteArrayOutputStream();
                PersianEndpointEngine endpointEngine = new PersianEndpointEngine();
                long startMs = SystemClock.elapsedRealtime();
                endpointEngine.reset(startMs);
                long lastVoiceMs = startMs;
                double adaptiveThreshold = 340.0;
                double ambientSum = 0.0;
                int ambientCnt = 0;
                int postChimeSkip = 3;
                int sustainedVoiceChunks = 0;
                boolean hasDetectedSpeech = false;
                boolean firstFrameNotified = false;
                long lastRmsEmitMs = 0L;
                int readErrors = 0;

                while (runSeq.get() == myToken && !stopFlag.get()) {
                    int read = record.read(chunk, 0, chunk.length);
                    if (read <= 0) {
                        readErrors++;
                        if (readErrors >= MAX_CONSECUTIVE_READ_ERRORS) {
                            throw new IllegalStateException("خطا در دریافت صوت (" + read + ")");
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

                    double rms = computeRms(chunk, read);
                    if (now - lastRmsEmitMs >= 60L) {
                        lastRmsEmitMs = now;
                        final float normRms = (float) Math.min(1.0, rms / 2400.0);
                        mainHandler.post(() -> {
                            if (runSeq.get() == myToken && !stopFlag.get()) {
                                listener.onRmsLevel(normRms);
                            }
                        });
                    }

                    if (postChimeSkip > 0) {
                        postChimeSkip--;
                        continue;
                    }

                    for (int i = 0; i < read; i++) {
                        pcmBytes.write(chunk[i] & 0xFF);
                        pcmBytes.write((chunk[i] >> 8) & 0xFF);
                    }

                    if (ambientCnt < 3) {
                        ambientSum += rms;
                        ambientCnt++;
                        if (ambientCnt == 3) {
                            adaptiveThreshold = Math.max((ambientSum / 3.0) * 2.2, 300.0);
                        }
                    } else if (rms > adaptiveThreshold) {
                        sustainedVoiceChunks++;
                        if (sustainedVoiceChunks >= 2) {
                            hasDetectedSpeech = true;
                        }
                        endpointEngine.onSpeechEnergy(now);
                        lastVoiceMs = now;
                    } else if (!hasDetectedSpeech) {
                        sustainedVoiceChunks = 0;
                    }

                    if (!hasDetectedSpeech && (now - startMs >= NO_SPEECH_TIMEOUT_MS)) {
                        cancelFlag.set(true);
                        break;
                    }
                    if (hasDetectedSpeech && (now - lastVoiceMs >= SILENCE_FINALIZE_MS)) {
                        break;
                    }
                    if (now - startMs >= MAX_UTTERANCE_MS) {
                        break;
                    }
                }

                if (cancelFlag.get() || runSeq.get() != myToken) {
                    mainHandler.post(() -> {
                        if (runSeq.get() == myToken) {
                            listener.onError(-4, "صدایی شنیده نشد، دوباره امتحان کن");
                            listener.onState("ended");
                        }
                    });
                    return;
                }

                byte[] raw = pcmBytes.toByteArray();
                int numSamples = raw.length / 2;
                if (!hasDetectedSpeech || numSamples < 3200) {
                    mainHandler.post(() -> {
                        if (runSeq.get() == myToken) {
                            listener.onError(-4, "صدایی شنیده نشد، دوباره امتحان کن");
                            listener.onState("ended");
                        }
                    });
                    return;
                }

                // Emit processing state & status partial before blocking ONNX decode
                mainHandler.post(() -> {
                    if (runSeq.get() == myToken) {
                        listener.onState("processing");
                        listener.onPartial("در حال تبدیل گفتار با شنوا…");
                    }
                });

                float[] samples = new float[numSamples];
                for (int i = 0; i < numSamples; i++) {
                    short s = (short) ((raw[2 * i] & 0xFF) | (raw[2 * i + 1] << 8));
                    samples[i] = s / 32768.0f;
                }

                final String text;
                synchronized (MODEL_LOCK) {
                    OfflineRecognizer recognizer = ensureRecognizerLocked();
                    OfflineStream stream = recognizer.createStream();
                    try {
                        stream.acceptWaveform(samples, SAMPLE_RATE);
                        recognizer.decode(stream);
                        OfflineRecognizerResult result = recognizer.getResult(stream);
                        text = result != null && result.getText() != null ? result.getText().trim() : "";
                    } finally {
                        try { stream.release(); } catch (Throwable ignored) {}
                    }
                }

                mainHandler.post(() -> {
                    if (runSeq.get() != myToken) return;
                    if (!text.isEmpty()) {
                        listener.onResult(text);
                    } else {
                        listener.onError(-4, "صدایی شنیده نشد، دوباره امتحان کن");
                    }
                    listener.onState("ended");
                });
            } catch (Throwable t) {
                final String detail = t.getMessage() != null && !t.getMessage().isEmpty()
                    ? t.getMessage()
                    : (!lastNativeError.isEmpty() ? lastNativeError : t.getClass().getSimpleName());
                lastNativeError = detail;
                mainHandler.post(() -> {
                    if (runSeq.get() != myToken) return;
                    listener.onError(-5, "خطا در تشخیص گفتار شنوا: " + detail);
                    listener.onState("ended");
                });
            } finally {
                stopFlag.set(true);
                if (ns != null) try { ns.release(); } catch (Exception ignored) {}
                if (agc != null) try { agc.release(); } catch (Exception ignored) {}
                if (aec != null) try { aec.release(); } catch (Exception ignored) {}
                if (record != null) {
                    try { record.stop(); } catch (Exception ignored) {}
                    try { record.release(); } catch (Exception ignored) {}
                }
            }
        });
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

    private double computeRms(short[] buf, int len) {
        long sum = 0L;
        for (int i = 0; i < len; i++) {
            long s = buf[i];
            sum += s * s;
        }
        return Math.sqrt(sum / (double) Math.max(1, len));
    }
}

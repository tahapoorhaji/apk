package com.nova.lifeos.voice;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;
import android.os.Handler;
import android.os.Looper;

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

/**
 * Optional Shenava-Koochik INT8 offline Persian STT provider powered by sherpa-onnx 1.12.21
 * OfflineNemoEncDecCtcModelConfig.
 */
public class SherpaSttProvider implements SpeechRecognitionProvider {

    private static final int SAMPLE_RATE = 16000;
    private static final long SILENCE_FINALIZE_MS = 1400L;
    private static final long NO_SPEECH_TIMEOUT_MS = 6500L;
    private static final long MAX_UTTERANCE_MS = 18000L;

    private final Context context;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private static volatile OfflineRecognizer cachedRecognizer;
    private static final Object MODEL_LOCK = new Object();

    private volatile boolean active = false;
    private volatile boolean hasDetectedSpeech = false;
    private Listener activeListener;

    public SherpaSttProvider(Context context) {
        this.context = context.getApplicationContext();
    }

    @Override
    public String getProviderName() {
        return "shenava-koochik-int8";
    }

    public static void clearCachedModel() {
        synchronized (MODEL_LOCK) {
            if (cachedRecognizer != null) {
                try {
                    cachedRecognizer.release();
                } catch (Throwable ignored) {}
                cachedRecognizer = null;
            }
        }
    }

    private OfflineRecognizer ensureRecognizer() {
        synchronized (MODEL_LOCK) {
            if (cachedRecognizer != null) return cachedRecognizer;
            File dir = VoskModelManager.getModelDir(context, VoskModelManager.MODEL_SHENAVA);
            File onnx = new File(dir, "model.int8.onnx");
            File tokens = new File(dir, "tokens.txt");
            if (!onnx.exists() || !tokens.exists()) {
                throw new IllegalStateException("مدل شنوا کوچیک نصب نیست.");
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

            cachedRecognizer = new OfflineRecognizer(null, config);
            return cachedRecognizer;
        }
    }

    public void warmUpModel() {
        if (cachedRecognizer != null || !VoskModelManager.isModelInstalled(context, VoskModelManager.MODEL_SHENAVA)) {
            return;
        }
        executor.execute(() -> {
            try {
                ensureRecognizer();
            } catch (Throwable ignored) {}
        });
    }

    @Override
    public void start(boolean preferOffline, Listener listener) {
        stop();
        active = true;
        hasDetectedSpeech = false;
        activeListener = listener;
        listener.onState("ready");

        if (!VoskModelManager.isModelInstalled(context, VoskModelManager.MODEL_SHENAVA)) {
            active = false;
            listener.onError(-1, "مدل شنوا کوچیک نصب نشده است.");
            listener.onState("ended");
            return;
        }

        executor.execute(() -> {
            AudioRecord record = null;
            NoiseSuppressor ns = null;
            AutomaticGainControl agc = null;
            AcousticEchoCanceler aec = null;

            try {
                OfflineRecognizer recognizer = ensureRecognizer();
                if (!active) return;

                int minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                );
                int bufSize = Math.max(minBuf * 2, 4096);
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    throw new SecurityException("مجوز میکروفون داده نشده است.");
                }
                record = new AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                );
                if (record.getState() != AudioRecord.STATE_INITIALIZED) {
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
                    if (active && activeListener != null) activeListener.onState("listening");
                });

                short[] chunk = new short[1600];
                ByteArrayOutputStream pcmBytes = new ByteArrayOutputStream();
                long startMs = System.currentTimeMillis();
                long lastVoiceMs = startMs;
                double adaptiveThreshold = 320.0;
                double ambientSum = 0;
                int ambientCnt = 0;

                while (active) {
                    int read = record.read(chunk, 0, chunk.length);
                    if (read <= 0) continue;

                    for (int i = 0; i < read; i++) {
                        pcmBytes.write(chunk[i] & 0xFF);
                        pcmBytes.write((chunk[i] >> 8) & 0xFF);
                    }

                    double rms = computeRms(chunk, read);
                    long now = System.currentTimeMillis();
                    if (ambientCnt < 3) {
                        ambientSum += rms;
                        ambientCnt++;
                        if (ambientCnt == 3) {
                            adaptiveThreshold = Math.max((ambientSum / 3.0) * 2.1, 280.0);
                        }
                    } else if (rms > adaptiveThreshold) {
                        hasDetectedSpeech = true;
                        lastVoiceMs = now;
                    }

                    if (!hasDetectedSpeech && (now - startMs >= NO_SPEECH_TIMEOUT_MS)) {
                        break;
                    }
                    if (hasDetectedSpeech && (now - lastVoiceMs >= SILENCE_FINALIZE_MS)) {
                        break;
                    }
                    if (now - startMs >= MAX_UTTERANCE_MS) {
                        break;
                    }
                }

                Listener l = activeListener;
                active = false;
                activeListener = null;

                byte[] raw = pcmBytes.toByteArray();
                int numSamples = raw.length / 2;
                if (!hasDetectedSpeech || numSamples < 1600) {
                    mainHandler.post(() -> {
                        if (l != null) {
                            l.onError(-4, "صدایی شنیده نشد، دوباره امتحان کن");
                            l.onState("ended");
                        }
                    });
                    return;
                }

                float[] samples = new float[numSamples];
                for (int i = 0; i < numSamples; i++) {
                    short s = (short) ((raw[2 * i] & 0xFF) | (raw[2 * i + 1] << 8));
                    samples[i] = s / 32768.0f;
                }

                OfflineStream stream = recognizer.createStream();
                stream.acceptWaveform(samples, SAMPLE_RATE);
                recognizer.decode(stream);
                OfflineRecognizerResult result = recognizer.getResult(stream);
                stream.release();

                String text = result != null && result.getText() != null ? result.getText().trim() : "";
                mainHandler.post(() -> {
                    if (l != null) {
                        if (!text.isEmpty()) {
                            l.onResult(text);
                        } else {
                            l.onError(-4, "صدایی شنیده نشد، دوباره امتحان کن");
                        }
                        l.onState("ended");
                    }
                });
            } catch (Throwable t) {
                Listener l = activeListener;
                active = false;
                activeListener = null;
                mainHandler.post(() -> {
                    if (l != null) {
                        l.onError(-5, "خطا در تشخیص گفتار شنوا: " + t.getMessage());
                        l.onState("ended");
                    }
                });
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

    @Override
    public void stop() {
        active = false;
    }

    @Override
    public void destroy() {
        stop();
        executor.shutdownNow();
    }

    private double computeRms(short[] buf, int len) {
        long sum = 0;
        for (int i = 0; i < len; i++) {
            long s = buf[i];
            sum += s * s;
        }
        return Math.sqrt(sum / (double) Math.max(1, len));
    }
}

package com.nova.lifeos.voice;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SherpaTtsProvider implements TtsProvider {

    private final Context context;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static volatile OfflineTts cachedTts;
    private AudioTrack activeTrack;
    private volatile boolean stopped = false;
    private PlaybackListener playbackListener;

    public SherpaTtsProvider(Context context) {
        this.context = context.getApplicationContext();
    }

    @Override
    public void setPlaybackListener(PlaybackListener listener) {
        this.playbackListener = listener;
    }

    private synchronized void ensureInitialized() {
        if (cachedTts != null) return;

        File dir = SherpaTtsModelManager.getTtsModelDir(context);
        File onnx = SherpaTtsModelManager.findOnnxFile(context);
        File tokens = new File(dir, "tokens.txt");
        File espeak = new File(dir, "espeak-ng-data");

        if (onnx == null || !onnx.exists()) {
            throw new IllegalStateException("فایل مدل صوتی (.onnx) یافت نشد.");
        }
        if (!tokens.exists()) {
            throw new IllegalStateException("فایل tokens.txt یافت نشد.");
        }
        if (!espeak.exists() || !espeak.isDirectory()) {
            throw new IllegalStateException("پوشه espeak-ng-data یافت نشد.");
        }

        OfflineTtsVitsModelConfig vitsConfig = new OfflineTtsVitsModelConfig();
        vitsConfig.setModel(onnx.getAbsolutePath());
        vitsConfig.setTokens(tokens.getAbsolutePath());
        vitsConfig.setDataDir(espeak.getAbsolutePath());

        OfflineTtsModelConfig modelConfig = new OfflineTtsModelConfig();
        modelConfig.setVits(vitsConfig);
        modelConfig.setNumThreads(2);
        modelConfig.setDebug(false);

        OfflineTtsConfig config = new OfflineTtsConfig();
        config.setModel(modelConfig);

        cachedTts = new OfflineTts(null, config);
    }

    @Override
    public void speak(String text) {
        if (text == null || text.trim().isEmpty()) return;
        stop();
        stopped = false;

        executor.execute(() -> {
            AudioTrack track = null;
            try {
                ensureInitialized();
                if (cachedTts == null || stopped) return;

                if (playbackListener != null) playbackListener.onStart();

                GeneratedAudio audio = cachedTts.generate(text, 0, 1.0f);
                if (audio == null || stopped) {
                    if (playbackListener != null) playbackListener.onComplete();
                    return;
                }

                float[] samples = audio.getSamples();
                int sampleRate = audio.getSampleRate() > 0 ? audio.getSampleRate() : cachedTts.sampleRate();
                if (sampleRate <= 0) sampleRate = 22050;

                if (samples == null || samples.length == 0) {
                    if (playbackListener != null) playbackListener.onError("خروجی صوتی خالی تولید شد.");
                    return;
                }

                short[] pcm = new short[samples.length];
                for (int i = 0; i < samples.length; i++) {
                    float s = Math.max(-1.0f, Math.min(1.0f, samples[i]));
                    pcm[i] = (short) (s * 32767.0f);
                }

                int minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                );
                int bufSize = Math.max(minBuf * 2, 8192);

                track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                    .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                    .setBufferSizeInBytes(bufSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();

                activeTrack = track;
                track.play();

                int offset = 0;
                int chunkSize = 2048;
                while (offset < pcm.length && !stopped) {
                    int toWrite = Math.min(chunkSize, pcm.length - offset);
                    int written = track.write(pcm, offset, toWrite);
                    if (written <= 0) break;
                    offset += written;
                }

                if (!stopped) {
                    // Wait briefly for trailing audio buffer to flush out of hardware
                    long durationMs = (long) ((pcm.length * 1000.0) / sampleRate);
                    long waitMs = Math.min(800, Math.max(120, durationMs / 8));
                    try {
                        Thread.sleep(waitMs);
                    } catch (InterruptedException ignored) {}
                }

                if (playbackListener != null) playbackListener.onComplete();
            } catch (Throwable t) {
                if (playbackListener != null) {
                    playbackListener.onError("خطا در پخش صدای فارسی: " + t.getMessage());
                }
            } finally {
                if (track != null) {
                    try {
                        track.stop();
                        track.release();
                    } catch (Exception ignored) {}
                }
                if (activeTrack == track) {
                    activeTrack = null;
                }
            }
        });
    }

    @Override
    public void stop() {
        stopped = true;
        if (activeTrack != null) {
            try {
                activeTrack.pause();
                activeTrack.flush();
                activeTrack.stop();
                activeTrack.release();
            } catch (Exception ignored) {}
            activeTrack = null;
        }
    }

    @Override
    public void shutdown() {
        stop();
        executor.shutdownNow();
    }

    public synchronized void resetModel() {
        stop();
        if (cachedTts != null) {
            try {
                cachedTts.release();
            } catch (Exception ignored) {}
            cachedTts = null;
        }
    }

    @Override
    public boolean hasPersianVoice() {
        return SherpaTtsModelManager.isInstalled(context);
    }

    @Override
    public String getActiveEngineName() {
        return "sherpa-onnx-piper-fa";
    }

    @Override
    public List<String> getAvailablePersianVoices() {
        return hasPersianVoice()
            ? Collections.singletonList("fa_IR-piper-medium")
            : Collections.emptyList();
    }
}

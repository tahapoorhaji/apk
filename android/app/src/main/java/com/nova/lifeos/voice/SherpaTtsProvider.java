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
    private OfflineTts offlineTts;
    private AudioTrack activeTrack;
    private volatile boolean stopped = false;

    public SherpaTtsProvider(Context context) {
        this.context = context.getApplicationContext();
    }

    private synchronized void ensureInitialized() {
        if (offlineTts != null || !SherpaTtsModelManager.isInstalled(context)) return;

        File dir = SherpaTtsModelManager.getTtsModelDir(context);
        File onnx = SherpaTtsModelManager.findOnnxFile(context);
        File tokens = new File(dir, "tokens.txt");
        File espeak = new File(dir, "espeak-ng-data");
        if (onnx == null) return;

        OfflineTtsVitsModelConfig vitsConfig = OfflineTtsVitsModelConfig.builder()
            .setModel(onnx.getAbsolutePath())
            .setTokens(tokens.getAbsolutePath())
            .setDataDir(espeak.getAbsolutePath())
            .build();

        OfflineTtsModelConfig modelConfig = OfflineTtsModelConfig.builder()
            .setVits(vitsConfig)
            .setNumThreads(2)
            .setDebug(false)
            .build();

        OfflineTtsConfig config = OfflineTtsConfig.builder()
            .setModel(modelConfig)
            .build();

        offlineTts = new OfflineTts(config);
    }

    @Override
    public void speak(String text) {
        if (text == null || text.trim().isEmpty()) return;
        stop();
        stopped = false;

        executor.execute(() -> {
            try {
                ensureInitialized();
                if (offlineTts == null || stopped) return;

                GeneratedAudio audio = offlineTts.generate(text, 0, 1.0f);
                if (audio == null || stopped) return;

                float[] samples = audio.getSamples();
                int sampleRate = audio.getSampleRate();
                if (samples == null || samples.length == 0) return;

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
                int bufSize = Math.max(minBuf, pcm.length * 2);

                AudioTrack track = new AudioTrack.Builder()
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
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();

                activeTrack = track;
                track.write(pcm, 0, pcm.length);
                if (!stopped) {
                    track.play();
                }
            } catch (Exception ignored) {}
        });
    }

    @Override
    public void stop() {
        stopped = true;
        if (activeTrack != null) {
            try {
                activeTrack.pause();
                activeTrack.flush();
                activeTrack.release();
            } catch (Exception ignored) {}
            activeTrack = null;
        }
    }

    @Override
    public void shutdown() {
        stop();
        if (offlineTts != null) {
            try {
                offlineTts.release();
            } catch (Exception ignored) {}
            offlineTts = null;
        }
        executor.shutdownNow();
    }

    public synchronized void resetModel() {
        stop();
        if (offlineTts != null) {
            try {
                offlineTts.release();
            } catch (Exception ignored) {}
            offlineTts = null;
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

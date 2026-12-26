package com.nova.lifeos.voice;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Clean native audio helper:
 *  - Opens AudioRecord with source fallback (removed dormant standbyRecord mic leak!).
 *  - Triggers subtle haptic tick + optional pre-synthesized readiness chime.
 */
public final class NativeVoiceEngine {

    public static final int SAMPLE_RATE = 16000;
    private static final ExecutorService chimeExecutor = Executors.newSingleThreadExecutor(r -> new Thread(r, "nava-chime"));
    private static volatile short[] readyChimePcm = null;

    private NativeVoiceEngine() {}

    @SuppressLint("MissingPermission")
    public static AudioRecord acquireAudioRecord(int minRequiredBytes) {
        int[] sources = {
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC
        };
        int bufSize = Math.max(minRequiredBytes, 6400);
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

    @SuppressWarnings("deprecation")
    public static void triggerFirstFrameFeedback(Context context) {
        try {
            Vibrator vib = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                VibratorManager vm = (VibratorManager) context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                if (vm != null) vib = vm.getDefaultVibrator();
            } else {
                vib = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            }
            if (vib != null && vib.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK));
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    vib.vibrate(18);
                }
            }
        } catch (Throwable ignored) {}

        chimeExecutor.execute(() -> {
            AudioTrack track = null;
            try {
                short[] pcm = readyChimePcm;
                if (pcm == null) {
                    pcm = synthesizeReadyChime();
                    readyChimePcm = pcm;
                }
                int minBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
                );
                int bufBytes = Math.max(minBuf, pcm.length * 2);
                track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build())
                    .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                    .setBufferSizeInBytes(bufBytes)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();
                track.write(pcm, 0, pcm.length);
                track.play();
                Thread.sleep(70L);
            } catch (Throwable ignored) {
            } finally {
                if (track != null) {
                    try { track.stop(); } catch (Throwable ignored) {}
                    try { track.release(); } catch (Throwable ignored) {}
                }
            }
        });
    }

    private static short[] synthesizeReadyChime() {
        int len = (SAMPLE_RATE * 46) / 1000;
        short[] pcm = new short[len];
        for (int i = 0; i < len; i++) {
            double t = i / (double) SAMPLE_RATE;
            double env = Math.sin(Math.PI * (i / (double) len));
            double freq = i < len / 2 ? 880.0 : 1320.0;
            pcm[i] = (short) (Math.sin(2.0 * Math.PI * freq * t) * 0.20 * env * 32767.0);
        }
        return pcm;
    }
}

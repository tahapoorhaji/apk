package com.nova.lifeos.voice;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

import androidx.core.content.ContextCompat;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Single-owner pre-initialized native audio helper for sub-100ms mic readiness,
 * first-frame chime + tick haptic feedback, and standby AudioRecord warmup.
 */
public final class NativeVoiceEngine {

    public static final int SAMPLE_RATE = 16000;
    private static final ExecutorService chimeExecutor = Executors.newSingleThreadExecutor();
    private static volatile short[] readyChimePcm = null;
    private static volatile AudioRecord standbyRecord = null;
    private static final Object STANDBY_LOCK = new Object();

    private NativeVoiceEngine() {}

    public static void warmUp(Context context) {
        final Context appCtx = context.getApplicationContext();
        chimeExecutor.execute(() -> {
            try {
                if (readyChimePcm == null) {
                    readyChimePcm = synthesizeReadyChime();
                }
                prepareStandbyAudioRecord(appCtx);
            } catch (Throwable ignored) {}
        });
    }

    private static void prepareStandbyAudioRecord(Context context) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        synchronized (STANDBY_LOCK) {
            if (standbyRecord != null && standbyRecord.getState() == AudioRecord.STATE_INITIALIZED) {
                return;
            }
            try {
                int minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                );
                int bufSize = Math.max(minBuf * 2, 6400);
                AudioRecord rec = new AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                );
                if (rec.getState() == AudioRecord.STATE_INITIALIZED) {
                    standbyRecord = rec;
                } else {
                    rec.release();
                }
            } catch (Throwable ignored) {}
        }
    }

    public static AudioRecord acquireAudioRecord(int minRequiredBytes) {
        synchronized (STANDBY_LOCK) {
            if (standbyRecord != null && standbyRecord.getState() == AudioRecord.STATE_INITIALIZED) {
                AudioRecord rec = standbyRecord;
                standbyRecord = null;
                return rec;
            }
        }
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

    public static void triggerFirstFrameFeedback(Context context) {
        // 1. Native tick haptic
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

        // 2. Soft pre-synthesized readiness chime
        chimeExecutor.execute(() -> {
            AudioTrack track = null;
            try {
                short[] pcm = readyChimePcm;
                if (pcm == null) {
                    pcm = synthesizeReadyChime();
                    readyChimePcm = pcm;
                }
                int minBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                );
                int bufBytes = Math.max(minBuf, pcm.length * 2);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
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
                } else {
                    track = new AudioTrack(
                        AudioManager.STREAM_MUSIC,
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufBytes,
                        AudioTrack.MODE_STATIC
                    );
                }
                track.write(pcm, 0, pcm.length);
                track.play();
                Thread.sleep(75);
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
        // 50ms soft dual-harmonic ascending chime (880Hz -> 1320Hz)
        int len = (SAMPLE_RATE * 50) / 1000;
        short[] pcm = new short[len];
        for (int i = 0; i < len; i++) {
            double t = i / (double) SAMPLE_RATE;
            double env = Math.sin(Math.PI * (i / (double) len));
            double freq = i < len / 2 ? 880.0 : 1320.0;
            double sample = Math.sin(2.0 * Math.PI * freq * t) * 0.22 * env;
            pcm[i] = (short) (sample * 32767.0);
        }
        return pcm;
    }
}

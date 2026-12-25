package com.nova.lifeos.voice;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.NoiseSuppressor;
import android.os.Build;
import android.os.SystemClock;
import android.os.Trace;

import androidx.core.content.ContextCompat;

import com.getcapacitor.JSObject;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Single-owner 8-state voice session coordinator:
 * IDLE -> INITIALIZING -> READY -> LISTENING -> PROCESSING -> SPEAKING -> IDLE
 * with ERROR / RECOVERING transitions, incrementing sessionId guards,
 * AudioFocus lifecycle, and latency/health diagnostics.
 */
public final class VoiceSessionController {

    public enum State {
        IDLE,
        INITIALIZING,
        READY,
        LISTENING,
        PROCESSING,
        SPEAKING,
        ERROR,
        RECOVERING
    }

    public interface EventSink {
        void emit(String eventName, JSObject data);
    }

    private final Context context;
    private final AudioManager audioManager;
    private final NovaAudioRouter audioRouter;
    private final AtomicLong sessionSeq = new AtomicLong(0L);
    private final AtomicBoolean retrying = new AtomicBoolean(false);

    private volatile State state = State.IDLE;
    private volatile SpeechRecognitionProvider activeSpeechProvider;
    private volatile TtsProvider activeTtsProvider;
    private volatile long activeTurnId = 0L;

    // Latency & diagnostics timestamps (SystemClock.elapsedRealtime ms)
    private volatile long startRequestedMs = 0L;
    private volatile long tPermOkMs = 0L;
    private volatile long tFocusOkMs = 0L;
    private volatile long firstFrameMs = 0L;
    private volatile long firstPartialMs = 0L;
    private volatile long finalResultMs = 0L;
    private volatile int recoveryCount = 0;
    private volatile String lastError = "";
    private volatile String activeProviderName = "none";

    private AudioFocusRequest focusRequest;
    private final AudioManager.OnAudioFocusChangeListener focusListener = focusChange -> {
        if (focusChange == AudioManager.AUDIOFOCUS_LOSS
                || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            if (state == State.LISTENING || state == State.INITIALIZING) {
                stopListening();
            }
        }
    };

    public VoiceSessionController(Context context, NovaAudioRouter audioRouter) {
        this.context = context.getApplicationContext();
        this.audioManager = (AudioManager) this.context.getSystemService(Context.AUDIO_SERVICE);
        this.audioRouter = audioRouter;
    }

    public State getState() {
        return state;
    }

    public long bumpTurnId() {
        return ++activeTurnId;
    }

    public synchronized String startListening(
            SpeechRecognitionProvider primary,
            SpeechRecognitionProvider fallback,
            boolean preferOffline,
            EventSink sink
    ) {
        Trace.beginSection("nova.voice.start");
        try {
            long entryMs = SystemClock.elapsedRealtime();
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                state = State.ERROR;
                lastError = "RECORD_AUDIO_DENIED";
                throw new SecurityException("دسترسی میکروفون داده نشد.");
            }
            long permMs = SystemClock.elapsedRealtime();

            // Sequential cleanup of any prior capture/TTS before opening a new AudioRecord
            stopTtsOnly();
            stopSpeechOnly();

            final long sid = sessionSeq.incrementAndGet();
            state = State.INITIALIZING;
            retrying.set(false);
            startRequestedMs = entryMs;
            tPermOkMs = permMs;
            firstFrameMs = 0L;
            firstPartialMs = 0L;
            finalResultMs = 0L;
            lastError = "";

            requestAudioFocus();
            tFocusOkMs = SystemClock.elapsedRealtime();
            if (audioRouter != null) {
                new Thread(() -> {
                    try {
                        audioRouter.routeToHandsfreeIfConnected();
                    } catch (Throwable ignored) {}
                }, "nova-audio-route").start();
            }

            activeSpeechProvider = primary;
            activeProviderName = primary != null ? primary.getProviderName() : "unknown";
            startProviderInternal(sid, primary, fallback, preferOffline, sink);
            return activeProviderName;
        } finally {
            Trace.endSection();
        }
    }

    private void startProviderInternal(
            long sid,
            SpeechRecognitionProvider provider,
            SpeechRecognitionProvider fallback,
            boolean preferOffline,
            EventSink sink
    ) {
        if (provider == null) {
            state = State.ERROR;
            lastError = "NO_PROVIDER";
            return;
        }
        provider.start(preferOffline, new SpeechRecognitionProvider.Listener() {
            @Override
            public void onState(String s) {
                if (sessionSeq.get() != sid) return;
                if ("ready".equals(s)) {
                    state = State.READY;
                } else if ("listening".equals(s)) {
                    state = State.LISTENING;
                } else if ("ended".equals(s)) {
                    if (state != State.SPEAKING && state != State.ERROR && state != State.RECOVERING) {
                        state = State.IDLE;
                        abandonAudioFocus();
                    }
                }
                JSObject data = new JSObject();
                data.put("state", s);
                data.put("fsmState", state.name());
                data.put("provider", provider.getProviderName());
                sink.emit("speechState", data);
            }

            @Override
            public void onPartial(String text) {
                if (sessionSeq.get() != sid) return;
                if (firstPartialMs == 0L) {
                    firstPartialMs = SystemClock.elapsedRealtime();
                }
                JSObject data = new JSObject();
                data.put("text", text);
                sink.emit("speechPartial", data);
            }

            @Override
            public void onResult(String text) {
                if (sessionSeq.get() != sid) return;
                finalResultMs = SystemClock.elapsedRealtime();
                state = State.PROCESSING;
                JSObject data = new JSObject();
                data.put("text", text);
                sink.emit("speechResult", data);
            }

            @Override
            public void onError(int code, String message) {
                if (sessionSeq.get() != sid) return;
                // One bounded auto-recovery retry if mic capture failed before first frame
                if (!retrying.getAndSet(true) && firstFrameMs == 0L && fallback != null && fallback != provider) {
                    state = State.RECOVERING;
                    recoveryCount++;
                    lastError = "RECOVERING: " + message;
                    activeSpeechProvider = fallback;
                    activeProviderName = fallback.getProviderName();
                    JSObject rec = new JSObject();
                    rec.put("state", "ready");
                    rec.put("fsmState", State.RECOVERING.name());
                    rec.put("provider", activeProviderName);
                    sink.emit("speechState", rec);
                    startProviderInternal(sid, fallback, null, preferOffline, sink);
                    return;
                }
                state = State.ERROR;
                lastError = message != null ? message : ("code=" + code);
                abandonAudioFocus();
                JSObject data = new JSObject();
                data.put("code", code);
                data.put("message", message);
                sink.emit("speechError", data);
            }

            @Override
            public void onCaptureStarted(long timestampNs, int sampleRate) {
                if (sessionSeq.get() != sid) return;
                firstFrameMs = SystemClock.elapsedRealtime();
                state = State.LISTENING;
                JSObject data = new JSObject();
                data.put("timestampNs", timestampNs);
                data.put("sampleRate", sampleRate);
                sink.emit("captureStarted", data);
            }

            @Override
            public void onRmsLevel(float rms) {
                if (sessionSeq.get() != sid) return;
                JSObject data = new JSObject();
                data.put("rms", rms);
                sink.emit("speechLevel", data);
            }
        });
    }

    public synchronized void stopListening() {
        sessionSeq.incrementAndGet();
        stopSpeechOnly();
        if (state != State.SPEAKING) {
            state = State.IDLE;
            abandonAudioFocus();
        }
    }

    public synchronized void speak(TtsProvider tts, String text, long turnId) {
        Trace.beginSection("nova.tts.speak");
        try {
            stopSpeechOnly();
            activeTtsProvider = tts;
            activeTurnId = turnId;
            state = State.SPEAKING;
            requestAudioFocus();
            if (audioRouter != null) {
                try {
                    audioRouter.routeToHandsfreeIfConnected();
                } catch (Throwable ignored) {}
            }
            if (tts != null) {
                tts.speak(text, turnId);
            }
        } finally {
            Trace.endSection();
        }
    }

    public synchronized void stopSpeaking() {
        stopTtsOnly();
        if (state == State.SPEAKING) {
            state = State.IDLE;
            abandonAudioFocus();
        }
    }

    public synchronized void releaseAll() {
        sessionSeq.incrementAndGet();
        stopSpeechOnly();
        stopTtsOnly();
        if (audioRouter != null) {
            try {
                audioRouter.releaseRouting();
            } catch (Throwable ignored) {}
        }
        abandonAudioFocus();
        state = State.IDLE;
    }

    public void onHostPause() {
        if (state == State.LISTENING || state == State.INITIALIZING || state == State.RECOVERING) {
            releaseAll();
        }
    }

    public JSObject getDiagnostics() {
        JSObject d = new JSObject();
        long tapToPcm = firstFrameMs > 0 && startRequestedMs > 0 ? Math.max(0L, firstFrameMs - startRequestedMs) : -1;
        d.put("state", state.name());
        d.put("provider", activeProviderName);
        d.put("micStartLatencyMs", tapToPcm);
        d.put("tapToFirstPcmMs", tapToPcm);
        d.put("permLatencyMs", tPermOkMs > 0 && startRequestedMs > 0 ? Math.max(0L, tPermOkMs - startRequestedMs) : -1);
        d.put("focusLatencyMs", tFocusOkMs > 0 && tPermOkMs > 0 ? Math.max(0L, tFocusOkMs - tPermOkMs) : -1);
        d.put("firstPartialLatencyMs", firstPartialMs > 0 && startRequestedMs > 0 ? Math.max(0L, firstPartialMs - startRequestedMs) : -1);
        d.put("finalLatencyMs", finalResultMs > 0 && startRequestedMs > 0 ? Math.max(0L, finalResultMs - startRequestedMs) : -1);
        d.put("recoveryCount", recoveryCount);
        d.put("lastError", lastError);
        return d;
    }

    public JSObject testMicHealth() {
        JSObject res = new JSObject();
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            res.put("ok", false);
            res.put("message", "دسترسی میکروفون صادر نشده است.");
            return res;
        }
        AudioRecord rec = null;
        try {
            int sampleRate = 16000;
            int minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            );
            int bufSize = Math.max(minBuf * 2, 6400);
            rec = new AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufSize
            );
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                rec.release();
                rec = new AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                );
            }
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                res.put("ok", false);
                res.put("message", "سخت‌افزار میکروفون در دسترس نیست.");
                return res;
            }
            int sid = rec.getAudioSessionId();
            boolean aec = AcousticEchoCanceler.isAvailable();
            boolean ns = NoiseSuppressor.isAvailable();
            rec.startRecording();
            short[] buf = new short[3200]; // ~200ms
            int read = rec.read(buf, 0, buf.length);
            double sumSq = 0;
            int peak = 0;
            for (int i = 0; i < read; i++) {
                int v = Math.abs(buf[i]);
                if (v > peak) peak = v;
                sumSq += (double) buf[i] * buf[i];
            }
            double rms = read > 0 ? Math.sqrt(sumSq / read) : 0.0;
            res.put("ok", read > 0);
            res.put("sampleRate", sampleRate);
            res.put("samplesRead", read);
            res.put("rms", Math.round(rms));
            res.put("peak", peak);
            res.put("aecAvailable", aec);
            res.put("nsAvailable", ns);
            res.put("audioSessionId", sid);
            res.put("message", read > 0 ? "میکروفون سالم و آماده ضبط است." : "فریم صوتی دریافت نشد.");
            return res;
        } catch (Throwable t) {
            res.put("ok", false);
            res.put("message", "خطای تست میکروفون: " + t.getMessage());
            return res;
        } finally {
            if (rec != null) {
                try {
                    rec.stop();
                } catch (Throwable ignored) {}
                try {
                    rec.release();
                } catch (Throwable ignored) {}
            }
        }
    }

    private void stopSpeechOnly() {
        if (activeSpeechProvider != null) {
            try {
                activeSpeechProvider.stop();
            } catch (Throwable ignored) {}
        }
    }

    private void stopTtsOnly() {
        if (activeTtsProvider != null) {
            try {
                activeTtsProvider.stop();
            } catch (Throwable ignored) {}
        }
    }

    @SuppressWarnings("deprecation")
    private void requestAudioFocus() {
        if (audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (focusRequest == null) {
                    focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                        .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build())
                        .setOnAudioFocusChangeListener(focusListener)
                        .build();
                }
                audioManager.requestAudioFocus(focusRequest);
            } else {
                audioManager.requestAudioFocus(
                    focusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
                );
            }
        } catch (Throwable ignored) {}
    }

    @SuppressWarnings("deprecation")
    private void abandonAudioFocus() {
        if (audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && focusRequest != null) {
                audioManager.abandonAudioFocusRequest(focusRequest);
            } else {
                audioManager.abandonAudioFocus(focusListener);
            }
        } catch (Throwable ignored) {}
    }
}

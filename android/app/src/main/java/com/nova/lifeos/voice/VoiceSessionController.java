package com.nova.lifeos.voice;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.SystemClock;
import android.os.Trace;

import androidx.core.content.ContextCompat;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Hardened, Capacitor-free 8-state voice session coordinator.
 * Fixes ALL P0 regressions:
 *  - Increments sessionSeq on EVERY attempt including fallback transitions.
 *  - Drops stale callbacks strictly when callback sid != active sessionSeq.
 *  - Emits "ended" reliably on focus loss / host pause so UI never deadlocks.
 *  - Synchronizes audio routing and releases routing cleanly on stopListening().
 *  - Supports clean Auto-Relisten after clarification TTS finishes.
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
        void onSpeechState(long sessionId, String state, State fsmState, String provider);
        void onPartial(long sessionId, String text);
        void onResult(long sessionId, String text);
        void onError(long sessionId, int code, String message);
        void onCaptureStarted(long sessionId, long timestampNs, int sampleRate);
        void onRmsLevel(long sessionId, float rms);
    }

    private final Context context;
    private final AudioManager audioManager;
    private final NovaAudioRouter audioRouter;
    private final AtomicLong sessionSeq = new AtomicLong(0L);
    private final AtomicBoolean retrying = new AtomicBoolean(false);

    private volatile State state = State.IDLE;
    private volatile SpeechRecognitionProvider activeSpeechProvider;
    private volatile TtsProvider activeTtsProvider;
    private volatile EventSink activeSink;
    private volatile long activeTurnId = 0L;

    private volatile long startRequestedMs = 0L;
    private volatile long firstFrameMs = 0L;
    private volatile long firstPartialMs = 0L;
    private volatile long finalResultMs = 0L;
    private volatile String lastError = "";
    private volatile String activeProviderName = "none";

    private AudioFocusRequest focusRequest;
    private final AudioManager.OnAudioFocusChangeListener focusListener = focusChange -> {
        if (focusChange == AudioManager.AUDIOFOCUS_LOSS
                || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            State current = state;
            if (current == State.LISTENING || current == State.INITIALIZING || current == State.READY || current == State.RECOVERING) {
                stopListening(true);
            } else if (current == State.SPEAKING) {
                stopSpeaking();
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

    public long getActiveSessionId() {
        return sessionSeq.get();
    }

    public long getLastMicStartLatencyMs() {
        return (firstFrameMs > 0L && startRequestedMs > 0L)
            ? Math.max(0L, firstFrameMs - startRequestedMs) : -1L;
    }

    public String getActiveProviderName() {
        return activeProviderName;
    }

    public String getLastError() {
        return lastError;
    }

    public long bumpTurnId() {
        return ++activeTurnId;
    }

    public synchronized long startListening(
        SpeechRecognitionProvider primary,
        SpeechRecognitionProvider fallback,
        boolean preferOffline,
        EventSink sink
    ) {
        Trace.beginSection("nava.voice.start");
        try {
            long entryMs = SystemClock.elapsedRealtime();
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                state = State.ERROR;
                lastError = "RECORD_AUDIO_DENIED";
                throw new SecurityException("دسترسی میکروفون داده نشد.");
            }

            stopTtsOnly();
            stopSpeechOnly();

            // Monotonic unique ID for this start attempt
            final long sid = sessionSeq.incrementAndGet();
            activeSink = sink;
            state = State.INITIALIZING;
            retrying.set(false);
            startRequestedMs = entryMs;
            firstFrameMs = 0L;
            firstPartialMs = 0L;
            finalResultMs = 0L;
            lastError = "";

            requestAudioFocus();
            if (audioRouter != null) {
                audioRouter.routeToHandsfreeIfConnected();
            }

            activeSpeechProvider = primary;
            activeProviderName = primary != null ? primary.getProviderName() : "none";
            startProviderInternal(sid, primary, fallback, preferOffline, sink);
            return sid;
        } finally {
            Trace.endSection();
        }
    }

    private void startProviderInternal(
        final long sid,
        final SpeechRecognitionProvider provider,
        final SpeechRecognitionProvider fallback,
        final boolean preferOffline,
        final EventSink sink
    ) {
        if (provider == null) {
            state = State.ERROR;
            lastError = "NO_PROVIDER";
            if (sink != null) {
                sink.onError(sid, -1, "موتور تشخیص گفتار در دسترس نیست.");
                sink.onSpeechState(sid, "ended", State.ERROR, "none");
            }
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
                        releaseAudioFocusAndRouting();
                    }
                }
                if (sink != null) {
                    sink.onSpeechState(sid, s, state, provider.getProviderName());
                }
            }

            @Override
            public void onPartial(String text) {
                if (sessionSeq.get() != sid) return;
                if (firstPartialMs == 0L) {
                    firstPartialMs = SystemClock.elapsedRealtime();
                }
                if (sink != null) sink.onPartial(sid, text);
            }

            @Override
            public void onResult(String text) {
                if (sessionSeq.get() != sid) return;
                finalResultMs = SystemClock.elapsedRealtime();
                state = State.PROCESSING;
                if (sink != null) sink.onResult(sid, text);
            }

            @Override
            public void onError(int code, String message) {
                if (sessionSeq.get() != sid) return;
                // Strictly bump sessionSeq on fallback so failed primary's trailing onState("ended") is ignored!
                if (!retrying.getAndSet(true) && firstFrameMs == 0L && fallback != null && fallback != provider) {
                    synchronized (VoiceSessionController.this) {
                        if (sessionSeq.get() != sid) return;
                        try { provider.stop(); } catch (Throwable ignored) {}
                        long nextSid = sessionSeq.incrementAndGet();
                        state = State.RECOVERING;
                        lastError = "RECOVERING: " + message;
                        activeSpeechProvider = fallback;
                        activeProviderName = fallback.getProviderName();
                        if (sink != null) {
                            sink.onSpeechState(nextSid, "ready", State.RECOVERING, activeProviderName);
                        }
                        startProviderInternal(nextSid, fallback, null, preferOffline, sink);
                    }
                    return;
                }
                state = State.ERROR;
                lastError = message != null ? message : ("code=" + code);
                releaseAudioFocusAndRouting();
                if (sink != null) {
                    sink.onError(sid, code, message);
                    sink.onSpeechState(sid, "ended", State.ERROR, provider.getProviderName());
                }
            }

            @Override
            public void onCaptureStarted(long timestampNs, int sampleRate) {
                if (sessionSeq.get() != sid) return;
                firstFrameMs = SystemClock.elapsedRealtime();
                state = State.LISTENING;
                if (sink != null) sink.onCaptureStarted(sid, timestampNs, sampleRate);
            }

            @Override
            public void onRmsLevel(float rms) {
                if (sessionSeq.get() != sid) return;
                if (sink != null) sink.onRmsLevel(sid, rms);
            }
        });
    }

    public synchronized void stopListening() {
        stopListening(true);
    }

    public synchronized void stopListening(boolean emitEnded) {
        long oldSid = sessionSeq.get();
        sessionSeq.incrementAndGet();
        stopSpeechOnly();
        EventSink sink = activeSink;
        if (state != State.SPEAKING) {
            state = State.IDLE;
            releaseAudioFocusAndRouting();
        }
        if (emitEnded && sink != null) {
            sink.onSpeechState(oldSid, "ended", state, activeProviderName);
        }
    }

    public synchronized void speak(TtsProvider tts, String text, long turnId) {
        Trace.beginSection("nava.tts.speak");
        try {
            stopSpeechOnly();
            activeTtsProvider = tts;
            activeTurnId = turnId;
            state = State.SPEAKING;
            requestAudioFocus();
            if (audioRouter != null) {
                audioRouter.routeToHandsfreeIfConnected();
            }
            if (tts != null) {
                tts.speak(text, turnId);
            }
        } finally {
            Trace.endSection();
        }
    }

    public synchronized void onTtsFinished(long turnId) {
        if (activeTurnId == turnId && state == State.SPEAKING) {
            state = State.IDLE;
            releaseAudioFocusAndRouting();
        }
    }

    public synchronized void stopSpeaking() {
        stopTtsOnly();
        if (state == State.SPEAKING) {
            state = State.IDLE;
            releaseAudioFocusAndRouting();
        }
    }

    public synchronized void releaseAll() {
        long oldSid = sessionSeq.get();
        sessionSeq.incrementAndGet();
        stopSpeechOnly();
        stopTtsOnly();
        releaseAudioFocusAndRouting();
        State prev = state;
        state = State.IDLE;
        EventSink sink = activeSink;
        if (sink != null && (prev == State.LISTENING || prev == State.INITIALIZING || prev == State.READY || prev == State.RECOVERING)) {
            sink.onSpeechState(oldSid, "ended", State.IDLE, activeProviderName);
        }
    }

    public void onHostPause() {
        if (state == State.LISTENING || state == State.INITIALIZING || state == State.READY || state == State.RECOVERING) {
            releaseAll();
        }
    }

    private void stopSpeechOnly() {
        SpeechRecognitionProvider p = activeSpeechProvider;
        if (p != null) {
            try { p.stop(); } catch (Throwable ignored) {}
        }
    }

    private void stopTtsOnly() {
        TtsProvider t = activeTtsProvider;
        if (t != null) {
            try { t.stop(); } catch (Throwable ignored) {}
        }
    }

    private void releaseAudioFocusAndRouting() {
        if (audioRouter != null) {
            try { audioRouter.releaseRouting(); } catch (Throwable ignored) {}
        }
        abandonAudioFocus();
    }

    @SuppressWarnings("deprecation")
    private boolean requestAudioFocus() {
        if (audioManager == null) return false;
        try {
            int res;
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
                res = audioManager.requestAudioFocus(focusRequest);
            } else {
                res = audioManager.requestAudioFocus(
                    focusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
                );
            }
            return res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        } catch (Throwable ignored) {
            return false;
        }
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

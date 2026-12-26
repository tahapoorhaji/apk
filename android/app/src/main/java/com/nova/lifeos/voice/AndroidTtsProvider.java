package com.nova.lifeos.voice;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

public class AndroidTtsProvider implements TtsProvider {

    private final Context context;
    private final Object lock = new Object();
    private TextToSpeech tts;
    private boolean ready = false;
    private String pendingText = null;
    private long pendingTurnId = 0L;
    private boolean persianAvailable = false;
    private String activeEngine = "android-default";
    private volatile PlaybackListener playbackListener;
    private final AtomicLong activeTurnId = new AtomicLong(0L);
    private volatile Locale preferredLocale = new Locale("fa", "IR");

    public AndroidTtsProvider(Context context) {
        this.context = context.getApplicationContext();
        init();
    }

    public void setPreferredLocale(Locale locale) {
        if (locale == null) return;
        this.preferredLocale = locale;
        synchronized (lock) {
            if (ready && tts != null) {
                int res = tts.setLanguage(locale);
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(new Locale(locale.getLanguage()));
                }
            }
        }
    }

    @Override
    public void setPlaybackListener(PlaybackListener listener) {
        this.playbackListener = listener;
    }

    private void init() {
        synchronized (lock) {
            if (tts != null) return;
            tts = new TextToSpeech(context, status -> {
                synchronized (lock) {
                    if (status == TextToSpeech.SUCCESS && tts != null) {
                        activeEngine = tts.getDefaultEngine() != null ? tts.getDefaultEngine() : "android-default";
                        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                            @Override
                            public void onStart(String utteranceId) {
                                long tid = parseTurnId(utteranceId);
                                PlaybackListener l = playbackListener;
                                if (l != null && tid == activeTurnId.get()) l.onStart(tid);
                            }

                            @Override
                            public void onDone(String utteranceId) {
                                long tid = parseTurnId(utteranceId);
                                PlaybackListener l = playbackListener;
                                if (l != null && tid == activeTurnId.get()) l.onComplete(tid);
                            }

                            @Override
                            public void onError(String utteranceId) {
                                long tid = parseTurnId(utteranceId);
                                PlaybackListener l = playbackListener;
                                if (l != null && tid == activeTurnId.get()) l.onError(tid, "خطا در پخش صدای سیستم");
                            }

                            @Override
                            public void onError(String utteranceId, int errorCode) {
                                onError(utteranceId);
                            }
                        });

                        Locale fa = new Locale("fa", "IR");
                        int res = tts.setLanguage(fa);
                        persianAvailable = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED;
                        if (!persianAvailable) {
                            res = tts.setLanguage(new Locale("fa"));
                            persianAvailable = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED;
                        }
                        if (!persianAvailable) {
                            tts.setLanguage(preferredLocale);
                        }
                        tts.setSpeechRate(1.02f);
                        ready = true;
                        if (pendingText != null) {
                            String txt = pendingText;
                            long tid = pendingTurnId;
                            pendingText = null;
                            if (tid == activeTurnId.get()) {
                                tts.speak(txt, TextToSpeech.QUEUE_FLUSH, null, "nava_tts_" + tid);
                            }
                        }
                    } else if (pendingText != null) {
                        long tid = pendingTurnId;
                        pendingText = null;
                        PlaybackListener l = playbackListener;
                        if (l != null && tid == activeTurnId.get()) {
                            l.onError(tid, "موتور صدای سیستم در دسترس نیست.");
                        }
                    }
                }
            });
        }
    }

    private long parseTurnId(String utteranceId) {
        if (utteranceId == null || !utteranceId.startsWith("nava_tts_")) return activeTurnId.get();
        try {
            return Long.parseLong(utteranceId.substring("nava_tts_".length()));
        } catch (Exception e) {
            return activeTurnId.get();
        }
    }

    @Override
    public void speak(String text, long turnId) {
        if (text == null || text.trim().isEmpty()) {
            PlaybackListener l = playbackListener;
            if (l != null) l.onComplete(turnId);
            return;
        }
        activeTurnId.set(turnId);
        synchronized (lock) {
            if (tts == null) init();
            if (ready && tts != null) {
                int r = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nava_tts_" + turnId);
                if (r == TextToSpeech.ERROR) {
                    PlaybackListener l = playbackListener;
                    if (l != null) l.onError(turnId, "خطا در شروع پخش صدای سیستم.");
                }
            } else {
                pendingText = text;
                pendingTurnId = turnId;
            }
        }
    }

    @Override
    public void stop() {
        activeTurnId.incrementAndGet();
        synchronized (lock) {
            pendingText = null;
            if (tts != null) {
                try { tts.stop(); } catch (Throwable ignored) {}
            }
        }
    }

    @Override
    public void shutdown() {
        stop();
        synchronized (lock) {
            if (tts != null) {
                try { tts.shutdown(); } catch (Throwable ignored) {}
                tts = null;
                ready = false;
            }
        }
    }

    @Override
    public boolean hasPersianVoice() {
        return persianAvailable;
    }

    @Override
    public String getActiveEngineName() {
        return activeEngine;
    }

    @Override
    public List<String> getAvailablePersianVoices() {
        List<String> list = new ArrayList<>();
        synchronized (lock) {
            if (tts != null && ready) {
                try {
                    Set<Voice> voices = tts.getVoices();
                    if (voices != null) {
                        for (Voice v : voices) {
                            if (v.getLocale() != null && "fa".equalsIgnoreCase(v.getLocale().getLanguage())) {
                                list.add(v.getName());
                            }
                        }
                    }
                } catch (Exception ignored) {}
            }
        }
        return list;
    }
}

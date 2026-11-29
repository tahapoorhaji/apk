package com.nova.lifeos.voice;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class AndroidTtsProvider implements TtsProvider {

    private final Context context;
    private TextToSpeech tts;
    private boolean ready = false;
    private String pendingText = null;
    private boolean persianAvailable = false;
    private String activeEngine = "android-default";
    private PlaybackListener playbackListener;

    public AndroidTtsProvider(Context context) {
        this.context = context.getApplicationContext();
        init();
    }

    @Override
    public void setPlaybackListener(PlaybackListener listener) {
        this.playbackListener = listener;
    }

    private void init() {
        if (tts != null) return;
        tts = new TextToSpeech(context, status -> {
            if (status == TextToSpeech.SUCCESS && tts != null) {
                activeEngine = tts.getDefaultEngine() != null ? tts.getDefaultEngine() : "android-default";
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {
                        if (playbackListener != null) playbackListener.onStart();
                    }

                    @Override
                    public void onDone(String utteranceId) {
                        if (playbackListener != null) playbackListener.onComplete();
                    }

                    @Override
                    public void onError(String utteranceId) {
                        if (playbackListener != null) playbackListener.onError("خطا در پخش صدای سیستم");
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
                    tts.setLanguage(Locale.getDefault());
                }
                tts.setSpeechRate(1.04f);
                ready = true;
                if (pendingText != null) {
                    String txt = pendingText;
                    pendingText = null;
                    tts.speak(txt, TextToSpeech.QUEUE_FLUSH, null, "nova_tts_" + System.currentTimeMillis());
                }
            }
        });
    }

    @Override
    public void speak(String text) {
        if (text == null || text.trim().isEmpty()) return;
        if (tts == null) init();
        if (ready && tts != null) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nova_tts_" + System.currentTimeMillis());
        } else {
            pendingText = text;
        }
    }

    @Override
    public void stop() {
        if (tts != null) {
            tts.stop();
        }
    }

    @Override
    public void shutdown() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
            ready = false;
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
        return list;
    }
}

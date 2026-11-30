package com.nova.lifeos.voice;

import java.util.List;

public interface TtsProvider {
    interface PlaybackListener {
        void onStart(long turnId);
        void onComplete(long turnId);
        void onError(long turnId, String message);
    }

    void setPlaybackListener(PlaybackListener listener);
    void speak(String text, long turnId);
    void stop();
    void shutdown();
    boolean hasPersianVoice();
    String getActiveEngineName();
    List<String> getAvailablePersianVoices();
}

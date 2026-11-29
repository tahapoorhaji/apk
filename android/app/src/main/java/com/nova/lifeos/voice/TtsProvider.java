package com.nova.lifeos.voice;

import java.util.List;

public interface TtsProvider {
    interface PlaybackListener {
        void onStart();
        void onComplete();
        void onError(String message);
    }

    void setPlaybackListener(PlaybackListener listener);
    void speak(String text);
    void stop();
    void shutdown();
    boolean hasPersianVoice();
    String getActiveEngineName();
    List<String> getAvailablePersianVoices();
}

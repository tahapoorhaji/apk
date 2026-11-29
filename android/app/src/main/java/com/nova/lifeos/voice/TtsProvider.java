package com.nova.lifeos.voice;

import java.util.List;

public interface TtsProvider {
    void speak(String text);
    void stop();
    void shutdown();
    boolean hasPersianVoice();
    String getActiveEngineName();
    List<String> getAvailablePersianVoices();
}

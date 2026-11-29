package com.nova.lifeos.voice;

public interface SpeechRecognitionProvider {
    interface Listener {
        void onState(String state);
        void onPartial(String text);
        void onResult(String text);
        void onError(int code, String message);
    }

    void start(boolean preferOffline, Listener listener);
    void stop();
    void destroy();
    String getProviderName();
}

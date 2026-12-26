package com.nova.lifeos.voice;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

public class AndroidSpeechProvider implements SpeechRecognitionProvider {

    private final Context context;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private SpeechRecognizer speechRecognizer;
    private String lastPartialText = "";
    private Listener activeListener;
    private final AtomicBoolean endedEmitted = new AtomicBoolean(false);
    private final AtomicBoolean captureStartedEmitted = new AtomicBoolean(false);
    private volatile String languageTag = "fa-IR";

    public AndroidSpeechProvider(Context context) {
        this.context = context.getApplicationContext();
    }

    public void setLanguageTag(String tag) {
        this.languageTag = (tag != null && !tag.isEmpty()) ? tag : "fa-IR";
    }

    @Override
    public String getProviderName() {
        return "android-speech";
    }

    @Override
    public void start(boolean preferOffline, Listener listener) {
        mainHandler.post(() -> {
            try {
                lastPartialText = "";
                activeListener = listener;
                endedEmitted.set(false);
                captureStartedEmitted.set(false);

                if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                    listener.onError(-1, "سرویس تشخیص گفتار روی این دستگاه فعال نیست.");
                    emitEndedOnce(listener);
                    return;
                }

                if (speechRecognizer != null) {
                    try { speechRecognizer.destroy(); } catch (Throwable ignored) {}
                    speechRecognizer = null;
                }

                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context);
                speechRecognizer.setRecognitionListener(new RecognitionListener() {
                    @Override
                    public void onReadyForSpeech(Bundle params) {
                        listener.onState("ready");
                    }

                    @Override
                    public void onBeginningOfSpeech() {
                        if (captureStartedEmitted.compareAndSet(false, true)) {
                            listener.onCaptureStarted(System.nanoTime(), 16000);
                        }
                        listener.onState("listening");
                    }

                    @Override
                    public void onRmsChanged(float rmsdB) {
                        if (captureStartedEmitted.compareAndSet(false, true)) {
                            listener.onCaptureStarted(System.nanoTime(), 16000);
                        }
                        float norm = Math.max(0f, Math.min(1f, (rmsdB + 2f) / 12f));
                        listener.onRmsLevel(norm);
                    }

                    @Override
                    public void onBufferReceived(byte[] buffer) {}

                    @Override
                    public void onEndOfSpeech() {
                        listener.onState("processing");
                    }

                    @Override
                    public void onError(int error) {
                        if ((error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH)
                            && !lastPartialText.isEmpty()) {
                            listener.onResult(lastPartialText);
                        } else {
                            listener.onError(error, mapSpeechError(error));
                        }
                        emitEndedOnce(listener);
                    }

                    @Override
                    public void onResults(Bundle results) {
                        ArrayList<String> matches = results != null
                            ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                        if (matches != null && !matches.isEmpty()) {
                            listener.onResult(matches.get(0));
                        } else if (!lastPartialText.isEmpty()) {
                            listener.onResult(lastPartialText);
                        }
                        emitEndedOnce(listener);
                    }

                    @Override
                    public void onPartialResults(Bundle partialResults) {
                        ArrayList<String> partial = partialResults != null
                            ? partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                        if (partial != null && !partial.isEmpty()) {
                            lastPartialText = partial.get(0);
                            listener.onPartial(lastPartialText);
                        }
                    }

                    @Override
                    public void onEvent(int eventType, Bundle params) {}
                });

                Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag);
                intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
                intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
                intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 6500L);
                intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L);
                intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L);
                if (preferOffline) {
                    intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
                }

                speechRecognizer.startListening(intent);
            } catch (Throwable t) {
                VoskSpeechProvider.lastNativeError = "AndroidSpeechProvider: " + t.getClass().getSimpleName() + ": " + t.getMessage();
                listener.onError(-5, "خطا در سرویس گفتار اندروید: " + t.getMessage());
                emitEndedOnce(listener);
            }
        });
    }

    private void emitEndedOnce(Listener listener) {
        if (listener != null && endedEmitted.compareAndSet(false, true)) {
            listener.onState("ended");
        }
    }

    @Override
    public void stop() {
        mainHandler.post(() -> {
            if (speechRecognizer != null) {
                try { speechRecognizer.stopListening(); } catch (Throwable ignored) {}
            }
        });
    }

    @Override
    public void destroy() {
        mainHandler.post(() -> {
            if (speechRecognizer != null) {
                try { speechRecognizer.destroy(); } catch (Throwable ignored) {}
                speechRecognizer = null;
            }
            activeListener = null;
        });
    }

    private String mapSpeechError(int code) {
        switch (code) {
            case SpeechRecognizer.ERROR_AUDIO: return "خطا در دریافت صدا از میکروفون";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: return "دسترسی میکروفون داده نشده";
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: return "نیاز به اینترنت یا دانلود مدل آفلاین است";
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: return "صدایی شنیده نشد، دوباره امتحان کن";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY: return "موتور تشخیص صدا مشغول است";
            default: return "خطا در تشخیص گفتار";
        }
    }
}

package com.nova.lifeos.voice;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.util.LruCache;

import com.getcapacitor.JSObject;
import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;

public class SherpaTtsProvider implements TtsProvider {

    private static final short[] END_OF_STREAM = new short[0];

    private final Context context;
    private final ExecutorService synthExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService playExecutor = Executors.newSingleThreadExecutor();
    private static volatile OfflineTts cachedTts;
    private static final LruCache<String, short[]> pcmCache = new LruCache<>(40);
    private volatile AudioTrack activeTrack;
    private final AtomicLong activeTurnId = new AtomicLong(0L);
    private volatile BlockingQueue<short[]> activeQueue;
    private PlaybackListener playbackListener;

    private volatile int lastSampleRate = 0;
    private volatile int lastSampleCount = 0;
    private volatile String lastError = "";

    public SherpaTtsProvider(Context context) {
        this.context = context.getApplicationContext();
    }

    @Override
    public void setPlaybackListener(PlaybackListener listener) {
        this.playbackListener = listener;
    }

    public static synchronized void resetEngine() {
        if (cachedTts != null) {
            try {
                cachedTts.release();
            } catch (Throwable ignored) {}
            cachedTts = null;
        }
        pcmCache.evictAll();
    }

    public void warmUp() {
        if (cachedTts != null || !SherpaTtsModelManager.isInstalled(context)) return;
        synthExecutor.execute(() -> {
            try {
                ensureInitialized();
            } catch (Throwable ignored) {}
        });
    }

    private synchronized void ensureInitialized() {
        if (cachedTts != null) return;

        File onnx = SherpaTtsModelManager.findOnnxFile(context);
        File tokens = SherpaTtsModelManager.findTokensFile(context);
        File espeak = SherpaTtsModelManager.findEspeakDataDir(context);

        if (onnx == null || !onnx.exists() || onnx.length() < 100_000) {
            throw new IllegalStateException("فایل مدل صوتی (.onnx) یافت نشد یا ناقص است.");
        }
        if (tokens == null || !tokens.exists() || tokens.length() == 0) {
            throw new IllegalStateException("فایل tokens.txt یافت نشد.");
        }
        if (espeak == null || !espeak.exists() || !new File(espeak, "phontab").exists()) {
            throw new IllegalStateException("پوشه espeak-ng-data (شامل phontab) یافت نشد.");
        }

        OfflineTtsVitsModelConfig vitsConfig = new OfflineTtsVitsModelConfig();
        vitsConfig.setModel(onnx.getAbsolutePath());
        vitsConfig.setTokens(tokens.getAbsolutePath());
        vitsConfig.setDataDir(espeak.getAbsolutePath());
        vitsConfig.setLexicon("");
        vitsConfig.setDictDir("");
        vitsConfig.setNoiseScale(0.667f);
        vitsConfig.setNoiseScaleW(0.8f);
        vitsConfig.setLengthScale(1.0f);

        int threads = Math.min(4, Math.max(2, Runtime.getRuntime().availableProcessors() / 2));
        OfflineTtsModelConfig modelConfig = new OfflineTtsModelConfig();
        modelConfig.setVits(vitsConfig);
        modelConfig.setNumThreads(threads);
        modelConfig.setDebug(false);
        modelConfig.setProvider("cpu");

        OfflineTtsConfig config = new OfflineTtsConfig();
        config.setModel(modelConfig);
        config.setMaxNumSentences(1);

        cachedTts = new OfflineTts(null, config);
        lastSampleRate = cachedTts.sampleRate();
    }

    public static String sanitizePersianForTts(String raw) {
        if (raw == null) return "";
        String normalized = raw
            .replace('ي', 'ی')
            .replace('ك', 'ک')
            .replace('ة', 'ه')
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('\u200c', ' ');

        StringBuilder sb = new StringBuilder(normalized.length());
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (c >= '۰' && c <= '۹') {
                sb.append((char) ('0' + (c - '۰')));
            } else if (c >= '٠' && c <= '٩') {
                sb.append((char) ('0' + (c - '٠')));
            } else if (
                (c >= '\u0600' && c <= '\u06FF') ||
                (c >= 'a' && c <= 'z') ||
                (c >= 'A' && c <= 'Z') ||
                (c >= '0' && c <= '9') ||
                c == ' ' || c == '.' || c == ',' || c == '،' ||
                c == '!' || c == '?' || c == '؟' || c == ':' || c == '\n'
            ) {
                sb.append(c);
            } else if (c == '\r' || c == '\t') {
                sb.append(' ');
            }
        }
        String clean = sb.toString().replaceAll("[ \\t]+", " ").trim();
        clean = replaceAsciiDigitsWithPersianWords(clean);
        return clean.isEmpty() ? "سلام" : clean;
    }

    private static List<String> splitIntoClauses(String text) {
        String[] rawParts = text.split("(?<=[.؟!،\\n])\\s*");
        List<String> clauses = new ArrayList<>();
        for (String p : rawParts) {
            String trimmed = p.trim();
            if (trimmed.isEmpty()) continue;
            String[] words = trimmed.split("\\s+");
            int firstLimit = clauses.isEmpty() ? 5 : 8;
            if (words.length <= firstLimit) {
                clauses.add(trimmed);
            } else {
                StringBuilder chunk = new StringBuilder();
                int limit = firstLimit;
                int count = 0;
                for (int i = 0; i < words.length; i++) {
                    if (chunk.length() > 0) chunk.append(' ');
                    chunk.append(words[i]);
                    count++;
                    if (count >= limit || i == words.length - 1) {
                        clauses.add(chunk.toString());
                        chunk.setLength(0);
                        count = 0;
                        limit = 8;
                    }
                }
            }
        }
        if (clauses.isEmpty()) clauses.add(text);
        return clauses;
    }

    @Override
    public void speak(String text, long turnId) {
        if (text == null || text.trim().isEmpty()) return;
        stopInternal();
        activeTurnId.set(turnId);

        final String sanitized = sanitizePersianForTts(text);
        final List<String> clauses = splitIntoClauses(sanitized);
        final BlockingQueue<short[]> queue = new LinkedBlockingQueue<>();
        activeQueue = queue;

        // Producer: تولید موازی قطعات صوتی به ترتیب جمله
        synthExecutor.execute(() -> {
            try {
                lastError = "";
                ensureInitialized();
                if (cachedTts == null || activeTurnId.get() != turnId) {
                    queue.offer(END_OF_STREAM);
                    return;
                }

                int totalSamples = 0;
                String activeVoice = SherpaTtsModelManager.getActiveVoiceId(context);
                for (String clause : clauses) {
                    if (activeTurnId.get() != turnId) break;
                    String cacheKey = activeVoice + "|" + clause;
                    short[] cachedPcm = pcmCache.get(cacheKey);
                    if (cachedPcm != null && cachedPcm.length > 0) {
                        totalSamples += cachedPcm.length;
                        queue.offer(cachedPcm);
                        continue;
                    }

                    GeneratedAudio audio = cachedTts.generate(clause, 0, 1.0f);
                    if (activeTurnId.get() != turnId) break;
                    if (audio == null) continue;

                    float[] samples = audio.getSamples();
                    if (samples == null || samples.length == 0) continue;

                    totalSamples += samples.length;
                    short[] pcm = new short[samples.length];
                    for (int i = 0; i < samples.length; i++) {
                        float s = Math.max(-1.0f, Math.min(1.0f, samples[i]));
                        pcm[i] = (short) (s * 32767.0f);
                    }
                    if (clause.length() <= 65) {
                        pcmCache.put(cacheKey, pcm);
                    }
                    queue.offer(pcm);
                }

                lastSampleCount = totalSamples;
                if (totalSamples == 0 && activeTurnId.get() == turnId) {
                    lastError = "خروجی صوتی خالی تولید شد (samples=0).";
                    if (playbackListener != null) playbackListener.onError(turnId, lastError);
                }
            } catch (Throwable t) {
                lastError = t.getClass().getSimpleName() + ": " + t.getMessage();
                if (playbackListener != null && activeTurnId.get() == turnId) {
                    playbackListener.onError(turnId, "خطا در پخش صدای فارسی: " + lastError);
                }
            } finally {
                queue.offer(END_OF_STREAM);
            }
        });

        // Consumer: پخش فوری قطعه اول (<400ms) روی AudioTrack
        playExecutor.execute(() -> {
            AudioTrack track = null;
            long totalFramesWritten = 0L;
            int sampleRate = 22050;
            boolean started = false;

            try {
                while (activeTurnId.get() == turnId) {
                    short[] pcm = queue.take();
                    if (pcm == END_OF_STREAM || activeTurnId.get() != turnId) break;

                    if (track == null) {
                        sampleRate = lastSampleRate > 0 ? lastSampleRate : 22050;
                        int minBuf = AudioTrack.getMinBufferSize(
                            sampleRate,
                            AudioFormat.CHANNEL_OUT_MONO,
                            AudioFormat.ENCODING_PCM_16BIT
                        );
                        int bufSize = Math.max(minBuf * 2, 8192);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            int usage = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                                ? AudioAttributes.USAGE_ASSISTANT
                                : AudioAttributes.USAGE_MEDIA;
                            track = new AudioTrack.Builder()
                                .setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(usage)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build())
                                .setAudioFormat(new AudioFormat.Builder()
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .setSampleRate(sampleRate)
                                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                    .build())
                                .setBufferSizeInBytes(bufSize)
                                .setTransferMode(AudioTrack.MODE_STREAM)
                                .build();
                        } else {
                            track = new AudioTrack(
                                AudioManager.STREAM_MUSIC,
                                sampleRate,
                                AudioFormat.CHANNEL_OUT_MONO,
                                AudioFormat.ENCODING_PCM_16BIT,
                                bufSize,
                                AudioTrack.MODE_STREAM
                            );
                        }
                        activeTrack = track;
                        track.play();
                        started = true;
                        if (playbackListener != null && activeTurnId.get() == turnId) {
                            playbackListener.onStart(turnId);
                        }
                    }

                    int offset = 0;
                    int chunkSize = 2048;
                    while (offset < pcm.length && activeTurnId.get() == turnId) {
                        int toWrite = Math.min(chunkSize, pcm.length - offset);
                        int written = track.write(pcm, offset, toWrite);
                        if (written <= 0) break;
                        offset += written;
                        totalFramesWritten += written;
                    }
                }

                if (track != null && started && activeTurnId.get() == turnId) {
                    long maxWaitMs = (long) ((totalFramesWritten * 1000.0) / sampleRate) + 500L;
                    long waitStart = System.currentTimeMillis();
                    while (activeTurnId.get() == turnId && track.getPlaybackHeadPosition() < totalFramesWritten) {
                        if (System.currentTimeMillis() - waitStart > maxWaitMs) break;
                        try {
                            Thread.sleep(35);
                        } catch (InterruptedException ignored) {
                            break;
                        }
                    }
                    if (playbackListener != null && activeTurnId.get() == turnId) {
                        playbackListener.onComplete(turnId);
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (track != null) {
                    try {
                        track.stop();
                        track.release();
                    } catch (Exception ignored) {}
                }
                if (activeTrack == track) {
                    activeTrack = null;
                }
            }
        });
    }

    @Override
    public void stop() {
        activeTurnId.incrementAndGet();
        stopInternal();
    }

    private void stopInternal() {
        BlockingQueue<short[]> q = activeQueue;
        if (q != null) {
            q.clear();
            q.offer(END_OF_STREAM);
            activeQueue = null;
        }
        AudioTrack track = activeTrack;
        if (track != null) {
            try {
                track.pause();
                track.flush();
                track.stop();
                track.release();
            } catch (Exception ignored) {}
            activeTrack = null;
        }
    }

    private static String replaceAsciiDigitsWithPersianWords(String input) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < input.length()) {
            char c = input.charAt(i);
            if (c >= '0' && c <= '9') {
                int j = i;
                while (j < input.length() && input.charAt(j) >= '0' && input.charAt(j) <= '9') {
                    j++;
                }
                String numStr = input.substring(i, j);
                if (numStr.length() <= 6) {
                    try {
                        out.append(numberToPersianWords(Integer.parseInt(numStr)));
                    } catch (Exception e) {
                        out.append(numStr);
                    }
                } else {
                    for (int k = 0; k < numStr.length(); k++) {
                        out.append(digitWord(numStr.charAt(k) - '0')).append(' ');
                    }
                }
                i = j;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString().replaceAll("\\s+", " ").trim();
    }

    private static String digitWord(int d) {
        String[] w = {"صفر", "یک", "دو", "سه", "چهار", "پنج", "شش", "هفت", "هشت", "نه"};
        return (d >= 0 && d <= 9) ? w[d] : "";
    }

    private static String numberToPersianWords(int n) {
        if (n == 0) return "صفر";
        String[] units = {"", "یک", "دو", "سه", "چهار", "پنج", "شش", "هفت", "هشت", "نه",
            "ده", "یازده", "دوازده", "سیزده", "چهارده", "پانزده", "شانزده", "هفده", "هجده", "نوزده"};
        String[] tens = {"", "", "بیست", "سی", "چهل", "پنجاه", "شصت", "هفتاد", "هشتاد", "نود"};
        String[] hundreds = {"", "صد", "دویست", "سیصد", "چهارصد", "پانصد", "ششصد", "هفتصد", "هشتصد", "نهصد"};

        StringBuilder sb = new StringBuilder();
        if (n >= 1000) {
            int th = n / 1000;
            sb.append(th == 1 ? "هزار" : numberToPersianWords(th) + " هزار");
            n %= 1000;
            if (n > 0) sb.append(" و ");
        }
        if (n >= 100) {
            sb.append(hundreds[n / 100]);
            n %= 100;
            if (n > 0) sb.append(" و ");
        }
        if (n >= 20) {
            sb.append(tens[n / 10]);
            n %= 10;
            if (n > 0) sb.append(" و ");
        }
        if (n > 0) {
            sb.append(units[n]);
        }
        return sb.toString();
    }

    public JSObject getDiagnostics() {
        File onnx = SherpaTtsModelManager.findOnnxFile(context);
        File tokens = SherpaTtsModelManager.findTokensFile(context);
        File espeak = SherpaTtsModelManager.findEspeakDataDir(context);
        File phontab = espeak != null ? new File(espeak, "phontab") : null;

        JSObject diag = new JSObject();
        diag.put("aarVersion", "1.12.21");
        diag.put("installed", SherpaTtsModelManager.isInstalled(context));
        diag.put("modelPath", onnx != null ? onnx.getAbsolutePath() : "missing");
        diag.put("modelSizeBytes", onnx != null ? onnx.length() : 0);
        diag.put("tokensPath", tokens != null ? tokens.getAbsolutePath() : "missing");
        diag.put("tokensSizeBytes", tokens != null ? tokens.length() : 0);
        diag.put("dataDir", espeak != null ? espeak.getAbsolutePath() : "missing");
        diag.put("phontabExists", phontab != null && phontab.exists());
        diag.put("phontabSizeBytes", phontab != null ? phontab.length() : 0);
        diag.put("sampleRate", lastSampleRate);
        diag.put("lastSampleCount", lastSampleCount);
        diag.put("lastError", lastError);
        return diag;
    }

    @Override
    public void shutdown() {
        stop();
        synthExecutor.shutdownNow();
        playExecutor.shutdownNow();
    }

    public synchronized void resetModel() {
        stop();
        if (cachedTts != null) {
            try {
                cachedTts.release();
            } catch (Exception ignored) {}
            cachedTts = null;
        }
    }

    @Override
    public boolean hasPersianVoice() {
        return SherpaTtsModelManager.isInstalled(context);
    }

    @Override
    public String getActiveEngineName() {
        return "sherpa-onnx-piper-fa";
    }

    @Override
    public List<String> getAvailablePersianVoices() {
        return hasPersianVoice()
            ? Collections.singletonList("fa_IR-piper-medium")
            : Collections.emptyList();
    }
}

package com.nova.lifeos.voice;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class VoskModelManager {

    public static final String MODEL_FA_042 = "vosk-fa-0.42";
    public static final String MODEL_FA_05 = "vosk-fa-0.5";
    public static final String MODEL_SHENAVA = "shenava-koochik";

    public static final String VOSK_FA_042_URL =
        "https://alphacephei.com/vosk/models/vosk-model-small-fa-0.42.zip";
    public static final String VOSK_FA_05_URL =
        "https://alphacephei.com/vosk/models/vosk-model-small-fa-0.5.zip";
    public static final String SHENAVA_MODEL_URL =
        "https://huggingface.co/mah92/sherpa-onnx-nemo-ctc-fa-shenava-koochik-v1.0-non-streaming-int8-2026-06-26/resolve/main/model.int8.onnx";
    public static final String SHENAVA_TOKENS_URL =
        "https://huggingface.co/mah92/sherpa-onnx-nemo-ctc-fa-shenava-koochik-v1.0-non-streaming-int8-2026-06-26/resolve/main/tokens.txt";
    public static final String SILERO_VAD_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx";

    private static final String PREFS_NAME = "nova_model_prefs";
    private static final String KEY_ACTIVE_STT = "active_stt_model_id";

    public interface DownloadCallback {
        void onProgress(int percent, long downloadedBytes, long totalBytes, String status);
        void onComplete(boolean success, String message);
    }

    private VoskModelManager() {}

    public static File getNovaModelsBaseDir(Context context) {
        File ext = context.getExternalFilesDir("nova_models");
        if (ext != null) return ext;
        return new File(context.getFilesDir(), "nova_models");
    }

    public static File getSttRoot(Context context) {
        return new File(getNovaModelsBaseDir(context), "stt");
    }

    public static String normalizeModelId(String modelId) {
        if (MODEL_FA_05.equalsIgnoreCase(modelId)) return MODEL_FA_05;
        if (MODEL_SHENAVA.equalsIgnoreCase(modelId)) return MODEL_SHENAVA;
        return MODEL_FA_042;
    }

    public static String getActiveModelId(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String saved = prefs.getString(KEY_ACTIVE_STT, MODEL_FA_042);
        return normalizeModelId(saved);
    }

    public static boolean setActiveModelId(Context context, String modelId) {
        String id = normalizeModelId(modelId);
        if (!isModelInstalled(context, id)) return false;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_ACTIVE_STT, id).apply();
        VoskSpeechProvider.clearCachedModel();
        return true;
    }

    public static File getModelDir(Context context, String modelId) {
        String id = normalizeModelId(modelId);
        File persistentDir = new File(getSttRoot(context), id);
        if (hasValidVoskFiles(persistentDir)) return persistentDir;

        // Backward compatibility with legacy v8.0 path
        if (MODEL_FA_042.equals(id)) {
            File legacyExt = context.getExternalFilesDir("models");
            if (legacyExt != null) {
                File legacyDir = new File(legacyExt, "vosk-fa");
                if (hasValidVoskFiles(legacyDir)) return legacyDir;
            }
            File legacyInt = new File(new File(context.getFilesDir(), "models"), "vosk-fa");
            if (hasValidVoskFiles(legacyInt)) return legacyInt;
        }
        return persistentDir;
    }

    public static File getVoskModelDir(Context context) {
        return getModelDir(context, getActiveModelId(context));
    }

    private static boolean hasValidVoskFiles(File dir) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return false;
        File amDir = new File(dir, "am");
        File confDir = new File(dir, "conf");
        File[] amFiles = amDir.listFiles();
        return amDir.exists() && confDir.exists() && amFiles != null && amFiles.length > 0;
    }

    public static boolean isModelInstalled(Context context) {
        return isModelInstalled(context, getActiveModelId(context))
            || isModelInstalled(context, MODEL_FA_042)
            || isModelInstalled(context, MODEL_FA_05);
    }

    public static boolean isModelInstalled(Context context, String modelId) {
        String id = normalizeModelId(modelId);
        File dir = getModelDir(context, id);
        if (MODEL_SHENAVA.equals(id)) {
            return dir != null && dir.exists()
                && new File(dir, "model.int8.onnx").length() > 10_000_000L
                && new File(dir, "tokens.txt").length() > 5_000L;
        }
        return hasValidVoskFiles(dir);
    }

    public static double getInstalledSizeMb(Context context) {
        return getInstalledSizeMb(context, getActiveModelId(context));
    }

    public static double getInstalledSizeMb(Context context, String modelId) {
        File dir = getModelDir(context, modelId);
        if (!dir.exists()) return 0;
        long bytes = folderSize(dir);
        return Math.round((bytes / (1024.0 * 1024.0)) * 10.0) / 10.0;
    }

    public static boolean deleteModels(Context context) {
        boolean a = deleteRecursive(getSttRoot(context));
        File legacyExt = context.getExternalFilesDir("models");
        boolean b = legacyExt != null && deleteRecursive(new File(legacyExt, "vosk-fa"));
        boolean c = deleteRecursive(new File(new File(context.getFilesDir(), "models"), "vosk-fa"));
        VoskSpeechProvider.clearCachedModel();
        return a || b || c;
    }

    public static boolean deleteModel(Context context, String modelId) {
        String id = normalizeModelId(modelId);
        File dir = getModelDir(context, id);
        boolean deleted = deleteRecursive(dir);
        if (id.equals(getActiveModelId(context))) {
            VoskSpeechProvider.clearCachedModel();
        }
        return deleted;
    }

    public static void downloadAndInstall(Context context, DownloadCallback callback) {
        downloadAndInstall(context, getActiveModelId(context), callback);
    }

    public static void downloadAndInstall(Context context, String modelId, DownloadCallback callback) {
        final String id = normalizeModelId(modelId);
        if (MODEL_SHENAVA.equals(id)) {
            downloadShenavaBundle(context, callback);
            return;
        }
        final String downloadUrl = MODEL_FA_05.equals(id) ? VOSK_FA_05_URL : VOSK_FA_042_URL;

        new Thread(() -> {
            File sttRoot = getSttRoot(context);
            if (!sttRoot.exists()) sttRoot.mkdirs();

            File zipFile = new File(sttRoot, id + "-tmp.zip");
            File tempExtract = new File(sttRoot, id + "-tmp");
            File targetDir = new File(sttRoot, id);

            HttpURLConnection conn = null;
            try {
                callback.onProgress(0, 0, 0, "connecting");
                URL url = new URL(downloadUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setInstanceFollowRedirects(true);
                conn.connect();

                if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                    callback.onComplete(false, "خطا در اتصال به سرور دانلود (" + conn.getResponseCode() + ")");
                    return;
                }

                long totalBytes = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    ? conn.getContentLengthLong()
                    : conn.getContentLength();
                long downloaded = 0;
                int lastPercent = -1;

                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     FileOutputStream out = new FileOutputStream(zipFile)) {
                    byte[] buffer = new byte[16384];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                        downloaded += read;
                        int pct = totalBytes > 0 ? (int) ((downloaded * 90) / totalBytes) : 45;
                        if (pct != lastPercent) {
                            lastPercent = pct;
                            callback.onProgress(pct, downloaded, totalBytes, "downloading");
                        }
                    }
                }

                callback.onProgress(92, downloaded, totalBytes, "extracting");
                deleteRecursive(tempExtract);
                tempExtract.mkdirs();

                try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(zipFile)))) {
                    ZipEntry entry;
                    byte[] buffer = new byte[16384];
                    String canonicalRoot = tempExtract.getCanonicalPath() + File.separator;

                    while ((entry = zis.getNextEntry()) != null) {
                        File outFile = new File(tempExtract, entry.getName());
                        if (!outFile.getCanonicalPath().startsWith(canonicalRoot)) {
                            throw new SecurityException("Zip path traversal blocked");
                        }
                        if (entry.isDirectory()) {
                            outFile.mkdirs();
                        } else {
                            File parent = outFile.getParentFile();
                            if (parent != null && !parent.exists()) parent.mkdirs();
                            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                                int len;
                                while ((len = zis.read(buffer)) > 0) {
                                    fos.write(buffer, 0, len);
                                }
                            }
                        }
                        zis.closeEntry();
                    }
                }

                File sourceRoot = tempExtract;
                File[] children = tempExtract.listFiles();
                if (children != null && children.length == 1 && children[0].isDirectory()) {
                    sourceRoot = children[0];
                }

                deleteRecursive(targetDir);
                if (!sourceRoot.renameTo(targetDir)) {
                    callback.onComplete(false, "خطا در ذخیره‌سازی مدل استخراج‌شده");
                    return;
                }

                deleteRecursive(tempExtract);
                zipFile.delete();
                setActiveModelId(context, id);
                callback.onProgress(100, downloaded, totalBytes, "ready");
                callback.onComplete(true, "مدل آفلاین فارسی با موفقیت نصب و فعال شد.");
            } catch (Exception e) {
                deleteRecursive(tempExtract);
                zipFile.delete();
                callback.onComplete(false, "خطا در دانلود مدل آفلاین: " + e.getMessage());
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    private static void downloadShenavaBundle(Context context, DownloadCallback callback) {
        new Thread(() -> {
            File targetDir = new File(getSttRoot(context), MODEL_SHENAVA);
            if (!targetDir.exists()) targetDir.mkdirs();
            File tokensFile = new File(targetDir, "tokens.txt");
            File vadFile = new File(targetDir, "silero_vad.onnx");
            File modelFile = new File(targetDir, "model.int8.onnx");
            try {
                callback.onProgress(2, 0, 0, "connecting");
                downloadWithRedirects(SHENAVA_TOKENS_URL, tokensFile, null);
                callback.onProgress(8, 0, 0, "downloading");
                downloadWithRedirects(SILERO_VAD_URL, vadFile, null);
                callback.onProgress(14, 0, 0, "downloading");
                downloadWithRedirects(SHENAVA_MODEL_URL, modelFile, (done, total) -> {
                    int pct = total > 0 ? 14 + (int) ((done * 84) / total) : 55;
                    callback.onProgress(Math.min(98, pct), done, total, "downloading");
                });
                if (modelFile.length() < 10_000_000L || tokensFile.length() < 5_000L) {
                    throw new IllegalStateException("فایل‌های مدل شنوا کوچیک ناقص دانلود شدند.");
                }
                setActiveModelId(context, MODEL_SHENAVA);
                callback.onProgress(100, modelFile.length(), modelFile.length(), "ready");
                callback.onComplete(true, "مدل شنوا کوچیک INT8 + Silero VAD با موفقیت نصب شد.");
            } catch (Exception e) {
                deleteRecursive(targetDir);
                callback.onComplete(false, "خطا در دانلود مدل شنوا کوچیک: " + e.getMessage());
            }
        }).start();
    }

    private interface ByteProgressListener {
        void onBytes(long downloaded, long total);
    }

    private static void downloadWithRedirects(String urlStr, File dest, ByteProgressListener progress) throws Exception {
        String currentUrl = urlStr;
        HttpURLConnection conn = null;
        try {
            for (int hop = 0; hop < 8; hop++) {
                URL url = new URL(currentUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(20000);
                conn.setReadTimeout(60000);
                conn.setRequestProperty("User-Agent", "NOVA-OS-Android/1.0");
                conn.connect();

                int code = conn.getResponseCode();
                if (code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307
                    || code == 308) {
                    String location = conn.getHeaderField("Location");
                    conn.disconnect();
                    conn = null;
                    if (location == null || location.isEmpty()) {
                        throw new IllegalStateException("Redirect without Location header (HTTP " + code + ")");
                    }
                    currentUrl = new URL(url, location).toString();
                    continue;
                }

                if (code != HttpURLConnection.HTTP_OK) {
                    throw new IllegalStateException("HTTP " + code + " برای " + url.getHost());
                }

                long totalBytes = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    ? conn.getContentLengthLong()
                    : conn.getContentLength();
                long downloaded = 0;
                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     FileOutputStream out = new FileOutputStream(dest)) {
                    byte[] buf = new byte[32768];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        out.write(buf, 0, n);
                        downloaded += n;
                        if (progress != null) progress.onBytes(downloaded, totalBytes);
                    }
                }
                return;
            }
            throw new IllegalStateException("تعداد ریدایرکت‌ها بیش از حد مجاز بود.");
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static long folderSize(File dir) {
        long sum = 0;
        File[] files = dir.listFiles();
        if (files == null) return 0;
        for (File f : files) {
            sum += f.isDirectory() ? folderSize(f) : f.length();
        }
        return sum;
    }

    private static boolean deleteRecursive(File file) {
        if (file == null || !file.exists()) return true;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File c : children) deleteRecursive(c);
            }
        }
        return file.delete();
    }
}

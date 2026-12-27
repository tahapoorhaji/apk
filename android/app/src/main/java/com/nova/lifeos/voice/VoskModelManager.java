package com.nova.lifeos.voice;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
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
    public static final String SHENAVA_MODEL_MIRROR_URL =
        "https://hf-mirror.com/mah92/sherpa-onnx-nemo-ctc-fa-shenava-koochik-v1.0-non-streaming-int8-2026-06-26/resolve/main/model.int8.onnx";
    public static final String SHENAVA_TOKENS_URL =
        "https://huggingface.co/mah92/sherpa-onnx-nemo-ctc-fa-shenava-koochik-v1.0-non-streaming-int8-2026-06-26/resolve/main/tokens.txt";
    public static final String SHENAVA_TOKENS_MIRROR_URL =
        "https://hf-mirror.com/mah92/sherpa-onnx-nemo-ctc-fa-shenava-koochik-v1.0-non-streaming-int8-2026-06-26/resolve/main/tokens.txt";

    private static final String PREFS_NAME = "nova_model_prefs";
    private static final String KEY_ACTIVE_STT = "active_stt_model_id";
    private static final long PROGRESS_THROTTLE_MS = 150L;

    public interface DownloadCallback {
        void onProgress(int percent, long downloadedBytes, long totalBytes, String status);
        void onComplete(boolean success, String message);
    }

    public interface ByteProgressListener {
        void onBytes(long downloaded, long total);
    }

    private VoskModelManager() {}

    /**
     * Unified model storage root keeping "nova_models" so previously downloaded models
     * on existing devices are recognized immediately with zero re-download.
     */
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
        return normalizeModelId(prefs.getString(KEY_ACTIVE_STT, MODEL_FA_042));
    }

    public static boolean setActiveModelId(Context context, String modelId) {
        String id = normalizeModelId(modelId);
        if (!isModelInstalled(context, id)) return false;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_ACTIVE_STT, id).apply();
        VoskSpeechProvider.clearCachedModel();
        SherpaSttProvider.clearCachedModel();
        return true;
    }

    public static File getModelDir(Context context, String modelId) {
        String id = normalizeModelId(modelId);
        File persistentDir = new File(getSttRoot(context), id);
        if (MODEL_SHENAVA.equals(id)) {
            return persistentDir;
        }
        if (hasValidVoskFiles(persistentDir)) return persistentDir;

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
        String active = getActiveModelId(context);
        if (!MODEL_SHENAVA.equals(active) && isModelInstalled(context, active)) {
            return getModelDir(context, active);
        }
        if (isModelInstalled(context, MODEL_FA_042)) return getModelDir(context, MODEL_FA_042);
        if (isModelInstalled(context, MODEL_FA_05)) return getModelDir(context, MODEL_FA_05);
        return new File(getSttRoot(context), MODEL_FA_042);
    }

    private static boolean hasValidVoskFiles(File dir) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return false;
        File amDir = new File(dir, "am");
        File confDir = new File(dir, "conf");
        File[] amFiles = amDir.listFiles();
        return amDir.exists() && confDir.exists() && amFiles != null && amFiles.length > 0;
    }

    private static boolean hasValidShenavaFiles(File dir) {
        return dir != null && dir.exists()
            && new File(dir, "model.int8.onnx").length() > 50_000_000L
            && new File(dir, "tokens.txt").length() > 5_000L;
    }

    public static boolean isModelInstalled(Context context) {
        return isModelInstalled(context, getActiveModelId(context))
            || isModelInstalled(context, MODEL_SHENAVA)
            || isModelInstalled(context, MODEL_FA_042)
            || isModelInstalled(context, MODEL_FA_05);
    }

    public static boolean isModelInstalled(Context context, String modelId) {
        String id = normalizeModelId(modelId);
        File dir = getModelDir(context, id);
        if (MODEL_SHENAVA.equals(id)) {
            return hasValidShenavaFiles(dir);
        }
        return hasValidVoskFiles(dir);
    }

    public static long getInstalledBytes(Context context, String modelId) {
        File dir = getModelDir(context, modelId);
        if (!dir.exists()) return 0L;
        return folderSize(dir);
    }

    public static long getAllSttBytes(Context context) {
        return folderSize(getSttRoot(context));
    }

    public static boolean deleteModels(Context context) {
        boolean a = deleteRecursive(getSttRoot(context));
        File legacyExt = context.getExternalFilesDir("models");
        boolean b = legacyExt != null && deleteRecursive(new File(legacyExt, "vosk-fa"));
        boolean c = deleteRecursive(new File(new File(context.getFilesDir(), "models"), "vosk-fa"));
        VoskSpeechProvider.clearCachedModel();
        SherpaSttProvider.clearCachedModel();
        return a || b || c;
    }

    public static boolean deleteModel(Context context, String modelId) {
        String id = normalizeModelId(modelId);
        File dir = getModelDir(context, id);
        boolean deleted = deleteRecursive(dir);
        if (id.equals(getActiveModelId(context))) {
            VoskSpeechProvider.clearCachedModel();
            SherpaSttProvider.clearCachedModel();
        }
        return deleted;
    }

    /**
     * Synchronous install intended for WorkManager background execution.
     */
    public static boolean downloadAndInstallSync(
        Context context,
        String modelId,
        String[] primaryMirrors,
        String[] secondaryMirrors,
        AtomicBoolean cancelled,
        DownloadCallback callback
    ) {
        final String id = normalizeModelId(modelId);
        if (MODEL_SHENAVA.equals(id)) {
            String[] modelUrls = (primaryMirrors != null && primaryMirrors.length > 0)
                ? primaryMirrors : new String[]{ SHENAVA_MODEL_URL, SHENAVA_MODEL_MIRROR_URL };
            String[] tokenUrls = (secondaryMirrors != null && secondaryMirrors.length > 0)
                ? secondaryMirrors : new String[]{ SHENAVA_TOKENS_URL, SHENAVA_TOKENS_MIRROR_URL };
            return downloadShenavaBundleSync(context, modelUrls, tokenUrls, cancelled, callback);
        }

        final String[] mirrorUrls = (primaryMirrors != null && primaryMirrors.length > 0)
            ? primaryMirrors
            : (MODEL_FA_05.equals(id) ? new String[]{ VOSK_FA_05_URL } : new String[]{ VOSK_FA_042_URL });

        File sttRoot = getSttRoot(context);
        if (!sttRoot.exists()) sttRoot.mkdirs();

        File zipFile = new File(sttRoot, id + "-tmp.zip");
        File tempExtract = new File(sttRoot, id + "-tmp");
        File targetDir = new File(sttRoot, id);

        try {
            if (callback != null) callback.onProgress(0, 0, 0, "connecting");
            final int[] lastPct = { -1 };
            final long[] lastEmit = { 0L };

            long downloaded = downloadFileWithMirrors(
                mirrorUrls,
                zipFile,
                20_000_000L,
                cancelled,
                (done, total) -> {
                    int pct = total > 0 ? (int) ((done * 90) / total) : 45;
                    long now = SystemClock.elapsedRealtime();
                    if (pct != lastPct[0] && (now - lastEmit[0] >= PROGRESS_THROTTLE_MS || pct >= 90)) {
                        lastPct[0] = pct;
                        lastEmit[0] = now;
                        if (callback != null) callback.onProgress(pct, done, total, "downloading");
                    }
                }
            );

            if (cancelled != null && cancelled.get()) {
                throw new InterruptedException("دانلود لغو شد.");
            }
            if (callback != null) callback.onProgress(92, downloaded, downloaded, "extracting");

            deleteRecursive(tempExtract);
            tempExtract.mkdirs();
            unzipSafe(zipFile, tempExtract, cancelled);

            File sourceRoot = tempExtract;
            File[] children = tempExtract.listFiles();
            if (children != null && children.length == 1 && children[0].isDirectory()) {
                sourceRoot = children[0];
            }

            if (!hasValidVoskFiles(sourceRoot)) {
                throw new IllegalStateException("فایل‌های مدل ناقص استخراج شدند.");
            }

            atomicSwapDir(sourceRoot, targetDir);
            setActiveModelId(context, id);
            if (callback != null) {
                callback.onProgress(100, downloaded, downloaded, "ready");
                callback.onComplete(true, "مدل آفلاین فارسی با موفقیت نصب و فعال شد.");
            }
            return true;
        } catch (Exception e) {
            if (callback != null) {
                callback.onComplete(false, e.getMessage() != null ? e.getMessage() : "خطا در دانلود مدل");
            }
            return false;
        } finally {
            deleteRecursive(tempExtract);
            if (zipFile.exists()) zipFile.delete();
        }
    }

    private static boolean downloadShenavaBundleSync(
        Context context,
        String[] modelMirrors,
        String[] tokenMirrors,
        AtomicBoolean cancelled,
        DownloadCallback callback
    ) {
        File sttRoot = getSttRoot(context);
        if (!sttRoot.exists()) sttRoot.mkdirs();
        File stagingDir = new File(sttRoot, MODEL_SHENAVA + "-staging");
        File targetDir = new File(sttRoot, MODEL_SHENAVA);

        try {
            deleteRecursive(stagingDir);
            stagingDir.mkdirs();

            File tokensFile = new File(stagingDir, "tokens.txt");
            File modelFile = new File(stagingDir, "model.int8.onnx");

            if (callback != null) callback.onProgress(2, 0, 0, "connecting");
            downloadFileWithMirrors(tokenMirrors, tokensFile, 5_000L, cancelled, null);

            if (callback != null) callback.onProgress(8, 0, 0, "downloading");
            final int[] lastPct = { 8 };
            final long[] lastEmit = { 0L };

            long downloaded = downloadFileWithMirrors(
                modelMirrors,
                modelFile,
                10_000_000L,
                cancelled,
                (done, total) -> {
                    int pct = total > 0 ? 8 + (int) ((done * 89) / total) : 50;
                    long now = SystemClock.elapsedRealtime();
                    if (pct != lastPct[0] && (now - lastEmit[0] >= PROGRESS_THROTTLE_MS || pct >= 97)) {
                        lastPct[0] = pct;
                        lastEmit[0] = now;
                        if (callback != null) callback.onProgress(Math.min(97, pct), done, total, "downloading");
                    }
                }
            );

            if (!hasValidShenavaFiles(stagingDir)) {
                throw new IllegalStateException("فایل‌های مدل شنوا ناقص دریافت شدند.");
            }
            atomicSwapDir(stagingDir, targetDir);
            setActiveModelId(context, MODEL_SHENAVA);
            if (callback != null) {
                callback.onProgress(100, downloaded, downloaded, "ready");
                callback.onComplete(true, "مدل شنوا کوچیک با موفقیت نصب و فعال شد.");
            }
            return true;
        } catch (Exception e) {
            if (callback != null) {
                callback.onComplete(false, e.getMessage() != null ? e.getMessage() : "خطا در دانلود مدل شنوا");
            }
            return false;
        } finally {
            deleteRecursive(stagingDir);
        }
    }

    public static void atomicSwapDir(File stagingDir, File targetDir) {
        File backupDir = new File(targetDir.getParentFile(), targetDir.getName() + "-bak");
        deleteRecursive(backupDir);
        boolean hadOld = targetDir.exists();
        if (hadOld && !targetDir.renameTo(backupDir)) {
            throw new IllegalStateException("خطا در آماده‌سازی پوشه مدل");
        }
        if (!stagingDir.renameTo(targetDir)) {
            if (hadOld) backupDir.renameTo(targetDir);
            throw new IllegalStateException("خطا در جایگزینی اتمیک مدل");
        }
        deleteRecursive(backupDir);
    }

    private static void unzipSafe(File zipFile, File destDir, AtomicBoolean cancelled) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(zipFile)))) {
            ZipEntry entry;
            byte[] buffer = new byte[16384];
            String canonicalRoot = destDir.getCanonicalPath() + File.separator;
            while ((entry = zis.getNextEntry()) != null) {
                if (cancelled != null && cancelled.get()) throw new InterruptedException("دانلود لغو شد.");
                File outFile = new File(destDir, entry.getName());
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
    }

    public static long downloadFileWithMirrors(
        String[] urls,
        File dest,
        long minBytes,
        AtomicBoolean cancelled,
        ByteProgressListener progress
    ) throws Exception {
        Exception lastErr = null;
        for (String url : urls) {
            if (cancelled != null && cancelled.get()) throw new InterruptedException("دانلود لغو شد.");
            try {
                if (dest.exists()) dest.delete();
                long bytes = downloadWithRedirects(url, dest, minBytes, cancelled, progress);
                if (bytes >= minBytes) return bytes;
            } catch (InterruptedException ie) {
                if (dest.exists()) dest.delete();
                throw ie;
            } catch (Exception e) {
                lastErr = e;
                if (dest.exists()) dest.delete();
            }
        }
        String detail = lastErr != null && lastErr.getMessage() != null ? lastErr.getMessage() : "سرور پاسخ نداد";
        throw new IllegalStateException("خطای شبکه / فیلترشکن را چک کنید (" + detail + ")");
    }

    private static long downloadWithRedirects(
        String urlStr,
        File dest,
        long minBytes,
        AtomicBoolean cancelled,
        ByteProgressListener progress
    ) throws Exception {
        String currentUrl = urlStr;
        HttpURLConnection conn = null;
        try {
            for (int hop = 0; hop < 5; hop++) {
                if (cancelled != null && cancelled.get()) throw new InterruptedException("دانلود لغو شد.");
                URL url = new URL(currentUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(20000);
                conn.setReadTimeout(60000);
                conn.setRequestProperty("User-Agent", "Nava-Android/2.0");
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
                        throw new IllegalStateException("ریدایرکت بدون مقصد (HTTP " + code + ")");
                    }
                    currentUrl = new URL(url, location).toString();
                    continue;
                }

                if (code != HttpURLConnection.HTTP_OK) {
                    throw new IllegalStateException("HTTP " + code + " (" + url.getHost() + ")");
                }

                String contentType = conn.getContentType();
                if (contentType != null && contentType.toLowerCase(Locale.US).startsWith("text/html")) {
                    throw new IllegalStateException("پاسخ HTML نامعتبر دریافت شد");
                }

                long totalBytes = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    ? conn.getContentLengthLong()
                    : conn.getContentLength();
                long downloaded = 0L;
                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     FileOutputStream out = new FileOutputStream(dest)) {
                    byte[] buf = new byte[32768];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        if (cancelled != null && cancelled.get()) {
                            throw new InterruptedException("دانلود لغو شد.");
                        }
                        out.write(buf, 0, n);
                        downloaded += n;
                        if (progress != null) progress.onBytes(downloaded, totalBytes);
                    }
                }
                if (downloaded < minBytes) {
                    throw new IllegalStateException("فایل ناقص دانلود شد (" + downloaded + " بایت)");
                }
                return downloaded;
            }
            throw new IllegalStateException("تعداد ریدایرکت‌ها بیش از حد مجاز بود.");
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static long folderSize(File dir) {
        if (dir == null || !dir.exists()) return 0L;
        if (dir.isFile()) return dir.length();
        long sum = 0L;
        File[] files = dir.listFiles();
        if (files == null) return 0L;
        for (File f : files) {
            sum += f.isDirectory() ? folderSize(f) : f.length();
        }
        return sum;
    }

    public static boolean deleteRecursive(File file) {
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

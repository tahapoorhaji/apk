package com.nova.lifeos.voice;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public final class SherpaTtsModelManager {

    public static final String VOICE_AMIR = "piper-amir";
    public static final String VOICE_GYRO = "piper-gyro";
    public static final String VOICE_GANJI = "piper-ganji_adabi";

    public static final String AMIR_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-fa_IR-amir-medium.tar.bz2";
    public static final String GYRO_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-fa_IR-gyro-medium.tar.bz2";
    public static final String GANJI_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-fa_IR-ganji_adabi-medium.tar.bz2";

    private static final String PREFS_NAME = "nova_model_prefs";
    private static final String KEY_ACTIVE_TTS = "active_tts_voice_id";

    public interface DownloadCallback {
        void onProgress(int percent, long downloadedBytes, long totalBytes, String status);
        void onComplete(boolean success, String message);
    }

    private SherpaTtsModelManager() {}

    public static File getTtsRoot(Context context) {
        return new File(VoskModelManager.getNovaModelsBaseDir(context), "tts");
    }

    public static String normalizeVoiceId(String voice) {
        if (voice == null) return VOICE_AMIR;
        String v = voice.toLowerCase();
        if (v.contains("gyro")) return VOICE_GYRO;
        if (v.contains("ganji")) return VOICE_GANJI;
        return VOICE_AMIR;
    }

    public static String getActiveVoiceId(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return normalizeVoiceId(prefs.getString(KEY_ACTIVE_TTS, VOICE_AMIR));
    }

    public static boolean setActiveVoiceId(Context context, String voiceId) {
        String id = normalizeVoiceId(voiceId);
        if (!isInstalled(context, id)) return false;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_ACTIVE_TTS, id).apply();
        SherpaTtsProvider.resetEngine();
        return true;
    }

    public static File getVoiceModelDir(Context context, String voiceId) {
        String id = normalizeVoiceId(voiceId);
        File persistentDir = new File(getTtsRoot(context), id);
        if (hasValidTtsFiles(persistentDir)) return persistentDir;

        // Backward compatibility with legacy v8.0 path
        if (VOICE_AMIR.equals(id)) {
            File legacyExt = context.getExternalFilesDir("models");
            if (legacyExt != null) {
                File legacyDir = new File(legacyExt, "tts-fa");
                if (hasValidTtsFiles(legacyDir)) return legacyDir;
            }
            File legacyInt = new File(new File(context.getFilesDir(), "models"), "tts-fa");
            if (hasValidTtsFiles(legacyInt)) return legacyInt;
        }
        return persistentDir;
    }

    public static File getTtsModelDir(Context context) {
        return getVoiceModelDir(context, getActiveVoiceId(context));
    }

    private static boolean hasValidTtsFiles(File dir) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return false;
        File onnx = findOnnxFile(dir);
        File tokens = findExactFileRecursive(dir, "tokens.txt");
        File espeak = findEspeakDirRecursive(dir);
        File phontab = espeak != null ? new File(espeak, "phontab") : null;
        return onnx != null && onnx.length() > 100_000
            && tokens != null && tokens.length() > 0
            && phontab != null && phontab.exists() && phontab.length() > 0;
    }

    public static File findOnnxFile(Context context) {
        return findOnnxFile(getTtsModelDir(context));
    }

    public static File findOnnxFile(File dir) {
        return findFileByExtensionRecursive(dir, ".onnx");
    }

    public static File findTokensFile(Context context) {
        return findExactFileRecursive(getTtsModelDir(context), "tokens.txt");
    }

    public static File findEspeakDataDir(Context context) {
        return findEspeakDirRecursive(getTtsModelDir(context));
    }

    public static boolean isInstalled(Context context) {
        return isInstalled(context, getActiveVoiceId(context))
            || isInstalled(context, VOICE_AMIR)
            || isInstalled(context, VOICE_GYRO)
            || isInstalled(context, VOICE_GANJI);
    }

    public static boolean isInstalled(Context context, String voiceId) {
        return hasValidTtsFiles(getVoiceModelDir(context, voiceId));
    }

    public static double getInstalledSizeMb(Context context) {
        return getInstalledSizeMb(context, getActiveVoiceId(context));
    }

    public static double getInstalledSizeMb(Context context, String voiceId) {
        File dir = getVoiceModelDir(context, voiceId);
        if (!dir.exists()) return 0;
        long bytes = folderSize(dir);
        return Math.round((bytes / (1024.0 * 1024.0)) * 10.0) / 10.0;
    }

    public static boolean deleteModel(Context context) {
        boolean a = deleteRecursive(getTtsRoot(context));
        File legacyExt = context.getExternalFilesDir("models");
        boolean b = legacyExt != null && deleteRecursive(new File(legacyExt, "tts-fa"));
        boolean c = deleteRecursive(new File(new File(context.getFilesDir(), "models"), "tts-fa"));
        SherpaTtsProvider.resetEngine();
        return a || b || c;
    }

    public static boolean deleteModel(Context context, String voiceId) {
        String id = normalizeVoiceId(voiceId);
        File dir = getVoiceModelDir(context, id);
        boolean deleted = deleteRecursive(dir);
        if (id.equals(getActiveVoiceId(context))) {
            SherpaTtsProvider.resetEngine();
        }
        return deleted;
    }

    public static void downloadAndInstall(Context context, String voice, DownloadCallback callback) {
        final String id = normalizeVoiceId(voice);
        final String downloadUrl = VOICE_GYRO.equals(id)
            ? GYRO_URL
            : VOICE_GANJI.equals(id)
                ? GANJI_URL
                : AMIR_URL;

        new Thread(() -> {
            File ttsRoot = getTtsRoot(context);
            if (!ttsRoot.exists()) ttsRoot.mkdirs();

            File archiveFile = new File(ttsRoot, id + "-tmp.tar.bz2");
            File tempExtract = new File(ttsRoot, id + "-tmp");
            File targetDir = new File(ttsRoot, id);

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
                    callback.onComplete(false, "خطا در اتصال به سرور دانلود صدا (" + conn.getResponseCode() + ")");
                    return;
                }

                long totalBytes = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    ? conn.getContentLengthLong()
                    : conn.getContentLength();
                long downloaded = 0;
                int lastPercent = -1;

                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     FileOutputStream out = new FileOutputStream(archiveFile)) {
                    byte[] buffer = new byte[16384];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                        downloaded += read;
                        int pct = totalBytes > 0 ? (int) ((downloaded * 82) / totalBytes) : 40;
                        if (pct != lastPercent) {
                            lastPercent = pct;
                            callback.onProgress(pct, downloaded, totalBytes, "downloading");
                        }
                    }
                }

                callback.onProgress(86, downloaded, totalBytes, "extracting");
                deleteRecursive(tempExtract);
                tempExtract.mkdirs();

                try (FileInputStream fis = new FileInputStream(archiveFile);
                     BufferedInputStream bis = new BufferedInputStream(fis);
                     BZip2CompressorInputStream bzIn = new BZip2CompressorInputStream(bis);
                     TarArchiveInputStream tarIn = new TarArchiveInputStream(bzIn)) {

                    String canonicalRoot = tempExtract.getCanonicalPath() + File.separator;
                    TarArchiveEntry entry;
                    byte[] buffer = new byte[16384];

                    while ((entry = tarIn.getNextEntry()) != null) {
                        File outFile = new File(tempExtract, entry.getName());
                        if (!outFile.getCanonicalPath().startsWith(canonicalRoot)) {
                            throw new SecurityException("Tar path traversal blocked");
                        }
                        if (entry.isDirectory()) {
                            outFile.mkdirs();
                        } else {
                            File parent = outFile.getParentFile();
                            if (parent != null && !parent.exists()) parent.mkdirs();
                            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                                int len;
                                while ((len = tarIn.read(buffer)) > 0) {
                                    fos.write(buffer, 0, len);
                                }
                            }
                        }
                    }
                }

                File sourceRoot = tempExtract;
                File[] children = tempExtract.listFiles();
                if (children != null && children.length == 1 && children[0].isDirectory()) {
                    sourceRoot = children[0];
                }

                deleteRecursive(targetDir);
                if (!sourceRoot.renameTo(targetDir)) {
                    callback.onComplete(false, "خطا در ذخیره‌سازی مدل صدای فارسی");
                    return;
                }

                deleteRecursive(tempExtract);
                archiveFile.delete();

                if (!hasValidTtsFiles(targetDir)) {
                    callback.onComplete(false, "فایل‌های ضروری مدل (.onnx / tokens.txt / espeak-ng-data) کامل استخراج نشدند.");
                    return;
                }

                setActiveVoiceId(context, id);
                callback.onProgress(100, downloaded, totalBytes, "ready");
                callback.onComplete(true, "صدای فارسی آفلاین با موفقیت نصب و فعال شد.");
            } catch (Exception e) {
                deleteRecursive(tempExtract);
                archiveFile.delete();
                callback.onComplete(false, "خطا در دانلود صدای فارسی: " + e.getMessage());
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    private static File findFileByExtensionRecursive(File dir, String ext) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return null;
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.isFile() && f.getName().endsWith(ext)) return f;
        }
        for (File f : files) {
            if (f.isDirectory()) {
                File found = findFileByExtensionRecursive(f, ext);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static File findExactFileRecursive(File dir, String name) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return null;
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.isFile() && f.getName().equals(name)) return f;
        }
        for (File f : files) {
            if (f.isDirectory()) {
                File found = findExactFileRecursive(f, name);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static File findEspeakDirRecursive(File dir) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return null;
        if ("espeak-ng-data".equals(dir.getName()) && new File(dir, "phontab").exists()) {
            return dir;
        }
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.isDirectory()) {
                File found = findEspeakDirRecursive(f);
                if (found != null) return found;
            }
        }
        return null;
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

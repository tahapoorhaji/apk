package com.nova.lifeos.voice;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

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
    private static final long PROGRESS_THROTTLE_MS = 150L;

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
        String v = voice.toLowerCase(Locale.ROOT);
        if (v.contains("gyro")) return VOICE_GYRO;
        if (v.contains("ganji")) return VOICE_GANJI;
        if (v.startsWith("piper-") || v.startsWith("custom-")) return v;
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
        String active = getActiveVoiceId(context);
        if (isInstalled(context, active)) return getVoiceModelDir(context, active);
        if (isInstalled(context, VOICE_AMIR)) return getVoiceModelDir(context, VOICE_AMIR);
        if (isInstalled(context, VOICE_GYRO)) return getVoiceModelDir(context, VOICE_GYRO);
        if (isInstalled(context, VOICE_GANJI)) return getVoiceModelDir(context, VOICE_GANJI);
        return new File(getTtsRoot(context), active);
    }

    private static boolean hasValidTtsFiles(File dir) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return false;
        File onnx = findOnnxFile(dir);
        File tokens = findExactFileRecursive(dir, "tokens.txt");
        File espeak = findEspeakDirRecursive(dir);
        File phontab = espeak != null ? new File(espeak, "phontab") : null;
        return onnx != null && onnx.length() > 100_000L
            && tokens != null && tokens.length() > 0L
            && phontab != null && phontab.exists() && phontab.length() > 0L;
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

    public static long getInstalledBytes(Context context, String voiceId) {
        File dir = getVoiceModelDir(context, voiceId);
        return dir.exists() ? VoskModelManager.folderSize(dir) : 0L;
    }

    public static long getAllTtsBytes(Context context) {
        return VoskModelManager.folderSize(getTtsRoot(context));
    }

    public static boolean deleteModel(Context context, String voiceId) {
        String id = normalizeVoiceId(voiceId);
        boolean deleted = VoskModelManager.deleteRecursive(getVoiceModelDir(context, id));
        if (id.equals(getActiveVoiceId(context))) {
            SherpaTtsProvider.resetEngine();
        }
        return deleted;
    }

    /**
     * Synchronous tar.bz2 install intended for WorkManager execution.
     */
    public static boolean downloadAndInstallSync(
        Context context,
        String voiceId,
        String[] customMirrors,
        AtomicBoolean cancelled,
        DownloadCallback callback
    ) {
        final String id = normalizeVoiceId(voiceId);
        final String[] mirrorUrls = (customMirrors != null && customMirrors.length > 0)
            ? customMirrors
            : (VOICE_GYRO.equals(id)
                ? new String[]{ GYRO_URL }
                : VOICE_GANJI.equals(id)
                    ? new String[]{ GANJI_URL }
                    : new String[]{ AMIR_URL });

        File ttsRoot = getTtsRoot(context);
        if (!ttsRoot.exists()) ttsRoot.mkdirs();

        File archiveFile = new File(ttsRoot, id + "-tmp.tar.bz2");
        File tempExtract = new File(ttsRoot, id + "-tmp");
        File targetDir = new File(ttsRoot, id);

        try {
            if (callback != null) callback.onProgress(0, 0, 0, "connecting");
            final int[] lastPct = { -1 };
            final long[] lastEmit = { 0L };

            long downloaded = VoskModelManager.downloadFileWithMirrors(
                mirrorUrls,
                archiveFile,
                20_000_000L,
                cancelled,
                (done, total) -> {
                    int pct = total > 0 ? (int) ((done * 82) / total) : 40;
                    long now = SystemClock.elapsedRealtime();
                    if (pct != lastPct[0] && (now - lastEmit[0] >= PROGRESS_THROTTLE_MS || pct >= 82)) {
                        lastPct[0] = pct;
                        lastEmit[0] = now;
                        if (callback != null) callback.onProgress(pct, done, total, "downloading");
                    }
                }
            );

            if (cancelled != null && cancelled.get()) throw new InterruptedException("دانلود لغو شد.");
            if (callback != null) callback.onProgress(86, downloaded, downloaded, "extracting");

            VoskModelManager.deleteRecursive(tempExtract);
            tempExtract.mkdirs();

            try (FileInputStream fis = new FileInputStream(archiveFile);
                 BufferedInputStream bis = new BufferedInputStream(fis);
                 BZip2CompressorInputStream bzIn = new BZip2CompressorInputStream(bis);
                 TarArchiveInputStream tarIn = new TarArchiveInputStream(bzIn)) {

                String canonicalRoot = tempExtract.getCanonicalPath() + File.separator;
                TarArchiveEntry entry;
                byte[] buffer = new byte[16384];

                while ((entry = tarIn.getNextEntry()) != null) {
                    if (cancelled != null && cancelled.get()) throw new InterruptedException("دانلود لغو شد.");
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

            if (!hasValidTtsFiles(sourceRoot)) {
                throw new IllegalStateException("فایل‌های ضروری صدا کامل استخراج نشدند.");
            }

            VoskModelManager.atomicSwapDir(sourceRoot, targetDir);
            setActiveVoiceId(context, id);
            if (callback != null) {
                callback.onProgress(100, downloaded, downloaded, "ready");
                callback.onComplete(true, "صدای فارسی آفلاین با موفقیت نصب و فعال شد.");
            }
            return true;
        } catch (Exception e) {
            if (callback != null) {
                callback.onComplete(false, e.getMessage() != null ? e.getMessage() : "خطا در دانلود صدا");
            }
            return false;
        } finally {
            VoskModelManager.deleteRecursive(tempExtract);
            if (archiveFile.exists()) archiveFile.delete();
        }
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
}

package com.nova.lifeos.voice;

import android.content.Context;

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

    public static final String AMIR_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-fa_IR-amir-medium.tar.bz2";
    public static final String GYRO_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-fa_IR-gyro-medium.tar.bz2";
    public static final String GANJI_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-fa_IR-ganji_adabi-medium.tar.bz2";

    public interface DownloadCallback {
        void onProgress(int percent, long downloadedBytes, long totalBytes, String status);
        void onComplete(boolean success, String message);
    }

    private SherpaTtsModelManager() {}

    public static File getModelsRoot(Context context) {
        File ext = context.getExternalFilesDir("models");
        if (ext != null) return ext;
        return new File(context.getFilesDir(), "models");
    }

    public static File getTtsModelDir(Context context) {
        File extDir = new File(getModelsRoot(context), "tts-fa");
        if (extDir.exists() && findOnnxFile(extDir) != null) return extDir;
        File internalDir = new File(new File(context.getFilesDir(), "models"), "tts-fa");
        if (internalDir.exists() && findOnnxFile(internalDir) != null) return internalDir;
        return extDir;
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
        File onnx = findOnnxFile(context);
        File tokens = findTokensFile(context);
        File espeak = findEspeakDataDir(context);
        File phontab = espeak != null ? new File(espeak, "phontab") : null;
        return onnx != null && onnx.length() > 100_000
            && tokens != null && tokens.length() > 0
            && phontab != null && phontab.exists() && phontab.length() > 0;
    }

    public static double getInstalledSizeMb(Context context) {
        File dir = getTtsModelDir(context);
        if (!dir.exists()) return 0;
        long bytes = folderSize(dir);
        return Math.round((bytes / (1024.0 * 1024.0)) * 10.0) / 10.0;
    }

    public static boolean deleteModel(Context context) {
        boolean a = deleteRecursive(new File(getModelsRoot(context), "tts-fa"));
        boolean b = deleteRecursive(new File(new File(context.getFilesDir(), "models"), "tts-fa"));
        return a || b;
    }

    public static void downloadAndInstall(Context context, String voice, DownloadCallback callback) {
        new Thread(() -> {
            File modelsRoot = getModelsRoot(context);
            if (!modelsRoot.exists()) modelsRoot.mkdirs();

            File archiveFile = new File(modelsRoot, "tts-fa-tmp.tar.bz2");
            File tempExtract = new File(modelsRoot, "tts-fa-tmp");
            File targetDir = new File(modelsRoot, "tts-fa");
            String downloadUrl = "gyro".equalsIgnoreCase(voice)
                ? GYRO_URL
                : "ganji".equalsIgnoreCase(voice)
                    ? GANJI_URL
                    : AMIR_URL;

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

                long totalBytes = conn.getContentLengthLong();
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

                // تایید یکپارچگی فایل‌های ضروری
                File onnx = findOnnxFile(targetDir);
                File tokens = findExactFileRecursive(targetDir, "tokens.txt");
                File espeak = findEspeakDirRecursive(targetDir);
                if (onnx == null || onnx.length() < 100_000 || tokens == null || espeak == null) {
                    callback.onComplete(false, "فایل‌های ضروری مدل (.onnx / tokens.txt / espeak-ng-data) کامل استخراج نشدند.");
                    return;
                }

                callback.onProgress(100, downloaded, totalBytes, "ready");
                callback.onComplete(true, "صدای فارسی آفلاین با موفقیت نصب شد.");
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

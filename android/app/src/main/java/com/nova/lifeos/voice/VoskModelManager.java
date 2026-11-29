package com.nova.lifeos.voice;

import android.content.Context;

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

    public static final String VOSK_FA_URL =
        "https://alphacephei.com/vosk/models/vosk-model-small-fa-0.42.zip";

    public interface DownloadCallback {
        void onProgress(int percent, long downloadedBytes, long totalBytes, String status);
        void onComplete(boolean success, String message);
    }

    private VoskModelManager() {}

    public static File getModelsRoot(Context context) {
        File ext = context.getExternalFilesDir("models");
        if (ext != null) return ext;
        return new File(context.getFilesDir(), "models");
    }

    public static File getVoskModelDir(Context context) {
        File extDir = new File(getModelsRoot(context), "vosk-fa");
        if (hasValidVoskFiles(extDir)) return extDir;
        File internalDir = new File(new File(context.getFilesDir(), "models"), "vosk-fa");
        if (hasValidVoskFiles(internalDir)) return internalDir;
        return extDir;
    }

    private static boolean hasValidVoskFiles(File dir) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return false;
        File amDir = new File(dir, "am");
        File confDir = new File(dir, "conf");
        File[] amFiles = amDir.listFiles();
        return amDir.exists() && confDir.exists() && amFiles != null && amFiles.length > 0;
    }

    public static boolean isModelInstalled(Context context) {
        return hasValidVoskFiles(getVoskModelDir(context));
    }

    public static double getInstalledSizeMb(Context context) {
        File dir = getVoskModelDir(context);
        if (!dir.exists()) return 0;
        long bytes = folderSize(dir);
        return Math.round((bytes / (1024.0 * 1024.0)) * 10.0) / 10.0;
    }

    public static boolean deleteModels(Context context) {
        File dir = getVoskModelDir(context);
        return deleteRecursive(dir);
    }

    public static void downloadAndInstall(Context context, DownloadCallback callback) {
        new Thread(() -> {
            File modelsRoot = getModelsRoot(context);
            if (!modelsRoot.exists()) modelsRoot.mkdirs();

            File zipFile = new File(modelsRoot, "vosk-fa-tmp.zip");
            File tempExtract = new File(modelsRoot, "vosk-fa-tmp");
            File targetDir = getVoskModelDir(context);

            HttpURLConnection conn = null;
            try {
                callback.onProgress(0, 0, 0, "connecting");
                URL url = new URL(VOSK_FA_URL);
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setInstanceFollowRedirects(true);
                conn.connect();

                if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                    callback.onComplete(false, "خطا در اتصال به سرور دانلود (" + conn.getResponseCode() + ")");
                    return;
                }

                long totalBytes = conn.getContentLengthLong();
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

                // Move inner vosk-model-small-fa-* directory if present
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
                callback.onProgress(100, downloaded, totalBytes, "ready");
                callback.onComplete(true, "مدل آفلاین فارسی با موفقیت نصب شد.");
            } catch (Exception e) {
                deleteRecursive(tempExtract);
                zipFile.delete();
                callback.onComplete(false, "خطا در دانلود مدل آفلاین: " + e.getMessage());
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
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

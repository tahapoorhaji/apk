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

    public interface DownloadCallback {
        void onProgress(int percent, long downloadedBytes, long totalBytes, String status);
        void onComplete(boolean success, String message);
    }

    private SherpaTtsModelManager() {}

    public static File getTtsModelDir(Context context) {
        return new File(new File(context.getFilesDir(), "models"), "tts-fa");
    }

    public static File findOnnxFile(Context context) {
        File dir = getTtsModelDir(context);
        if (!dir.exists() || !dir.isDirectory()) return null;
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.isFile() && f.getName().endsWith(".onnx")) {
                return f;
            }
        }
        return null;
    }

    public static boolean isInstalled(Context context) {
        File dir = getTtsModelDir(context);
        File onnx = findOnnxFile(context);
        File tokens = new File(dir, "tokens.txt");
        File espeak = new File(dir, "espeak-ng-data");
        return onnx != null && onnx.exists() && tokens.exists() && espeak.exists();
    }

    public static double getInstalledSizeMb(Context context) {
        File dir = getTtsModelDir(context);
        if (!dir.exists()) return 0;
        long bytes = folderSize(dir);
        return Math.round((bytes / (1024.0 * 1024.0)) * 10.0) / 10.0;
    }

    public static boolean deleteModel(Context context) {
        return deleteRecursive(getTtsModelDir(context));
    }

    public static void downloadAndInstall(Context context, String voice, DownloadCallback callback) {
        new Thread(() -> {
            File modelsRoot = new File(context.getFilesDir(), "models");
            if (!modelsRoot.exists()) modelsRoot.mkdirs();

            File archiveFile = new File(modelsRoot, "tts-fa-tmp.tar.bz2");
            File tempExtract = new File(modelsRoot, "tts-fa-tmp");
            File targetDir = getTtsModelDir(context);
            String downloadUrl = "gyro".equalsIgnoreCase(voice) ? GYRO_URL : AMIR_URL;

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
                        int pct = totalBytes > 0 ? (int) ((downloaded * 85) / totalBytes) : 40;
                        if (pct != lastPercent) {
                            lastPercent = pct;
                            callback.onProgress(pct, downloaded, totalBytes, "downloading");
                        }
                    }
                }

                callback.onProgress(88, downloaded, totalBytes, "extracting");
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

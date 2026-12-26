package com.nova.lifeos;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class NovaMessengerDispatcher {

    private static final Map<String, String[]> MESSENGER_PACKAGES = new HashMap<>();

    static {
        MESSENGER_PACKAGES.put("soroush", new String[]{"mobi.mmdt.ott", "ir.splus.messenger"});
        MESSENGER_PACKAGES.put("bale", new String[]{"ir.nasim"});
        MESSENGER_PACKAGES.put("rubika", new String[]{"app.rbmain.a", "ir.resaneh1.iptv"});
        MESSENGER_PACKAGES.put("eitaa", new String[]{"ir.eitaa.messenger"});
        MESSENGER_PACKAGES.put("shad", new String[]{"ir.medu.shad"});
        MESSENGER_PACKAGES.put("gap", new String[]{"com.gapafzar.messenger"});
        MESSENGER_PACKAGES.put("igap", new String[]{"net.igap"});
        MESSENGER_PACKAGES.put("telegram", new String[]{
            "org.telegram.messenger", "org.telegram.plus", "org.thunderdog.challegram"
        });
        MESSENGER_PACKAGES.put("whatsapp", new String[]{"com.whatsapp", "com.whatsapp.w4b"});
        MESSENGER_PACKAGES.put("instagram", new String[]{"com.instagram.android"});
    }

    private NovaMessengerDispatcher() {}

    public static class DispatchResult {
        public final boolean launched;
        public final String packageName;
        public final String label;

        DispatchResult(boolean launched, String packageName, String label) {
            this.launched = launched;
            this.packageName = packageName;
            this.label = label;
        }
    }

    public static DispatchResult dispatch(
        Context context,
        String appKey,
        String phoneNumber,
        String body
    ) {
        PackageManager pm = context.getPackageManager();
        String key = appKey != null ? appKey.trim().toLowerCase(Locale.ROOT) : "";
        String intlPhone = formatInternationalPhone(phoneNumber);
        String safeBody = body != null ? body : "";

        // 1. واتساپ با لینک مستقیم wa.me
        if ("whatsapp".equals(key)) {
            String pkg = findInstalledPackage(pm, MESSENGER_PACKAGES.get("whatsapp"));
            if (!intlPhone.isEmpty()) {
                try {
                    Uri uri = Uri.parse("https://wa.me/" + intlPhone + "?text=" + Uri.encode(safeBody));
                    Intent intent = new Intent(Intent.ACTION_VIEW, uri);
                    if (pkg != null) intent.setPackage(pkg);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(intent);
                    if (pkg != null && NovaAccessibilityService.isServiceConnected()) NovaAccessibilityService.armForPackage(pkg);
                    return new DispatchResult(true, pkg != null ? pkg : "com.whatsapp", "واتساپ");
                } catch (Exception ignored) {}
            }
        }

        // 2. تلگرام با t.me/+phone وقتی متن خالی است، یا ACTION_SEND مستقیم به پکیج نصب‌شده
        if ("telegram".equals(key)) {
            String pkg = findInstalledPackage(pm, MESSENGER_PACKAGES.get("telegram"));
            if (pkg != null) {
                if (!intlPhone.isEmpty() && safeBody.trim().isEmpty()) {
                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/+" + intlPhone));
                        intent.setPackage(pkg);
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        context.startActivity(intent);
                        return new DispatchResult(true, pkg, "تلگرام");
                    } catch (Exception ignored) {}
                }
                if (sendTextToPackage(context, pkg, safeBody)) {
                    if (NovaAccessibilityService.isServiceConnected()) NovaAccessibilityService.armForPackage(pkg);
                    return new DispatchResult(true, pkg, "تلگرام");
                }
            }
        }

        // 3. پیام‌رسان‌های رجیستری ایرانی و جهانی (سروش+، بله، روبیکا، ایتا، شاد، گپ، آیگپ، اینستاگرام)
        String[] candidates = MESSENGER_PACKAGES.get(key);
        if (candidates != null) {
            String installedPkg = findInstalledPackage(pm, candidates);
            if (installedPkg != null && sendTextToPackage(context, installedPkg, safeBody)) {
                if (NovaAccessibilityService.isServiceConnected()) NovaAccessibilityService.armForPackage(installedPkg);
                return new DispatchResult(true, installedPkg, key);
            }
        }

        // 4. کشف پویا (Dynamic Fallback) برای هر پیام‌رسان دیگر نصب‌شده روی گوشی (مثل Discord, Signal, Viber...)
        if (!key.isEmpty()) {
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("text/plain");
            List<ResolveInfo> receivers = pm.queryIntentActivities(shareIntent, 0);
            for (ResolveInfo info : receivers) {
                if (info.activityInfo == null) continue;
                String pkg = info.activityInfo.packageName;
                CharSequence labelSeq = info.loadLabel(pm);
                String label = labelSeq != null ? labelSeq.toString() : "";
                if (pkg.toLowerCase(Locale.ROOT).contains(key)
                    || label.toLowerCase(Locale.ROOT).contains(key)) {
                    if (sendTextToPackage(context, pkg, safeBody)) {
                        if (NovaAccessibilityService.isServiceConnected()) NovaAccessibilityService.armForPackage(pkg);
                        return new DispatchResult(true, pkg, label);
                    }
                }
            }
        }

        return new DispatchResult(false, "", key);
    }

    private static String findInstalledPackage(PackageManager pm, String[] candidates) {
        if (candidates == null) return null;
        for (String pkg : candidates) {
            try {
                pm.getPackageInfo(pkg, 0);
                return pkg;
            } catch (PackageManager.NameNotFoundException ignored) {}
        }
        return null;
    }

    private static boolean sendTextToPackage(Context context, String packageName, String body) {
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_TEXT, body);
            intent.setPackage(packageName);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static String formatInternationalPhone(String number) {
        if (number == null) return "";
        String clean = number.replaceAll("[^0-9]", "");
        if (clean.isEmpty()) return "";
        if (clean.startsWith("00")) {
            clean = clean.substring(2);
        } else if (clean.startsWith("0")) {
            clean = "98" + clean.substring(1);
        }
        return clean;
    }
}

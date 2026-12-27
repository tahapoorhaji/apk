package com.nova.lifeos.mcp;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java Device Capability Discovery Engine (zero Capacitor dependencies).
 */
public final class CapabilityDiscovery {

    public static final class AppCapability {
        public final String id;
        public final String packageName;
        public final String label;
        public final String version;

        AppCapability(String id, String packageName, String label, String version) {
            this.id = id;
            this.packageName = packageName;
            this.label = label;
            this.version = version;
        }
    }

    public static final class CapabilitySnapshot {
        public final long scannedAtMs;
        public final List<AppCapability> messengers;
        public final List<AppCapability> navigators;
        public final List<AppCapability> aiApps;
        public final List<AppCapability> mediaServices;

        CapabilitySnapshot(
            long scannedAtMs,
            List<AppCapability> messengers,
            List<AppCapability> navigators,
            List<AppCapability> aiApps,
            List<AppCapability> mediaServices
        ) {
            this.scannedAtMs = scannedAtMs;
            this.messengers = messengers;
            this.navigators = navigators;
            this.aiApps = aiApps;
            this.mediaServices = mediaServices;
        }
    }

    private static volatile CapabilitySnapshot cachedSnapshot = null;
    private static volatile long cacheTimestampMs = 0L;
    private static final long CACHE_TTL_MS = 60_000L;

    private static final Map<String, String> KNOWN_MESSENGERS = new HashMap<>();
    private static final Map<String, String> KNOWN_NAVIGATORS = new HashMap<>();
    private static final Map<String, String> KNOWN_AI_APPS = new HashMap<>();

    static {
        KNOWN_MESSENGERS.put("org.telegram.messenger", "telegram");
        KNOWN_MESSENGERS.put("org.telegram.messenger.web", "telegram");
        KNOWN_MESSENGERS.put("org.telegram.plus", "telegram");
        KNOWN_MESSENGERS.put("org.thunderdog.challegram", "telegram");
        KNOWN_MESSENGERS.put("com.whatsapp", "whatsapp");
        KNOWN_MESSENGERS.put("com.whatsapp.w4b", "whatsapp");
        KNOWN_MESSENGERS.put("ir.eitaa.messenger", "eitaa");
        KNOWN_MESSENGERS.put("ir.nasim", "bale");
        KNOWN_MESSENGERS.put("mobi.mmdt.ott", "soroush");
        KNOWN_MESSENGERS.put("ir.splus.messenger", "soroush");
        KNOWN_MESSENGERS.put("app.rbmain.a", "rubika");
        KNOWN_MESSENGERS.put("ir.resaneh1.iptv", "rubika");
        KNOWN_MESSENGERS.put("ir.medu.shad", "shad");
        KNOWN_MESSENGERS.put("com.gapafzar.messenger", "gap");
        KNOWN_MESSENGERS.put("net.igap", "igap");

        KNOWN_NAVIGATORS.put("org.rajman.neshan.traffic.tehran.navigator", "neshan");
        KNOWN_NAVIGATORS.put("org.rajman.neshan.traffic.navigator", "neshan");
        KNOWN_NAVIGATORS.put("ir.balad", "balad");
        KNOWN_NAVIGATORS.put("com.baladmaps", "balad");
        KNOWN_NAVIGATORS.put("com.google.android.apps.maps", "maps");
        KNOWN_NAVIGATORS.put("com.waze", "waze");

        KNOWN_AI_APPS.put("com.openai.chatgpt", "ChatGPT");
        KNOWN_AI_APPS.put("com.google.android.apps.bard", "Gemini");
        KNOWN_AI_APPS.put("com.anthropic.claude", "Claude");
    }

    private CapabilityDiscovery() {}

    public static boolean isPackageInstalled(Context context, String pkg) {
        return pkg != null && getAppVersion(context.getPackageManager(), pkg) != null;
    }

    public static String findFirstInstalled(Context context, String... candidates) {
        PackageManager pm = context.getPackageManager();
        for (String pkg : candidates) {
            if (pkg != null && getAppVersion(pm, pkg) != null) return pkg;
        }
        return null;
    }

    public static void invalidateCache() {
        cachedSnapshot = null;
        cacheTimestampMs = 0L;
    }

    public static synchronized CapabilitySnapshot discover(Context context, boolean forceRefresh) {
        long now = System.currentTimeMillis();
        if (!forceRefresh && cachedSnapshot != null && (now - cacheTimestampMs) < CACHE_TTL_MS) {
            return cachedSnapshot;
        }
        PackageManager pm = context.getPackageManager();
        List<AppCapability> messengers = scanKnown(pm, KNOWN_MESSENGERS);
        List<AppCapability> navigators = scanKnown(pm, KNOWN_NAVIGATORS);
        List<AppCapability> aiApps = scanKnown(pm, KNOWN_AI_APPS);
        List<AppCapability> mediaServices = new ArrayList<>();

        Intent mediaIntent = new Intent("android.media.browse.MediaBrowserService");
        List<ResolveInfo> resolves = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            ? pm.queryIntentServices(mediaIntent, PackageManager.ResolveInfoFlags.of(0))
            : pm.queryIntentServices(mediaIntent, 0);
        Set<String> seenMedia = new HashSet<>();
        for (ResolveInfo ri : resolves) {
            if (ri.serviceInfo == null) continue;
            String pkg = ri.serviceInfo.packageName;
            if (seenMedia.add(pkg)) {
                mediaServices.add(new AppCapability(
                    pkg.toLowerCase(Locale.ROOT), pkg, getAppLabel(pm, pkg, pkg), "installed"
                ));
            }
        }

        CapabilitySnapshot snap = new CapabilitySnapshot(now, messengers, navigators, aiApps, mediaServices);
        cachedSnapshot = snap;
        cacheTimestampMs = now;
        return snap;
    }

    private static List<AppCapability> scanKnown(PackageManager pm, Map<String, String> registry) {
        List<AppCapability> out = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        for (Map.Entry<String, String> e : registry.entrySet()) {
            String pkg = e.getKey();
            String id = e.getValue();
            if (seenIds.contains(id)) continue;
            String ver = getAppVersion(pm, pkg);
            if (ver != null) {
                seenIds.add(id);
                out.add(new AppCapability(id, pkg, getAppLabel(pm, pkg, id), ver));
            }
        }
        return out;
    }

    private static String getAppVersion(PackageManager pm, String pkg) {
        try {
            PackageInfo info = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                : pm.getPackageInfo(pkg, 0);
            return info.versionName != null ? info.versionName : "installed";
        } catch (Throwable e) {
            return null;
        }
    }

    private static String getAppLabel(PackageManager pm, String pkg, String fallback) {
        try {
            ApplicationInfo ai = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
                : pm.getApplicationInfo(pkg, 0);
            CharSequence label = pm.getApplicationLabel(ai);
            return label != null ? label.toString() : fallback;
        } catch (Throwable e) {
            return fallback;
        }
    }
}

package com.nova.lifeos.mcp;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.provider.ContactsContract;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Dynamic Device Capability & Auto-MCP Discovery Engine (Android 11-15, Pure Java).
 */
public final class CapabilityDiscovery {

    private static volatile JSObject cachedSnapshot = null;
    private static volatile long cacheTimestampMs = 0L;
    private static final long CACHE_TTL_MS = 60_000L;

    private static final Map<String, String> KNOWN_MESSENGERS = new HashMap<>();
    private static final Map<String, String> KNOWN_AI_APPS = new HashMap<>();

    static {
        KNOWN_MESSENGERS.put("org.telegram.messenger", "telegram");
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
        KNOWN_MESSENGERS.put("com.instagram.android", "instagram");

        KNOWN_AI_APPS.put("com.openai.chatgpt", "ChatGPT");
        KNOWN_AI_APPS.put("com.google.android.apps.bard", "Gemini");
        KNOWN_AI_APPS.put("com.anthropic.claude", "Claude");
    }

    private CapabilityDiscovery() {}

    public static void invalidateCache() {
        cachedSnapshot = null;
        cacheTimestampMs = 0L;
    }

    public static synchronized JSObject discover(Context context, boolean forceRefresh) {
        long now = System.currentTimeMillis();
        if (!forceRefresh && cachedSnapshot != null && (now - cacheTimestampMs) < CACHE_TTL_MS) {
            return cachedSnapshot;
        }

        PackageManager pm = context.getPackageManager();
        JSObject root = new JSObject();
        JSArray messengers = new JSArray();
        JSArray aiApps = new JSArray();
        JSArray mediaServices = new JSArray();
        JSArray verifiedLinks = new JSArray();
        JSArray shortcuts = new JSArray();
        Set<String> seenMessengerIds = new HashSet<>();

        // 1. Discover installed messengers via package check + ACTION_SEND text/plain
        for (Map.Entry<String, String> e : KNOWN_MESSENGERS.entrySet()) {
            String pkg = e.getKey();
            String id = e.getValue();
            if (seenMessengerIds.contains(id)) continue;
            String ver = getAppVersion(pm, pkg);
            if (ver != null) {
                seenMessengerIds.add(id);
                JSObject item = new JSObject();
                item.put("id", id);
                item.put("packageName", pkg);
                item.put("label", getAppLabel(pm, pkg, id));
                item.put("appVersion", ver);
                item.put("status", "verified");
                item.put("requiresConfirmation", true);
                messengers.put(item);
            }
        }

        // 2. Discover AI apps
        for (Map.Entry<String, String> e : KNOWN_AI_APPS.entrySet()) {
            String ver = getAppVersion(pm, e.getKey());
            if (ver != null) {
                JSObject item = new JSObject();
                item.put("id", e.getValue().toLowerCase());
                item.put("packageName", e.getKey());
                item.put("label", e.getValue());
                item.put("appVersion", ver);
                item.put("status", "available");
                aiApps.put(item);
            }
        }

        // 3. Discover MediaBrowserService apps
        Intent mediaIntent = new Intent("android.media.browse.MediaBrowserService");
        List<ResolveInfo> mediaResolves = queryIntentServicesCompat(pm, mediaIntent);
        Set<String> seenMedia = new HashSet<>();
        for (ResolveInfo ri : mediaResolves) {
            if (ri.serviceInfo == null) continue;
            String pkg = ri.serviceInfo.packageName;
            if (seenMedia.add(pkg)) {
                JSObject item = new JSObject();
                item.put("packageName", pkg);
                item.put("label", getAppLabel(pm, pkg, pkg));
                item.put("status", "available");
                mediaServices.put(item);
            }
        }

        // 4. Verified Deep Link probes
        List<String> probeUrls = Arrays.asList(
            "https://open.spotify.com",
            "https://www.youtube.com",
            "https://divar.ir",
            "https://www.digikala.com",
            "https://maps.google.com"
        );
        for (String url : probeUrls) {
            Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            view.addCategory(Intent.CATEGORY_BROWSABLE);
            List<ResolveInfo> handlers = queryIntentActivitiesCompat(pm, view);
            JSObject link = new JSObject();
            link.put("url", url);
            link.put("status", handlers.isEmpty() ? "declared" : "verified");
            verifiedLinks.put(link);
        }

        // 5. LauncherApps Shortcuts (guarded against SecurityException on non-default launchers)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            try {
                LauncherApps la = (LauncherApps) context.getSystemService(Context.LAUNCHER_APPS_SERVICE);
                if (la != null && la.hasShortcutHostPermission()) {
                    LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery();
                    q.setQueryFlags(
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                            | LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                            | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                    );
                    List<ShortcutInfo> list = la.getShortcuts(q, Process.myUserHandle());
                    if (list != null) {
                        int count = 0;
                        for (ShortcutInfo s : list) {
                            if (count >= 25) break;
                            JSObject sc = new JSObject();
                            sc.put("packageName", s.getPackage());
                            sc.put("id", s.getId());
                            sc.put("label", s.getShortLabel() != null ? s.getShortLabel().toString() : s.getId());
                            shortcuts.put(sc);
                            count++;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        root.put("scannedAt", now);
        root.put("messengers", messengers);
        root.put("aiApps", aiApps);
        root.put("mediaServices", mediaServices);
        root.put("verifiedLinks", verifiedLinks);
        root.put("shortcuts", shortcuts);

        cachedSnapshot = root;
        cacheTimestampMs = now;
        return root;
    }

    public static boolean launchAppShortcut(Context context, String packageName, String shortcutId) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return false;
        try {
            LauncherApps la = (LauncherApps) context.getSystemService(Context.LAUNCHER_APPS_SERVICE);
            if (la != null && la.hasShortcutHostPermission()) {
                la.startShortcut(packageName, shortcutId, null, null, Process.myUserHandle());
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /**
     * On-demand contact action inspection (NEVER dumps full address book).
     */
    public static JSObject findContactAppActions(Context context, String name, String number) {
        JSObject ret = new JSObject();
        String videoApp = null;
        Cursor cursor = null;
        try {
            String cleanNum = number != null ? number.replaceAll("[^0-9+]", "") : "";
            cursor = context.getContentResolver().query(
                ContactsContract.Data.CONTENT_URI,
                new String[]{ContactsContract.Data.MIMETYPE, ContactsContract.Data.DATA1, ContactsContract.Contacts.DISPLAY_NAME},
                ContactsContract.Data.MIMETYPE + " LIKE ?",
                new String[]{"%whatsapp%"},
                null
            );
            if (cursor != null) {
                int mimeIdx = cursor.getColumnIndex(ContactsContract.Data.MIMETYPE);
                int dataIdx = cursor.getColumnIndex(ContactsContract.Data.DATA1);
                int nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME);
                while (cursor.moveToNext()) {
                    String mime = mimeIdx >= 0 ? cursor.getString(mimeIdx) : "";
                    String d1 = dataIdx >= 0 ? cursor.getString(dataIdx) : "";
                    String dn = nameIdx >= 0 ? cursor.getString(nameIdx) : "";
                    boolean matches = (!cleanNum.isEmpty() && d1 != null && d1.contains(cleanNum.replace("+", "")))
                        || (name != null && !name.isEmpty() && dn != null && dn.equalsIgnoreCase(name));
                    if (matches && mime != null && mime.contains("video")) {
                        videoApp = "واتساپ";
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        ret.put("videoApp", videoApp);
        return ret;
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

    private static List<ResolveInfo> queryIntentActivitiesCompat(PackageManager pm, Intent intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY));
        }
        return pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY);
    }

    private static List<ResolveInfo> queryIntentServicesCompat(PackageManager pm, Intent intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0));
        }
        return pm.queryIntentServices(intent, 0);
    }
}

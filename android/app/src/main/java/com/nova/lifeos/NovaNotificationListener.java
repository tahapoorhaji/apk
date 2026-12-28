package com.nova.lifeos;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Capacitor-free Notification Listener Service:
 *  - Preserves dismissed notifications in RECENT (does not wipe on read).
 *  - Caches app labels.
 *  - Provides MediaSessionManager transport controls for MusicSkill.
 */
public class NovaNotificationListener extends NotificationListenerService {

    public static final class MediaMeta {
        public final boolean active;
        public final String title;
        public final String artist;
        public final boolean isPlaying;
        public final String packageName;

        MediaMeta(boolean active, String title, String artist, boolean isPlaying, String packageName) {
            this.active = active;
            this.title = title;
            this.artist = artist;
            this.isPlaying = isPlaying;
            this.packageName = packageName;
        }
    }

    private static volatile NovaNotificationListener instance = null;
    private static final LinkedList<JSONObject> RECENT = new LinkedList<>();
    private static final LinkedList<JSONObject> RECENT_EMAILS = new LinkedList<>();
    private static final Map<String, String> APP_LABEL_CACHE = new HashMap<>();
    private static final int MAX_ITEMS = 30;
    private static final int MAX_EMAILS = 25;

    private static final Set<String> EMAIL_PACKAGES = new HashSet<>(Arrays.asList(
        "com.google.android.gm",
        "com.microsoft.office.outlook",
        "com.yahoo.mobile.client.android.mail",
        "me.bluemail.mail",
        "com.samsung.android.email.provider",
        "com.google.android.apps.inbox"
    ));

    public static boolean isConnected() {
        return instance != null;
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        instance = this;
        loadActiveOnConnect();
    }

    @Override
    public void onListenerDisconnected() {
        instance = null;
        super.onListenerDisconnected();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || sbn.isOngoing()) return;
        addSbn(sbn);
    }

    private void loadActiveOnConnect() {
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active == null) return;
            for (StatusBarNotification sbn : active) {
                if (sbn != null && !sbn.isOngoing()) addSbn(sbn);
            }
        } catch (Throwable ignored) {}
    }

    private void addSbn(StatusBarNotification sbn) {
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null) return;
        Bundle extras = n.extras;
        CharSequence titleSeq = extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence textSeq = extras.getCharSequence(Notification.EXTRA_TEXT);
        String title = titleSeq != null ? titleSeq.toString().trim() : "";
        String text = textSeq != null ? textSeq.toString().trim() : "";
        if (title.isEmpty() && text.isEmpty()) return;

        String pkg = sbn.getPackageName();
        String appName;
        synchronized (APP_LABEL_CACHE) {
            appName = APP_LABEL_CACHE.get(pkg);
            if (appName == null) {
                appName = pkg;
                try {
                    PackageManager pm = getPackageManager();
                    ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                    CharSequence label = pm.getApplicationLabel(ai);
                    if (label != null) appName = label.toString();
                } catch (Throwable ignored) {}
                APP_LABEL_CACHE.put(pkg, appName);
            }
        }

        try {
            JSONObject obj = new JSONObject();
            obj.put("app", appName);
            obj.put("title", title);
            obj.put("text", text);
            obj.put("time", sbn.getPostTime());
            synchronized (RECENT) {
                RECENT.addFirst(obj);
                while (RECENT.size() > MAX_ITEMS) RECENT.removeLast();
            }

            // Zero-OAuth local cache for incoming email notifications (Gmail, Outlook, Yahoo, etc.)
            if (EMAIL_PACKAGES.contains(pkg)) {
                CharSequence bigTextSeq = extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
                CharSequence subTextSeq = extras.getCharSequence(Notification.EXTRA_SUB_TEXT);
                String bigText = bigTextSeq != null ? bigTextSeq.toString().trim() : "";
                String subText = subTextSeq != null ? subTextSeq.toString().trim() : "";
                // Skip generic Gmail summary notifications ("2 new messages") when empty
                boolean isGroupSummary = (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0;
                if (!isGroupSummary && (!title.isEmpty() || !text.isEmpty())) {
                    String subject = !text.isEmpty() ? text : subText;
                    String snippet = !bigText.isEmpty() ? bigText : text;
                    JSONObject emailObj = new JSONObject();
                    emailObj.put("sender", title.isEmpty() ? appName : title);
                    emailObj.put("subject", subject);
                    emailObj.put("snippet", snippet);
                    emailObj.put("timestamp", sbn.getPostTime());
                    emailObj.put("packageName", pkg);
                    emailObj.put("isRead", false);
                    synchronized (RECENT_EMAILS) {
                        RECENT_EMAILS.addFirst(emailObj);
                        while (RECENT_EMAILS.size() > MAX_EMAILS) RECENT_EMAILS.removeLast();
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    public static String getRecentEmailsJson() {
        JSONArray arr = new JSONArray();
        synchronized (RECENT_EMAILS) {
            for (JSONObject o : RECENT_EMAILS) arr.put(o);
        }
        return arr.toString();
    }

    public static void markEmailsRead() {
        synchronized (RECENT_EMAILS) {
            for (JSONObject o : RECENT_EMAILS) {
                try { o.put("isRead", true); } catch (Throwable ignored) {}
            }
        }
    }

    public static String getRecentJson() {
        JSONArray arr = new JSONArray();
        synchronized (RECENT) {
            for (JSONObject o : RECENT) arr.put(o);
        }
        return arr.toString();
    }

    public static void clearAll() {
        synchronized (RECENT) {
            RECENT.clear();
        }
        NovaNotificationListener svc = instance;
        if (svc != null) {
            try { svc.cancelAllNotifications(); } catch (Throwable ignored) {}
        }
    }

    public static boolean controlActiveMedia(Context context, String action) {
        if (!isConnected()) return false;
        try {
            MediaSessionManager msm = (MediaSessionManager) context.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (msm == null) return false;
            List<MediaController> controllers = msm.getActiveSessions(new ComponentName(context, NovaNotificationListener.class));
            if (controllers == null || controllers.isEmpty()) return false;

            MediaController target = controllers.get(0);
            for (MediaController mc : controllers) {
                PlaybackState st = mc.getPlaybackState();
                if (st != null && st.getState() == PlaybackState.STATE_PLAYING) {
                    target = mc;
                    break;
                }
            }

            MediaController.TransportControls tc = target.getTransportControls();
            switch (action) {
                case "next": tc.skipToNext(); return true;
                case "previous": tc.skipToPrevious(); return true;
                case "pause": tc.pause(); return true;
                case "play": tc.play(); return true;
                default: {
                    PlaybackState st = target.getPlaybackState();
                    if (st != null && st.getState() == PlaybackState.STATE_PLAYING) tc.pause();
                    else tc.play();
                    return true;
                }
            }
        } catch (Throwable e) {
            return false;
        }
    }

    public static MediaMeta getActiveMediaMetadata(Context context) {
        if (!isConnected()) return new MediaMeta(false, "", "", false, "");
        try {
            MediaSessionManager msm = (MediaSessionManager) context.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (msm == null) return new MediaMeta(false, "", "", false, "");
            List<MediaController> controllers = msm.getActiveSessions(new ComponentName(context, NovaNotificationListener.class));
            if (controllers == null || controllers.isEmpty()) return new MediaMeta(false, "", "", false, "");
            MediaController target = controllers.get(0);
            for (MediaController mc : controllers) {
                PlaybackState st = mc.getPlaybackState();
                if (st != null && st.getState() == PlaybackState.STATE_PLAYING) {
                    target = mc;
                    break;
                }
            }
            MediaMetadata meta = target.getMetadata();
            PlaybackState st = target.getPlaybackState();
            String title = meta != null ? meta.getString(MediaMetadata.METADATA_KEY_TITLE) : null;
            String artist = meta != null ? meta.getString(MediaMetadata.METADATA_KEY_ARTIST) : null;
            boolean playing = st != null && st.getState() == PlaybackState.STATE_PLAYING;
            return new MediaMeta(
                title != null || playing,
                title != null ? title : "",
                artist != null ? artist : "",
                playing,
                target.getPackageName()
            );
        } catch (Throwable e) {
            return new MediaMeta(false, "", "", false, "");
        }
    }
}

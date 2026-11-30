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

import com.getcapacitor.JSObject;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedList;
import java.util.List;

public class NovaNotificationListener extends NotificationListenerService {

    private static volatile NovaNotificationListener instance = null;
    private static final LinkedList<JSONObject> RECENT = new LinkedList<>();
    private static final int MAX_ITEMS = 25;

    public static boolean isConnected() {
        return instance != null;
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        instance = this;
        refreshActive();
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

    private void refreshActive() {
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active == null) return;
            synchronized (RECENT) {
                RECENT.clear();
            }
            for (StatusBarNotification sbn : active) {
                if (sbn != null && !sbn.isOngoing()) {
                    addSbn(sbn);
                }
            }
        } catch (Exception ignored) {}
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

        String appName = sbn.getPackageName();
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(sbn.getPackageName(), 0);
            CharSequence label = pm.getApplicationLabel(ai);
            if (label != null) appName = label.toString();
        } catch (Exception ignored) {}

        try {
            JSONObject obj = new JSONObject();
            obj.put("app", appName);
            obj.put("title", title);
            obj.put("text", text);
            obj.put("time", sbn.getPostTime());
            synchronized (RECENT) {
                RECENT.addFirst(obj);
                while (RECENT.size() > MAX_ITEMS) {
                    RECENT.removeLast();
                }
            }
        } catch (Exception ignored) {}
    }

    public static String getRecentJson() {
        NovaNotificationListener svc = instance;
        if (svc != null) {
            svc.refreshActive();
        }
        JSONArray arr = new JSONArray();
        synchronized (RECENT) {
            for (JSONObject o : RECENT) {
                arr.put(o);
            }
        }
        return arr.toString();
    }

    public static void clearAll() {
        synchronized (RECENT) {
            RECENT.clear();
        }
        NovaNotificationListener svc = instance;
        if (svc != null) {
            try {
                svc.cancelAllNotifications();
            } catch (Exception ignored) {}
        }
    }

    public static boolean controlActiveMedia(Context context, String action) {
        if (!isConnected()) return false;
        try {
            MediaSessionManager msm =
                (MediaSessionManager) context.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (msm == null) return false;
            List<MediaController> controllers =
                msm.getActiveSessions(new ComponentName(context, NovaNotificationListener.class));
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
                case "next":
                    tc.skipToNext();
                    return true;
                case "previous":
                    tc.skipToPrevious();
                    return true;
                case "pause":
                    tc.pause();
                    return true;
                case "play":
                    tc.play();
                    return true;
                default: {
                    PlaybackState st = target.getPlaybackState();
                    if (st != null && st.getState() == PlaybackState.STATE_PLAYING) {
                        tc.pause();
                    } else {
                        tc.play();
                    }
                    return true;
                }
            }
        } catch (Exception e) {
            return false;
        }
    }

    public static JSObject getActiveMediaMetadata(Context context) {
        JSObject info = new JSObject();
        if (!isConnected()) {
            info.put("active", false);
            return info;
        }
        try {
            MediaSessionManager msm =
                (MediaSessionManager) context.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (msm == null) {
                info.put("active", false);
                return info;
            }
            List<MediaController> controllers =
                msm.getActiveSessions(new ComponentName(context, NovaNotificationListener.class));
            if (controllers == null || controllers.isEmpty()) {
                info.put("active", false);
                return info;
            }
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

            info.put("active", title != null || playing);
            info.put("title", title != null ? title : "در حال پخش");
            info.put("artist", artist != null ? artist : "");
            info.put("isPlaying", playing);
            info.put("packageName", target.getPackageName());
            info.put("source", "external");
            return info;
        } catch (Exception e) {
            info.put("active", false);
            return info;
        }
    }
}

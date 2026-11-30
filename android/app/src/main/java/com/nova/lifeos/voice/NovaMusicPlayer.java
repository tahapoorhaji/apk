package com.nova.lifeos.voice;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.provider.MediaStore;

import com.getcapacitor.JSObject;

import java.util.ArrayList;
import java.util.List;

public final class NovaMusicPlayer {

    public interface Listener {
        void onTrackChanged(JSObject trackInfo);
    }

    private static class LocalTrack {
        final long id;
        final String title;
        final String artist;

        LocalTrack(long id, String title, String artist) {
            this.id = id;
            this.title = title;
            this.artist = artist;
        }
    }

    private final Context context;
    private MediaPlayer player;
    private final List<LocalTrack> playlist = new ArrayList<>();
    private int currentIndex = 0;
    private boolean isPlaying = false;
    private Listener listener;

    public NovaMusicPlayer(Context context) {
        this.context = context.getApplicationContext();
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    private void loadTracksIfNeeded() {
        if (!playlist.isEmpty()) return;
        ContentResolver cr = context.getContentResolver();
        Cursor cursor = cr.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            new String[]{
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.IS_MUSIC
            },
            MediaStore.Audio.Media.IS_MUSIC + " != 0",
            null,
            MediaStore.Audio.Media.TITLE + " ASC"
        );
        if (cursor != null) {
            try {
                int idIdx = cursor.getColumnIndex(MediaStore.Audio.Media._ID);
                int titleIdx = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE);
                int artistIdx = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST);
                while (cursor.moveToNext() && playlist.size() < 200) {
                    long id = idIdx >= 0 ? cursor.getLong(idIdx) : -1;
                    String title = titleIdx >= 0 ? cursor.getString(titleIdx) : "آهنگ";
                    String artist = artistIdx >= 0 ? cursor.getString(artistIdx) : "ناشناس";
                    if (id >= 0) {
                        playlist.add(new LocalTrack(id, title != null ? title : "آهنگ", artist != null ? artist : "ناشناس"));
                    }
                }
            } finally {
                cursor.close();
            }
        }
    }

    public boolean control(String action) {
        loadTracksIfNeeded();
        if (playlist.isEmpty()) return false;

        switch (action) {
            case "next":
                currentIndex = (currentIndex + 1) % playlist.size();
                playIndex(currentIndex);
                return true;
            case "previous":
                currentIndex = (currentIndex - 1 + playlist.size()) % playlist.size();
                playIndex(currentIndex);
                return true;
            case "pause":
                if (player != null && player.isPlaying()) {
                    player.pause();
                    isPlaying = false;
                    emitState();
                }
                return true;
            case "play":
                if (player != null && !player.isPlaying()) {
                    player.start();
                    isPlaying = true;
                    emitState();
                } else if (player == null) {
                    playIndex(currentIndex);
                }
                return true;
            default:
                if (player == null) {
                    playIndex(currentIndex);
                } else if (player.isPlaying()) {
                    player.pause();
                    isPlaying = false;
                    emitState();
                } else {
                    player.start();
                    isPlaying = true;
                    emitState();
                }
                return true;
        }
    }

    private void playIndex(int idx) {
        releasePlayer();
        LocalTrack t = playlist.get(idx);
        Uri contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, t.id);
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .build());
            player.setDataSource(context, contentUri);
            player.setOnPreparedListener(mp -> {
                mp.start();
                isPlaying = true;
                emitState();
            });
            player.setOnCompletionListener(mp -> {
                currentIndex = (currentIndex + 1) % playlist.size();
                playIndex(currentIndex);
            });
            player.prepareAsync();
        } catch (Exception e) {
            isPlaying = false;
            releasePlayer();
        }
    }

    public JSObject getCurrentTrackInfo() {
        JSObject info = new JSObject();
        if (playlist.isEmpty() || player == null) {
            info.put("active", false);
            return info;
        }
        LocalTrack t = playlist.get(currentIndex);
        info.put("active", true);
        info.put("title", t.title);
        info.put("artist", t.artist);
        info.put("isPlaying", isPlaying);
        info.put("source", "local");
        return info;
    }

    private void emitState() {
        if (listener != null) {
            listener.onTrackChanged(getCurrentTrackInfo());
        }
    }

    public void releasePlayer() {
        if (player != null) {
            try {
                player.stop();
                player.release();
            } catch (Exception ignored) {}
            player = null;
        }
        isPlaying = false;
    }
}

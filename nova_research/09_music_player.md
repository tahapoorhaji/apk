# 09 — Native Built-in Music Player Blueprint (AndroidX Media3 + Glisse)

**Target Stack:** Capacitor 6 (`com.nova.lifeos`), `compileSdkVersion 34` / `minSdkVersion 22` (`android/variables.gradle`), AndroidX Media3 (`ExoPlayer` + `MediaSessionService`), React 18/19, `glisse` (`^1.0.2`), `motion` (`^14.14.0`).

---

## 1. AndroidX Media3 (`ExoPlayer` + `MediaSessionService`)

### 1.1 Gradle Dependencies & Manifest Permissions
All Media3 artifacts must share the exact same version. For `compileSdkVersion 34` (currently configured in `android/variables.gradle`), **`1.5.1`** compiles cleanly; upgrading to `1.11.1+` requires bumping `compileSdkVersion` to 35/36.

```groovy
// android/app/build.gradle
dependencies {
    def media3_version = "1.5.1"
    implementation "androidx.media3:media3-exoplayer:$media3_version"
    implementation "androidx.media3:media3-session:$media3_version"
    implementation "androidx.palette:palette:1.0.0"
}
```

**`AndroidManifest.xml` Declarations:**
```xml
<!-- Android 13+ (API 33+) scoped audio vs legacy external storage -->
<uses-permission android:name="android.permission.READ_MEDIA_AUDIO" />
<uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" android:maxSdkVersion="32" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />

<service
    android:name=".music.NovaPlaybackService"
    android:exported="true"
    android:foregroundServiceType="mediaPlayback">
    <intent-filter>
        <action android:name="androidx.media3.session.MediaSessionService" />
    </intent-filter>
</service>
```

### 1.2 Scanning Local Audio (`MediaStore.Audio.Media`) & Album Art (`loadThumbnail`)
On Android 10+, direct `MediaStore.Audio.Albums.ALBUM_ART` file paths are deprecated/restricted under Scoped Storage. Use `ContentResolver.loadThumbnail()` on API 29+ with an `LruCache` + dominant color extraction via `androidx.palette.graphics.Palette`:

```java
package com.nova.lifeos.music;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Base64;
import android.util.Size;
import androidx.palette.graphics.Palette;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import java.io.ByteArrayOutputStream;

public final class LocalAudioScanner {

    private LocalAudioScanner() {}

    public static JSArray scanDeviceMusic(Context ctx) {
        JSArray tracks = new JSArray();
        ContentResolver cr = ctx.getContentResolver();
        String[] projection = {
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.DURATION
        };
        String selection = MediaStore.Audio.Media.IS_MUSIC + " != 0 AND " + MediaStore.Audio.Media.DURATION + " > 10000";

        try (Cursor c = cr.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection, selection, null,
                MediaStore.Audio.Media.DATE_ADDED + " DESC"
        )) {
            if (c == null) return tracks;
            while (c.moveToNext()) {
                long id = c.getLong(0);
                long albumId = c.getLong(4);
                Uri contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);

                JSObject item = new JSObject();
                item.put("id", String.valueOf(id));
                item.put("uri", contentUri.toString());
                item.put("title", c.getString(1));
                item.put("artist", c.getString(2));
                item.put("album", c.getString(3));
                item.put("albumId", String.valueOf(albumId));
                item.put("durationMs", c.getLong(5));
                tracks.put(item);
            }
        }
        return tracks;
    }

    public static JSObject loadArtworkAndAccent(Context ctx, long trackId) {
        JSObject res = new JSObject();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return res;
        Uri trackUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trackId);
        try {
            Bitmap bmp = ctx.getContentResolver().loadThumbnail(trackUri, new Size(256, 256), null);
            Palette palette = Palette.from(bmp).generate();
            int accent = palette.getVibrantColor(palette.getDominantColor(0xFF10B981));

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.JPEG, 82, baos);
            res.put("dataUrl", "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP));
            res.put("accentHex", String.format("#%06X", (0xFFFFFF & accent)));
        } catch (Exception ignored) {}
        return res;
    }
}
```

### 1.3 `NovaPlaybackService.java` (Audio Focus + Lock-Screen Controls + Hardware Equalizer)
- Setting `setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus= */ true)` inside `ExoPlayer.Builder` lets Media3 automatically duck/pause on incoming calls or NOVA voice TTS prompts.
- Capture `audioSessionId` via `AnalyticsListener.onAudioSessionId` (never immediately after `build()`, which returns `0` / `C.AUDIO_SESSION_ID_UNSET`) to attach `android.media.audiofx.Equalizer` & `BassBoost`:

```java
package com.nova.lifeos.music;

import android.media.AudioTrack;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

@UnstableApi
public class NovaPlaybackService extends MediaSessionService {

    private ExoPlayer player;
    private MediaSession mediaSession;
    private Equalizer equalizer;
    private BassBoost bassBoost;

    @Override
    public void onCreate() {
        super.onCreate();
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .setUsage(C.USAGE_MEDIA)
                .build();

        player = new ExoPlayer.Builder(this)
                .setAudioAttributes(attrs, true) // Automatic audio focus + becoming-noisy pause
                .setHandleAudioBecomingNoisy(true)
                .build();

        player.addAnalyticsListener(new AnalyticsListener() {
            @Override
            public void onAudioSessionIdChanged(EventTime eventTime, int audioSessionId) {
                if (audioSessionId != AudioTrack.ERROR_BAD_VALUE && audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
                    attachEffects(audioSessionId);
                }
            }
        });

        mediaSession = new MediaSession.Builder(this, player).build();
    }

    private void attachEffects(int sessionId) {
        releaseEffects();
        try {
            equalizer = new Equalizer(0, sessionId);
            equalizer.setEnabled(true);
            bassBoost = new BassBoost(0, sessionId);
            bassBoost.setEnabled(true);
        } catch (Exception ignored) {}
    }

    private void releaseEffects() {
        if (equalizer != null) { equalizer.release(); equalizer = null; }
        if (bassBoost != null) { bassBoost.release(); bassBoost = null; }
    }

    @Nullable
    @Override
    public MediaSession onGetSession(@NonNull MediaSession.ControllerInfo info) {
        return mediaSession;
    }

    @Override
    public void onDestroy() {
        releaseEffects();
        if (mediaSession != null) {
            mediaSession.getPlayer().release();
            mediaSession.release();
            mediaSession = null;
        }
        super.onDestroy();
    }
}
```
> Note: Also verify exact callback signature (`onAudioSessionIdChanged` vs `onAudioSessionId`) against Media3 `1.5.1` `AnalyticsListener` during Gradle build.

---

## 2. Glisse Liquid Glass Player UI & Live Dynamic Island Sync

### 2.1 Full-Screen Liquid Glass Player
- **Dynamic Backdrop (`data-glisse-backdrop=""`):** Render a blurred, slowly breathing `<img>` / gradient canvas driven by `accentHex` extracted via `Palette`, so every Glisse control (`Slider`, `Toolbar`, `Button`, `Sheet`) refracts real album-art colors.
- **Seek Bar & Volume:** Use Glisse `<Slider aria-label="موقعیت پخش" value={positionSec} max={durationSec} onValueChange={seekTo} />` (never `onChange`).
- **Queue & Equalizer:** Present the Up-Next queue and 5-band `Equalizer` + `BassBoost` sliders inside a draggable Glisse `<Sheet title="صف پخش" snapPoints={[0.45, 0.9]}>`.
- **Shared Element Morph:** Animate album cover between **Dynamic Island Music Pill** (`layoutId="nova-album-art"`) and full-screen player using `motion` springs.

### 2.2 Bi-Directional Dynamic Island Sync & Voice Commands
1. **Zustand Store (`useMusicStore`):** Single source of truth updated by Media3 `Player.Listener` bridge events (`playbackStateChanged`, `mediaItemTransition`, `isPlayingChanged`) + 1s progress ticker while `isPlaying === true`.
2. **Dynamic Island Pill:** Shows rotating album thumbnail, mini 3-bar equalizer `motion` animation, play/pause toggle, and tap-to-expand into the full Music Applet.
3. **Voice MCP Commands:**
   - *«آهنگ بعدی»* / *«قبلی»* / *«قطعش کن»* → `MediaController.seekToNext()` / `pause()`.
   - *«پلی‌لیست X رو پخش کن»* → Fuzzy match playlist/artist via `minisearch`, set `MediaItem` queue on `MediaController`, and start playback.

---

## 3. Open-Source GitHub References (Verified)

| Repository | GitHub URL | Notes |
|---|---|---|
| **AndroidX Media3** | `https://github.com/androidx/media` | Official ExoPlayer + `MediaSessionService` + reference UAMP/session demos. |
| **Fossify Music Player** | `https://github.com/FossifyOrg/Music-Player` | Clean open-source Android `MediaStore` scanner, queue, and equalizer reference. |

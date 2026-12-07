# 09 — NOVA Native Music Player

**Review date:** 2026-12-07  
**Scope:** AndroidX Media3 ExoPlayer + MediaSessionService, local MediaStore library, background playback, audio effects, Capacitor/React UI synchronization.

## Executive decisions

1. Run ExoPlayer and MediaSession inside one `MediaSessionService` (or `MediaLibraryService` if NOVA exposes a browsable catalog). Do not keep the actual playback engine inside the React Activity.
2. Use Media3's automatic audio-focus handling with audio attributes and a local wake mode; handle noisy-device/headphone disconnect and service lifecycle.
3. Query MediaStore with the least required permission. Android 13+ uses `READ_MEDIA_AUDIO`; older targets use `READ_EXTERNAL_STORAGE` up to API 32. Prefer the system Photo Picker only for user-selected one-off imports if whole-library access is not necessary.
4. Use `Equalizer`/`BassBoost` only when supported and attach them to ExoPlayer's current audio session ID. Hardware/vendor effects are optional and may be absent or have no control; do not promise identical output across devices.
5. The top NOVA “Dynamic Island” music pill is an in-app UI component, not a system-wide Android API. Sync it with a native `MediaController`/event stream; Android lock-screen controls come from MediaSession.

## 1. Dependencies and manifest

Use one aligned Media3 version across all modules. Current Android developer docs show Media3 `1.11.1` in examples; verify the latest stable and pin it through the version catalog before release.

```kotlin
dependencies {
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-session:1.11.1")
    implementation("androidx.media3:media3-ui:1.11.1")
}
```

Permissions:

```xml
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />
<uses-permission android:name="android.permission.READ_MEDIA_AUDIO" />
<uses-permission
    android:name="android.permission.READ_EXTERNAL_STORAGE"
    android:maxSdkVersion="32" />
<uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
```

`POST_NOTIFICATIONS` is a runtime permission on Android 13+. The foreground service's media notification has platform-specific handling, but NOVA should still request notification permission for its ordinary user-facing alerts and explain the value. Do not request audio-library access until the user opens the music library feature.

Service declaration:

```xml
<service
    android:name=".media.NovaPlaybackService"
    android:exported="true"
    android:foregroundServiceType="mediaPlayback">
    <intent-filter>
        <action android:name="androidx.media3.session.MediaSessionService" />
        <action android:name="android.media.browse.MediaBrowserService" />
    </intent-filter>
</service>
```

Media sessions are designed to be accessed by system controllers/headsets and other approved clients. Since the service is exported, implement `onConnect`/`onConnectAsync` to grant only supported commands and media items; do not expose arbitrary file paths or privileged NOVA commands to controllers.

## 2. Playback service

```java
public final class NovaPlaybackService extends MediaSessionService {
    private ExoPlayer player;
    private MediaSession mediaSession;

    @Override public void onCreate() {
        super.onCreate();
        player = new ExoPlayer.Builder(this)
                .setAudioAttributes(
                    new androidx.media3.common.AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    /* handleAudioFocus= */ true)
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .build();
        mediaSession = new MediaSession.Builder(this, player).build();
    }

    @Override public MediaSession onGetSession(MediaSession.ControllerInfo controllerInfo) {
        return mediaSession;
    }

    @Override public void onDestroy() {
        if (mediaSession != null) mediaSession.release();
        if (player != null) player.release();
        mediaSession = null;
        player = null;
        super.onDestroy();
    }
}
```

The sample shows the core lifecycle. In production, add a session callback to validate controller package/commands, manage queue restoration, and handle media item requests. Use `MediaLibraryService` instead if you need a proper browsable library tree for Android Auto/other controllers.

### Audio focus and interruptions

- Let ExoPlayer manage focus via `setAudioAttributes(audioAttributes, true)`.
- Handle audio becoming noisy (headphones unplugged/Bluetooth disconnect) by pausing; do not unexpectedly continue through the speaker.
- Respect transient focus loss (duck/pause according to content and focus callback behavior) and permanent focus loss.
- Use `C.WAKE_MODE_LOCAL` while background playback is active; avoid `WAKE_MODE_NETWORK` for local audio.
- Release the player/session and audio effects in service lifecycle; do not leave a permanent foreground service when playback is stopped.
- On Android 14+, foreground-service type/permission must match media playback. Start playback from a user-visible flow; do not start a music FGS from arbitrary background work.

## 3. MediaStore scanning

### 3.1 Query permission

- API 33+: request `READ_MEDIA_AUDIO` at runtime.
- API 32 and below: `READ_EXTERNAL_STORAGE` as needed.
- For a file the user explicitly selects, consider Storage Access Framework (`ACTION_OPEN_DOCUMENT`) rather than broad library access.

### 3.2 Query pattern

```java
String[] projection = {
    MediaStore.Audio.Media._ID,
    MediaStore.Audio.Media.TITLE,
    MediaStore.Audio.Media.ARTIST,
    MediaStore.Audio.Media.ALBUM,
    MediaStore.Audio.Media.ALBUM_ID,
    MediaStore.Audio.Media.DURATION,
    MediaStore.Audio.Media.MIME_TYPE,
    MediaStore.Audio.Media.DATE_ADDED,
    MediaStore.Audio.Media.IS_MUSIC
};
String selection = MediaStore.Audio.Media.IS_MUSIC + " != 0";
String sortOrder = MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC";

try (Cursor c = getContentResolver().query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        projection, selection, null, sortOrder)) {
    if (c != null) {
        while (c.moveToNext()) {
            long id = c.getLong(c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID));
            Uri contentUri = ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
            // Store contentUri + metadata in local index; do not store raw filesystem paths.
        }
    }
}
```

Run scans off the UI thread, page when the device has a large library, and register a `ContentObserver` for changes. Do not repeatedly rescan the entire device on every app launch. `MediaStore` may include audio that is not a song; allow user filters for recordings, podcasts, ringtones and hidden folders.

### 3.3 Playlists and album art

- Query `MediaStore.Audio.Albums` and `MediaStore.Audio.Artists` for album/artist grouping.
- MediaStore playlists have provider-specific behavior and may not be populated consistently by all apps/OEMs. Maintain NOVA's own playlists in the local database; optionally import provider playlists.
- Use `MediaMetadataRetriever` with the content URI to extract embedded picture metadata when available; fall back to a generic cover. Cache thumbnails under app-private storage and invalidate on media row changes.
- Avoid persisting `_data` absolute filesystem paths; use content URIs and persisted URI permissions where the user selected documents.

## 4. MediaController and Capacitor bridge

React must not instantiate a second player. Connect the UI to the native service through a `MediaController` and expose a narrow Capacitor plugin API:

```ts
export type PlaybackSnapshot = {
  isPlaying: boolean;
  title?: string;
  artist?: string;
  album?: string;
  durationMs: number;
  positionMs: number;
  bufferedMs: number;
  repeatMode: 'off' | 'one' | 'all';
  shuffle: boolean;
};

export interface NovaMusicPlugin {
  getSnapshot(): Promise<PlaybackSnapshot>;
  play(mediaId: string): Promise<void>;
  pause(): Promise<void>;
  seekTo(positionMs: number): Promise<void>;
  skipNext(): Promise<void>;
  skipPrevious(): Promise<void>;
  setShuffle(enabled: boolean): Promise<void>;
  setRepeat(mode: PlaybackSnapshot['repeatMode']): Promise<void>;
  addListener(event: 'playbackChanged', cb: (s: PlaybackSnapshot) => void): Promise<PluginListenerHandle>;
}
```

Native side must validate `mediaId` against the local library index; never accept an arbitrary path or URI from JS. Queue operations should use stable IDs and persist only the queue and position needed for playback resumption.

Use event callbacks for state changes and a modest interval for progress (e.g. 500–1000 ms while the player screen is visible); do not emit high-frequency bridge events continuously while the UI is backgrounded. The service remains the source of truth.

## 5. Equalizer and BassBoost

Android's `AudioEffect` family includes `Equalizer`, `BassBoost`, `Virtualizer`, `PresetReverb` and `DynamicsProcessing`. Effects must be attached to a specific audio session ID. Attaching insert effects to session `0` (global mix) is deprecated.

```java
int sessionId = player.getAudioSessionId();
if (sessionId != C.AUDIO_SESSION_ID_UNSET) {
    try {
        Equalizer eq = new Equalizer(0, sessionId);
        if (eq.getNumberOfBands() > 0) {
            eq.setEnabled(true);
            // Query band level range/frequencies; do not assume 5 bands or fixed Hz values.
        }
        BassBoost bass = new BassBoost(0, sessionId);
        if (bass.getStrengthSupported()) {
            bass.setStrength((short) 250); // strength is 0..1000 in the Android API
            bass.setEnabled(true);
        }
    } catch (UnsupportedOperationException | IllegalArgumentException e) {
        // Device effect unavailable; disable UI control gracefully.
    }
}
```

Implementation must handle control ownership, `AudioEffect.OnEnableStatusChangeListener`, player recreation/new audio session IDs, release/reattach, and unsupported devices. Persist user EQ bands as settings, but re-query device band count/range and clamp values per device. Do not claim that these effects are “hardware equalizer” on every phone; many are software/vendor DSP effects.

## 6. NOVA glass player UX

- Full-screen artwork panel, extracted dominant colors with a dark overlay to keep text readable.
- Title/artist and duration/position use LTR numeric regions; Persian labels and navigation remain RTL.
- Seek slider updates optimistically but sends seek commands at drag completion to avoid bridge chatter.
- Queue sheet supports reorder/remove and “play next”; queue is native authoritative state.
- Top NOVA music pill mirrors `isPlaying`, title and playback controls; tapping expands the applet.
- Lock screen, notification shade, Bluetooth headset and system media controls come from MediaSession metadata/state.
- Voice intents: “آهنگ بعدی” → `skipNext`; “پلی‌لیست X رو پخش کن” → resolve local playlist, show the selected playlist/first track, then play. Do not start playback from an untrusted voice transcript without confirming ambiguous playlist matches.
- Do not use the Dynamic Island term as a claim about Android OS UI; it is NOVA's own design language.

## 7. Open-source references

- https://github.com/androidx/media — official AndroidX Media3 source and demos; use as primary API reference.
- https://github.com/eliudm/MusicPlayer — Media3 player sample with `MediaSessionService`, MediaStore and Android audio effects; inspect its current LICENSE before copying.
- https://github.com/CAt0mIcS/Tachyon — large open-source Android music/media project with Media3 service patterns; inspect module licenses and architecture before reuse.
- https://github.com/dev-mohamed-abdalnabi/Next-Video — code search result showing Media3 service + MediaStore mapping; use only as a narrow code reference and verify license.

## 8. QA checklist

- [ ] Android 12, 13, 14, 15; notification permission granted/denied.
- [ ] Media permission denied/revoked; empty library; large library; malformed metadata.
- [ ] Local audio survives screen lock and app UI destruction; service stops after playback ends.
- [ ] Headphone unplug, Bluetooth route change, phone call, navigation audio focus and transient focus loss.
- [ ] Lock screen, notification controls, headset buttons, Bluetooth controller.
- [ ] Queue restoration after process death; deleted/moved file behavior.
- [ ] Equalizer unavailable, no control, effect session changes and vendor differences.
- [ ] Album art extraction failure, huge artwork, corrupt media file.
- [ ] React/native state synchronization; no duplicate players; no excessive progress events.
- [ ] Voice ambiguity and playlist not found; no unintended playback.

## Sources

- Media3 ExoPlayer app guide: https://developer.android.com/media/implement/playback-app
- Media3 background playback: https://developer.android.com/media/media3/session/background-playback
- MediaSessionService API: https://developer.android.com/reference/androidx/media3/session/MediaSessionService
- Android MediaStore / media permissions: https://developer.android.com/reference/android/Manifest.permission#READ_MEDIA_AUDIO
- Android AudioEffect: https://developer.android.com/reference/android/media/audiofx/AudioEffect
- AndroidX Media3 source: https://github.com/androidx/media

**Critical warnings:** Media3 session is the playback source of truth; don't instantiate separate React playback. Audio effects are device-dependent and must attach to the player audio session. The “Dynamic Island” is NOVA UI only, not a native Android system API.

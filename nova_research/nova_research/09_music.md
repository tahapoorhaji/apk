# 09 — Native Built-in Music Player
**NOVA OS** · Capacitor 6 (Java) + React 18 + Glisse  
**Date:** 2026-12-07

---

## 1. AndroidX Media3 (ExoPlayer + MediaSessionService)

- Scan local audio via `MediaStore.Audio.Media` (albums, artists, playlists, embedded album art).
- Background playback: `MediaSessionService` + foreground service with media-style notification and lock-screen controls.
- Audio focus handling (`AudioManager` / Media3 audio attributes).
- Hardware effects: `Equalizer`, `BassBoost` via `AudioEffect` APIs (session ID from ExoPlayer).

**Bridge surface**: play/pause/seek/next/prev, queue management, equalizer presets, current track metadata + art.

## 2. Glisse Liquid Glass Player UI & Dynamic Island Sync

- Full-screen player: large album art with color extraction (palette → glass tint), seek slider, queue bottom sheet, lyrics placeholder.
- Bi-directional sync with NOVA Dynamic Island Music Pill (now-playing, progress, controls).
- Voice: «آهنگ بعدی», «پلی لیست X رو پخش کن».

Media3 is the modern, supported stack (successor to ExoPlayer standalone + MediaSessionCompat). Use it exclusively for new code.
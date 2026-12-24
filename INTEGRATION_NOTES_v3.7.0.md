# Aurelia Music v3.7.0 Integration Notes

## New Dependencies Added (`app/build.gradle.kts`)
- `io.github.junkfood02.youtubedl-android:library:0.18.1`
- `io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1`
- Configured `abiFilters += listOf("arm64-v8a", "armeabi-v7a")` and `packaging.jniLibs.useLegacyPackaging = true`.

## New Modules
- `media/YtDlpDownloadManager.kt` — Native in-app yt-dlp + FFmpeg engine (`ORIGINAL` untouched audio, `M4A`, `OPUS`, `FLAC` lossless container, `MP3_320`), metadata & thumbnail embedding, persistent queue, retry/cancel, one-tap `yt-dlp` self-update, `MediaScannerConnection.scanFile()`, and actionable notifications that open directly to `downloads`.
- `media/ArtworkRepository.kt` — Centralized offline-first image cache (`filesDir/aurelia_art_cache/`).
- `data/ListeningStatsTracker.kt` — Real playback event tracking (ignores skips < 25s), today/7d/30d/total listening times, top artists/genres/songs.
- `data/BackupRestoreManager.kt` — Versioned portable SAF JSON backup/restore (`schemaVersion = 1`).
- `ui/AureliaDownloadsSheet.kt` — Transparent Liquid Glass Downloads queue with YouTube Music URL paste bar, live progress, speed/ETA, cancel/retry, and error logs.
- `ui/AureliaStatsSheet.kt` — Transparent Liquid Glass Listening Statistics screen with bar charts.

## Host Repo Notes (Files Not Present in This Overlay)
The following host repository files were not inside this overlay, so please confirm/add if needed:
1. `AndroidManifest.xml`:
   - `android:requestLegacyExternalStorage="true"` (only if targeting Android 10 compatibility).
   - Ensure `POST_NOTIFICATIONS` permission is present for download & update notifications (already requested in `MainActivity.kt`).
2. `Spotify PKCE`: Register your own Spotify Developer Client ID and redirect URI (`aurelia://spotify-callback`) in your Spotify Developer Dashboard — no secrets are embedded in the APK.
3. `AudioDspController.kt` & `AppDatabase.kt`: Not included in this overlay, so equalizer persistence and Room migrations were left untouched to avoid overwriting existing host files.

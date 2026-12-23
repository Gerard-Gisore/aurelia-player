# Aurelia Music v3.3.0 — Liquid Glass Premium Redesign

## Version
- `versionCode = 5`
- `versionName = "3.3.0"`

## Summary of Redesign
1. **Authentic Apple-Inspired Liquid Glass System (`ui/glass/LiquidGlassSystem.kt`, `ui/AureliaThemeMode.kt`)**
   - Replaced the flat glowing cyan/blue 5-ring concentric stroke rectangles with a 4-tier optical material system (`SUBTLE`, `SURFACE`, `FLOATING`, `PROMINENT`).
   - Added dark obsidian and light alabaster frosted surfaces, subtle artwork-derived ambient refraction, top specular light sheen, optional caustic drift (`MAXIMUM` profile), bottom inner bevel shadow, hairline Fresnel rim border, and depth-aware shadows.
   - Fixed `shade()` so Light Mode preserves proper tonal elevation instead of washing every color out to `#EAF1FB`.
   - Added `AureliaPalette` semantic design tokens shared across every screen.

2. **Full-Screen Playlist, Album, Artist & Song Info Pages (`ui/AureliaSongList.kt`, `ui/AureliaTrackActions.kt`)**
   - Completely replaced oversized plain-text playlist dialogs with a full-screen responsive `SongListScreen` featuring a **2x2 Artwork Collage**, category badge, track count, total duration, description, Play, Shuffle, inline filter search, Play All Next / Add All to Queue, Edit/Rename, and Delete.
   - Added dedicated `AlbumDetailScreen` (large artwork, release year, genre, expandable Wikipedia album description with source attribution, artist jump link, numbered tracklist).
   - Added dedicated `ArtistDetailScreen` (circular portrait, genre pills, expandable Wikipedia biography with source attribution, Popular Tracks, Discography carousel, Related Artists).
   - Added dedicated `SongInfoSheet` extracting real embedded file metadata (`MediaMetadataRetriever`: album artist, composer, year, genre, track #, bitrate, sample rate, size, folder, play count, embedded lyrics availability).
   - Replaced the raw Material `AlertDialog` track menu and smart rules editor with a sleek glass `ModalBottomSheet` and full-screen `SmartRulesDialog`.

3. **Flagship Unified Now Playing + Synced Lyrics + Queue (`ui/AureliaNowPlaying.kt`)**
   - Removed the duplicate competing `NowPlayingSheet` layout so Now Playing is one cohesive flagship experience.
   - Responsive portrait and landscape layouts.
   - Gestures: horizontal artwork swipe (prev/next with slide & tilt feedback), swipe down (minimize), swipe up (open synced lyrics), double-tap artwork (configurable: Favorite / Play-Pause / Lyrics / Disabled with toast feedback), long-press artwork (contextual sheet), tap/drag glass seekbar with live time preview.
   - Upgraded Synced Lyrics panel: live timestamp auto-scroll, manual-scroll pause with **Follow** button, tap-to-seek, adjustable font size (`A-` / `A+`), sync offset (`-0.5s` / Reset / `+0.5s`), source badge, and **Manual LRCLIB Search** dialog.
   - Upgraded `AureliaQueue`: swipe-to-remove, drag-handle reorder, Save Playlist, Clear Upcoming.

4. **Metadata & Lyrics Consistency (`media/LyricsService.kt`, `ui/PlayerViewModel.kt`)**
   - Strict lyrics priority chain: Embedded tags (ID3 `USLT` / Vorbis `LYRICS`) -> Local `.lrc` sidecar file -> Cached -> Online LRCLIB (exact + title/artist/duration verified search) -> Lyrics.ovh -> Manual search.
   - Stronger Wikipedia matching filter avoiding false hits on stop words ("the", "a", etc.).
   - Consistent resolved metadata shared across Library, Now Playing, Queue, Album, Artist, Song Info, AI context, and Widget.

5. **Curated Customizable Home Screen (`ui/AureliaHome.kt`)**
   - Greeting + Search + Customize Home modal to toggle visible sections.
   - Continue Listening hero card, Daily Mix & Smart Mixes **2x2 artwork collage cards**, Recently Played, Recently Added, Your Playlists, Recommended Albums, Favorite Artists, and Quick Library Access tiles.

6. **Library Organization (`ui/AureliaRoot.kt`, `ui/AureliaComponents.kt`)**
   - Clean Oto Music-inspired song rows with artwork, title, artist/album, favorite heart, duration, contextual `⋮` menu, **compact vs comfortable** density toggle, **swipe left/right** configurable actions, and **long-press multi-select** batch queue/playlist saving.
   - Albums and Artists now support **Grid & List** layout toggles.

7. **Equalizer & AI DJ (`ui/AureliaEqualizer.kt`, `ui/AureliaAiDj.kt`)**
   - Equalizer preserves 100% of real hardware `AudioEffect` DSP bindings (`dspController.applyEq`), adding 10 built-in presets, custom preset saving/deleting, Reset, and polished sliders.
   - AI DJ redesigned with aligned user/assistant glass bubbles, structured heading/bullet rendering, embedded **artwork song cards**, Save Playlist, Clear History, and one-tap EQ preset suggestions.

## Termux & GitHub Actions Deploy Commands
```bash
cd ~/aurelia
unzip -o /sdcard/Download/Aurelia-Music-v3.3-Redesigned-Premium.zip -d ~/aurelia
git add .
git commit -m "Aurelia Music v3.3.0: Liquid Glass complete premium redesign"
git push
```
Then download `Aurelia-LiquidGlass-APK` (`app-debug.apk`) from your GitHub Actions run.

## Verification Notes
- Static verification passed for all 20 Kotlin files (balanced delimiters, 72/72 `viewModel.<member>` references resolved, zero hardcoded API keys).
- APK compilation was NOT run in this sandbox because Android SDK / Gradle offline cache are not available in this VM environment.

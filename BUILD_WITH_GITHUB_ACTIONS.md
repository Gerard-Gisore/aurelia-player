# Build Aurelia (Native Kotlin + Jetpack Compose + Media3 + AGSL Liquid Glass) APK

Because native Kotlin + Jetpack Compose + AGSL shaders need JDK 17 and the Android SDK, the fastest way from **Termux** is pushing to a private **GitHub repo** so **GitHub Actions** compiles the APK in ~3 minutes for free (no Android Studio needed).

## 1. Extract in Termux
```bash
rm -rf ~/aurelia
unzip ~/storage/downloads/aurelia-liquid-glass-android.zip -d ~/aurelia
cd ~/aurelia
```

## 2. Create a private GitHub repo & push
Create a new **private** repo on GitHub (e.g. `aurelia-player`), then run:
```bash
git init
git add .
git commit -m "Aurelia native Android Liquid Glass player"
git branch -M main
git remote add origin https://github.com/YOUR_USERNAME/aurelia-player.git
git push -u origin main
```

## 3. Download your installable APK
1. Open your GitHub repo → **Actions** tab.
2. Click **Build Aurelia APK** → wait ~3 minutes for the green checkmark.
3. Scroll to **Artifacts** → download **`Aurelia-LiquidGlass-APK`** (unzip and install `app-debug.apk`).

## Fixes Included vs. the Expo v3 Prototype
- **Real Media3 `MediaSessionService` + `ExoPlayer`**: Shows in Android's **Dynamic Island / status-bar pill**, lock screen, notification shade, and Bluetooth controls.
- **Real Embedded FLAC / MP3 / M4A Artwork & Metadata**: Custom Coil `EmbeddedArtworkFetcher` (`MediaMetadataRetriever`) + `MediaStore` reader loads embedded posters, albums, genres, and years immediately.
- **True AGSL `RuntimeShader` Liquid Glass**: Real-time refraction/displacement, specular highlights, Fresnel edges, adaptive `Palette` tinting from album artwork, and 3 graphics profiles (`Maximum`, `Balanced`, `Performance`).
- **Native 60/120fps Transitions & Back Gestures**: Instant `AnimatedVisibility` + `BackHandler` + zero React Native bridge lag.
- **Gemini 2.5 Flash**: Fixes the `gemini-2.0-flash` 404 error, with automatic fallback to `gemini-2.5-flash-lite` and zero hardcoded API keys in source.
- **Per-Session Hardware DSP & Real FFT Visualizer**: `Equalizer`, `BassBoost`, `Virtualizer`, `LoudnessEnhancer`, and `PresetReverb` attach directly to ExoPlayer's `audioSessionId`.

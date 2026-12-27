# Viby — Pure-Audio AMOLED Music Player for Android (v2.2.2)

Viby is a Spotify-inspired Android music player powered by YouTube Music's InnerTube API with **strict Official Audio & Official Instrumental enforcement** (`MUSIC_VIDEO_TYPE_ATV` only), **real-time mathematical DSP & acoustics processing**, **weekly Made For You mixes (Release Radar, Discover Weekly, Daily Mixes, Genre Mix)** with **Spotify-style procedural cover art**, **local HQ audio import (FLAC/WAV/M4A/OPUS/MP3)**, **custom playlist cover art & profile photo**, **adaptive phone/tablet/desktop UI**, **custom fox mascot logo & physics-driven splash screen**, **hardened background playback**, and a **True Pitch-Black AMOLED** (`#000000`) interface.

## Key Features
- **Custom Brand Logo & Physics Splash Screen**:
  - Seamless `#121715` adaptive launcher icon (`mipmap-anydpi-v26/ic_launcher.xml`) and cold-start native `windowBackground` splash (`drawable/splash_background.xml`).
  - Compose `SplashOverlay` driven by the exact closed-form **underdamped harmonic oscillator** step response $x(t)$ and propagating acoustic wave arcs fading by inverse distance ($\alpha \propto 1/r$).
- **Real-Time Acoustics & Mathematical DSP (`AudioDspMath` & `VibyAudioProcessor`)**:
  - Custom allocation-free Media3 `BaseAudioProcessor` supporting both `PCM_16BIT` and `PCM_FLOAT`:
    - **20 Hz Butterworth 2nd-Order High-Pass Biquad** (RBJ Audio EQ Cookbook, Direct Form II Transposed) to remove DC offset & infrasonic rumble.
    - **Bauer Stereophonic-to-Binaural (BS2B) Headphone Crossfeed** using an exact 1st-order RC low-pass shadow filter ($\alpha = e^{-2\pi f_c / f_s}$, $f_c = 700\text{ Hz}$).
    - **$C^1$-Continuous $\tanh$ Soft-Knee Peak Limiter** (strictly linear below `0.85`, guaranteed $|y| < 1.0$).
    - **Live 512-point Hann-windowed Cooley–Tukey Radix-2 FFT** mapped to 24 logarithmic frequency bands (`32 Hz–16 kHz`) with exponential attack/release ballistics ($\alpha = 1 - e^{-\Delta t / \tau}$) and true **RMS / Peak / Crest Factor (DR) dBFS** metering driven exclusively by decoded PCM samples.
- **Made For You & Weekly Friday Auto-Refresh**:
  - Generates 5 mixes persisted in Room v5 (`MIGRATION_4_5`): **Release Radar**, **Discover Weekly**, **Daily Mix 1**, **Daily Mix 2**, and a rotating **Genre/Mood Mix**, targeting **50–52 unique official studio tracks per mix** with round-robin artist interleaving.
  - Automatically refreshes once per **Friday 00:00** cycle (local timezone) when online, plus manual **Refresh** buttons on the Home shelf and inside every Mix Detail screen.
  - **Procedural Cover Art (`MixCoverArt`)**: native Compose `Canvas` + `AsyncImage` templates (diagonal duotone radar arcs for Release Radar, curved ribbons for Discover Weekly, vertical accent stripe + 2×2 collage for Daily Mix, concentric vinyl rings for Genre Mix).
  - Honest scope: anonymous InnerTube API does not expose Spotify's private follow-release-date graph, so Release Radar queries latest official studio tracks from your top artists & weekly picks without fabricating fake release dates.
- **Playlists, Custom Cover Art & User Profile**:
  - Full Create, Edit, Pin/Unpin, Duplicate, and Delete playlist flows (both from Library and inside Collection Detail with confirmation dialogs).
  - Pick custom **playlist/album cover art** and a **profile photo** from device files (`OpenDocument("image/*")`), saved safely inside app-internal storage (`filesDir/images/`) with 10 MB read cap, EXIF rotation fix, OOM-safe downscaling, atomic writes, and canonical path containment cleanup.
  - Display name & avatar shown in Home greeting, Library header, and Settings Profile card.
- **Local HQ Audio Import (Zero Extra Permissions)**:
  - Import user-owned `FLAC`, `WAV`, `M4A`/`ALAC`, `OPUS`, `OGG`, and `MP3` files via Android Storage Access Framework (`OpenMultipleDocuments`) with persistable read URI permissions (`content://`).
  - Reads metadata (`title`, `artist`, `album`, `duration`, `bitrate`, `sample rate`) via `MediaMetadataRetriever` and avoids remote radio/lyrics/download calls for local tracks.
- **Audio Engine & Live Telemetry**:
  - 32-bit float PCM `DefaultAudioSink` pipeline, tuned `DefaultLoadControl` buffer, conservative `Equalizer` presets (`<= 450 mB`), `BassBoost`, **3D Soundstage (`Virtualizer`)**, `LoudnessEnhancer`, **Speed & Pitch (`PlaybackParameters`)**, `Skip Silence`, and fade-out `Sleep Timer`.
  - Real-time ExoPlayer `onTracksChanged` audio telemetry showing decoded codec, bitrate, sample rate (`44.1kHz–192kHz`), and channels (`Mono`/`Stereo`).
  - Honest audio policy: anonymous YouTube Music streams remain lossy Opus/AAC; lossless HQ comes from local user-owned files.
- **Strict Official Audio & Instrumental Filter**:
  - Enforces YouTube Music's Songs-only search parameter (`EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D`).
  - Hard-requires `MUSIC_VIDEO_TYPE_ATV`, square 1:1 artwork (`https://` only, rejecting 16:9 and 9:16 video frames), and blocks MV, lyric videos, lyrics, karaoke, sing-along, covers, slowed+reverb, nightcore, 8D audio, live performances, fancams, reactions, podcasts, and karaoke/cover/lyric aggregator channels across Search, Home, and Up-Next Radio.
- **Security Hardening**:
  - `allowBackup="false"`, `usesCleartextTraffic="false"`, HTTPS-only stream/artwork URLs, strict `videoId` validation, canonical path containment + 100 MB cap in `OfflineDownloadManager`, 5 MB bounded backup import with string/count limits, and safe share intents.
- **Adaptive Layout & Interactive UX**:
  - Single-source `WindowLayout` (`COMPACT` bottom bar, `MEDIUM`/`EXPANDED` left `NavigationRail`, adaptive 2/3/4 Quick Access grid, max-width content container, and 2-pane side-by-side landscape/tablet/PC `NowPlayingSheet`).
  - 1-tap Heart in `TrackRow`, `-10s` / `+10s` seek controls and remaining queue duration in `NowPlayingSheet`, unique artist count in collection headers, spring-animated artwork scale, Shuffle pill on Home feeds, swipe left/right on `MiniPlayer`, remaining-time toggle, live search suggestions, and animated Play/Pause icons.
- **Background Playback & Offline Listening**:
  - `WAKE_LOCK`, `stopWithTask="false"`, Android 13+ runtime `POST_NOTIFICATIONS`, custom monochrome notification icon, lock-screen Like toggle, `onTaskRemoved` persistence, and `ON_RESUME` permission/battery health status in Settings.
  - Process-scoped offline downloads, strict Offline Mode, Auto-Download Liked Songs, Offline-Only Search, storage repair (including SAF `content://` readability checks), Room v3 (`MIGRATION_1_2`, `MIGRATION_2_3`), Listening Stats, and JSON Backup Export/Import.

## Build & Test
Requires **JDK 17** and **Android SDK API 35**.
- Unit tests: `./gradlew testDebugUnitTest`
- Debug build: `./gradlew assembleDebug`

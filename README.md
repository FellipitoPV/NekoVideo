<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.webp" width="88" alt="">
</p>

<h1 align="center">NekoVideo</h1>

<p align="center">
  <a href="https://kotlinlang.org/"><img src="https://img.shields.io/badge/Kotlin-2.2.10-7F52FF?logo=kotlin&amp;logoColor=white" alt="Kotlin 2.2.10"></a>
  <a href="https://developer.android.com/"><img src="https://img.shields.io/badge/Android-11%2B-27864B?logo=android&amp;logoColor=white" alt="Android 11+"></a>
  <a href="https://developer.android.com/jetpack/compose"><img src="https://img.shields.io/badge/UI-Jetpack%20Compose-3367D6?logo=jetpackcompose&amp;logoColor=white" alt="Jetpack Compose"></a>
  <a href="https://mpv.io/"><img src="https://img.shields.io/badge/Playback-mpv%20%2B%20Media3-C45112" alt="Playback with mpv and Media3"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL%20v3-0075B8" alt="GPL v3 license"></a>
</p>

<p align="center">
  A local video player for Android. Browse your folders, pick up where you left off, and cast to your TV.
</p>

<p align="center">
  <a href="https://github.com/FellipitoPV/NekoVideo/releases/latest"><strong>Download the latest APK</strong></a>
  · <a href="https://github.com/FellipitoPV/NekoVideo/releases">Release notes</a>
</p>

> **Before you install**
>
> The release APK requires **Android 11 (API 30) or later** and **64-bit ARM** (`arm64-v8a`). **32-bit Android is unsupported.** [Having trouble installing?](#faq)

<p align="center">
  <a href="docs/images/player-controls.png"><img src="docs/images/player-controls.png" width="94%" alt="Player showing elapsed time and duration together (00:10 / 00:12), playlist position, and playback controls"></a>
</p>

<p align="center">
  <a href="docs/images/home.png"><img src="docs/images/home.png" width="23%" alt="Home screen with storage folders"></a>
  <a href="docs/images/library.png"><img src="docs/images/library.png" width="23%" alt="Video library with thumbnails and durations"></a>
  <a href="docs/images/actions.png"><img src="docs/images/actions.png" width="23%" alt="Batch actions for two selected videos"></a>
  <a href="docs/images/settings.png"><img src="docs/images/settings.png" width="23%" alt="Main settings screen"></a>
</p>

## Features

- **Organize your library.** Browse your phone, SD card, or USB drive. Pin folders, move files in batches, and tag videos. NekoVideo backs up tags automatically on your device.
- **Open videos from other apps.** Open a file or direct video link in NekoVideo, or share several videos at once to play them as a playlist.
- **Pick up where you left off.** Choose audio and subtitle tracks during playback. Continue Watching remembers your choices and playback position.
- **Control playback.** Swipe to adjust brightness or volume, pinch to zoom, and change speed from 0.25× to 2×. Set a sleep timer to pause automatically.
- **Customize playlists.** Repeat one video or the entire playlist. Shuffle a folder or long-press Shuffle to filter by tag.
- **Playback control bar.** Pause, resume, or skip to the previous or next video while browsing folders.
- **Multitasking.** Watch in a floating Picture-in-Picture window or keep listening in the background while using other apps.
- **Cast to a TV.** Send a video or playlist to a DLNA/UPnP device on your local network and control playback from your phone.
- **Trim or convert videos.** Connect from NekoTrim to trim clips or convert selected videos to MKV.

## Formats and languages

| | Supported options |
|---|---|
| Video files | MP4, MKV, WebM, AVI, MOV, WMV, M4V, 3GP, FLV |
| Animated images | GIF, APNG, animated AVIF |
| External subtitles | SRT, WebVTT (.vtt), ASS, SSA |
| Interface | System default, Portuguese, English, Spanish, French, German, Russian, Hindi, Simplified Chinese, Traditional Chinese |

Turn on **Settings → Display → Show animated images** to include animations in your library, playlists, and shuffle.

## Storage and privacy

NekoVideo has no ads, analytics, or third-party tracking. It needs local storage access to play your files and may request **All files access** to browse and manage folders.

After setting a password, tap the app icon in the top bar three times to unlock private folders with your password or biometrics. Tap three times again to hide them.

**Private videos are not fully encrypted.** Move protected files through NekoVideo to preserve their organization and tags, and keep a separate backup.

## FAQ

<details>
<summary>Why won't the APK install on my 64-bit phone?</summary>

Some phones have a 64-bit processor but run 32-bit Android. Check whether Android lists `arm64-v8a` as a supported architecture. If it only lists `armeabi-v7a`, the release APK is incompatible.

</details>

<details>
<summary>Do I need an internet connection?</summary>

Local videos play offline. Direct links need access to the server hosting the video. DLNA casting uses your local network to find and control the receiving device.

</details>

<details>
<summary>How do I change audio or subtitles while casting?</summary>

Check the playback menu on your TV or receiver. The receiving device determines which tracks you can select during DLNA playback.

</details>

## Build from source

NekoVideo uses Kotlin, Jetpack Compose, [libmpv](https://github.com/jarnedemeulemeester/libmpv-android), and AndroidX Media3.

Run `./gradlew assembleDebug` from the project root, or `.\gradlew.bat assembleDebug` in PowerShell. The APK is written to `app/build/outputs/apk/debug/`.

## Support NekoVideo

NekoVideo is free and open source, with all features available to everyone. If you'd like to support its development, you can make a voluntary contribution.

[![Leave a tip via Stripe](https://img.shields.io/badge/Stripe-Leave_a_tip-635BFF?logo=stripe&logoColor=white)](https://donate.stripe.com/8x2dRad4Z7TB7hV5iY3oA00) [![GitHub Sponsors](https://img.shields.io/badge/GitHub-Sponsors-EA4AAA?logo=githubsponsors&logoColor=white)](https://github.com/sponsors/FellipitoPV)

[GNU General Public License v3.0](LICENSE) · Copyright © 2025–2026 NKL's

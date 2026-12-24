# NekoVideo

[![Kotlin](https://img.shields.io/badge/Kotlin-2.0+-blueviolet?logo=kotlin)](https://kotlinlang.org/)
[![Android](https://img.shields.io/badge/Android-11%2B-green?logo=android)](https://developer.android.com)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-latest-blue?logo=android)](https://developer.android.com/jetpack/compose)
[![mpv + Media3](https://img.shields.io/badge/Playback-mpv%20%2B%20Media3-orange?logo=android)](https://mpv.io/)
[![License](https://img.shields.io/badge/License-GPL%20v3-blue.svg)](https://www.gnu.org/licenses/gpl-3.0)

NekoVideo is an open-source local video player for Android built with Kotlin and Jetpack Compose.

The app focuses on local playback, folder-based organization, private folders, tag-based organization, and DLNA casting without depending on proprietary cast SDKs.

## Highlights

- Folder-based local video library
- Video playback powered by mpv with a Media3 media session
- Picture-in-Picture, mini player, and background playback
- Continue Watching with reliable progress sync across sessions
- Pinned folders for quick access from the home screen
- DLNA / UPnP casting to TVs and renderers on the local network
- Private folders with password protection, hidden folders, and biometric unlock support
- Video tags with separate normal/private scopes and automatic backups
- Optional NekoTrim connection for quick trimming and MKV conversion of selected videos
- No ads, no analytics, no cloud dependency

## What The App Does

### Library and File Management

- Browses your storage as real folders instead of forcing a media-library-only view
- Detects mounted SD cards and USB storage automatically for direct folder browsing
- Scans and caches folders that contain videos for faster navigation
- Keeps the last folder list available while the startup scan runs in the background, prioritizing the root and first folders when an index is already saved; manual refresh searches all accessible storage
- Silently checks for external additions when you enter a folder or return to the app
- Supports common formats such as `mp4`, `mkv`, `webm`, `avi`, `mov`, `wmv`, `m4v`, `3gp`, and `flv`
- Uses embedded video covers when available, otherwise generates thumbnails, with memory and disk caching
- Folder cards preview up to four videos in the current sort order, including private previews during authenticated sessions; small top-right icons identify normal, pinned and locked folders
- Can show ordinary folders without videos at every level, including empty dot-prefixed folders when private folders are visible
- Discovers folders containing `.nomedia` independently of showing all folders, with optional private-folder authentication enabled by default
- Lets you search items inside the current folder
- Supports alphabetical sorting by name (numbers are treated as text), date, and file size, and remembers the selected order
- Can show video duration and file size in the grid/list, with hours shown for videos of one hour or longer
- Allows pinning up to 10 folders for quick access from the home screen
- Allows creating folders, renaming items, moving items, deleting items, and sharing videos
- Offers a choice between hiding items in NekoVideo and permanently deleting them, with hidden items restorable from Display settings
- Folder visibility selects which subfolders appear in the grid, including empty folders; long folder names scroll horizontally to stay readable
- Uses a compact four-column action menu with Shuffle and New Folder first; New Folder appears without a selection, and Pin/Unpin are offered only for selections containing folders exclusively
- Reuses loaded lists after file operations instead of rechecking unchanged videos; privacy changes update the view as each operation completes
- Opens supported video files and direct video links from other apps and accepts individual videos or playlists through Android sharing

### Playback

- Uses [libmpv for Android](https://github.com/jarnedemeulemeester/libmpv-android) for playback and Media3 for the playback controls and media session
- Folder playback with playlist navigation and a loading indicator until the selected video's first frame appears
- The video dims evenly while player controls are visible, and the Android status and navigation bars appear alongside them
- Shuffle playback for the current folder tree, respecting private-folder visibility and confirming before replacing an active playlist; preparation shows its current stage and percentage
- Double-tap seek with configurable skip duration
- Gesture-based seeking in the player, including stacked double-tap skips
- Vertical swipe gestures for volume and brightness control
- Playback speed control (0.25x to 2x)
- Playlist modes: normal, repeat playlist, repeat one, and shuffle; the selected mode is saved and confirmed with a brief message
- Shuffle keeps the current video and preserves its shuffled order across mode changes; selecting Shuffle again reshuffles the current playlist
- Sleep timer that pauses playback after a chosen duration
- Keeps the screen on while video is playing in the local player and lets it time out when paused
- Pinch-to-zoom during playback, with panning while zoomed and a quick reset to 100%
- Audio and subtitle track selection in a dialog that adapts to landscape and long track lists
- External subtitle files in SRT, WebVTT (`.vtt`), ASS, and SSA. mpv renders ASS and SSA styles through libass. WebVTT CSS style blocks are unsupported.
- Player orientation can follow the video or device rotation, or stay fixed in portrait or landscape; the selected mode is remembered
- Background playback through `MediaSessionService`, configurable in settings
- Media notification and lock-screen controls
- Persistent mini player while browsing the app
- Continue Watching: resumes where you left off on both the home card and inside folders, showing saved progress and preserving selected audio/subtitle tracks and external subtitles

### Continue Watching

- Shows a resume card on the home screen for the last video in progress
- Saves progress on pause, on player close, and periodically while playing
- Clears the card automatically when a video reaches ~95% completion
- Remembers the selected audio track, subtitle track, and external subtitle file
- Configurable minimum video duration (1-30 minutes) before progress is tracked
- Option to include or exclude private videos from progress tracking
- Option to clear all continue-watching history from settings

### Picture-in-Picture

- Supports automatic Android PiP when leaving active local playback, with an option to disable it in settings
- Keeps manual PiP available when automatic PiP is disabled
- Includes previous, play/pause, and next PiP actions

### DLNA Casting

- Discovers DLNA / UPnP renderers on regular Wi-Fi and Wi-Fi Direct networks using SSDP
- Streams local files through an embedded HTTP server
- Supports playlist casting, next/previous navigation, and playback state polling
- Controls Cast playback from the player overlay, with timeline seeking and thumbnail previews
- Shows an MP4 compatibility notice while casting, with other formats to try if playback has issues
- Transfers the active video, playlist, and position when connecting; playback remains paused locally after disconnect
- Continue Watching resumes at the saved position when starting a video on a connected renderer
- Detects unavailable receivers and returns to paused local playback at the last known position
- Works without Google Cast SDK or closed-source casting dependencies

### Tags

- Create, rename, and delete tags
- Assign tags to one or many videos
- Use No tags in the sort menu to see untagged videos and counts of matching videos and subfolders. The shortcut on a video lets you add tags directly from the folder
- Preview a single selected video directly from the tags dialog with play/pause, timeline seeking, and a remembered mute setting, without interrupting other audio
- In portrait mode, the preview adapts to both video orientations, stays open at the end, and places its name and close control near the tags
- Keep separate tag scopes for normal content and private content
- Shuffle videos using tag include/exclude filters
- Preserves tag references when files or folders are renamed or moved
- Automatic on-device tag backups after each change, with smaller writes for video associations and retries after failed saves
- Backup import with integrity checks and a recovery copy of the previous tag state, plus manual export and cleanup of stale video associations

### NekoTrim Connection

- Start the connection from NekoTrim; the Connections section appears in NekoVideo settings once an app is connected
- Select one or more video files to open Quick Trim or Quick MKV Conversion in NekoTrim, including protected videos
- Saves linked results in a `NekoTrim` subfolder beside the source videos; protected sources keep their results protected
- Shows queued, processing, completed and failed indicators on videos, following the connected app history and its cleanup

### Private Folders and Protected Content

- Provides a main private folder and lets you protect other folders with a password
- Supports hidden app-managed folders; the old custom secure-folder setting has been removed
- Supports biometric unlock after password setup
- After first password setup and the biometric offer, explains how to show private folders with three quick taps on the top-bar app icon followed by password or biometric authentication; three taps hide them again
- Keeps protected folders hidden by default when the app starts
- Treats ordinary `.nomedia` folders separately from protected folders; disabling authentication for `.nomedia` discovery does not unlock protected content
- Plays locked content without creating decrypted temporary copies on disk
- Stores recovery information inside new or updated private videos as well as in the folder index, so the app can recognize them after external moves or renames
- Offers an in-app update for older private videos after password entry and confirmation; conversion includes subfolders, preserves paths and tags, and can resume after interruption
- Restores recognized protected videos moved into ordinary folders only while private-folder visibility is enabled, without making the destination folder private

Prefer moving protected videos through NekoVideo. Recovery information helps restore recognized files, but external file managers can still disrupt folder organization or tag associations. This recovery format does not replace a separate backup of your videos.

Important: the current protection model is not full-file encryption for every byte of the video. It uses password-derived data, obfuscated file and folder names, protected folder indexes and per-file recovery information, and on-the-fly header deobfuscation during playback.

### Settings

- Playback settings for background playback, auto-hide controls, seek gestures, volume/brightness gestures, continue watching, and sleep timer
- Interface settings for theme (light, dark, or system; dark mode uses pure black / AMOLED styling) and app language
- Display settings for durations, file sizes, folders without videos, and `.nomedia` discovery with optional authentication
- Connections settings are visible only while at least one app is connected
- Storage settings for clearing the thumbnail cache and continue-watching history, plus Sharp (default), Medium, and Low thumbnail quality; visible thumbnails update as they appear
- Security settings for password changes and biometric unlock
- Tag management screens with backup and restore for normal and private tags
- In-app changelog with individual cards, highlighted text and inline control icons to explain the latest changes

## Supported Languages

The app currently includes support for:

- Portuguese
- English
- Spanish
- French
- German
- Russian
- Hindi
- Chinese (Simplified)
- Chinese (Traditional)
- System default mode

## Tech Stack

| Layer | Technology |
|---|---|
| Language | Kotlin + Coroutines |
| UI | Jetpack Compose + Material 3 |
| Playback | libmpv and AndroidX Media3 |
| Background media | MediaSessionService |
| Navigation | Navigation Compose |
| Thumbnails | Coil, Glide, MediaMetadataRetriever |
| Local database | Room |
| Serialization | Gson |
| Casting | DLNA / UPnP via SSDP + SOAP |
| Local streaming | NanoHTTPD |
| Build | Gradle Kotlin DSL |

## Privacy

NekoVideo does not include analytics, ads, or third-party tracking.

The app uses the network to play direct video links you open and to discover and control DLNA devices on your local network.

Most media processing is done on-device, including thumbnail generation, tag storage, remux operations, and private-folder handling.

## Requirements

* Android 11 (API 30) or higher
* 64-bit device (`arm64-v8a`). 32-bit (`armeabi-v7a`) is not supported
* Access to local storage
* `All files access` may be required for the folder-based browsing model on supported Android versions

## Building

```bash
./gradlew assembleDebug
```

Project info:

- `minSdk = 30`
- `targetSdk = 36`
- Current app version in the project: `1.14.1` (`versionCode = 51`)

## License

This project is licensed under the GNU General Public License v3.0.

See [LICENSE](LICENSE) for the full text.

Copyright © 2025-2026 NKL's

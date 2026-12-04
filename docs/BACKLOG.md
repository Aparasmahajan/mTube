# Backlog

Issues found on device and parked until current work lands. Notes under each item are first
leads, not confirmed causes.

## Video app

### 1. Channel logos missing on the home screen (done 2026-12-04)
- Fixed: "For you" fills missing avatars from subscriptions and other results of the same
  channel, then looks up the first 12 still missing (one request each, cached, 5 s limit).
- `VideoCard` (`core/ui/.../component/VideoItems.kt`) draws `video.channelAvatars`, so the cards
  are fine; the data arrives without avatars.
- Likely cause: "For you" is now the default chip, and its sources don't carry uploader avatars:
  mix playlists (`NewPipeVideoExtractor.mix` → `PlaylistInfo`) and subscription RSS uploads.
  Public kiosk feeds map `uploaderAvatars` in `NewPipeMappers.kt`.
- Fix idea: fill in missing avatars in `DefaultRecommendationRepository` from subscriptions
  (stored avatar) or a cached per-channel avatar lookup. Check the personal feed as well.

### 2. YouTube-style player gestures (done 2026-12-04, except the shrinking animation)
- Done with `Modifier.swipeGestures` (core/ui/gesture):
  - Video watch page: down minimizes, up goes fullscreen; fullscreen: down leaves it.
  - Video mini player: up opens, sideways dismisses.
  - Music player: down closes, up opens Up next; swipe the cover sideways to change track.
  - Music mini player: up opens, sideways changes track.
- Still to do: the player shrinking into the mini player as the finger moves (it switches when
  released).
Goal: the player moves between its sizes the way YouTube's does.
- Today the player only minimizes through the down-arrow button, and fullscreen only through
  its button.
- Gestures to add (e.g. `anchoredDraggable` / `detectVerticalDragGestures`, acting past a
  threshold or on a fling):
  - **Watch page, swipe down on the video:** shrink to the mini player, which follows the drag.
  - **Watch page, swipe up on the video:** go fullscreen.
  - **Fullscreen, swipe down:** back to the normal watch page.
  - **Mini player, swipe up:** open the watch page; swipe sideways to close.
  - **Leaving the app while a video plays:** goes to picture-in-picture (item 3).
- Keep the existing gestures working: double-tap to seek and taps to show the controls.

### 3. Picture-in-picture doesn't work (fixed 2026-12-04, to confirm on device)
- Cause found: only the full watch page asked for PiP. After the down button (the only way to
  minimize), the video sits in the mini player, and leaving the app did nothing. The mini
  player now asks for PiP too and draws the video full-window in it.
- If it still doesn't enter PiP: check the system's per-app PiP permission (Settings → Apps →
  Special app access → Picture-in-picture), which some phones turn off for sideloaded apps.
- Wiring exists: manifest `supportsPictureInPicture="true"`, `MainActivity : PipHost`,
  `core/ui/.../pip/PictureInPicture.kt`, and a `pictureInPicture` preference.
- To check: the preference default and value, whether the watch page calls `setPipEligible`
  while playing, `onUserLeaveHint` / `setAutoEnterEnabled` (API 31+), and the device or
  launcher PiP permission for the app.

### 4. No playback speed control (done 2026-12-04)
- Nothing in `feature/watch` or `core/player` sets the playback speed.
- Add a speed picker to the player's overflow/settings sheet, using `player.setPlaybackSpeed`.
  - Default range: 0.25× to 5×.
  - A Settings option ("Extended speed range") raises the maximum to 10×.
  - Remember the last speed in user preferences.
  - Check audio pitch and quality at high speeds; ExoPlayer's Sonic processor caps speed
    (about 8× by default), so 10× may need a custom audio processor or muted audio.

### 5. Shorts
Goal: a Shorts experience like YouTube's: a vertical, full-screen, swipe-up feed.
- **Feed source**, following the same rules as Home:
  - **Signed-in profile:** YouTube's own Shorts recommendations for the active profile, from the
    Shorts shelves of the personal home feed (`AccountParser` already reads
    `shortsLockupViewModel` / `reelItemRenderer` and marks `isShort`). The dedicated reel feed
    (`reel/reel_watch_sequence` with continuations) needs checking against a real account.
  - **No account (local):** a local Shorts ranker in the style of `ForYouRanker`, seeded by the
    Shorts in watch history and subscribed channels' Shorts (channel Shorts tab), plus the
    Shorts that turn up in mixes and feeds. Watched Shorts are dropped.
- **Player:**
  - A vertical pager with one Short per page, playing as soon as it settles and preloading the
    next one or two.
  - Shorts loop.
  - Tap to pause, double-tap to like (local only unless signed in).
  - Title, channel and subscribe button overlaid; comments in a sheet.
- **Entry points:** a Shorts tab or chip in Home, the Shorts shelves in feeds, and Shorts links
  (`/shorts/<id>`) opening in the Shorts player.
- Shorts count toward history and the "For you" seeds, like normal videos.

### 6. Pinch to zoom and frame-by-frame seeking (as in YouTube's latest app)
- Done 2026-12-04: pinch fit ↔ fill in fullscreen, and the double-tap step setting (5/10/15/30 s).
  Still to do: storyboard seek previews, the precise-seeking filmstrip, and frame step.
- **Pinch to zoom:**
  - In fullscreen, pinching out switches from **fit** (black bars) to **fill** (cropped to the
    screen); pinching in goes back. A short "Zoomed to fill" / "Original" label confirms it.
    The choice is kept per orientation.
  - Free zoom beyond fill (for example 1×–3× with panning) would also work with
    `graphicsLayer` scale and translation on the player surface. YouTube itself snaps between
    fit and fill only, so start with that.
  - Media3: `AspectRatioFrameLayout.RESIZE_MODE_FIT` ↔ `RESIZE_MODE_ZOOM` on the `PlayerView`.
- **Seek-bar previews (storyboards):**
  - While dragging the seek bar, a thumbnail of that moment shows above the thumb with its
    time.
  - YouTube publishes storyboard sprite sheets (grids of small frames) for every video.
    NewPipeExtractor exposes them as `StreamInfo.previewFrames` (`Frameset`: URL template,
    frame size, rows/columns, interval). Map them into `ResolvedVideo`, load the sheet with
    Coil and crop the right cell.
- **Precise seeking (frame strip):**
  - Dragging up from the seek bar while scrubbing (YouTube's gesture) opens a filmstrip of
    frames. Sliding it moves in small steps, and releasing seeks to the chosen frame.
  - Frames come from the storyboard, at the highest-resolution level available (about every
    2–10 s depending on video length).
  - While paused, add **frame step** buttons (±1 frame, about 33 ms at 30 fps) using
    `seekTo(position ± frameDuration)` with `SeekParameters.EXACT`.
- **Double-tap seek:** keep it, with the step configurable (5/10/15/30 s).

## Music app

### Volume normalization (done 2026-12-05)
- Settings → Normalize volume (on by default). Each song's `loudnessDb` comes from a WEB_REMIX
  `player` request, fetched for the current and next song. Songs louder than the reference are
  turned down with the player volume, and quieter ones are left alone, as on YouTube Music.
  Gapless already worked: the queue is one ExoPlayer playlist and the next song is prepared early.
- Not checked against a live response: whether WEB_REMIX `player` returns `audioConfig` without a
  PoToken. If it doesn't, songs simply play at full volume.

### Equalizer (done 2026-12-05)
- Now playing → equalizer icon: on/off, the phone's presets, a slider per band. It uses the
  platform `Equalizer` on the music player's session (`AndroidMusicEqualizer`); settings are
  saved. Possible later: bass boost, and a fallback for phones without the effect.

### 7. Audio quality choice (and "hi-res") (streaming done 2026-12-04)
- Done: Settings → Music quality on Wi-Fi / on mobile data (Max / Normal / Low), applied by
  `selectAudioForQuality` when a song's stream is built. Still to do: a separate setting for
  downloads (they take the best), Premium 774/141 checks, and showing the codec in Now playing.
- **What YouTube actually serves:** no lossless or hi-res audio exists on YouTube or YouTube
  Music. The audio-only formats are roughly:
  | itag | Codec | Bitrate | Availability |
  |---|---|---|---|
  | 774 | Opus | ~256 kbps | Premium accounts only, music content |
  | 141 | AAC | 256 kbps | Premium accounts only |
  | 251 | Opus | ~160 kbps | everyone (today's pick) |
  | 140 | AAC | 128 kbps | everyone |
  | 250 / 249 | Opus | ~70 / ~50 kbps | everyone |
  | 139 | HE-AAC | 48 kbps | everyone, not always |
- **Setting** (Settings → Audio quality), separate for Wi-Fi and mobile data, plus one for
  downloads:
  - **Max:** the highest bitrate offered. That's 774/141 when the signed-in session is a Premium
    account (needs checking whether the cookie sign-in gets those formats), otherwise 251.
  - **Normal:** 251 or 140 (about 128–160 kbps).
  - **Low:** 250/249/139 (about 48–70 kbps), to save data.
- **Where it applies:** `MediaSourceFactory.createAudioOnly` / `planAudioOnly` (streaming) and
  `FormatSelection.plan(height = null)` (downloads) pick by the setting instead of "best".
- The Now playing screen can show the codec and bitrate in use, e.g. "Opus · 160 kbps".
- If "hi-res" means a real hi-res source (FLAC, 24-bit), YouTube has none. It would need
  another catalogue, which is out of scope.

### 8. Song / Video switch (as in YouTube Music)
- In Now playing, a **Song | Video** toggle at the top. Video plays the music video in place of
  the artwork, in sync, and keeps the same queue.
- **Linking song and video:** YouTube Music pairs an audio track (`ATV`) with its official
  music video (`OMV`). `/next` returns the pair as `playlistPanelVideoWrapperRenderer` with a
  `counterpart`. Parse it into `MusicTrack` (e.g. `videoCounterpartId`) and switch streams at
  the current position. Tracks with no video hide the toggle; uploads that are already videos
  (`isVideo`) show their video.
- **Playback:** the video plays through the music player (not the video app's watch screen).
  `MusicSourceFactory` builds a video and audio source for that entry, with quality capped by
  a setting. It drops back to audio only when the screen turns off or the app goes to the
  background, so background play and battery stay as they are now.
- **Downloads** stay audio-only; the Video option only shows when online.
- Picture-in-picture for the music video can come later.

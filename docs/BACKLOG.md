# Backlog

Issues found on device and parked until current work lands. Notes under each item are first
leads, not confirmed causes.

## Video app

### 1. Channel logos missing on the home screen
- `VideoCard` (`core/ui/.../component/VideoItems.kt`) draws `video.channelAvatars`, so the cards
  are fine; the data arrives without avatars.
- Likely cause: "For you" is now the default chip, and its sources don't carry uploader avatars:
  mix playlists (`NewPipeVideoExtractor.mix` → `PlaylistInfo`) and subscription RSS uploads.
  Public kiosk feeds map `uploaderAvatars` in `NewPipeMappers.kt`.
- Fix idea: fill in missing avatars in `DefaultRecommendationRepository` from subscriptions
  (stored avatar) or a cached per-channel avatar lookup. Check the personal feed as well.

### 2. Swipe down to minimize the player doesn't work
- Today the player only minimizes through the down-arrow button.
- Add a vertical drag gesture on the watch screen/player (e.g. `anchoredDraggable` between
  expanded and mini) that collapses to the mini player past a threshold or on a fling.

### 3. Picture-in-picture doesn't work
- Wiring exists: manifest `supportsPictureInPicture="true"`, `MainActivity : PipHost`,
  `core/ui/.../pip/PictureInPicture.kt`, and a `pictureInPicture` preference.
- To check: the preference default and value, whether the watch page calls `setPipEligible`
  while playing, `onUserLeaveHint` / `setAutoEnterEnabled` (API 31+), and the device or
  launcher PiP permission for the app.

### 4. No playback speed control
- Nothing in `feature/watch` or `core/player` sets the playback speed.
- Add a speed picker to the player's overflow/settings sheet, using `player.setPlaybackSpeed`.
  - Default range: 0.25× to 5×.
  - A Settings option ("Extended speed range") raises the maximum to 10×.
  - Remember the last speed in user preferences.
  - Check audio pitch and quality at high speeds; ExoPlayer's Sonic processor caps speed
    (about 8× by default), so 10× may need a custom audio processor or muted audio.

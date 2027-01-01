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

### 2. YouTube-style player gestures (shrinking player written 2026-12-23, to confirm on device)
- One player over the whole app (`feature/watch/.../sheet/PlayerSheet`) replaces the watch route and
  the bar mini player. The same video surface (a `TextureView`) shrinks under the finger into a
  floating window, so nothing blinks or reloads.
- Open: down shrinks it, up goes fullscreen, the back gesture previews the shrinking. Fullscreen:
  down leaves it, up shows suggestions. Floating: drag to any corner, throw it off the bottom to
  close, tap to open.
- To check on a phone: smoothness of the shrink, rotation while floating, entering and leaving PiP.
- Possibly later: resizing the floating window with a pinch, as in YouTube.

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

### 5. Shorts (second version 2026-12-23, to confirm on device)
- **Feed:** endless. YouTube's own visitor sequence (`reel/reel_watch_sequence`, `InnerTubeShorts`),
  started from recently watched videos, mixed with the signed-in profile's Shorts, the Shorts tabs
  of subscribed and often-watched channels, and a search. Shorts already shown stay away for a week.
- **Player:** two preloading players (`ShortsPlayers`), so the next Short is up before the swipe.
  Tap pauses, double-tap likes, holding plays at 2x, the bottom line scrubs, and "Clear screen"
  hides everything. Like (kept on the phone), comments, save, share, subscribe, "Not interested".
- **Speed (2026-12-28):** picked with the button at the top, or in Settings; kept apart from other videos' speed.
- **Age-restricted videos (2026-12-28):** not playable here; the page and Shorts offer "Open in YouTube", and autoplay skips them.
- **Entry points:** the tab, shelves of four in Home, and `/shorts/<id>` links.
- Written 2026-12-24: signed in, the account's own sequence is mixed in (`AccountRepository.personalShorts`;
  not tried with a real account). When the creator linked a full video, its title is under the Short
  (`fullVideoOf`, one more request per Short) and opens it.

### 6. Pinch to zoom and frame-by-frame seeking (as in YouTube's latest app)
- Done 2026-12-04: pinch fit ↔ fill in fullscreen, and the double-tap step setting (5/10/15/30 s).
  Done 2026-12-23: storyboard previews and chapters on the seek bar.
  Written 2026-12-24, to confirm on device: the precise-seeking filmstrip and frame steps. Pulling up
  while scrubbing opens the strip (`FilmStrip`) and pauses; it stays open until Play or Close.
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

### 9. Fullscreen: swipe up for suggestions (written 2026-12-23, to confirm on device)
- Swiping up in fullscreen shows a row of related videos; down or a tap beside it hides it.

### 10. Fullscreen progress line: make it optional (done 2026-12-24, to confirm on device)
- When the controls are hidden, a thin red line at the bottom shows how far into the video you
  are (`VideoPlayer`, "Thin progress line"). YouTube shows none in fullscreen.
- Settings → "Progress line in fullscreen", off by default as on YouTube. The normal player always shows it.

### 11. Signed-in Home cards miss the channel name and upload time (fix written 2026-12-05, not compiled or tried with a real account)
- With a YouTube account, Home cards show only the thumbnail, channel icon, title and views.
  The channel name and the "2 days ago" age (and maybe duration) are missing.
- Likely cause: the personal feed parser (`AccountParser.homeFeed`, `lockupViewModel` metadata
  rows) doesn't map every metadata part into `VideoSummary` (channelName, uploadedText,
  duration). Check against a real signed-in response; the fixtures are synthetic.

### 12. Phone locks while a video plays (fixed 2026-12-05)
- The screen times out and locks during playback. `KeepScreenOnWhilePlaying` exists in
  `VideoPlayer`. Check that it sets `keepScreenOn` on a view that stays attached (the
  `LocalView`), that it follows `isPlaying` (including after buffering and in fullscreen), and
  that it also covers the mini player and Shorts.

### 14. Home shows the same videos again (fixed 2026-12-23, to confirm on device)
- Cause: "For you" only left out *watched* videos, always in one fixed list of 60. Nothing remembered
  what had been *shown*.
- Second cause: since 2026 YouTube gives visitors a mix (`RD<id>`) for music only, so for most of the
  history "For you" had nothing but the same channels' uploads. `InnerTubeRelated` now also takes the
  related videos, from the same request.
- `FeedMemoryRepository` remembers videos that were on screen for a moment; they stay out of "For you"
  and the personal feed for a week, and move to the end of the public charts. "For you" goes on
  loading as you scroll, from new seeds. Pages with nothing new are skipped.
- "Not interested" and "Don't recommend channel" are in every video's menu. Settings → "Reset
  recommendations" forgets it all.

- Shorts from channel feeds used to be mixed in as ordinary videos. They're now told apart
  (`feed.isShort`), stay out of "For you", and have a shelf in Subscriptions.

### 15. Also new on 2026-12-23 (to confirm on device)
- Watch page: likes (a "Liked videos" playlist on the phone), comments with replies, captions,
  autoplay with a countdown, a sleep timer.
- Tapping the open tab goes to the top of its feed; tapping it there refreshes.
- YouTube links and text shared from other apps open in the app. On Android 12+ tapped links need
  "Open by default" allowed in the app's system settings first.

### 16. More from YouTube's 2026 app (written 2026-12-24, to confirm on device)
- Like, comment and save buttons on Home cards; comments open in a sheet over the feed.
- Home plays the video it rests on, muted (`HomePreview`, `FeedPreviewPlayer`): 480p, no sound
  downloaded, and only while no video is in the player. Settings → Playback in Home: Always, Wi-Fi only
  (the default) or Off. Each preview looks the video up, so watch for bot checks when scrolling a lot.
- Ambient mode (`AmbientGlow`): in the dark theme the page glows in the video's colors. The switch is in
  the player's settings sheet and in Settings.
- "Not interested" also takes a video out of the related list and autoplay.
- Possibly later: previews in Subscriptions, with sound or captions, and opening a preview where it was.

### 18. A list of all subscriptions (to do, asked for 2026-12-31)
- Subscriptions has only the strip of channel pictures above the feed. Missing: a page listing every
  channel, as behind "All" in YouTube: name and picture, search, sorting (A–Z, latest upload, most watched),
  and unsubscribing from the list.
- Leads: `ChannelStrip` in `SubscriptionsScreen.kt` is where to open it from. Importing channels
  (Takeout, NewPipe) already works (`SubscriptionFiles`).

## Music app

### Android Auto (third version 2026-12-31, not tried in a car)
- `PlaybackService` is a `MediaLibraryService`. The music app's manifest adds the browser intent
  filter and `automotive_app_desc`. `MusicLibraryTree` serves four tabs with icons: Home and Explore with
  their shelves under headings, Library (liked, recently and most played, playlists, saved and account
  albums, artists and playlists) and Downloads. Lists start with a Shuffle entry.
- Home starts with tiles that play at one touch: Continue, Shuffle likes, Most played and Offline (those with
  something in them). Library's own lists are rows with small icons and song counts, and songs saved on the phone are marked.
- The car draws the screens; an app only gives the order, headings, icons and kinds of rows, and at most six extra buttons.
  Google's car app templates would allow more, but not for apps from "Unknown sources".
- Choosing a song queues the shelf or list it's in; a search result or a spoken song starts its radio.
  "Play the album/artist/playlist X" plays that; "play music" goes on with the last queue, or shuffles liked songs.
- Settings → Show only playlists leaves just the playlists in Library.
- The button that leads back to what's playing is Android Auto's own, and so is its place (bottom right): a media app has no
  say in it.
- Covers go through `ArtworkProvider` (`content://<app id>.covers/…`), since cars don't load web addresses. Any
  app can ask it, so it fetches from YouTube's image hosts only and doesn't follow redirects.
- Like, dislike, shuffle, repeat, radio and speed buttons (`MusicSessionButtons`), also in the phone's notification.
- Play on headphones or in the system's media controls goes on with the last queue (`onPlaybackResumption`,
  `ResumeReceiver`). Swiping the app away doesn't stop the music while a car is connected.
- Without a connection Home shows the downloads.
- To try it: in Android Auto's developer settings, turn on "Unknown sources", since the app isn't
  from the Play Store.

### Crossfade and the song cache (2026-12-31, tried on an emulator, to confirm by ear on a phone)
- Settings → Crossfade, off or 1 to 12 seconds. `Crossfader` has a second player take over the end of a song
  while the main one moves on, so the queue and the notification only ever see one. The second player sounds
  silently for a moment beforehand, since its first start is slow (over 0.7 s on an emulator). It's skipped with repeat
  one, a sleep timer at the end of the song, music videos, and songs shorter than three crossfades.
- Streamed songs are kept in a 512 MB cache (`SongCache`), so replays and the end of a song cost no data twice.
- Also new: playback speed, skip silence, dislike (out of radios and Quick picks, on this phone only), sharing,
  saving and clearing the queue, a home-screen widget, Speed dial on Home, Most played, voice search, and
  downloading on Wi-Fi only.

### Volume normalization (done 2026-12-05)
- Settings → Normalize volume (on by default). Each song's `loudnessDb` comes from a WEB_REMIX
  `player` request, fetched for the current and next song. Songs louder than the reference are
  turned down with the player volume, and quieter ones are left alone, as on YouTube Music.
  Gapless already worked: the queue is one ExoPlayer playlist and the next song is prepared early.
- Not checked against a live response: whether WEB_REMIX `player` returns `audioConfig` without a
  PoToken. If it doesn't, songs simply play at full volume.

### Equalizer (own one since 2026-12-31)
- Ten bands an octave apart, 19 presets and own ones, bass boost and surround, set on a curve. It's our own
  signal processing (`EqualizerDsp` in an ExoPlayer `AudioProcessor`), so it's the same on every phone and
  doesn't clip. The old five-band settings are carried over.
- "This phone's sound effects" opens Dolby and the like, where a phone has them.

### 7. Audio quality choice (and "hi-res") (streaming done 2026-12-04, downloads 2026-12-24)
- Done: Settings → Music quality on Wi-Fi / on mobile data (Max / Normal / Low), applied by
  `selectAudioForQuality` when a song's stream is built. Download quality is a setting of its own
  (`FormatSelection.songPlan`), and Now playing shows the codec and bitrate. Still to do: Premium
  774/141 checks.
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

### 8. Song / Video switch (written 2026-12-24, to confirm on device)
- `/next` pairs songs with videos only for signed-in accounts, so `MusicVideoFinder` searches the videos
  and takes one only when title, artist and length agree. Some songs with a video won't find it.
- The entry in the queue is swapped for one with the video (`MusicSourceFactory`); its picture is
  downloaded only while it's on screen, up to 720p on Wi-Fi and 480p on mobile data.
- The notes below are the plan from before.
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

### 13. Sleep timer (written 2026-12-24, to confirm on device)
- In Now playing, with the choices below. A custom time is 1 to 720 minutes. It fades out over 8 seconds.
- **Choices:** 5, 10, 15, 30, 45 min, 1 hour, **End of song**, and a custom time. Once set, the
  menu shows the time left, with **Extend** (+5 min) and **Turn off**.
- **When it ends:** fade the volume out over the last few seconds, then pause (don't clear the
  queue). "End of song" pauses when the current song finishes (Media3 `pauseAtEndOfMediaItems`
  or a transition listener).
- **Where:** the timer lives in `core:player` (in or beside `PlaybackService`), so it keeps
  running with the screen off or the app in the background, and the Android Auto session uses it
  too. Show the time left in Now playing, and maybe a small moon icon in the mini player.
- The video player has one since 2026-12-23 (`PlaybackController.setSleepTimer`). Possibly later: a Settings default
  ("Remember last timer").

### 17. More from YouTube Music's 2026 app (written 2026-12-24, to confirm on device)
- **Player:** one sheet over the app (`MusicPlayerSheet`) replaces the page and the bar. It opens and shrinks
  under the finger with one cover, in the cover's colors. Up on the open player shows the queue, down
  on the bar ends playback. Drag songs by their handle to reorder the queue.
- **Library:** liked songs, playlists made on the phone, saved albums, artists and playlists, history, and
  downloads (`MusicDatabase`, "music.db"). Nothing goes to a YouTube account.
- **Home:** mood chips; "Listen again"; Quick picks from the radios of songs played lately
  (`MusicPicksRepository`), which leave out what was offered or played in the last three days.
- **Explore** tab: new releases, charts, moods and genres, trending.
- **Radio:** chips to steer it ("Popular", "Discover"…).
- The last queue comes back, paused, when the app opens.
- **Related** tab beside Up next and Lyrics (`RelatedViewModel`, `MPTR…` pages), looked up only when opened.
- **Podcasts:** shows (`MPSP…`) open like playlists and can be searched for; an episode's menu leads to its show.
- **Samples** tab (`SamplesRepository`, `SamplesScreen`): half a minute of one music video after another. YouTube
  Music has no such feed on the web, so it's our own mix: videos of artists played or liked lately, a video's
  radio, and Explore's new videos. Shown ones stay away for a week. Each one is a stream lookup, so watch
  for bot checks.
- **Sign-in** (written 2026-12-29, not tried with a real account): Home, mixes, radios, related songs and search
  suggestions of the signed-in profile; see "Personal YouTube Music suggestions" in ARCHITECTURE.md. Check on a phone that
  Home shows "Listen again" and "My Supermix", and that a mix opens and plays.
- **The account's library** (written 2026-12-31, not tried with a real account): its playlists, albums and artists are
  in Library and in the car (`MusicExtractor.accountLibrary`).
- Possibly later: captions in Samples, and a podcast's played state.

### 19. Importing playlists (written 2026-12-31, tried on an emulator)
- Library → Import playlists: a link (YouTube, YouTube Music, Spotify playlists and albums) or a file (`PlaylistFiles`:
  Takeout's playlist CSVs, Spotify's `Playlist1.json` and `YourLibrary.json`, CSVs such as Exportify's, or a .zip of any).
- Spotify links are read from its embed page (`SpotifyClient`), which needs no key but lists 100 songs at most.
- Songs with a YouTube id are looked up 50 at a time (`music/get_queue`). The others are searched for by name, and
  `SongMatcher` takes a result only if title, artist and kind of recording agree. The rest is listed as not found.
- **YouTube refuses fast searching** (HTTP 403, "your computer or network may be sending automated queries"; seen
  after about 80 quick searches). So `PlaylistImporter` searches one by one with 1.5 s in between, and pauses when it's
  refused. A 100-song Spotify playlist took about 4½ minutes that way, with every song found. An unfinished import is kept in `playlist_import.json` and can be continued later.
- Spotify's own file format is from memory; check it against a real download. Possibly later: "Share to uTube Music",
  a progress notification, and picking a song by hand for one that wasn't found.

### 20. Downloads folder, swipes and remembered shuffle (written 2026-12-31, tried on an emulator)
- **Songs are saved in the phone's `Music/uTube Music` folder** (`SongFolder`) and played from there: in a folder named after
  the playlist or album they were downloaded with, or without one for a single song. A single song moves into the folder when
  its playlist is downloaded later; one that's in another playlist's folder stays there. Phone playlists, Liked songs and Most
  played can be downloaded too. YouTube's files are repacked (Opus to Ogg, AAC to M4A) so that other players show their length.
- Needs Android 10. Older phones, and downloads from before this, stay in the app's private storage.
- **Shuffle** stays as last left, for the next queue and after a restart. Radios play in their own order. Shuffling
  rearranges the queue itself (`QueueOrder`), the current song first, so Up next, in the app and in the car, is what plays next.
  Turning it off brings the old order back, except after a restart: only the order as it plays is saved.
- **Swipes** (`SwipeAction`): a song to the right adds it to the queue; to the left in Up next removes it.
- "High bass boosted" preset; the player's buttons have Equalizer second and Share last.
- Downloads try again when the connection fails while looking up the song; that used to count as failed for good.

### 21. Highest quality from other sources (written 2026-12-31, for 0.1.7)
- A switch in Settings, off by default. YouTube has at most 256 kbps, with Premium; free catalogues have some songs as FLAC or
  320 kbps MP3. `FreeMusicFinder` takes a song from there only when title, artist and length agree, and only where the quality is
  set to Max. YouTube is asked at the same time, and used when there's nothing within 5 seconds or the file doesn't play.
- **Internet Archive** (`ArchiveClient`): only its `netlabels` collection, about 19,000 releases that small labels share
  themselves. Not `hifidelity` or other open collections: the public uploads there, and an album with "Tum Hi Ho" was among them.
- **Jamendo** (`JamendoClient`): needs the listener's own free client ID, entered in Settings. Its terms don't allow keeping
  copies, so its songs are streamed and never downloaded or cached. Not tried with the real service yet: no ID so far.
- The player names the source next to the quality, with a link to its page.
- Another possibility: the listener's own server (Subsonic, Navidrome). Not unofficial APIs for Tidal, Qobuz, Deezer or JioSaavn.

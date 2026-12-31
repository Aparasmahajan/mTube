# Architecture

Two Android apps, **uTube** (video) and **uTube Music**, built from one shared core in a single Gradle monorepo.

## 1. Core idea

No ads ever shown on this platform no matter what

```
┌──────────────┐   InnerTube (youtubei/v1/*)   ┌───────────────────┐
│  uTube apps  │ ────────────────────────────▶ │ YouTube servers   │
│              │ ◀──── JSON + signed stream URLs│                   │
│ Extractor    │                               └───────────────────┘
│  ├ sig/n-param deobfuscation (JS player)                 ▲
│  └ PoToken / client spoofing (ANDROID_VR, IOS, WEB_REMIX)│
│ Media3 ExoPlayer ──── DASH/HLS googlevideo.com ──────────┘
│ Optional 3rd-party: SponsorBlock, Return YouTube Dislike, LrcLib
└──────────────┘
```

## 2. Tech stack

| Layer | Choice |
|---|---|
| Language / UI | Kotlin, Jetpack Compose, Material 3 |
| Pattern | MVVM + Clean Architecture (UI → Domain → Data) |
| DI / Async | Hilt, Coroutines + Flow |
| Extraction | NewPipeExtractor (GPL-3.0) for video; custom InnerTube client (`WEB_REMIX`, on the shared OkHttp client) for Music browse/search/queues; NewPipe for its streams |
| Playback | Media3 ExoPlayer + MediaSessionService |
| Storage | Room (history, subs, playlists, cache index), DataStore (prefs) |
| Downloads | WorkManager + OkHttp, FFmpegKit/Media3 Transformer for muxing |
| Images | Coil |
| Build | Gradle KTS, version catalogs, R8 |

## 3. Module layout

```
uTube/
├── app-video/              # uTube app shell (nav, theme, entry)
├── app-music/              # uTube Music app shell
├── core/
│   ├── extractor/          # InnerTube client, stream resolver, deobfuscation
│   ├── player/             # ExoPlayer wrapper, MediaSessionService, queue
│   ├── data/               # Repositories, Room DB, DataStore
│   ├── download/           # Download manager, muxer
│   ├── network/            # OkHttp/Ktor, cookie jar, user-agent/client spoofing
│   ├── integrations/       # SponsorBlock, RYD, LrcLib
│   └── ui/                 # Shared Compose components, design system
└── feature/
    ├── home/ search/ watch/ channel/ subscriptions/ library/ downloads/ settings/
    └── music-home/ music-player/ lyrics/ albums-artists/
```

Dependency rule: `app-* → feature/* → core/*`. Features don't depend on each other.

## 4. Key flows

**Playback**
1. `WatchViewModel` → `StreamRepository.getStream(videoId)`
2. Extractor calls `/player` with a spoofed client context, then deobfuscates `signatureCipher` and the `n` param.
3. It returns video and audio DASH format lists with their init/index byte ranges. `core:player` writes them
   into one static DASH manifest (one codec per adaptation set, picked from the device's hardware decoders)
   and plays it with `DashMediaSource`, so ExoPlayer switches quality adaptively. Live streams use HLS;
   formats without byte ranges fall back to a `MergingMediaSource` of one video and one audio file.
4. `PlaybackService` (foreground `MediaSessionService`) owns the player. That gives background play, lock-screen controls, Android Auto and PiP.
5. The SponsorBlock segments for the video ID load in parallel, and the player seeks past matching ranges.

**Downloads**
Pick formats → a WorkManager job downloads audio and video in chunked ranges → mux to MP4/MKV (or keep audio-only M4A/Opus) → index the file in Room.

**Offline songs (music)**
Songs reuse the download pipeline as audio-only downloads (`DownloadManager.startSong`): the best AAC (M4A) or Opus (WebM) track goes into app-specific storage, and the cover art is saved next to it. You can download from a song's ⋮ menu, the player's top bar, or an album or playlist page. A playlist's unloaded pages are fetched first, up to 500 songs. `downloads.db` v2 adds album, artist/album ids and the artwork path; the v1→v2 migration only adds columns. The music player's `MusicSourceFactory` asks `OfflineAudio` (implemented by `core:download`) for a finished file before resolving a stream, so a saved song plays from local storage. That works offline and uses no data, whether the song is started from the Library tab or anywhere else. The Library tab lists downloads with progress, retry and remove.

**Subscriptions without login**
Store channel IDs locally. Get each channel's RSS feed (`/feeds/videos.xml?channel_id=`) or `/browse` periodically through WorkManager and merge the results into a local feed. Import works from a Google Takeout CSV or NewPipe JSON.

**"For you" feed (no account)**
`RecommendationRepository` ranks videos on the device, using only local data and public endpoints (`ForYouRanker` in `core:data`):
1. Seeds: up to 6 recently watched videos, sampled from the 20 strongest. Weight halves every 21 days and grows with how much of the video was watched. Each refresh samples again, so pulling to refresh gives new picks.
2. Candidates: each seed's public YouTube mix (`RD<videoId>`, via NewPipe), the last 14 days of subscription uploads, and the RSS uploads of the 3 most-watched channels the user isn't subscribed to.
3. Score: the sum of every source's vote, plus a channel-affinity bonus. Watched videos are dropped.
4. Diversity: a greedy re-rank multiplies the score by 0.6 for each earlier pick from the same channel.

Results are cached for 30 minutes. With no history, the feed falls back to recent subscription uploads. Importing a Google Takeout `watch-history.json` or `.html` fills the history, so recommendations work from the first day.

**Personal YouTube feed (optional, unofficial)**
For the user's own YouTube home feed, Settings → YouTube account opens Google's sign-in page in a WebView, behind a warning. When the WebView lands on youtube.com signed in, the session cookies are handed to `AccountRepository`, and the WebView's cookies and storage are wiped. The cookies are sealed with AES-GCM under an Android Keystore key and stored in `noBackupFilesDir`.

`AccountExtractor` (`core:extractor/account`) calls InnerTube as the `WEB` client with those cookies and a `SAPISIDHASH` authorization, the way youtube.com does:
- `account/accounts_list` lists the session's Google accounts and brand channels. Each one becomes a selectable profile (`X-Goog-AuthUser`, plus `X-Goog-PageId` for brand channels).
- `browse` with `FEwhat_to_watch` returns the home feed, with continuations. Ads, mixes and promotions are dropped.

- `browse` with `FEchannels` (all subscriptions, with continuations) lists the profile's subscribed channels. They're copied into the app's own subscription list once per app run for each profile (started by the home screen), and on demand from Settings → Sync subscriptions. The sync only adds channels, never removes any, and it merges every profile's channels into one list. A channel unsubscribed only in the app comes back at the next sync while the profile still follows it on YouTube.

A `loggedOut` response, or HTTP 401/403, raises `ExtractorException.SignedOut`, and the home chip asks the user to sign in again. Nothing else depends on an account, so M2 ("everything works without a Google account") still holds. YouTube's terms don't allow this method, so it's opt-in and labelled unofficial.

**Personal YouTube Music suggestions (optional, unofficial)**
The music app has the same sign-in (Settings → YouTube account). The two apps don't share data, so each one is signed in to separately. `MusicExtractor` gets the active profile's cookies through `MusicAccount`, bound to `AccountRepository` in `core:data`, and `InnerTubeMusicClient` sends them with a `SAPISIDHASH` made for `https://music.youtube.com`.
- As the profile: Home and its moods, pages behind "More", playlists and mixes, radios and queues, related songs, search suggestions. As a visitor: search results, albums, artists, Explore, lyrics, loudness.
- Home reloads when the profile changes. The account's first two shelves come before the ones made from plays on the phone (`MusicPicksRepository`).
- Expired cookies get an ordinary visitor's answer with HTTP 200 and no `loggedOut` flag; only `logged_in: "0"` in `serviceTrackingParams` tells. Everything then goes on as a visitor, and Home shows a line that leads to Settings.
- Nothing is written to the account: plays, likes and playlists stay on the phone, so YouTube's suggestions don't learn from them.

**Music sound path**
`MusicPlayers` builds the music app's ExoPlayers with an `EqualizerAudioProcessor` in their audio sink. There are two: the queue's player, which everything else sees, and a helper that `Crossfader` hands the last seconds of a song to while the first moves on to the next. Volume is one product, worked out in `ExoMusicController`: normalization × sleep fade × crossfade.

**Synced lyrics (music)**
The lyrics page (Now playing → Lyrics) follows the playing song. `LyricsRepository` (`core:data`) tries these sources in order:
1. LrcLib (`core:integrations/LrcLibClient`). The exact lookup sends the title (video tags and featured artists removed), first artist, album and length. If that misses, it searches and keeps results within 3 s of the song's length. LRC text is parsed by `LrcParser`.
2. YouTube Music's lyrics tab: the `MPLY…` browse id comes from `/next`. These lyrics are licensed but unsynced.
3. LrcLib plain lyrics, or its "instrumental" flag.

Answers are cached as JSON files in `cacheDir/lyrics`, and a "none" answer is kept for a week. An answer is only cached when every source replied, so a song first opened offline is looked up again later. LrcLib sees the song's title and artist, so it is only contacted when the lyrics page is opened. Synced lines scroll to keep the current line a third of the way down; scrolling by hand pauses that for 4 s, and tapping a line seeks to it.

## 5. Data model (Room)

`Video`, `Channel`, `Subscription`, `Playlist`, `PlaylistItem`, `WatchHistory`, `SearchHistory`, `Download`, `Song`, `Album`, `Artist`, `LyricsCache`, `PlaybackPosition`.

## 6. Resilience (main engineering risk)

YouTube changes its player JS, client requirements and PoToken enforcement often. Mitigations:
- Keep extraction isolated in `core:extractor` so it can be swapped or updated independently.
- Fall back through multiple **stream sources** (`FallbackStreamResolver` in `core:extractor`). NewPipeExtractor
  chooses the InnerTube client itself (v0.27.1 uses the visionOS client and has no public switch), so the chain
  works one level up: NewPipe first, then a public Piped server (`PipedStreamSource`, Phase 7). Piped only
  runs when Settings → "Fallback server when a video won't load" is on (off by default, since the server
  sees the video id); it tries its servers in order, starting with the last one that answered. Terminal
  errors (private, removed, paid, upcoming) stop the chain; parsing breaks, bot checks and network errors fall
  through. Each result records the sources that failed before it, which feeds the breakage log.
- On a parsing failure, the NewPipe source clears NewPipe's player-JS and client-version caches and retries once,
  which covers the common case of YouTube rotating its player.
- Use a remote config or a fast-release channel so fixes ship without a full app update.
- Optional Piped fallback: done (above). Invidious or a custom InnerTube client could be added the same way.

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
| Extraction | NewPipeExtractor (GPL-3.0) for video; custom InnerTube client (Ktor) for Music |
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
3. It returns video and audio DASH format lists, and ExoPlayer builds a `MergingMediaSource`.
4. `PlaybackService` (foreground `MediaSessionService`) owns the player. That gives background play, lock-screen controls, Android Auto and PiP.
5. The SponsorBlock segments for the video ID load in parallel, and the player seeks past matching ranges.

**Downloads**
Pick formats → a WorkManager job downloads audio and video in chunked ranges → mux to MP4/MKV (or keep audio-only M4A/Opus) → index the file in Room.

**Subscriptions without login**
Store channel IDs locally. Get each channel's RSS feed (`/feeds/videos.xml?channel_id=`) or `/browse` periodically through WorkManager and merge the results into a local feed. Import works from a Google Takeout CSV or NewPipe JSON.

## 5. Data model (Room)

`Video`, `Channel`, `Subscription`, `Playlist`, `PlaylistItem`, `WatchHistory`, `SearchHistory`, `Download`, `Song`, `Album`, `Artist`, `LyricsCache`, `PlaybackPosition`.

## 6. Resilience (main engineering risk)

YouTube changes its player JS, client requirements and PoToken enforcement often. Mitigations:
- Keep extraction isolated in `core:extractor` so it can be swapped or updated independently.
- Fall back through multiple clients (ANDROID_VR → IOS → WEB_EMBEDDED → TV).
- Use a remote config or a fast-release channel so fixes ship without a full app update.
- Have optional Piped/Invidious instances as a proxy fallback.

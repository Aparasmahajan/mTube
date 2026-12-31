# uTube

Private research prototype: two Android apps (**uTube** for video, **uTube Music**) built from one shared core.
See `docs/` for [features](docs/FEATURES.md), [architecture](docs/ARCHITECTURE.md),
[phases](docs/PHASES.md) and [research notes](docs/RESEARCH_NOTES.md).

## Status

- **Phase 0 (setup):** done. Module skeleton, Hilt, Compose theme (Material You, dark/AMOLED), type-safe
  navigation, persisted settings, CI.
- **Phase 1 (extraction core):** done in `core:extractor`. `VideoExtractor` gives search (with paging and
  suggestions) and video resolution (details + streams) on NewPipeExtractor, behind a source fallback chain.
- **Phase 2 (video MVP):** done; playback confirmed on a phone. Home (Gaming / Live / Podcasts
  feeds; YouTube removed its general Trending page in 2025), search with suggestions, filters and paging, and a
  watch page. Playback uses one app-wide ExoPlayer (`core:player`) fed a DASH manifest built locally from
  YouTube's adaptive formats, so quality switches adaptively; the quality sheet pins a resolution. Codec choice
  follows the device's hardware decoders (AV1 / VP9 / AVC). Fullscreen follows rotation on phones.
- **Phase 3 (Premium parity):** built, awaiting on-device testing. Background play through a Media3
  `MediaSessionService` (notification, lock screen, headset controls), a mini-player above the bottom bar,
  picture-in-picture (auto-enter on Android 12+), SponsorBlock skipping (hash-prefix lookups, segments drawn on the
  seek bar), Return YouTube Dislike counts, and downloads: a WorkManager job fetches the streams in ranged chunks
  and muxes them with `MediaMuxer` (H.264 + AAC to MP4 up to 1080p, VP9 + Opus to WebM above, AAC audio only to
  M4A), indexed in Room and played offline from the watch page. Each integration has a switch in Settings.
- **Phase 4 (library):** built, awaiting on-device testing. Everything is stored on the device in Room
  (`library.db`), with no account:
  - **Subscriptions:** subscribing from the watch or channel page. The Subscriptions tab builds its feed from each
    channel's RSS (exact upload dates, 6 channels fetched at a time, refreshed on open and by pull-to-refresh) and
    has an avatar strip for filtering by channel.
  - **Channel pages:** paged video lists.
  - **Watch history:** with resume position and red progress bars on thumbnails. It can be paused.
  - **Playlists:** local playlists, including Watch later, saved from any ⋮ menu or the watch page's Save button.
    YouTube playlists open from search.
  - **Import and export:** subscriptions import from a Google Takeout `subscriptions.csv` or a NewPipe JSON export,
    and export as NewPipe JSON (Settings → History and subscriptions).
- **YouTube's current app (December 2026):** built, awaiting on-device testing. See
  [the backlog](docs/BACKLOG.md) for details.
  - **Player:** one player over the whole app that shrinks under the finger into a floating window, seek previews,
    chapters, captions, autoplay, a sleep timer, comments and local likes. A film strip and frame steps for
    precise seeking, and a glow around the video in the dark theme.
  - **Shorts:** an endless, preloading feed (with the signed-in account's own), shelves in Home, `/shorts/` links,
    and a link to the full video when the creator set one.
  - **Home:** remembers what it has shown, so refreshing brings other videos. The video it rests on plays
    muted (on Wi-Fi, by default), and cards have like, comment and save buttons.

## Install

Signed APKs are on the [Releases page](https://github.com/Aparasmahajan/mTube/releases): `uTube-<version>.apk` for video
and `uTube-Music-<version>.apk` for music. They need Android 8.0 or newer, and Android asks once to allow installs
from the app you open them with. `SHA256SUMS.txt` has the checksums.

## Requirements

- JDK 17
- Android SDK with platform 35 (set `sdk.dir` in `local.properties` or `ANDROID_HOME`)

## Build

```sh
./gradlew :app-video:assembleDebug :app-music:assembleDebug   # debug APKs
./gradlew :app-video:assembleRelease :app-music:assembleRelease   # release APKs, see below
./gradlew testDebugUnitTest                                   # unit tests
./gradlew lintDebug                                           # lint
./gradlew :app-video:installDebug                             # install on a connected device

# Tests against the real YouTube (skipped by default)
./gradlew :core:extractor:testDebugUnitTest -PliveTests=true --tests '*LiveExtractionTest*'
./gradlew :core:player:testDebugUnitTest -PliveTests=true   # ExoPlayer loads real segment indexes (Robolectric)
```

No local JDK/SDK? `scripts/gradlew-docker <tasks>` runs the same commands in a container
(`UTUBE_GRADLE_WORKERS=1` for lint on a small Docker VM).

Release APKs are signed with the key described in `~/.android/utube-release.properties` (`storeFile` beside it,
`storePassword`, `keyAlias`, `keyPassword`); without that file they come out unsigned. Updates only install over an
app signed with the same key, so keep a copy of it.

- **Phase 5 (music core):** built, awaiting on-device testing. uTube Music (`app-music`):
  - **Catalogue:** home, search, albums, artists and playlists come from YouTube Music's InnerTube API as the
    `WEB_REMIX` web client (`core:extractor` `music/`, on the shared OkHttp client rather than Ktor). No
    signature or PoToken is needed there; streams still come from NewPipeExtractor.
  - **Home and Explore:** mood chips, shelves with more loaded on scroll, and, from what's played on the phone,
    "Listen again" and Quick picks that change on each refresh. Explore has new releases, charts and moods.
  - **Sign-in (optional, unofficial):** Home, mixes, radios, related songs and search suggestions of your own YouTube
    Music account, from Settings → YouTube account. Nothing is sent back to the account.
  - **Samples:** half a minute of one music video after another, swiped like Shorts.
  - **Search:** suggestions, and filters for Songs, Videos, Albums, Artists, Community playlists and Podcasts, with paging.
  - **Album, artist, playlist and podcast pages:** Play, Shuffle and Radio buttons.
  - **Library:** liked songs, playlists, saved albums and artists, history and downloads, kept on the phone.
    Playlists can be imported from YouTube and Spotify links, Google Takeout, Spotify's data download and CSV files.
  - **Player:** an audio-only queue player (`core:player` `music/`). Each queue entry resolves its stream only
    when ExoPlayer prepares it, so URLs are fresh and a radio resolves two songs at a time, not fifty. Audio is
    played through the same local DASH manifest as video.
  - **Queue and radio:** shuffle and repeat. Tapping a song starts its radio (`RDAMVM…`), which keeps growing
    from `/next` continuations. Up next lets you jump to a song, move or remove one, and every ⋮ menu has Play next,
    Add to queue, Start radio, Go to album and Go to artist.
  - **Controls:** one player that opens from a bar under the finger, in the cover's colors, with a Song/Video
    switch, crossfade, speed, a sleep timer, a ten-band equalizer, lyrics and a Related tab. The last queue comes back when the app opens.
    There's a home-screen widget, and Android Auto has Home, Library, Explore, Downloads, search and voice.
    Both apps share one media session service, which plays whichever player the app binds.

## Layout

```
app-video/  app-music/          app shells: Application, MainActivity, nav host, bottom bar
core/ui                          theme, shared Compose components (video cards, states), formatting
core/data                        repositories (streams with a memory cache, search, feeds), DataStore,
                                 library (Room: subscriptions, feed, history, playlists), Takeout/NewPipe import
core/extractor                   VideoExtractor: NewPipeExtractor + stream-source fallback chain;
                                 MusicExtractor: YouTube Music InnerTube (WEB_REMIX) client and parser
core/network                     shared OkHttp client, user agents
core/player                      PlaybackController: shared ExoPlayer, local DASH manifests, quality,
                                 media session service, SponsorBlock skipping; MusicController: audio queue,
                                 lazily resolved sources, radio
core/testing                     test helpers: MainDispatcherRule, fakes, fixtures
core/integrations                SponsorBlock and Return YouTube Dislike clients
core/download                    DownloadManager: format choice, ranged fetching, muxing, Room index, worker
feature/watch                    the player over the app (sheet/): open page, floating window, PiP; not a route
feature/*                        one module per screen; depends on core/* only (enforced by the build)
build-logic/                     Gradle convention plugins (utube.android.*, utube.hilt)
```

Adding a feature module: create `feature/<name>/build.gradle.kts` with
`alias(libs.plugins.utube.android.feature)` and a namespace, `include` it in `settings.gradle.kts`,
then expose a `@Serializable` route plus a `NavGraphBuilder.<name>Screen()` extension.

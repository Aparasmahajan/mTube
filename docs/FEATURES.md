# Features

Each feature is mapped to the YouTube Premium feature it replicates, where there is one.

## uTube (video)

| Feature | Premium equivalent | Implementation |
|---|---|---|
| Ad-free playback | Ad-free | Direct stream extraction; no ad payload is ever requested or rendered |
| Background play | Background play | Foreground `MediaSessionService` |
| Picture-in-Picture | PiP | `enterPictureInPictureMode`, auto-enter on home |
| Offline downloads | Downloads | WorkManager + muxing, quality picker, SD card support |
| Max quality selection | 1080p Premium bitrate | Manual format selection; up to 4K/8K, HDR, AV1/VP9 |
| Sponsor skipping | — | SponsorBlock API (sponsor, intro, outro, self-promo) |
| Dislike counts | — | Return YouTube Dislike API |
| Shorts | Shorts | Vertical pager, same player |
| Search + filters | — | InnerTube `/search` with sort/type/duration params |
| Subscriptions (no account) | — | Local subs + RSS/browse feed, import/export |
| Playlists & history | Library | Local Room DB, can be paused or cleared |
| Comments, chapters, captions | — | `/next` endpoint, chapter markers, subtitle tracks |
| Playback speed, sleep timer, gestures | — | Player controls (swipe for brightness, volume and seek) |
| Queue / popup player | — | Floating overlay window, persistent queue |
| Privacy | — | No Google login, no telemetry, optional proxy |

## uTube Music

| Feature | Premium equivalent | Implementation |
|---|---|---|
| Ad-free music | Ad-free | InnerTube `WEB_REMIX` client, audio-only streams |
| Background / screen-off | Background play | Shared `PlaybackService` |
| Offline songs/playlists | Downloads | Audio-only download (Opus/M4A), embedded tags and art |
| Audio-only mode | Audio-only | Default; video toggle for music videos |
| Home, Explore, Charts, Moods | — | `/browse` endpoints |
| Albums, Artists, Playlists | Library | `/browse` + local library in Room |
| Playlist import | — | YouTube and Spotify links, Takeout, Spotify and CSV files; songs matched by search |
| Radio / autoplay mixes | Mixes | `/next` with `RDAMVM` playlist IDs |
| Synced lyrics | Lyrics | LrcLib, falling back to YT Music lyrics tab |
| Gapless, crossfade, normalization | Crossfade | One ExoPlayer playlist; a second player for the crossfade; volume from `loudnessDb` |
| Equalizer | — | Own ten-band `AudioProcessor` with presets, bass boost and surround |
| Android Auto, widget | Android Auto | `MediaLibraryService` browse tree, covers from a content provider; `RemoteViews` widget |
| Smart cache | — | ExoPlayer `SimpleCache` (LRU, size-limited) |

## Shared / non-functional

- Material You dynamic color, dark/AMOLED theme
- Import and export of settings, subscriptions and playlists (JSON)
- In-app update checker (GitHub Releases)
- Minimum SDK 26, target SDK latest

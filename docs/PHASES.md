# Development Phases

| Phase | Goal | Deliverables | Est. |
|---|---|---|---|
| **0. Setup** | Foundation | Monorepo, module skeleton, Hilt, Compose theme, CI (lint, build, unit tests) | 1 wk |
| **1. Extraction core** | Get playable streams | `core:extractor` built on NewPipeExtractor; search, video details, stream URLs; client fallback chain; extractor unit tests | 2 wk |
| **2. Video MVP** | Watch ad-free | Home/trending, search, watch screen, ExoPlayer DASH playback, quality picker | 2 wk |
| **3. Premium parity** | Premium features | Background play, PiP, downloads + muxing, SponsorBlock, RYD | 2–3 wk |
| **4. Library** | Account-free personalization | Local subs + feed, playlists, history, resume position, Takeout/NewPipe import | 2 wk |
| **5. Music core** | Music streaming | `WEB_REMIX` InnerTube client, music home/search/album/artist, audio player, queue, radio | 3 wk |
| **5b. Personal feeds** | Recommendations | Local "For you" feed (history + mixes + subscriptions), Takeout watch-history import, optional unofficial YouTube sign-in for the personal home feed with multiple accounts and brand channels | 1 wk |
| **6. Music extras** | Music Premium parity | Offline songs, synced lyrics, gapless/normalization, EQ, Android Auto | 2 wk |
| **7. Hardening** | Stability | Extractor resilience/remote config, caching, battery/perf profiling, crash reporting (opt-in) | 2 wk |
| **8. Evaluation** | Research data | Measurements for the paper (see `RESEARCH_NOTES.md`), release build | 1 wk |

**Total:** about 17–19 weeks for one developer.

## Milestone exit criteria

- **M1 (end of P2):** A 1080p video plays with zero ad requests, verified by capturing traffic.
- **M2 (end of P4):** All Premium video features work without a Google account. (5b's YouTube sign-in is optional and doesn't change this.)
- **M3 (end of P6):** The music app works on its own, including offline playback.
- **M4 (end of P8):** Data for the paper has been collected.

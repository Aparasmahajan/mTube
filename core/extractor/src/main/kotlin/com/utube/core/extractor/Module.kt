/**
 * core:extractor
 *
 * Stream extraction: search, video details and stream URLs via NewPipeExtractor (video) and a custom
 * InnerTube client (music), with a client fallback chain. Kept isolated so it can be updated or swapped
 * independently (see docs/ARCHITECTURE.md §6). Implemented in Phase 1.
 */
package com.utube.core.extractor

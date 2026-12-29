package com.utube.core.extractor.music

import com.utube.core.extractor.account.YouTubeCredentials

/** Whose YouTube Music it is. Bound in `core:data` from the user's sign-ins. */
fun interface MusicAccount {
    /** The active profile's session, or null to ask as a visitor. */
    suspend fun credentials(): YouTubeCredentials?
}

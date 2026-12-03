package com.utube.core.network

/**
 * User agents sent to YouTube. They must look like mainstream clients; requests with unusual
 * agents are more likely to get bot checks.
 */
object UserAgents {
    /** Desktop Firefox. Matches what NewPipeExtractor is tested against. */
    const val DESKTOP = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:153.0) Gecko/20100101 Firefox/153.0"
}

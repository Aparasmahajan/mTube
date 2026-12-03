package com.utube.core.data.model

/** SponsorBlock segment categories the user can choose to skip. [apiName] is the API's id. */
enum class SponsorCategory(val apiName: String) {
    SPONSOR("sponsor"),
    SELF_PROMO("selfpromo"),
    INTERACTION("interaction"),
    INTRO("intro"),
    OUTRO("outro"),
    PREVIEW("preview"),
    MUSIC_OFFTOPIC("music_offtopic"),
    FILLER("filler"),
    ;

    companion object {
        val DEFAULTS: Set<SponsorCategory> = setOf(SPONSOR, SELF_PROMO, INTERACTION)

        fun fromApiName(name: String): SponsorCategory? = entries.firstOrNull { it.apiName == name }
    }
}

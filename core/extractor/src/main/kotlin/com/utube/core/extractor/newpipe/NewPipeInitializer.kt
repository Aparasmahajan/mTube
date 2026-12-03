package com.utube.core.extractor.newpipe

import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

/** NewPipeExtractor keeps global state; this makes sure it's set up exactly once, lazily. */
@Singleton
internal class NewPipeInitializer @Inject constructor(
    private val downloader: OkHttpDownloader,
) {
    @Volatile
    private var initialized = false

    fun ensureInitialized() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val locale = Locale.getDefault()
            NewPipe.init(
                downloader,
                Localization.fromLocale(locale),
                ContentCountry(locale.country.ifBlank { "US" }),
            )
            initialized = true
        }
    }
}

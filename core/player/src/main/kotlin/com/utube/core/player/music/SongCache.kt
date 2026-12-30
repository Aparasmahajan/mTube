package com.utube.core.player.music

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the sound of songs streamed lately, so hearing one again (or its end, for a crossfade) costs no
 * data. The oldest make room for new ones. The system may empty it when the phone runs out of space.
 */
@OptIn(UnstableApi::class)
@Singleton
internal class SongCache @Inject constructor(@ApplicationContext private val context: Context) {

    private val cache: SimpleCache? by lazy {
        try {
            SimpleCache(File(context.cacheDir, "songs"), LeastRecentlyUsedCacheEvictor(MAX_BYTES), StandaloneDatabaseProvider(context))
        } catch (e: IllegalStateException) {
            Log.w("SongCache", "Songs are streamed without a cache", e)
            null
        }
    }

    /** [upstream] through the cache, for the streams of [videoId]. */
    fun through(upstream: DataSource.Factory, videoId: String): DataSource.Factory {
        val cache = cache ?: return upstream
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            .setCacheKeyFactory { key(videoId, it.uri) }
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    internal companion object {
        const val MAX_BYTES = 512L * 1024 * 1024

        /** A stream's URL is another one each time; the song, its format and that file's version stay. */
        fun key(videoId: String, uri: Uri): String {
            val format = uri.getQueryParameter("itag") ?: return uri.toString()
            return "$videoId/$format/${uri.getQueryParameter("lmt").orEmpty()}"
        }
    }
}

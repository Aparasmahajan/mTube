package com.utube.music

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.utube.core.data.repository.MusicLibraryRepository
import com.utube.music.widget.WidgetUpdater
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import okhttp3.OkHttpClient

@HiltAndroidApp
class UTubeApplication : Application(), SingletonImageLoader.Factory {

    /** Artwork goes through the same client (connection pool, timeouts) as the API. */
    @Inject
    lateinit var okHttpClient: Lazy<OkHttpClient>

    @Inject
    lateinit var widgets: Lazy<WidgetUpdater>

    @Inject
    lateinit var library: Lazy<MusicLibraryRepository>

    override fun onCreate() {
        super.onCreate()
        ResumeReceiver.library = library
        if (WidgetUpdater.isPlaced(this)) widgets.get().start()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient.get() })) }
            .crossfade(true)
            .build()
}

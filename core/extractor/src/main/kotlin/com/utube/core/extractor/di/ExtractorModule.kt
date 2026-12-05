package com.utube.core.extractor.di

import com.utube.core.extractor.VideoExtractor
import com.utube.core.extractor.account.AccountExtractor
import com.utube.core.extractor.account.InnerTubeAccountExtractor
import com.utube.core.extractor.music.InnerTubeMusicExtractor
import com.utube.core.extractor.music.MusicExtractor
import com.utube.core.extractor.newpipe.NewPipeStreamSource
import com.utube.core.extractor.newpipe.NewPipeVideoExtractor
import com.utube.core.extractor.piped.PipedStreamSource
import com.utube.core.extractor.stream.StreamSource
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ExtractorModule {

    @Binds
    abstract fun bindVideoExtractor(impl: NewPipeVideoExtractor): VideoExtractor

    @Binds
    abstract fun bindMusicExtractor(impl: InnerTubeMusicExtractor): MusicExtractor

    @Binds
    abstract fun bindAccountExtractor(impl: InnerTubeAccountExtractor): AccountExtractor

    companion object {
        @Provides
        @ExtractorDispatcher
        fun provideExtractorDispatcher(): CoroutineDispatcher = Dispatchers.IO

        /** The fallback chain, in priority order (docs/ARCHITECTURE.md §6). Piped only runs when turned on. */
        @Provides
        fun provideStreamSources(
            newPipe: NewPipeStreamSource,
            piped: PipedStreamSource,
        ): List<@JvmSuppressWildcards StreamSource> = listOf(newPipe, piped)
    }
}

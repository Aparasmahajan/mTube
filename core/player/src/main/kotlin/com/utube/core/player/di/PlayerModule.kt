package com.utube.core.player.di

import com.utube.core.player.CodecSupport
import com.utube.core.player.ExoPlaybackController
import com.utube.core.player.MediaCodecSupport
import com.utube.core.player.PlaybackController
import com.utube.core.player.music.AndroidMusicEqualizer
import com.utube.core.player.music.ExoMusicController
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.MusicEqualizer
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class PlayerModule {

    @Binds
    abstract fun bindPlaybackController(impl: ExoPlaybackController): PlaybackController

    @Binds
    abstract fun bindMusicController(impl: ExoMusicController): MusicController

    @Binds
    abstract fun bindMusicEqualizer(impl: AndroidMusicEqualizer): MusicEqualizer

    @Binds
    abstract fun bindCodecSupport(impl: MediaCodecSupport): CodecSupport
}

package com.utube.core.player.di

import com.utube.core.player.CodecSupport
import com.utube.core.player.ExoFeedPreviewPlayer
import com.utube.core.player.ExoPlaybackController
import com.utube.core.player.FeedPreviewPlayer
import com.utube.core.player.MediaCodecSupport
import com.utube.core.player.ExoShortsPlayers
import com.utube.core.player.PlaybackController
import com.utube.core.player.ShortsPlayers
import com.utube.core.player.music.ExoMusicController
import com.utube.core.player.music.MusicController
import com.utube.core.player.music.MusicEqualizer
import com.utube.core.player.music.SoftwareMusicEqualizer
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class PlayerModule {

    @Binds
    abstract fun bindPlaybackController(impl: ExoPlaybackController): PlaybackController

    /** Unscoped: each Shorts screen has, and releases, its own players. */
    @Binds
    abstract fun bindShortsPlayers(impl: ExoShortsPlayers): ShortsPlayers

    /** Unscoped, like the Shorts players: a feed has, and releases, its own. */
    @Binds
    abstract fun bindFeedPreviewPlayer(impl: ExoFeedPreviewPlayer): FeedPreviewPlayer

    @Binds
    abstract fun bindMusicController(impl: ExoMusicController): MusicController

    @Binds
    abstract fun bindMusicEqualizer(impl: SoftwareMusicEqualizer): MusicEqualizer

    @Binds
    abstract fun bindCodecSupport(impl: MediaCodecSupport): CodecSupport
}

package com.utube.video.di

import com.utube.core.player.PlaybackController
import com.utube.core.player.SessionPlayerHost
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class AppModule {

    /** The media session (notification, lock screen, Bluetooth) controls the video player. */
    @Binds
    abstract fun bindSessionPlayer(controller: PlaybackController): SessionPlayerHost
}

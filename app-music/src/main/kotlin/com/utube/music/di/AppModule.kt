package com.utube.music.di

import com.utube.core.player.SessionPlayerHost
import com.utube.core.player.music.MusicController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class AppModule {

    /** The media session (notification, lock screen, Bluetooth) controls the music queue. */
    @Binds
    abstract fun bindSessionPlayer(controller: MusicController): SessionPlayerHost
}

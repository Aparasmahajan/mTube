package com.utube.core.download.di

import android.content.Context
import androidx.room.Room
import com.utube.core.download.DefaultDownloadManager
import com.utube.core.download.DownloadManager
import com.utube.core.download.DownloadedAudio
import com.utube.core.player.music.OfflineAudio
import com.utube.core.download.db.DownloadDao
import com.utube.core.download.db.DownloadDatabase
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal abstract class DownloadModule {

    @Binds
    abstract fun bindDownloadManager(impl: DefaultDownloadManager): DownloadManager

    @Binds
    abstract fun bindOfflineAudio(impl: DownloadedAudio): OfflineAudio

    companion object {
        @Provides
        @Singleton
        fun provideDatabase(@ApplicationContext context: Context): DownloadDatabase =
            Room.databaseBuilder(context, DownloadDatabase::class.java, "downloads.db")
                .addMigrations(DownloadDatabase.MIGRATION_1_2, DownloadDatabase.MIGRATION_2_3)
                .build()

        @Provides
        fun provideDao(database: DownloadDatabase): DownloadDao = database.downloads()
    }
}

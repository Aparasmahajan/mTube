package com.utube.core.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.utube.core.data.account.AccountStore
import com.utube.core.data.account.KeystoreSecretBox
import com.utube.core.data.db.FeedMemoryDao
import com.utube.core.data.db.HistoryDao
import com.utube.core.data.db.LibraryDatabase
import com.utube.core.data.db.MIGRATION_1_2
import com.utube.core.data.db.MUSIC_MIGRATION_1_2
import com.utube.core.data.db.MusicDao
import com.utube.core.data.db.MusicDatabase
import com.utube.core.data.db.PlaylistDao
import com.utube.core.data.db.SubscriptionDao
import com.utube.core.data.db.insertBuiltInPlaylist
import com.utube.core.data.lyrics.LyricsCache
import com.utube.core.data.model.Playlist
import com.utube.core.data.repository.AccountRepository
import com.utube.core.data.repository.CachingStreamRepository
import com.utube.core.data.repository.DefaultAccountRepository
import com.utube.core.data.repository.DefaultRecommendationRepository
import com.utube.core.data.repository.RecommendationRepository
import com.utube.core.data.repository.ChannelRepository
import com.utube.core.data.repository.DefaultChannelRepository
import com.utube.core.data.repository.DefaultHistoryRepository
import com.utube.core.data.repository.DefaultPlaylistImporter
import com.utube.core.data.repository.DefaultPlaylistRepository
import com.utube.core.data.repository.DefaultSubscriptionRepository
import com.utube.core.data.repository.HistoryRepository
import com.utube.core.data.repository.PlaylistImporter
import com.utube.core.data.repository.PlaylistRepository
import com.utube.core.data.repository.SubscriptionRepository
import com.utube.core.data.repository.DataStoreUserPreferencesRepository
import com.utube.core.data.repository.CommentsRepository
import com.utube.core.data.repository.DefaultCommentsRepository
import com.utube.core.data.repository.DefaultFeedMemoryRepository
import com.utube.core.data.repository.DefaultFeedRepository
import com.utube.core.data.repository.FeedMemoryRepository
import com.utube.core.data.repository.DefaultIntegrationsRepository
import com.utube.core.data.repository.DefaultLyricsRepository
import com.utube.core.data.repository.DefaultMusicLibraryRepository
import com.utube.core.data.repository.DefaultMusicPicksRepository
import com.utube.core.data.repository.LyricsRepository
import com.utube.core.data.repository.MusicLibraryRepository
import com.utube.core.data.repository.MusicPicksRepository
import com.utube.core.data.repository.ImportStore
import com.utube.core.data.repository.IntegrationsRepository
import com.utube.core.data.repository.DefaultSearchRepository
import com.utube.core.data.repository.FeedRepository
import com.utube.core.data.repository.SearchRepository
import com.utube.core.data.repository.DefaultSamplesRepository
import com.utube.core.data.repository.DefaultShortsRepository
import com.utube.core.data.repository.SamplesRepository
import com.utube.core.data.repository.ShortsRepository
import com.utube.core.data.repository.StreamRepository
import com.utube.core.data.repository.UserPreferencesRepository
import com.utube.core.extractor.music.MusicAccount
import com.utube.core.extractor.stream.StreamSourceSettings
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    @Singleton
    abstract fun bindUserPreferencesRepository(
        impl: DataStoreUserPreferencesRepository,
    ): UserPreferencesRepository

    @Binds
    internal abstract fun bindStreamRepository(impl: CachingStreamRepository): StreamRepository

    @Binds
    internal abstract fun bindSearchRepository(impl: DefaultSearchRepository): SearchRepository

    @Binds
    internal abstract fun bindIntegrationsRepository(impl: DefaultIntegrationsRepository): IntegrationsRepository

    @Binds
    internal abstract fun bindChannelRepository(impl: DefaultChannelRepository): ChannelRepository

    @Binds
    internal abstract fun bindSubscriptionRepository(impl: DefaultSubscriptionRepository): SubscriptionRepository

    @Binds
    internal abstract fun bindHistoryRepository(impl: DefaultHistoryRepository): HistoryRepository

    @Binds
    internal abstract fun bindPlaylistRepository(impl: DefaultPlaylistRepository): PlaylistRepository

    @Binds
    internal abstract fun bindFeedRepository(impl: DefaultFeedRepository): FeedRepository

    @Binds
    internal abstract fun bindRecommendationRepository(impl: DefaultRecommendationRepository): RecommendationRepository

    @Binds
    internal abstract fun bindAccountRepository(impl: DefaultAccountRepository): AccountRepository

    @Binds
    internal abstract fun bindMusicAccount(impl: DefaultAccountRepository): MusicAccount

    @Binds
    internal abstract fun bindLyricsRepository(impl: DefaultLyricsRepository): LyricsRepository

    @Binds
    internal abstract fun bindShortsRepository(impl: DefaultShortsRepository): ShortsRepository

    @Binds
    internal abstract fun bindFeedMemoryRepository(impl: DefaultFeedMemoryRepository): FeedMemoryRepository

    @Binds
    internal abstract fun bindCommentsRepository(impl: DefaultCommentsRepository): CommentsRepository

    @Binds
    internal abstract fun bindMusicLibraryRepository(impl: DefaultMusicLibraryRepository): MusicLibraryRepository

    @Binds
    internal abstract fun bindPlaylistImporter(impl: DefaultPlaylistImporter): PlaylistImporter

    @Binds
    internal abstract fun bindMusicPicksRepository(impl: DefaultMusicPicksRepository): MusicPicksRepository

    @Binds
    internal abstract fun bindSamplesRepository(impl: DefaultSamplesRepository): SamplesRepository

    companion object {
        /** The stream sources read the Piped switch from the user's preferences. */
        @Provides
        fun provideStreamSourceSettings(preferences: UserPreferencesRepository): StreamSourceSettings =
            StreamSourceSettings { preferences.preferences.first().pipedFallback }

        @Provides
        @Singleton
        internal fun provideLibraryDatabase(@ApplicationContext context: Context): LibraryDatabase =
            Room.databaseBuilder(context, LibraryDatabase::class.java, "library.db")
                .addMigrations(MIGRATION_1_2)
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.insertBuiltInPlaylist(Playlist.WATCH_LATER_ID, "Watch later")
                        db.insertBuiltInPlaylist(Playlist.LIKED_ID, "Liked videos")
                    }
                })
                .build()

        @Provides
        @Singleton
        internal fun provideMusicDatabase(@ApplicationContext context: Context): MusicDatabase =
            Room.databaseBuilder(context, MusicDatabase::class.java, "music.db").addMigrations(MUSIC_MIGRATION_1_2).build()

        @Provides
        internal fun provideMusicDao(db: MusicDatabase): MusicDao = db.music()

        /** Sign-ins live outside backups, sealed with a Keystore key that never leaves the device. */
        @Provides
        @Singleton
        internal fun provideAccountStore(@ApplicationContext context: Context): AccountStore = AccountStore(
            file = File(context.noBackupFilesDir, "youtube_accounts.bin"),
            box = KeystoreSecretBox("utube_youtube_accounts"),
            dispatcher = Dispatchers.IO,
        )

        /** Not in the cache, which the system may empty. */
        @Provides
        internal fun provideImportStore(@ApplicationContext context: Context): ImportStore = ImportStore(File(context.filesDir, "playlist_import.json"))

        @Provides
        @Singleton
        internal fun provideLyricsCache(@ApplicationContext context: Context): LyricsCache =
            LyricsCache(File(context.cacheDir, "lyrics"), Dispatchers.IO)

        @Provides
        internal fun provideSubscriptionDao(db: LibraryDatabase): SubscriptionDao = db.subscriptions()

        @Provides
        internal fun provideHistoryDao(db: LibraryDatabase): HistoryDao = db.history()

        @Provides
        internal fun providePlaylistDao(db: LibraryDatabase): PlaylistDao = db.playlists()

        @Provides
        internal fun provideFeedMemoryDao(db: LibraryDatabase): FeedMemoryDao = db.feedMemory()

        @Provides
        @Singleton
        fun provideUserPreferencesDataStore(
            @ApplicationContext context: Context,
        ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
            produceFile = { context.preferencesDataStoreFile("user_preferences") },
        )
    }
}

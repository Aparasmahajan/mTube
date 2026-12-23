package com.utube.core.data.db

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.utube.core.data.model.Playlist
import com.utube.core.data.repository.DefaultFeedMemoryRepository
import com.utube.core.testing.testVideoSummary
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The database people already have on their phones must open, with its contents, after the update. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class LibraryMigrationTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var db: LibraryDatabase

    @Before
    fun openVersion1ThenMigrate() {
        val v1 = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(NAME).callback(
                object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) = V1.forEach(db::execSQL)
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                },
            ).build(),
        )
        v1.writableDatabase.close()
        // Room checks every table against the entities when it opens, and throws on a difference.
        db = Room.databaseBuilder(context, LibraryDatabase::class.java, NAME)
            .addMigrations(MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun close() {
        db.close()
        context.deleteDatabase(NAME)
    }

    @Test
    fun existingPlaylistsSurvive_andLikedVideosIsAdded() = runBlocking {
        val playlists = db.playlists().observePlaylists().first()

        assertEquals(listOf(Playlist.WATCH_LATER_ID, Playlist.LIKED_ID, 2L), playlists.map { it.id })
        assertEquals("Mine", playlists.last().name)
    }

    @Test
    fun subscriptionFeedSurvives() = runBlocking {
        val video = db.subscriptions().observeFeed(10).first().single()

        assertEquals("v", video.videoId)
        assertEquals(false, video.isShort)
    }

    @Test
    fun feedMemory_remembersForAWeek_andHides() = runBlocking {
        var now = Instant.parse("2026-12-20T10:00:00Z")
        val memory = DefaultFeedMemoryRepository(db.feedMemory()).apply { clock = { now } }
        memory.markShown(listOf("a", "b"))
        memory.markShown(listOf("a"))
        memory.hideChannel("UCbad")

        val seen = memory.snapshot()
        assertTrue(seen.wasShown("a"))
        assertEquals(2, db.feedMemory().impressions(listOf("a")).single().shownCount)
        assertEquals(false, seen.hidden.allows(testVideoSummary("x").copy(channelId = "UCbad")))

        now = now.plus(Duration.ofDays(8))
        assertEquals("offered again after a week", false, memory.snapshot().wasShown("a"))
    }

    private companion object {
        const val NAME = "migration-test.db"

        /** What version 1 of the app created. */
        val V1 = listOf(
            "CREATE TABLE `subscriptions` (`channelId` TEXT NOT NULL, `name` TEXT NOT NULL, `avatarUrl` TEXT, `subscribedAt` INTEGER NOT NULL, PRIMARY KEY(`channelId`))",
            "CREATE TABLE `feed` (`videoId` TEXT NOT NULL, `channelId` TEXT NOT NULL, `channelName` TEXT, `title` TEXT NOT NULL, `thumbnailUrl` TEXT, `uploadedAt` INTEGER NOT NULL, `viewCount` INTEGER, PRIMARY KEY(`videoId`))",
            "CREATE INDEX `index_feed_channelId` ON `feed` (`channelId`)",
            "CREATE INDEX `index_feed_uploadedAt` ON `feed` (`uploadedAt`)",
            "CREATE TABLE `history` (`videoId` TEXT NOT NULL, `title` TEXT NOT NULL, `channelName` TEXT, `channelId` TEXT, `thumbnailUrl` TEXT, `durationSeconds` INTEGER, `positionMs` INTEGER NOT NULL, `watchedAt` INTEGER NOT NULL, PRIMARY KEY(`videoId`))",
            "CREATE INDEX `index_history_watchedAt` ON `history` (`watchedAt`)",
            "CREATE TABLE `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
            "CREATE TABLE `playlist_items` (`playlistId` INTEGER NOT NULL, `videoId` TEXT NOT NULL, `position` INTEGER NOT NULL, `title` TEXT NOT NULL, `channelName` TEXT, `channelId` TEXT, `thumbnailUrl` TEXT, `durationSeconds` INTEGER, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `videoId`))",
            "CREATE INDEX `index_playlist_items_videoId` ON `playlist_items` (`videoId`)",
            "INSERT INTO feed VALUES ('v', 'UC', NULL, 'Video', NULL, 1, NULL)",
            "INSERT INTO playlists VALUES (1, 'Watch later', 1, 1), (2, 'Mine', 1, 1)",
        )
    }
}

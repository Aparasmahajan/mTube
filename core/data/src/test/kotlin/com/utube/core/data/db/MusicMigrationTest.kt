package com.utube.core.data.db

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.utube.core.data.repository.DefaultMusicLibraryRepository
import com.utube.core.testing.testSong
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Likes and playlists already on people's phones survive the update that adds dislikes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class MusicMigrationTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    @After
    fun delete() {
        context.deleteDatabase(NAME)
    }

    @Test
    fun likedSongsSurvive_andCanBeDisliked() = runBlocking {
        // Today's tables without the new column are version 1's.
        val current = Room.databaseBuilder(context, MusicDatabase::class.java, NAME).allowMainThreadQueries().build()
        DefaultMusicLibraryRepository(current.music()).setLiked(testSong("song0000001"), true)
        current.close()
        FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(NAME).callback(
                object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                },
            ).build(),
        ).use { helper ->
            helper.writableDatabase.execSQL("ALTER TABLE songs DROP COLUMN dislikedAt")
            helper.writableDatabase.version = 1
        }

        val migrated = Room.databaseBuilder(context, MusicDatabase::class.java, NAME)
            .addMigrations(MUSIC_MIGRATION_1_2).allowMainThreadQueries().build()
        val library = DefaultMusicLibraryRepository(migrated.music())
        assertEquals(listOf("song0000001"), library.likedSongs.first().map { it.videoId })
        library.setDisliked(testSong("song0000001"), true)
        assertEquals(setOf("song0000001"), library.dislikedIds.first())
        assertEquals("one or the other", emptySet<String>(), library.likedIds.first())
        migrated.close()
    }

    private companion object {
        const val NAME = "music-migration-test.db"
    }
}

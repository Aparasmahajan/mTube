package com.utube.core.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.RequiresApi
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject

/**
 * Downloaded songs in the phone's own Music folder, where file managers and other players find them:
 * `Music/uTube Music/Artist - Title.ogg`, or in a folder there named after the playlist they came with.
 *
 * Needs Android 10, where an app may add files to Music without asking. Older phones keep songs in the
 * app's private storage.
 */
internal class SongFolder @Inject constructor(@ApplicationContext private val context: Context) {

    /**
     * Copies the downloaded [audio] into the folder and returns its address, or null when that isn't
     * possible; the song then stays where it is.
     */
    fun save(audio: File, container: Container, title: String, artist: String, album: String?, folder: String?): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val packed = File(audio.parentFile, "${audio.name}.song")
        return try {
            if (container == Container.MP3 || container == Container.FLAC) return insert(audio, container, title, artist, album, folder)
            // What YouTube serves is made for streaming: other apps show no length for it, or don't open it.
            Muxer.repackAudio(audio, packed, container)
            insert(packed, container, title, artist, album, folder)
        } catch (e: IOException) {
            failed(title, e)
        } catch (e: RuntimeException) {
            // The platform's muxer and media store report trouble with all kinds of these.
            failed(title, e)
        } finally {
            packed.delete()
        }
    }

    private fun failed(title: String, e: Exception): Uri? {
        Log.w(TAG, "Couldn't put “$title” in the Music folder", e)
        return null
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun insert(file: File, container: Container, title: String, artist: String, album: String?, folder: String?): Uri {
        val resolver = context.contentResolver
        val (extension, type) = when (container) {
            Container.M4A -> ".m4a" to "audio/mp4"
            Container.MP3 -> ".mp3" to "audio/mpeg"
            Container.FLAC -> ".flac" to "audio/flac"
            else -> ".ogg" to "audio/ogg"
        }
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, songFileName(artist, title) + extension)
            put(MediaStore.Audio.Media.MIME_TYPE, type)
            put(MediaStore.Audio.Media.RELATIVE_PATH, pathOf(folder))
            put(MediaStore.Audio.Media.TITLE, title)
            put(MediaStore.Audio.Media.ARTIST, artist)
            album?.let { put(MediaStore.Audio.Media.ALBUM, it) }
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: throw IOException("The media store took no new song")
        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("Can't write to $uri")
            output.use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }

    /** Puts an already saved song in the folder of the playlist it's now downloaded with. */
    fun move(uri: Uri, folder: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return try {
            val values = ContentValues().apply { put(MediaStore.Audio.Media.RELATIVE_PATH, pathOf(folder)) }
            context.contentResolver.update(uri, values, null, null) > 0
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't move $uri to $folder", e)
            false
        }
    }

    /** Whether the song is still there: other apps can delete it. */
    fun exists(uri: Uri): Boolean = try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
    } catch (e: IOException) {
        false
    } catch (e: RuntimeException) {
        // No longer this app's file, after a reinstall for example.
        false
    }

    fun delete(uri: Uri) {
        try {
            context.contentResolver.delete(uri, null, null)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't delete $uri", e)
        }
    }

    private fun pathOf(folder: String?): String =
        listOfNotNull(Environment.DIRECTORY_MUSIC, ROOT, folder?.toFileName()?.ifEmpty { null }).joinToString("/")

    private companion object {
        const val ROOT = "uTube Music"
        const val TAG = "SongFolder"
    }
}

/** "Artist - Title", fit for a file name. */
internal fun songFileName(artist: String, title: String): String =
    listOf(artist, title).filter { it.isNotBlank() }.joinToString(" - ").toFileName().ifEmpty { "Song" }

/** Without what file systems don't take, and not too long for them: names can be 255 bytes, and a letter up to 4. */
internal fun String.toFileName(): String {
    val clean = replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").trim().trimStart('.').trim()
    var end = 0
    var bytes = 0
    while (end < clean.length) {
        val next = clean.offsetByCodePoints(end, 1)
        bytes += clean.substring(end, next).toByteArray().size
        if (bytes > MAX_NAME_BYTES) break
        end = next
    }
    return clean.substring(0, end).trimEnd(' ', '.')
}

private const val MAX_NAME_BYTES = 180

/** Songs in the Music folder are known by their media store address, all else by file path. */
internal fun String.isMediaUri(): Boolean = startsWith("content:")

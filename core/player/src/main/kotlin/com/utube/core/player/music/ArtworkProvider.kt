package com.utube.core.player.music

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Serves covers to Android Auto, which only shows artwork given as local `content://` addresses. A cover
 * is downloaded when it's first asked for and kept for a while. Anyone may ask, so it fetches from
 * YouTube's image servers and nowhere else. The music app declares it in its manifest.
 */
class ArtworkProvider : ContentProvider() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    internal interface Dependencies {
        fun http(): OkHttpClient
    }

    private val http by lazy {
        EntryPointAccessors.fromApplication(checkNotNull(context), Dependencies::class.java).http().newBuilder().followRedirects(false).build()
    }

    override fun onCreate() = true

    override fun getType(uri: Uri) = "image/*"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Read only")
        val url = source(uri) ?: throw FileNotFoundException("Not a cover: $uri")
        val folder = File(checkNotNull(context).cacheDir, "auto_covers").apply { mkdirs() }
        val file = File(folder, name(url))
        if (file.exists()) file.setLastModified(System.currentTimeMillis()) else download(url, file)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun download(url: HttpUrl, file: File) {
        // Written beside it first: the same cover may be asked for twice at once, and a download can break off.
        val part = File.createTempFile("cover", ".part", file.parentFile)
        try {
            http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null) throw IOException("HTTP ${response.code}")
                part.outputStream().use { body.byteStream().copyTo(it) }
            }
            if (!part.renameTo(file)) throw IOException("Couldn't keep the cover")
        } catch (e: IOException) {
            throw FileNotFoundException("No cover: ${e.message}")
        } finally {
            part.delete()
        }
        file.parentFile?.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(KEPT).forEach { it.delete() }
    }

    private fun name(url: HttpUrl) =
        MessageDigest.getInstance("SHA-256").digest(url.toString().toByteArray()).joinToString("") { "%02x".format(it) }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        private const val KEPT = 300
        private const val CODING = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        private val HOSTS = listOf("googleusercontent.com", "ggpht.com", "ytimg.com")

        /** The address other apps can read the cover at [url] from. */
        fun uri(context: Context, url: String): Uri = Uri.Builder()
            .scheme("content")
            .authority("${context.packageName}.covers")
            .appendPath(Base64.encodeToString(url.toByteArray(), CODING))
            .build()

        /** The cover's address on the web, if it's one of YouTube's. */
        internal fun source(uri: Uri): HttpUrl? {
            val url = try {
                String(Base64.decode(uri.lastPathSegment ?: return null, CODING)).toHttpUrlOrNull()
            } catch (e: IllegalArgumentException) {
                null
            }
            return url?.takeIf { it.isHttps && HOSTS.any { host -> it.host == host || it.host.endsWith(".$host") } }
        }
    }
}

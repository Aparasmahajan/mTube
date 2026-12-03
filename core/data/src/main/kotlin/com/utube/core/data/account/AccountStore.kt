package com.utube.core.data.account

import com.utube.core.data.model.YouTubeProfile
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** A sign-in: the session cookies and the identities they can act as. */
internal data class StoredAccount(
    val id: String,
    val cookies: String,
    val profiles: List<YouTubeProfile>,
) {
    override fun toString() = "StoredAccount(id=$id, profiles=${profiles.map { it.name }}, cookies=<hidden>)"
}

internal data class StoredAccounts(
    val accounts: List<StoredAccount> = emptyList(),
    val activeKey: String? = null,
)

/**
 * Keeps sign-ins in one file, sealed with a [SecretBox]. The file should sit in
 * `noBackupFilesDir`: its key can't leave the device, so a restored copy couldn't be opened anyway.
 * A file that can't be opened is treated as empty and deleted.
 */
internal class AccountStore(
    private val file: File,
    private val box: SecretBox,
    private val dispatcher: CoroutineDispatcher,
) {
    suspend fun read(): StoredAccounts = withContext(dispatcher) {
        if (!file.exists()) return@withContext StoredAccounts()
        try {
            AccountCodec.decode(box.open(file.readBytes()).decodeToString())
        } catch (e: Exception) {
            file.delete()
            StoredAccounts()
        }
    }

    suspend fun write(accounts: StoredAccounts) = withContext(dispatcher) {
        if (accounts.accounts.isEmpty()) {
            file.delete()
            return@withContext
        }
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeBytes(box.seal(AccountCodec.encode(accounts).encodeToByteArray()))
        if (!temp.renameTo(file)) {
            temp.delete()
            throw IOException("Could not save YouTube accounts")
        }
    }
}

/** Plain JSON for what goes inside the sealed file. */
internal object AccountCodec {

    fun encode(value: StoredAccounts): String = buildJsonObject {
        put("version", 1)
        value.activeKey?.let { put("activeKey", it) }
        put(
            "accounts",
            buildJsonArray {
                value.accounts.forEach { account ->
                    add(
                        buildJsonObject {
                            put("id", account.id)
                            put("cookies", account.cookies)
                            put("profiles", buildJsonArray { account.profiles.forEach { add(encodeProfile(it)) } })
                        },
                    )
                }
            },
        )
    }.toString()

    fun decode(text: String): StoredAccounts {
        val root = Json.parseToJsonElement(text) as JsonObject
        val accounts = (root["accounts"] as? JsonArray).orEmpty().mapNotNull { element ->
            val account = element as? JsonObject ?: return@mapNotNull null
            val id = account.string("id") ?: return@mapNotNull null
            StoredAccount(
                id = id,
                cookies = account.string("cookies") ?: return@mapNotNull null,
                profiles = (account["profiles"] as? JsonArray).orEmpty().mapNotNull { decodeProfile(it, id) },
            )
        }
        return StoredAccounts(accounts, root.string("activeKey"))
    }

    private fun encodeProfile(profile: YouTubeProfile) = buildJsonObject {
        put("key", profile.key)
        put("name", profile.name)
        profile.handle?.let { put("handle", it) }
        profile.email?.let { put("email", it) }
        profile.avatarUrl?.let { put("avatarUrl", it) }
        put("authUser", profile.authUser)
        profile.pageId?.let { put("pageId", it) }
    }

    private fun decodeProfile(element: JsonElement, accountId: String): YouTubeProfile? {
        val profile = element as? JsonObject ?: return null
        return YouTubeProfile(
            key = profile.string("key") ?: return null,
            accountId = accountId,
            name = profile.string("name") ?: return null,
            handle = profile.string("handle"),
            email = profile.string("email"),
            avatarUrl = profile.string("avatarUrl"),
            authUser = (profile["authUser"] as? JsonPrimitive)?.intOrNull ?: 0,
            pageId = profile.string("pageId"),
        )
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}

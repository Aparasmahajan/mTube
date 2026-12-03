package com.utube.core.data.repository

import com.utube.core.data.model.SponsorCategory
import com.utube.core.data.model.UserPreferences
import com.utube.core.integrations.ReturnDislikeClient
import com.utube.core.integrations.SponsorBlockClient
import com.utube.core.testing.FakeUserPreferencesRepository
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** With an integration switched off, nothing is sent to its service. */
class DefaultIntegrationsRepositoryTest {

    // The clients swallow failures, so count attempted requests instead of relying on exceptions.
    private val requests = AtomicInteger()
    private val noNetwork = OkHttpClient.Builder()
        .addInterceptor {
            requests.incrementAndGet()
            throw IOException("offline")
        }
        .build()

    @Test
    fun disabledIntegrations_makeNoRequests() = runTest {
        val prefs = FakeUserPreferencesRepository(UserPreferences(sponsorBlock = false, returnDislike = false))
        val repo = DefaultIntegrationsRepository(prefs, SponsorBlockClient(noNetwork), ReturnDislikeClient(noNetwork))

        assertEquals(emptyList<Any>(), repo.skipSegments("aqz-KE-bpKQ"))
        assertNull(repo.votes("aqz-KE-bpKQ"))
        assertEquals(0, requests.get())
    }

    @Test
    fun noCategoriesSelected_makesNoRequest() = runTest {
        val prefs = FakeUserPreferencesRepository(UserPreferences(sponsorBlockCategories = emptySet<SponsorCategory>()))
        val repo = DefaultIntegrationsRepository(prefs, SponsorBlockClient(noNetwork), ReturnDislikeClient(noNetwork))

        assertEquals(emptyList<Any>(), repo.skipSegments("aqz-KE-bpKQ"))
        assertEquals(0, requests.get())
    }
}

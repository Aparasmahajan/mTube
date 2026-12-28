package com.utube.core.player.music

import androidx.media3.common.MediaItem
import com.utube.core.extractor.music.QueuePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class RadioQueuesTest {

    private val radios = RadioQueues()
    private val item = MediaItem.Builder().setMediaId("song0000001").build()

    @Test
    fun aRadioFromTheCar_isFoundByItsItems() {
        val page = QueuePage(emptyList(), null, "more")
        val marked = radios.mark(listOf(item), page).single()

        assertEquals("song0000001", marked.mediaId)
        assertEquals(page, radios.radio(radios.idOf(marked)))
    }

    @Test
    fun aListAfterARadio_isNotARadio() {
        val radio = radios.mark(listOf(item), QueuePage(emptyList(), null, "more")).single()
        val list = radios.mark(listOf(item), radio = null).single()

        assertNotEquals(radios.idOf(radio), radios.idOf(list))
        assertNull(radios.radio(radios.idOf(list)))
        assertNull("replaced", radios.radio(radios.idOf(radio)))
        assertEquals("queued on the phone", 0, radios.idOf(item))
    }
}

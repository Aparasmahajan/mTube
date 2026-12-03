package com.utube.core.data.io

import com.utube.core.data.model.Subscription
import com.utube.core.data.repository.ChannelToFollow
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class SubscriptionFilesTest {

    private val a = "UC" + "a".repeat(22)
    private val b = "UC" + "b".repeat(22)

    @Test
    fun takeoutCsv_withQuotedTitles() {
        val csv = "﻿Channel Id,Channel Url,Channel Title\n" +
            "$a,http://www.youtube.com/channel/$a,Blender\n" +
            "$b,http://www.youtube.com/channel/$b,\"Tom Scott, \"\"plus\"\"\"\n" +
            "\n"
        assertEquals(
            listOf(ChannelToFollow(a, "Blender"), ChannelToFollow(b, "Tom Scott, \"plus\"")),
            SubscriptionFiles.parse(csv),
        )
    }

    @Test
    fun newPipeJson_keepsYouTubeOnly() {
        val json = """
            {"app_version":"0.27.0","app_version_int":1000,"subscriptions":[
              {"service_id":0,"url":"https://www.youtube.com/channel/$a","name":"Blender"},
              {"service_id":1,"url":"https://soundcloud.com/x","name":"Not YouTube"},
              {"service_id":0,"url":"https://www.youtube.com/channel/$a","name":"Duplicate"},
              {"service_id":0,"url":"https://www.youtube.com/channel/$b","name":""}
            ]}
        """.trimIndent()
        assertEquals(listOf(ChannelToFollow(a, "Blender"), ChannelToFollow(b, b)), SubscriptionFiles.parse(json))
    }

    @Test
    fun export_roundTrips() {
        val subs = listOf(Subscription(a, "Blender", null, Instant.EPOCH), Subscription(b, "Two", null, Instant.EPOCH))
        val exported = SubscriptionFiles.exportNewPipe(subs, "0.1.0")
        assertEquals(listOf(ChannelToFollow(a, "Blender"), ChannelToFollow(b, "Two")), SubscriptionFiles.parse(exported))
    }

    @Test(expected = SubscriptionFiles.UnsupportedFormatException::class)
    fun otherJson_isRejected() {
        SubscriptionFiles.parse("""{"something":"else"}""")
    }
}

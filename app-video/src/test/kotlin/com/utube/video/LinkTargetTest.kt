package com.utube.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkTargetTest {

    @Test
    fun linksOpenWhatTheyPointTo() {
        assertEquals(LinkTarget.Video("aqz-KE-bpKQ"), LinkTarget.parse("https://www.youtube.com/watch?v=aqz-KE-bpKQ&t=10"))
        assertEquals(LinkTarget.Video("aqz-KE-bpKQ"), LinkTarget.parse("Look at this: https://youtu.be/aqz-KE-bpKQ?si=x"))
        assertEquals(LinkTarget.Short("69cVnrGL0NQ"), LinkTarget.parse("https://youtube.com/shorts/69cVnrGL0NQ"))
        assertEquals(LinkTarget.Channel("UCF_3_OQt1eiT_qA88oJxEzQ"), LinkTarget.parse("https://www.youtube.com/channel/UCF_3_OQt1eiT_qA88oJxEzQ"))
        assertEquals(LinkTarget.Playlist("PL123"), LinkTarget.parse("https://www.youtube.com/playlist?list=PL123"))
    }

    @Test
    fun otherTextIsNotALink() {
        assertNull(LinkTarget.parse(null))
        assertNull(LinkTarget.parse("hello world"))
        assertNull(LinkTarget.parse("https://www.youtube.com/feed/trending"))
    }
}

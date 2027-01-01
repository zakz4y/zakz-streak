package com.zakz.streak

import org.junit.Assert.*
import org.junit.Test

class MessageViewportTest {
    @Test fun desktopIsSquareInPortraitLandscapeAndSplitScreen() {
        for ((width, height) in listOf(750 to 1450, 2340 to 1080, 1080 to 2160, 690 to 820, 720 to 510, 3000 to 1920)) {
            for (density in listOf(1f, 2f, 2.875f)) {
                val size = webSize(width, height, density, true)
                assertEquals(1280f, size.width / density, 0.01f)
                assertEquals(size.width, size.height)
                assertEquals(minOf(width, height).toFloat(), size.width * size.scale, 0.1f)
            }
        }
    }

    @Test fun phoneAndEmptySpaceKeepNaturalSize() {
        assertEquals(WebSize(750, 1450, 1f), webSize(750, 1450, 2f, false))
        assertEquals(WebSize(0, 100, 1f), webSize(0, 100, 2f, true))
    }

    @Test fun panIsBoundedAndZoomKeepsThePinchedPointUnderTheFingers() {
        val pose = ViewPose().transform(800, 1000, 2f, 300f, 450f, 350f, 500f)
        val side = pose.side(800, 1000)
        assertEquals(1600f, side)
        assertEquals(350f, pose.offset(800, side, pose.cx) + 300 * 2f, .01f)
        assertEquals(500f, pose.offset(1000, side, pose.cy) + 350 * 2f, .01f)
        val edge = pose.transform(800, 1000, 1f, 0f, 0f, -4000f, 4000f)
        assertEquals(-800f, edge.offset(800, side, edge.cx), .01f)
        assertEquals(0f, edge.offset(1000, side, edge.cy), .01f)
    }

    @Test fun marginsCenterAndScaleCannotOverflow() {
        val pose = ViewPose()
        assertEquals(300f, pose.offset(1400, 800f, .5f))
        assertEquals(pose, pose.transform(800, 1400, .1f, 400f, 500f, 300f, 700f))
        assertEquals(MAX_ZOOM, pose.transform(800, 1400, 10f, 0f, 0f, 0f, 0f).zoom)
        assertEquals(pose, pose.transform(800, 0, 2f, 0f, 0f, 0f, 0f))
    }

    @Test fun onlyMessagesAndItsThreadsAreFitted() {
        val url = TikTokSite.MESSAGES
        for (route in listOf(url, "$url?lang=id", "$url/123", "$url#thread")) {
            assertTrue(TikTokSite.isMessagesPage(route))
        }
        for (route in listOf(TikTokSite.LOGIN + "?next=/messages", TikTokSite.EMAIL, TikTokSite.HOME,
            "$url-other", "https://not-tiktok.com/messages", "http://www.tiktok.com/messages")) {
            assertFalse(TikTokSite.isMessagesPage(route))
        }
    }
}

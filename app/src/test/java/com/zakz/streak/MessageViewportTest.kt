package com.zakz.streak

import org.junit.Assert.*
import org.junit.Test

class MessageViewportTest {
    @Test fun phoneGetsDesktopWidthAndSameAspectRatio() {
        val size = webSize(750, 1450, 2f, true)
        assertEquals(1280, size.width / 2)
        assertEquals(750f, size.width * size.scale, 0.01f)
        assertEquals(1450f, size.height * size.scale, 0.5f)
    }

    @Test fun rotationAndSplitScreenFitBothAxes() {
        for ((width, height) in listOf(2340 to 1080, 1080 to 2160, 690 to 820, 720 to 510)) {
            val size = webSize(width, height, 2.875f, true)
            assertEquals(1280f, size.width / 2.875f, 0.01f)
            assertEquals(width.toFloat(), size.width * size.scale, 0.1f)
            assertEquals(height.toFloat(), size.height * size.scale, 0.5f)
        }
    }

    @Test fun phoneModeAndWideScreensKeepTheirNaturalSize() {
        assertEquals(WebSize(750, 1450, 1f), webSize(750, 1450, 2f, false))
        assertEquals(WebSize(1920, 990, 1f), webSize(1920, 990, 1f, true))
        assertEquals(WebSize(0, 100, 1f), webSize(0, 100, 2f, true))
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

package com.zakz.streak

import org.junit.Assert.*
import org.junit.Test

class TikTokSiteTest {
    @Test fun scanFollowsOnlyThreadChangesOnTheSameHost() {
        val start = TikTokSite.MESSAGES
        assertTrue(TikTokSite.sameScanPage(start, "$start?chat=second"))
        assertTrue(TikTokSite.sameScanPage("$start/first", "$start/second"))
        assertTrue(TikTokSite.sameScanPage(TikTokSite.HOME, TikTokSite.HOME))
        listOf(TikTokSite.LOGIN, TikTokSite.HOME, "https://m.tiktok.com/messages",
            "https://other.test/messages", "$start-fake", "invalid").forEach {
            assertFalse(TikTokSite.sameScanPage(start, it))
        }
        assertFalse(TikTokSite.sameScanPage(TikTokSite.LOGIN, TikTokSite.LOGIN))
    }

    @Test fun detectsLoginRoutesWithoutInspectingRedirectParameters() {
        assertTrue(TikTokSite.isLoginPage(TikTokSite.LOGIN + "?lang=id-ID"))
        assertTrue(TikTokSite.isLoginPage(TikTokSite.EMAIL))
        assertTrue(TikTokSite.isLoginPage(TikTokSite.LOGIN + "/"))
        assertFalse(TikTokSite.isLoginPage(TikTokSite.HOME))
        assertFalse(TikTokSite.isLoginPage(TikTokSite.MESSAGES + "?next=/login"))
        assertFalse(TikTokSite.isLoginPage(TikTokSite.LOGIN + "-other"))
        assertFalse(TikTokSite.isLoginPage("https://example.org/login"))
        assertFalse(TikTokSite.isLoginPage("http://www.tiktok.com/login"))
    }

    @Test fun acceptsOnlySecureTikTokOrigins() {
        assertEquals("www.tiktok.com", TikTokSite.trustedHost(TikTokSite.LOGIN))
        assertEquals("www.tiktok.com", TikTokSite.trustedHost(TikTokSite.MESSAGES))
        assertEquals("tiktok.com", TikTokSite.trustedHost("https://TIKTOK.com:443/"))
        assertEquals("m.tiktok.com", TikTokSite.trustedHost("https://m.tiktok.com/login?lang=id"))
    }

    @Test fun blocksImpersonatorsAndUnexpectedSchemes() {
        val blocked = listOf(
            "http://www.tiktok.com/", "https://tiktok.com.evil.test/", "https://nottiktok.com",
            "https://tiktok.com@evil.test", "https://user@www.tiktok.com", "https://tiktok.com:8080/",
            "https://evil.test/?tiktok.com", "https://evil.test\\@tiktok.com",
            "intent://tiktok.com", "javascript:alert(1)", "file:///tmp/index.html", "about:blank", ""
        )
        blocked.forEach { assertNull(it, TikTokSite.trustedHost(it)) }
    }

    @Test fun desktopModeKeepsWebViewEngineVersion() {
        val agent = TikTokSite.desktopAgent("Mozilla/5.0 (Linux; Android 14; wv) Chrome/131.0.0.0 Mobile")
        assertTrue(agent.contains("Chrome/131.0.0.0"))
        assertFalse(agent.contains("Mobile"))
        assertFalse(agent.contains("Android"))
    }

    @Test fun unknownAgentIsUnchanged() {
        assertEquals("Other", TikTokSite.desktopAgent("Other"))
    }
}

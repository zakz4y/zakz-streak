package com.zakz.streak

import java.net.URI

internal object TikTokSite {
    const val HOME = "https://www.tiktok.com/"
    const val LOGIN = "https://www.tiktok.com/login"
    const val EMAIL = "https://www.tiktok.com/login/phone-or-email/email"
    const val MESSAGES = "https://www.tiktok.com/messages"

    fun isLoginPage(url: String): Boolean {
        if (trustedHost(url) != "www.tiktok.com") return false
        val path = URI(url).rawPath
        return path == "/login" || path.startsWith("/login/")
    }

    fun isMessagesPage(url: String): Boolean {
        if (trustedHost(url) == null) return false
        val path = URI(url).rawPath
        return path == "/messages" || path.startsWith("/messages/")
    }

    // Opening another thread can update history without loading a new document.
    fun sameScanPage(start: String, current: String): Boolean {
        val host = trustedHost(start) ?: return false
        if (isLoginPage(start) || trustedHost(current) != host) return false
        return start == current || (isMessagesPage(start) && isMessagesPage(current))
    }

    // Only top-level navigations are restricted. TikTok loads assets from its CDNs.
    fun trustedHost(url: String): String? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) ||
            uri.rawUserInfo != null || (uri.port != -1 && uri.port != 443)
        ) return null
        return uri.host?.lowercase()?.takeIf { it == "tiktok.com" || it.endsWith(".tiktok.com") }
    }

    fun desktopAgent(defaultAgent: String): String {
        val engine = Regex("""Chrome/[0-9.]+""").find(defaultAgent)?.value ?: return defaultAgent
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) $engine Safari/537.36"
    }
}

package com.zakz.streak

import android.annotation.SuppressLint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.coroutines.resume

class MessageViewportDeviceTest {
    // The three columns mirror a desktop inbox. On a narrow layout the list
    // pushes the conversation beyond the screen and the title disappears.
    private val inbox = """
        <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
        <style>
          body {margin:0; display:grid; grid-template-columns:72px 320px minmax(200px,1fr);
            color:white; background:#101014; font:18px sans-serif; height:100vh}
          nav,aside {border-right:1px solid #383840}
          nav {text-align:center; color:salmon; padding-top:28px}
          h3,header {margin:0; padding:16px; height:80px; box-sizing:border-box}
          header {border-bottom:1px solid #383840}
          small {display:block; margin-top:4px; color:#bdbcc4}
          aside div {padding:16px; margin:8px; border-radius:8px; background:#292932}
          main {display:flex; flex-direction:column}
          article {margin:32px; align-self:flex-end; padding:16px; border-radius:16px; background:#513639}
          footer {margin:auto 16px 12px; padding:12px; border-radius:10px; background:#292932}
          @media(max-width:900px) {header {display:none}}
        </style>
        <nav>●</nav><aside><h3>Pesan</h3>
          <div data-e2e="dm-new-conversation-item">Profil uji<small>Percakapan lokal</small></div>
        </aside>
        <main data-e2e="dm-new-chatbox">
          <header><span>Profil uji</span><small>@akun_uji</small></header>
          <article>Ini tampilan uji.</article><footer>Ketik pesan</footer>
        </main>
        <script>document.querySelector('article').onclick = () => window.tapped = true;</script>
    """.trimIndent()

    private suspend fun WebView.js(script: String) = suspendCancellableCoroutine<String> { c ->
        evaluateJavascript(script) { if (c.isActive) c.resume(it) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Test fun desktopFitsAndAcceptsTouchesThenReturnsToPhoneSizeForLogin() {
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            val ready = CompletableDeferred<Unit>()
            lateinit var viewport: MessageViewport
            activity.onActivity { host ->
                val web = WebView(host)
                web.settings.apply {
                    blockNetworkLoads = true
                    javaScriptEnabled = true
                    userAgentString = TikTokSite.desktopAgent(userAgentString)
                }
                web.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) { ready.complete(Unit) }
                }
                viewport = MessageViewport(web, true, TikTokSite.MESSAGES)
                host.setContentView(FrameLayout(host).apply {
                    val padding = (56 * resources.displayMetrics.density).toInt()
                    setPadding(0, padding, 0, padding)
                    addView(viewport)
                })
                web.loadDataWithBaseURL(TikTokSite.MESSAGES, inbox, "text/html", "utf-8", TikTokSite.MESSAGES)
            }
            try {
                runBlocking {
                    withTimeout(25000) {
                        ready.await()
                        withContext(Dispatchers.Main) { checkLayout(viewport) }
                    }
                }
            } finally {
                activity.onActivity { host ->
                    host.setContentView(View(host))
                    viewport.removeAllViews()
                    viewport.web.destroy()
                }
            }
        }
    }

    private suspend fun checkLayout(viewport: MessageViewport) {
        val web = viewport.web
        val page = ScanPage.attach(web) { true }
        delay(400)
        val metrics = page.read("diagnose")
        val width = metrics.getInt("layout")
        assertTrue(metrics.toString(), width >= 1279)
        assertEquals(width.toDouble(), metrics.getDouble("width"), 1.0)
        assertEquals(392, metrics.getInt("paneX"))
        assertEquals(width - 392, metrics.getInt("paneWidth"))
        assertEquals(0, metrics.getInt("scroll"))
        assertEquals("true", web.js("document.querySelector('footer').getBoundingClientRect().bottom <= innerHeight"))
        assertEquals("true", web.js("document.documentElement.scrollWidth <= innerWidth"))
        assertEquals("akun_uji", page.read("header").getString("username"))
        // Leave the fully rendered page on screen for optional visual inspection.
        if (InstrumentationRegistry.getArguments().getString("preview") == "true") delay(4500)

        // Touch the far right of the conversation in physical screen coordinates.
        val x = viewport.width * (width - 90) / width.toFloat()
        val y = viewport.width * 135f / width
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            viewport.dispatchTouchEvent(event)
            event.recycle()
            delay(50)
        }
        withTimeout(3000) { while (web.js("!!window.tapped") != "true") delay(50) }

        web.zoomBy(1.6f)
        delay(350)
        assertTrue(page.read("diagnose").getInt("width") < width - 20)
        viewport.resetZoom()
        delay(350)
        val restored = page.read("diagnose")
        assertEquals(restored.toString(), width.toDouble(), restored.getDouble("width"), 1.0)
        assertEquals(0, restored.getInt("scroll"))

        viewport.showRoute(TikTokSite.LOGIN)
        delay(250)
        assertEquals(viewport.width, web.width)
        assertEquals(1f, web.scaleX)
        viewport.showRoute(TikTokSite.MESSAGES)
        delay(350)
        assertEquals(width, page.read("diagnose").getInt("layout"))
    }
}

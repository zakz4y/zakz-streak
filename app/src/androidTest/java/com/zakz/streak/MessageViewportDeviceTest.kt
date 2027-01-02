package com.zakz.streak

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.material3.MaterialTheme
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
          aside {min-height:0; overflow-y:auto}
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
          <article>Ini tampilan uji.</article><footer data-e2e="dm-new-chat_bottom"><textarea>private_draft</textarea><button aria-label="Kirim">Kirim</button></footer>
        </main>
        <script>
          document.querySelector('article').onclick = () => window.tapped = true;
          for(let i=2;i<=36;i++)document.querySelector('aside').insertAdjacentHTML('beforeend',
            '<div data-e2e="dm-new-conversation-item">Kontak uji ' + i + '<small>Percakapan lokal</small></div>');
          window.presses=0; document.addEventListener('click',()=>window.presses++);
        </script>
    """.trimIndent()

    private suspend fun WebView.js(script: String) = suspendCancellableCoroutine<String> { c ->
        evaluateJavascript(script) { if (c.isActive) c.resume(it) }
    }

    @Test fun desktopFitsAndAcceptsTouchesThenReturnsToPhoneSizeForLogin() = fixture { checkLayout(it) }

    // Sample only the synthetic fixture. DOM boxes alone cannot detect a
    // missing Android draw. Keep the samples in memory and recycle immediately.
    private suspend fun assertPainted(viewport: MessageViewport) {
        val pos = IntArray(2)
        viewport.getLocationInWindow(pos)
        val left = pos[0] + viewport.web.translationX.toInt()
        val top = pos[1] + viewport.web.translationY.toInt()
        val side = minOf(viewport.width, viewport.height)
        val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        try {
            val result = CompletableDeferred<Int>()
            PixelCopy.request((viewport.context as Activity).window, Rect(left, top, left + side, top + side),
                bitmap, { result.complete(it) }, Handler(Looper.getMainLooper()))
            assertEquals(PixelCopy.SUCCESS, result.await())
            // Bright green sidebar rows and a blue footer survive reordering.
            val rows = (12..123).count { android.graphics.Color.green(bitmap.getPixel(32, it)) > 160 }
            val footer = (115..127).any { android.graphics.Color.blue(bitmap.getPixel(101, it)) > 180 }
            assertTrue("Painted sidebar samples: $rows, footer: $footer", rows > 50 && footer)
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun paintsSidebarAndFooterWhenContactMovesAfterClick() = fixture { viewport ->
        val web = viewport.web
        viewport.applyLayout()
        viewport.toggleLock()
        delay(450)
        web.js("""
            const contacts=document.querySelector('aside');
            contacts.querySelectorAll('div').forEach(n=>n.style.background='#00e050');
            const bar=document.querySelector('footer');
            bar.style.background='#1040ff';
            bar.querySelector('textarea').value='';
            bar.querySelector('button').onclick=()=>{
                const field=bar.querySelector('textarea');
                document.querySelector('article').innerHTML='<span data-e2e="message-item" data-is-self="true">'+field.value+'</span>';
                field.value='';
                setTimeout(()=>contacts.insertBefore(contacts.lastElementChild,contacts.children[1]),300);
            };
        """.trimIndent())
        val bridge = DeliveryBridge.attach(web) { true }
        bridge.prepare(Destination("akun_uji", "Profil uji"), "uji") {}
        assertPainted(viewport)
        val proof = coroutineScope {
            val sent = async { bridge.submit(Destination("akun_uji", "Profil uji"), "uji") }
            delay(700)
            assertPainted(viewport)
            sent.await()
        }
        assertEquals(OUTGOING_NOTE, proof)
        assertPainted(viewport)
        assertEquals("true", web.js("scrollY===0 && document.querySelector('aside').scrollTop===0"))
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun fixture(test: suspend (MessageViewport) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            val ready = CompletableDeferred<Unit>()
            lateinit var viewport: MessageViewport
            activity.onActivity { host ->
                val web = MessageWebView(host)
                web.settings.apply {
                    blockNetworkLoads = true
                    javaScriptEnabled = true
                    userAgentString = TikTokSite.desktopAgent(userAgentString)
                }
                web.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) { ready.complete(Unit) }
                }
                val prefs = host.getSharedPreferences("test-square", 0)
                prefs.edit().clear().apply()
                viewport = MessageViewport(web, true, TikTokSite.MESSAGES, prefs)
                host.setContentView(LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    installBrowserInsets(this) { viewport }
                    setBackgroundColor(0xff101014.toInt())
                    addView(viewport, LinearLayout.LayoutParams(-1, 0, 1f))
                    addView(ComposeView(host).apply {
                        setContent { MaterialTheme(colorScheme = colors) { ViewportControls(viewport) } }
                    }, -1, -2)
                })
                web.loadDataWithBaseURL(TikTokSite.MESSAGES, inbox, "text/html", "utf-8", TikTokSite.MESSAGES)
            }
            try {
                runBlocking {
                    withTimeout(25000) {
                        ready.await()
                        withContext(Dispatchers.Main) { test(viewport) }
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

    private suspend fun tap(viewport: MessageViewport, selector: String) {
        val point = org.json.JSONArray(viewport.web.js("""
            (() => {
                const r = document.querySelector('$selector').getBoundingClientRect();
                return [(r.left+r.width/2)/innerWidth,(r.top+r.height/2)/innerHeight];
            })()
        """.trimIndent()))
        val side = viewport.pose.side(viewport.width, viewport.height)
        val x = viewport.web.translationX + side * point.getDouble(0).toFloat()
        val y = viewport.web.translationY + side * point.getDouble(1).toFloat()
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            e.source = InputDevice.SOURCE_TOUCHSCREEN
            viewport.dispatchTouchEvent(e)
            e.recycle()
            delay(65)
        }
        delay(350)
    }

    @Test fun lockBlocksPhysicalTapsAndRecoversWithoutReload() = fixture { viewport ->
        val web = viewport.web
        viewport.applyLayout()
        delay(400)
        web.js("document.querySelector('aside').scrollTop=300; window.marker=42")
        viewport.toggleLock()
        delay(300)
        tap(viewport, "textarea")
        tap(viewport, "button")
        assertEquals("0", web.js("presses"))
        assertFalse(viewport.keyboardVisible)
        assertEquals("false", web.js("document.activeElement===document.querySelector('textarea')"))
        viewport.toggleOuter()
        delay(200)
        tap(viewport, "button")
        assertEquals("0", web.js("presses"))
        viewport.toggleLock()
        delay(250)
        tap(viewport, "button")
        assertEquals("1", web.js("presses"))
        viewport.toggleOuter()
        delay(150)
        val height = viewport.height
        tap(viewport, "textarea")
        assertEquals("true", web.js("document.activeElement===document.querySelector('textarea')"))
        if (InstrumentationRegistry.getArguments().getString("imeFixture") == "true") {
            withTimeout(4500) { while (!viewport.keyboardVisible) delay(50) }
            assertTrue(viewport.height < height)
            web.context.getSystemService(InputMethodManager::class.java)
                .hideSoftInputFromWindow(web.windowToken, 0)
            withTimeout(4500) { while (viewport.keyboardVisible) delay(50) }
            delay(600)
            assertEquals(height, viewport.height)
            assertEquals("false", web.js("document.activeElement===document.querySelector('textarea')"))
        }
        viewport.restoreDisplay()
        delay(500)
        assertEquals("true", web.js("marker===42 && scrollY===0 && innerWidth===1280 && innerHeight===1280"))
        assertEquals("true", web.js("document.querySelector('aside').scrollTop===300 && document.querySelector('textarea').value==='private_draft'"))
    }

    private suspend fun checkLayout(viewport: MessageViewport) {
        val web = viewport.web
        val page = ScanPage.attach(web) { true }
        viewport.applyLayout()
        delay(400)
        val metrics = page.read("diagnose")
        val width = metrics.getInt("layout")
        assertEquals(metrics.toString(), 1280, width)
        assertEquals(1280, web.measuredWidth)
        assertEquals(1280, web.measuredHeight)
        assertEquals(1280, metrics.getInt("layoutHeight"))
        assertEquals(1280, metrics.getInt("visibleHeight"))
        assertTrue(metrics.getBoolean("outerLocked"))
        assertTrue(metrics.getBoolean("sidebarScroll"))
        assertTrue(metrics.getBoolean("editable"))
        assertTrue(metrics.getBoolean("sendEnabled"))
        assertFalse(metrics.toString().contains("private_draft"))
        web.js("document.querySelector('button').disabled=true")
        assertFalse(page.read("diagnose").getBoolean("sendEnabled"))
        assertEquals("0", web.js("presses"))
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
        val side = viewport.pose.side(viewport.width, viewport.height)
        val x = web.translationX + side * (width - 90) / width
        val y = web.translationY + side * 135f / width
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            viewport.dispatchTouchEvent(event)
            event.recycle()
            delay(50)
        }
        withTimeout(3000) { while (web.js("!!window.tapped") != "true") delay(50) }

        val midX = viewport.width / 2f
        val midY = viewport.height / 2f
        twoFingers(viewport, .1f, .25f)
        assertEquals(2.5f, viewport.pose.zoom, .01f)
        assertEquals(1280, page.read("diagnose").getInt("width"))
        assertEquals(1280, page.read("diagnose").getInt("layoutHeight"))
        val left = web.translationX
        val top = web.translationY
        twoFingers(viewport, .1f, .1f, -45f, -55f)
        assertTrue(web.translationX < left)
        assertTrue(web.translationY < top)
        viewport.toggleLock()
        val locked = viewport.pose
        viewport.resetZoom()
        viewport.zoomBy(.5f)
        twoFingers(viewport, .2f, .1f, 35f, 40f)
        assertEquals(locked, viewport.pose)
        assertEquals("1", web.js("presses"))
        viewport.toggleLock()
        twoFingers(viewport, .25f, .1f)
        assertEquals(1f, viewport.pose.zoom, .01f)
        viewport.fill()
        assertTrue(viewport.pose.zoom > 1f)
        viewport.resetZoom()
        assertEquals(midX, web.translationX + side / 2, .5f)
        assertEquals(midY, web.translationY + side / 2, .5f)

        // One finger still scrolls the native list even with zoom locked.
        viewport.toggleLock()
        val start = SystemClock.uptimeMillis()
        for (i in 0..10) {
            val action = when (i) {
                0 -> MotionEvent.ACTION_DOWN
                10 -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action,
                web.translationX + side * .18f, web.translationY + side * (.8f - .045f * i), 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            viewport.dispatchTouchEvent(event)
            event.recycle()
            delay(32)
        }
        delay(500)
        assertEquals("true", web.js("document.querySelector('aside').scrollTop>0 && scrollY===0"))
        assertEquals(ViewPose(), viewport.pose)
        viewport.toggleOuter()
        delay(150)
        assertFalse(page.read("diagnose").getBoolean("outerLocked"))
        assertEquals("true", web.js("document.querySelector('aside').scrollTop>0"))
        viewport.toggleOuter()
        viewport.toggleLock()
        assertEquals("true", web.js("document.querySelector('textarea').value==='private_draft'"))
        assertEquals("1", web.js("presses"))

        viewport.showRoute(TikTokSite.LOGIN)
        delay(250)
        assertEquals(viewport.width, web.width)
        assertEquals(1f, web.scaleX)
        viewport.showRoute(TikTokSite.MESSAGES)
        delay(350)
        assertEquals(width, page.read("diagnose").getInt("layout"))
    }

    private fun twoFingers(view: MessageViewport, first: Float, last: Float, dx: Float = 0f, dy: Float = 0f) {
        val down = SystemClock.uptimeMillis()
        val properties = Array(2) { index ->
            MotionEvent.PointerProperties().apply { id = index; toolType = MotionEvent.TOOL_TYPE_FINGER }
        }
        fun send(action: Int, count: Int, gap: Float, xShift: Float = 0f, yShift: Float = 0f) {
            val coords = Array(2) { index ->
                MotionEvent.PointerCoords().apply {
                    x = view.width * .5f + xShift + minOf(view.width, view.height) * gap * (if (index == 0) -1 else 1)
                    y = view.height * .5f + yShift
                    pressure = 1f
                    size = 1f
                }
            }
            val ev = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, count, properties,
                coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            view.dispatchTouchEvent(ev)
            ev.recycle()
        }
        send(MotionEvent.ACTION_DOWN, 1, first)
        send(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, first)
        send(MotionEvent.ACTION_MOVE, 2, last, dx, dy)
        send(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, last, dx, dy)
        send(MotionEvent.ACTION_UP, 1, last, dx, dy)
    }
}

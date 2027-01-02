package com.zakz.streak

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.*
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal fun installBrowserInsets(root: View, viewport: () -> MessageViewport?) {
    ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
        val handled = WindowInsetsCompat.Type.systemBars() or
            WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()
        val pad = insets.getInsets(handled)
        v.setPadding(pad.left, pad.top, pad.right, pad.bottom)
        viewport()?.keyboardChanged(insets.isVisible(WindowInsetsCompat.Type.ime()))
        // The parent has made space already. Avoid a second resize of the
        // Chromium visual viewport, including the transition back to zero.
        WindowInsetsCompat.Builder(insets).setInsets(handled, Insets.NONE).build()
    }
}

class TikTokBrowser : ComponentActivity() {
    private lateinit var root: FrameLayout
    private lateinit var page: TikTokPage
    private val desktop by lazy { intent.getBooleanExtra("desktop", true) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(this)
        installBrowserInsets(root) { if (::page.isInitialized) page.viewport else null }
        setContentView(root)
        onBackPressedDispatcher.addCallback(this) {
            val web = page.view
            if (web != null && web.canGoBack()) web.goBack() else finish()
        }
        open(savedInstanceState?.getString("route") ?:
            if (intent.getBooleanExtra("messages", false)) TikTokSite.MESSAGES else TikTokSite.EMAIL)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("route", page.startUrl)
        super.onSaveInstanceState(outState)
    }

    private fun open(url: String) {
        if (::page.isInitialized) disposePage()
        val next = TikTokPage(url)
        page = next
        val browser = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(browser, MATCH_PARENT, MATCH_PARENT)
        browser.addView(ComposeView(this).apply {
            setContent {
                MaterialTheme(colorScheme = colors) {
                    Surface(color = colors.background) {
                        Toolbar(next, desktop, intent.getBooleanExtra("delivery", false), ::open, ::finish) {
                            showDelivery(next, browser)
                        }
                    }
                }
            }
        }, MATCH_PARENT, WRAP_CONTENT)
        if (next.error == null) {
            val viewport = next.open(this, desktop)
            browser.addView(viewport, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            if (desktop) browser.addView(ComposeView(this).apply {
                setContent {
                    if (viewport.fitted && next.error == null) {
                        MaterialTheme(colorScheme = colors) { ViewportControls(viewport) }
                    }
                }
            }, MATCH_PARENT, WRAP_CONTENT)
            viewport.web.loadUrl(url)
        }
    }

    // Keep the WebView attached at its original size under the in-app panel.
    private fun showDelivery(current: TikTokPage, browser: LinearLayout) {
        val web = current.view ?: return
        if (page !== current || root.childCount != 1) return
        val generation = current.navigation
        val panel = ComposeView(this)
        browser.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        panel.setContent {
            MaterialTheme(colorScheme = colors) {
                DeliveryScreen(web = web, current = {
                    page === current && current.navigation == generation && current.error == null &&
                        !ProbeService.report.active
                }, close = {
                    root.removeView(panel)
                    browser.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                })
            }
        }
        root.addView(panel, MATCH_PARENT, MATCH_PARENT)
    }

    private fun disposePage() {
        page.view?.let {
            DailySchedule.detached(it, "Halaman ditutup")
            QueueService.interrupt(it, "Halaman ditutup")
            ProbeService.detach(it)
        }
        root.removeAllViews()
        page.viewport?.removeAllViews()
        page.view?.destroy()
    }

    override fun onPause() {
        page.view?.takeUnless(QueueService::owns)?.onPause()
        if (page.view != null) lifecycleScope.launch(Dispatchers.IO) {
            CookieManager.getInstance().flush()
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        DailySchedule.restore(this)
        page.view?.onResume()
    }

    override fun onDestroy() {
        disposePage()
        super.onDestroy()
    }
}

@Composable
private fun Toolbar(
    page: TikTokPage,
    desktop: Boolean,
    delivery: Boolean,
    open: (String) -> Unit,
    onClose: () -> Unit,
    onDelivery: () -> Unit,
) {
    val web = page.view.takeIf { page.error == null }
    var scanning by remember { mutableStateOf(false) }
    var diagnosing by remember { mutableStateOf(false) }
    if ((scanning || diagnosing) && web != null) {
        val generation = remember { page.navigation }
        val current = { page.navigation == generation && page.error == null }
        if (diagnosing) DomDialog(web, current) { diagnosing = false }
        else ScanDialog(web, current) { scanning = false }
    }
    var showRoutes by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Kembali ke Zakz Streak") }
            IconButton(onClick = { web?.loadUrl(TikTokSite.MESSAGES) },
                enabled = web != null && !(page.viewport?.fitted == true && page.viewport?.locked == true)) {
                Icon(Icons.AutoMirrored.Filled.Send, "Buka pesan")
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(page.host, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall)
                Text(when {
                    page.viewport?.fitted == true -> "Desktop · 1280 × 1280"
                    desktop -> "Desktop"
                    else -> "Ponsel"
                }, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!QueueService.active) ProbeButton(web)
            Box {
                IconButton(onClick = { showRoutes = true }) {
                    Icon(Icons.Default.MoreVert, "Menu halaman")
                }
                DropdownMenu(expanded = showRoutes, onDismissRequest = { showRoutes = false }) {
                    DropdownMenuItem(
                        text = { Text("Pindai teman") },
                        enabled = web != null && !ProbeService.report.active && !QueueService.active,
                        onClick = { showRoutes = false; scanning = true },
                    )
                    DropdownMenuItem(
                        text = { Text("Diagnostik DOM") },
                        enabled = web != null && !ProbeService.report.active && !QueueService.active,
                        onClick = { showRoutes = false; diagnosing = true },
                    )
                    if (page.viewport?.fitted == true && web != null) {
                        DropdownMenuItem(text = { Text("Antrean pesan") }, enabled = !ProbeService.report.active,
                            onClick = { showRoutes = false; onDelivery() })
                        DropdownMenuItem(text = { Text("Pulihkan tampilan") }, onClick = {
                            showRoutes = false
                            page.viewport?.restoreDisplay()
                        })
                        DropdownMenuItem(text = { Text("Kunci gulir halaman luar") },
                            trailingIcon = { Checkbox(checked = page.viewport?.outerLocked == true, onCheckedChange = null) },
                            onClick = {
                                showRoutes = false
                                page.viewport?.toggleOuter()
                            })
                        DropdownMenuItem(text = { Text("Pas ke layar") }, enabled = page.viewport?.locked != true, onClick = {
                            showRoutes = false
                            page.viewport?.resetZoom()
                        })
                    }
                    DropdownMenuItem(text = { Text("Muat ulang") }, onClick = {
                        showRoutes = false
                        if (web != null) web.reload() else open(page.startUrl)
                    })
                    for ((label, url) in listOf(
                        "Email atau username" to TikTokSite.EMAIL,
                        "Beranda TikTok" to TikTokSite.HOME,
                        "Semua cara masuk" to TikTokSite.LOGIN,
                    )) {
                        DropdownMenuItem(text = { Text(label) }, onClick = {
                            showRoutes = false
                            open(url)
                        })
                    }
                }
            }
        }
        if ((delivery || QueueService.active) && web != null && page.viewport?.fitted == true) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(when {
                    QueueService.paused -> "Antrean dijeda"
                    QueueService.active -> QueueService.status
                    else -> "Antrean pesan"
                }, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2)
                TextButton(onClick = onDelivery, enabled = !ProbeService.report.active) { Text(if (QueueService.active) "Kontrol" else "Lanjut") }
            }
        }
        val error = page.error
        if (error == null) {
            if (page.showHelp) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text("Formulir belum terlihat? Pilih cara masuk lain.",
                            style = MaterialTheme.typography.bodyMedium)
                        Row {
                            val useHome = page.startUrl == TikTokSite.EMAIL
                            TextButton(onClick = {
                                open(if (useHome) TikTokSite.HOME else TikTokSite.EMAIL)
                            }) {
                                Text(if (useHome) "Buka beranda" else "Email atau username")
                            }
                            TextButton(onClick = { page.showHelp = false }) { Text("Tutup") }
                        }
                    }
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(error, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(onClick = { open(page.startUrl) }) { Text("Coba lagi") }
                TextButton(onClick = onClose) { Text("Kembali ke awal") }
            }
        }
    }
}

private class TikTokPage(val startUrl: String) : WebViewClient() {
    var navigation = 0
        private set
    var showHelp by mutableStateOf(false)

    // Only check presence and geometry. Never read form values or message text.
    fun checkLogin(web: WebView, generation: Int) {
        if (generation != navigation || web !== view || !TikTokSite.isLoginPage(web.url.orEmpty())) return
        web.evaluateJavascript(
            """
            (() => Array.from(document.querySelectorAll(
                'input, button, [role=button], canvas, [data-e2e*=login]'
            )).some(el => {
                const r = el.getBoundingClientRect();
                return r.width >= 80 && r.height >= 20 && r.bottom > 72 &&
                    getComputedStyle(el).visibility !== 'hidden';
            }))()
            """.trimIndent()
        ) { visible ->
            if (web === view && generation == navigation && TikTokSite.isLoginPage(web.url.orEmpty())) {
                showHelp = visible != "true"
            }
        }
    }

    var viewport by mutableStateOf<MessageViewport?>(null)
        private set
    val view: WebView? get() = viewport?.web
    var host by mutableStateOf("www.tiktok.com")
        private set
    var error by mutableStateOf(
        if (WebView.getCurrentWebViewPackage() == null)
            "Aktifkan atau perbarui Android System WebView untuk membuka TikTok." else null
    )
        private set

    @SuppressLint("SetJavaScriptEnabled")
    fun open(context: Context, desktop: Boolean): MessageViewport {
        require(startUrl in setOf(TikTokSite.MESSAGES, TikTokSite.LOGIN, TikTokSite.HOME, TikTokSite.EMAIL))
        WebView.setWebContentsDebuggingEnabled(false)
        val browser = MessageWebView(context)
        browser.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            if (desktop) userAgentString = TikTokSite.desktopAgent(userAgentString)
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(browser, false)
        }
        browser.webViewClient = this
        browser.webChromeClient = WebChromeClient()
        return MessageViewport(browser, desktop, startUrl).also { viewport = it }
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (!request.isForMainFrame || TikTokSite.trustedHost(request.url.toString()) != null) return false
        Toast.makeText(view.context, "Tautan di luar TikTok diblokir. Pilih cara masuk lain.",
            Toast.LENGTH_LONG).show()
        return true
    }

    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
        DailySchedule.detached(view, "Halaman dimuat ulang")
        QueueService.interrupt(view, "Halaman dimuat ulang")
        ProbeService.detach(view)
        val current = ++navigation
        if (TikTokSite.isLoginPage(url)) view.postDelayed({ checkLogin(view, current) }, 12000)
        showHelp = false
        // Some navigations, including form submissions, skip shouldOverrideUrlLoading.
        val trusted = TikTokSite.trustedHost(url)
        if (trusted == null) {
            view.stopLoading()
            fail("Halaman di luar TikTok diblokir. Gunakan metode masuk lain.")
        } else {
            host = trusted
            viewport?.showRoute(url)
        }
    }

    override fun onPageFinished(view: WebView, url: String) {
        if (view === this.view && error == null) viewport?.applyLayout()
    }

    // TikTok can switch from login to Messages without replacing the document.
    override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
        if (view !== this.view) return
        if (isReload || !TikTokSite.isMessagesPage(url)) {
            DailySchedule.detached(view, "Halaman Pesan berubah")
            QueueService.interrupt(view, "Halaman Pesan berubah")
        }
        if (TikTokSite.trustedHost(url) != null) {
            viewport?.showRoute(url)
            viewport?.applyLayout()
        }
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, cause: WebResourceError) {
        if (request.isForMainFrame) {
            val message = when (cause.errorCode) {
                ERROR_HOST_LOOKUP -> "Alamat TikTok tidak ditemukan. Periksa jaringan dan coba lagi."
                ERROR_TIMEOUT -> "TikTok terlalu lama merespons. Coba lagi nanti."
                ERROR_FAILED_SSL_HANDSHAKE -> "Koneksi aman ke TikTok gagal. Periksa tanggal dan waktu perangkat."
                else -> "TikTok tidak dapat dimuat. Periksa koneksi internet dan coba lagi."
            }
            fail(message)
        }
    }

    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
        if (response.statusCode == 429 && TikTokSite.trustedHost(request.url.toString()) != null) {
            val note = "TikTok membatasi permintaan (429). Tunggu sebelum mencoba lagi."
            DailySchedule.detached(view, note)
            QueueService.interrupt(view, note)
        }
        if (request.isForMainFrame) fail("TikTok mengembalikan kode HTTP " + response.statusCode +
            ". Coba lagi nanti atau ganti mode tampilan.")
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        fail("WebView berhenti. Muat kembali halaman TikTok.")
        if (this.view === view) {
            viewport?.removeView(view)
            viewport = null
            view.destroy()
        }
        return true
    }

    private fun fail(message: String) {
        view?.let { DailySchedule.detached(it, message); QueueService.interrupt(it, message) }
        view?.let(ProbeService::detach)
        view?.visibility = android.view.View.GONE
        error = message
    }
}

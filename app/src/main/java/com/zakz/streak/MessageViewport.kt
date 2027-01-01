package com.zakz.streak

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.ceil
import kotlin.math.roundToInt

internal const val DESKTOP_WIDTH = 1280

internal data class WebSize(val width: Int, val height: Int, val scale: Float)

internal fun webSize(width: Int, height: Int, density: Float, fit: Boolean): WebSize {
    val target = ceil(DESKTOP_WIDTH * density).toInt()
    if (!fit || width <= 0 || height <= 0 || width >= target) return WebSize(width, height, 1f)
    val scale = width.toFloat() / target
    return WebSize(target, (height / scale).roundToInt(), scale)
}

// Give responsive layouts a desktop-sized WebView before the page renders.
// Scale the child about its top-left corner so Android maps touches back into
// the same coordinates. The toolbar, keyboard insets and dialogs stay native.
@SuppressLint("ViewConstructor") // Created only in code with an already configured WebView.
internal class MessageViewport(
    val web: WebView,
    private val desktop: Boolean,
    startUrl: String,
) : ViewGroup(web.context) {
    var fitted by mutableStateOf(false)
        private set

    init {
        web.pivotX = 0f
        web.pivotY = 0f
        addView(web, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        web.settings.apply {
            useWideViewPort = true
            loadWithOverviewMode = desktop
            displayZoomControls = false
        }
        showRoute(startUrl)
    }

    fun showRoute(url: String) {
        val fit = desktop && TikTokSite.isMessagesPage(url)
        if (fitted == fit) return
        fitted = fit
        web.settings.apply {
            useWideViewPort = !fit
            loadWithOverviewMode = desktop && !fit
            builtInZoomControls = fit
        }
        requestLayout()
    }

    private val layoutScript by lazy {
        context.assets.open("viewport.js").bufferedReader().use { it.readText() }
    }

    fun applyLayout() {
        if (desktop) web.evaluateJavascript("$layoutScript\n($fitted)", null)
    }

    fun resetZoom() {
        if (!fitted) return
        // WebView clamps to the page minimum. Its zoom factor must exceed 0.01.
        web.zoomBy(0.05f)
        web.scrollTo(0, 0)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val size = webSize(w, h, resources.displayMetrics.density, fitted)
        web.scaleX = size.scale
        web.scaleY = size.scale
        web.measure(MeasureSpec.makeMeasureSpec(size.width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(size.height, MeasureSpec.EXACTLY))
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        web.layout(0, 0, web.measuredWidth, web.measuredHeight)
    }
}

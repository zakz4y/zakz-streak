package com.zakz.streak

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.hypot

internal const val DESKTOP_WIDTH = 1280
internal const val MAX_ZOOM = 4f

// The lock belongs only to desktop Messages, never to login or native forms.
@SuppressLint("ViewConstructor")
internal class MessageWebView(context: Context) : WebView(context) {
    var manualInputLocked = false
    override fun onCheckIsTextEditor() = !manualInputLocked && super.onCheckIsTextEditor()
    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? =
        if (manualInputLocked) null else super.onCreateInputConnection(outAttrs)
}

internal data class WebSize(val width: Int, val height: Int, val scale: Float)

internal fun webSize(width: Int, height: Int, fit: Boolean): WebSize {
    if (!fit || width <= 0 || height <= 0) return WebSize(width, height, 1f)
    // In Messages the page scale maps one CSS pixel to one physical pixel.
    // Avoid a density-multiplied surface extending far below the window.
    val side = DESKTOP_WIDTH
    return WebSize(side, side, minOf(width, height).toFloat() / side)
}

// The centre of the visible portion is stored as fractions of the square.
// Recompute bounds in physical pixels on rotation, split screen and IME resize.
internal data class ViewPose(val zoom: Float = 1f, val cx: Float = .5f, val cy: Float = .5f) {
    fun side(w: Int, h: Int) = minOf(w, h) * zoom
    fun offset(span: Int, side: Float, center: Float) = if (side <= span) (span - side) / 2
        else (span / 2f - center * side).coerceIn(span - side, 0f)

    fun transform(w: Int, h: Int, factor: Float, fromX: Float, fromY: Float, toX: Float, toY: Float): ViewPose {
        if (w <= 0 || h <= 0 || !factor.isFinite() || factor <= 0) return this
        val amount = (zoom * factor).coerceIn(1f, MAX_ZOOM)
        val old = side(w, h)
        val next = minOf(w, h) * amount
        fun center(span: Int, focus: Float, from: Float, to: Float): Float {
            if (next <= span) return .5f
            val point = (from - offset(span, old, focus)) / old
            val edge = span / (2f * next)
            return (point + (span / 2f - to) / next).coerceIn(edge, 1f - edge)
        }
        return ViewPose(amount, center(w, cx, fromX, toX), center(h, cy, fromY, toY))
    }
}

@SuppressLint("ViewConstructor")
internal class MessageViewport(
    val web: WebView,
    private val desktop: Boolean,
    startUrl: String,
    private val prefs: SharedPreferences = web.context.getSharedPreferences("desktop_view", Context.MODE_PRIVATE),
) : ViewGroup(web.context) {
    var fitted by mutableStateOf(false)
        private set
    var locked by mutableStateOf(prefs.getBoolean("locked", false))
        private set
    var outerLocked by mutableStateOf(prefs.getBoolean("outer", true))
        private set
    var pose by mutableStateOf(if (locked) ViewPose(
        prefs.getFloat("zoom", 1f).coerceIn(1f, MAX_ZOOM),
        prefs.getFloat("cx", .5f), prefs.getFloat("cy", .5f)
    ) else ViewPose())
        private set
    private var multi = false
    private var previous: Fingers? = null
    var keyboardVisible = false
        private set
    private val recover = Runnable {
        if (isAttachedToWindow && fitted && web.parent === this && !keyboardVisible) {
            web.scrollTo(0, 0)
            applyLayout(restore = true)
            render()
        }
    }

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
        removeCallbacks(recover)
        keyboardVisible = false
        (web as? MessageWebView)?.manualInputLocked = fit && locked
        web.setInitialScale(if (fit) 100 else 0)
        web.settings.apply {
            useWideViewPort = true
            loadWithOverviewMode = desktop
            // Never change Chromium's visual viewport when zooming the square.
            builtInZoomControls = false
            setSupportZoom(!fit)
        }
        requestLayout()
    }

    private val layoutScript by lazy {
        context.assets.open("viewport.js").bufferedReader().use { it.readText() }
    }

    fun applyLayout(restore: Boolean = false) {
        if (desktop) web.evaluateJavascript(
            "$layoutScript\n(${fitted && outerLocked}, ${fitted && locked}, ${fitted && restore}, ${if (fitted) DESKTOP_WIDTH else 0})", null
        )
    }

    fun keyboardChanged(visible: Boolean) {
        if (!fitted || visible == keyboardVisible) return
        keyboardVisible = visible
        removeCallbacks(recover)
        // Wait for Android to finish relaying out the window after IME dismissal.
        if (!visible) postOnAnimationDelayed(recover, 120)
    }

    fun restoreDisplay() {
        if (!fitted) return
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(web.windowToken, 0)
        web.scrollTo(0, 0)
        applyLayout(restore = true)
        requestLayout()
        removeCallbacks(recover)
        postOnAnimationDelayed(recover, 120)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(recover)
        super.onDetachedFromWindow()
    }

    fun toggleOuter() {
        if (!fitted) return
        outerLocked = !outerLocked
        prefs.edit().putBoolean("outer", outerLocked).apply()
        applyLayout()
    }

    fun toggleLock() {
        if (!fitted) return
        locked = !locked
        (web as? MessageWebView)?.manualInputLocked = locked
        previous = null
        prefs.edit().putBoolean("locked", locked).putFloat("zoom", pose.zoom)
            .putFloat("cx", pose.cx).putFloat("cy", pose.cy).apply()
        if (locked) restoreDisplay() else applyLayout()
    }

    private fun move(value: ViewPose) {
        if (fitted && !locked) {
            pose = value
            render()
        }
    }

    fun resetZoom() = move(ViewPose())

    fun fill() {
        val side = minOf(width, height)
        if (side > 0) move(ViewPose((maxOf(width, height).toFloat() / side).coerceAtMost(MAX_ZOOM)))
    }

    fun zoomBy(factor: Float) = move(pose.transform(width, height, factor,
        width / 2f, height / 2f, width / 2f, height / 2f))

    // On the second pointer, cancel the original tap/scroll exactly once.
    // Consume the entire remaining stream to avoid accidental clicks on lift.
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            multi = false
            previous = null
        }
        if (!multi && !fitted) return super.dispatchTouchEvent(event)
        if (!multi && action == MotionEvent.ACTION_POINTER_DOWN) {
            multi = true
            val cancel = MotionEvent.obtain(event)
            cancel.action = MotionEvent.ACTION_CANCEL
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        if (!multi) {
            // The first finger may land in the margin next to the square.
            return super.dispatchTouchEvent(event) || action == MotionEvent.ACTION_DOWN
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            multi = false
            previous = null
            parent?.requestDisallowInterceptTouchEvent(false)
        } else if (event.pointerCount == 2 && !locked && fitted &&
            (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_MOVE)) {
            val now = Fingers(event)
            val old = previous
            if (old != null && old.span >= 1f && now.span >= 1f) {
                move(pose.transform(width, height, now.span / old.span, old.x, old.y, now.x, now.y))
            }
            previous = now
        } else previous = null
        return true
    }

    private class Fingers(event: MotionEvent) {
        val x = (event.x + event.getX(1)) / 2
        val y = (event.y + event.getY(1)) / 2
        val span = hypot(event.getX(1) - event.x, event.getY(1) - event.y)
    }

    private fun render() {
        if (!fitted || web.measuredWidth == 0 || width == 0 || height == 0) {
            web.scaleX = 1f
            web.scaleY = 1f
            web.translationX = 0f
            web.translationY = 0f
            return
        }
        val side = pose.side(width, height)
        web.scaleX = side / web.measuredWidth
        web.scaleY = web.scaleX
        web.translationX = pose.offset(width, side, pose.cx)
        web.translationY = pose.offset(height, side, pose.cy)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val size = webSize(w, h, fitted)
        web.measure(MeasureSpec.makeMeasureSpec(size.width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(size.height, MeasureSpec.EXACTLY))
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        web.layout(0, 0, web.measuredWidth, web.measuredHeight)
        render()
    }
}

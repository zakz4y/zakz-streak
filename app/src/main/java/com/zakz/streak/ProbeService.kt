package com.zakz.streak

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.*
import android.view.View
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.lang.ref.WeakReference

/** A user-started, bounded test of the existing WebView. All callbacks run on the main thread. */
class ProbeService : Service() {
    companion object {
        private const val CHANNEL = "webview_test"
        private const val ID = 20
        private const val START = "start"
        internal const val PAUSE = "pause"
        internal const val RESUME = "resume"
        internal const val STOP = "stop"
        private var target = WeakReference<WebView>(null)
        internal var report by mutableStateOf(ProbeReport())
            private set

        internal fun begin(web: WebView) {
            if (report.active || !web.isAttachedToWindow) return
            if (TikTokSite.trustedHost(web.url.orEmpty()) == null) {
                report = ProbeReport(status = "Tunggu halaman TikTok selesai dimuat.")
                return
            }
            target = WeakReference(web)
            report = ProbeReport(active = true, started = SystemClock.elapsedRealtime(), status = "Memulai")
            val ctx = web.context
            try {
                ctx.startForegroundService(Intent(ctx, ProbeService::class.java).setAction(START))
            } catch (_: IllegalStateException) {
                target.clear()
                report = ProbeReport(status = "Buka aplikasi dan mulai ulang uji.")
            }
        }

        internal fun command(context: Context, action: String) {
            if (report.active) context.startService(Intent(context, ProbeService::class.java).setAction(action))
        }

        internal fun detach(web: WebView) {
            if (target.get() !== web) return
            target.clear()
            report = report.copy(active = false, paused = false, status = "Halaman ditutup atau dimuat ulang")
            web.context.stopService(Intent(web.context, ProbeService::class.java))
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val manager by lazy { getSystemService(NotificationManager::class.java) }
    private var lastUpdate = -1L
    private var runId = 0L
    private val tick = Runnable { sample() }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!report.active) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        when (intent?.action) {
            START -> {
                runId = report.started
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Uji WebView", NotificationManager.IMPORTANCE_LOW)
                )
                report = report.copy(status = "Berjalan", batteryStart = battery())
                startForeground(ID, notification())
                sample()
            }
            STOP -> end("Dihentikan")
            PAUSE, RESUME -> {
                // Settle any skipped slots under the old state before resuming.
                if (report.paused) report = report.tick(SystemClock.elapsedRealtime(), Condition.VISIBLE)
                if (!report.active) end("Selesai") else {
                    val pause = intent.action == PAUSE
                    report = report.copy(paused = pause, status = if (pause) "Dijeda" else "Berjalan")
                    manager.notify(ID, notification())
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun battery() = getSystemService(BatteryManager::class.java)
        .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }

    private fun condition(web: WebView) = when {
        !getSystemService(PowerManager::class.java).isInteractive -> Condition.SCREEN_OFF
        getSystemService(KeyguardManager::class.java).isKeyguardLocked -> Condition.LOCKED
        web.windowVisibility != View.VISIBLE -> Condition.BACKGROUND
        else -> Condition.VISIBLE
    }

    private fun sample() {
        if (!report.active || report.started != runId) return
        val web = target.get()
        if (web == null || !web.isAttachedToWindow || TikTokSite.trustedHost(web.url.orEmpty()) == null) {
            end("WebView tidak tersedia")
            return
        }
        val before = report
        val mode = condition(web)
        val current = before.tick(SystemClock.elapsedRealtime(), mode)
        report = current
        if (!current.active) {
            end(current.status)
            return
        }
        if (current.sent > before.sent) {
            // A pure expression with no access to page data, form fields or chat content.
            web.evaluateJavascript("6 * 7") { value ->
                if (value == "42" && report.started == current.started && target.get() === web) {
                    report = report.reply(current.slots, mode, SystemClock.elapsedRealtime())
                }
            }
        }
        val update = current.elapsed / 5_000
        if (update != lastUpdate) {
            if (lastUpdate >= 0) manager.notify(ID, notification())
            lastUpdate = update
        }
        handler.postDelayed(tick, 1000 - current.elapsed % 1000)
    }

    private fun notification(): Notification {
        fun action(label: String, command: String): Notification.Action {
            val intent = Intent(this, ProbeService::class.java).setAction(command)
            val pending = PendingIntent.getService(this, ID, intent, PendingIntent.FLAG_IMMUTABLE)
            return Notification.Action.Builder(null, label, pending).build()
        }
        val open = Intent(this, TikTokBrowser::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val builder = Notification.Builder(this, CHANNEL)
            .setContentTitle("Uji WebView · " + report.status)
            .setContentText("${report.remaining} dtk tersisa · ${report.ok} respons JavaScript")
            .setSmallIcon(R.drawable.ic_probe)
            .setContentIntent(PendingIntent.getActivity(this, ID, open, PendingIntent.FLAG_IMMUTABLE))
            .setProgress(90, (report.elapsed / 1000).toInt(), false)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .addAction(if (report.paused) action("Lanjut", RESUME) else action("Jeda", PAUSE))
            .addAction(action("Stop", STOP))
        if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        return builder.build()
    }

    private fun end(status: String) {
        handler.removeCallbacks(tick)
        report = report.copy(active = false, paused = false, status = status, batteryEnd = battery())
        target.clear()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTimeout(startId: Int) = end("Batas waktu Android")
    override fun onTimeout(startId: Int, fgsType: Int) = end("Batas waktu Android")

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        if (report.active && report.started == runId) {
            target.clear()
            report = report.copy(active = false, paused = false, status = "Layanan terhenti")
        }
        super.onDestroy()
    }
}

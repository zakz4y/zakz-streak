package com.zakz.streak

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.webkit.WebView
import androidx.compose.runtime.*
import java.lang.ref.WeakReference
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

/** A single, explicitly confirmed run using the activity's existing signed-in page. */
class QueueService : Service() {
    companion object {
        private const val CHANNEL = "streak_queue"
        private const val ID = 26
        private const val START = "start"
        internal const val PAUSE = "pause"
        internal const val RESUME = "resume"
        internal const val STOP = "stop"
        private var target = WeakReference<WebView>(null)
        private var instance: QueueService? = null
        private var expected: Delivery? = null
        private var session = 0L
        internal var active by mutableStateOf(false)
            private set
        internal var paused by mutableStateOf(false)
            private set
        internal var status by mutableStateOf("")
            private set

        internal fun owns(web: WebView) = active && target.get() === web

        internal fun begin(web: WebView, plan: Delivery) {
            if (active || ProbeService.report.active || plan.next == null) return
            if (!web.isAttachedToWindow || web.windowVisibility != View.VISIBLE ||
                !TikTokSite.isMessagesPage(web.url.orEmpty())) {
                status = "Buka halaman Pesan terlebih dahulu."
                return
            }
            val ctx = web.context
            val manager = ctx.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Antrean pesan", NotificationManager.IMPORTANCE_LOW))
            if (!manager.areNotificationsEnabled() || manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) {
                status = "Aktifkan notifikasi Antrean pesan di info aplikasi untuk memakai kontrol latar belakang."
                return
            }
            target = WeakReference(web)
            session = SystemClock.elapsedRealtimeNanos()
            expected = plan
            status = "Memulai antrean"
            active = true
            paused = false
            try {
                ctx.startForegroundService(Intent(ctx, QueueService::class.java).setAction(START).putExtra("run", session))
            } catch (_: RuntimeException) {
                clear("Tidak dapat memulai layanan. Buka aplikasi dan periksa izin.")
            }
        }

        internal fun command(action: String) { instance?.handle(action) }

        internal fun interrupt(web: WebView, note: String) {
            if (!owns(web)) return
            instance?.abort(PageInterrupted(note)) ?: clear("Dijeda · $note")
        }

        private fun clear(note: String) {
            active = false
            paused = false
            expected = null
            status = note
            target.clear()
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var task: Job? = null
    private var runId = 0L
    private val manager by lazy { getSystemService(NotificationManager::class.java) }
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!active || intent == null || intent.getLongExtra("run", 0L) != session) {
            if (!active) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent.action != START) {
            handle(intent.action.orEmpty())
            return START_NOT_STICKY
        }
        if (task?.isActive == true) return START_NOT_STICKY
        runId = session
        instance = this
        try {
            startForeground(ID, notification())
        } catch (_: RuntimeException) {
            finish("Layanan tidak diizinkan Android.")
            return START_NOT_STICKY
        }
        task = scope.launch {
            val final = try {
                val web = requireNotNull(target.get())
                val plan = requireNotNull(expected)
                val store = DeliveryStore(this@QueueService)
                val bridge = DeliveryBridge.attach(web) { owns(web) }
                val dao = FriendsDb.dao(this@QueueService)
                QueueRunner(store, bridge,
                    allowed = { it.matches(RecipientSelection(dao.observe().first())) },
                    gate = {
                        currentCoroutineContext().ensureActive()
                        while (paused) delay(200)
                        if (!owns(web)) throw PageInterrupted("Halaman tidak tersedia.")
                    },
                    report = {
                        status = it
                        manager.notify(ID, notification())
                    }
                ).run(plan)
            } catch (e: PageInterrupted) {
                "Dijeda · ${e.message}"
            } catch (_: CancellationException) {
                "Dihentikan · periksa status terakhir"
            } catch (e: PageUnavailable) {
                e.note
            } catch (_: Exception) {
                "Dijeda · buka kembali antrean dan periksa hasil."
            }
            finish(final)
        }
        return START_NOT_STICKY
    }

    private fun handle(action: String) {
        if (!active || session != runId) return
        when (action) {
            STOP -> abort(CancellationException("Dihentikan pengguna"))
            PAUSE, RESUME -> {
                paused = action == PAUSE
                manager.notify(ID, notification())
            }
        }
    }

    private fun abort(cause: CancellationException) {
        target.clear()
        task?.cancel(cause)
    }

    private fun notification(): Notification {
        fun button(label: String, action: String): Notification.Action {
            val intent = Intent(this, QueueService::class.java).setAction(action).putExtra("run", runId)
            val pending = PendingIntent.getService(this, runId.toInt(), intent, PendingIntent.FLAG_IMMUTABLE)
            return Notification.Action.Builder(null, label, pending).build()
        }
        val open = Intent(this, TikTokBrowser::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val builder = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_probe)
            .setContentTitle(if (paused) "TikTok Streak dijeda" else "TikTok Streak berjalan")
            .setContentText(if (paused) "Lanjutkan atau hentikan antrean" else status)
            .setContentIntent(PendingIntent.getActivity(this, ID, open, PendingIntent.FLAG_IMMUTABLE))
            .setOnlyAlertOnce(true).setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(if (paused) button("Lanjut", RESUME) else button("Jeda", PAUSE))
            .addAction(button("Stop", STOP))
        if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        return builder.build()
    }

    private fun finish(note: String) {
        if (runId != session) return
        val web = target.get()
        if (web != null && web.isAttachedToWindow && web.windowVisibility != View.VISIBLE) web.onPause()
        clear(note)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
            if (active && runId == session) clear("Dijeda · layanan terhenti")
        }
        scope.cancel(PageInterrupted("Layanan terhenti"))
        super.onDestroy()
    }
}

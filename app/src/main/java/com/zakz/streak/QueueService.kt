package com.zakz.streak

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.os.PowerManager
import android.view.View
import android.webkit.WebView
import androidx.compose.runtime.*
import java.lang.ref.WeakReference
import java.time.ZonedDateTime
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

/** A single, explicitly confirmed run using the activity's existing signed-in page. */
class QueueService : Service() {
    companion object {
        internal const val CHANNEL = "streak_queue"
        private const val ID = 26
        private const val START = "start"
        internal const val PAUSE = "pause"
        internal const val RESUME = "resume"
        internal const val STOP = "stop"
        private var target = WeakReference<WebView>(null)
        private var instance: QueueService? = null
        private var scheduled: DailySlot? = null
        private var expected: Delivery? = null
        private var session = 0L
        internal var activeReportId by mutableStateOf<String?>(null)
            private set
        internal var active by mutableStateOf(false)
            private set
        internal var paused by mutableStateOf(false)
            private set
        internal var status by mutableStateOf("")
            private set

        internal fun owns(web: WebView) = active && target.get() === web

        internal fun notifications(ctx: Context): Boolean {
            val manager = ctx.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Antrean pesan", NotificationManager.IMPORTANCE_LOW))
            return manager.areNotificationsEnabled() &&
                manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        }

        internal fun begin(web: WebView, plan: Delivery, slot: DailySlot? = null) {
            if (active || ProbeService.report.active || plan.blocked != null) return
            if (slot != DailySchedule.state.slot || (slot == null && plan.next == null)) return
            if (!web.isAttachedToWindow || (slot == null && web.windowVisibility != View.VISIBLE) ||
                !TikTokSite.isMessagesPage(web.url.orEmpty())) {
                status = "Buka halaman Pesan terlebih dahulu."
                return
            }
            val ctx = web.context
            if (!notifications(ctx)) {
                status = "Aktifkan notifikasi Antrean pesan di info aplikasi untuk memakai kontrol latar belakang."
                return
            }
            target = WeakReference(web)
            session = SystemClock.elapsedRealtimeNanos()
            scheduled = slot
            expected = plan
            status = "Memulai antrean"
            active = true
            paused = false
            try {
                ctx.startForegroundService(Intent(ctx, QueueService::class.java).setAction(START).putExtra("run", session))
            } catch (_: RuntimeException) {
                clear(ctx, "Tidak dapat memulai layanan. Buka aplikasi dan periksa izin.")
            }
        }

        internal fun command(action: String) { instance?.handle(action) }

        internal fun interrupt(web: WebView, note: String) {
            if (!owns(web)) return
            instance?.takeIf { it.runId == session }?.abort(PageInterrupted(note)) ?: clear(web.context, "Dijeda · $note")
        }

        private fun clear(ctx: Context, note: String, success: Boolean = false) {
            val slot = scheduled
            scheduled = null
            activeReportId = null
            active = false
            paused = false
            expected = null
            status = note
            target.clear()
            if (slot != null) DailySchedule.finish(ctx, slot, success, note)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var task: Job? = null
    private var wake: PowerManager.WakeLock? = null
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
            var success = false
            var stopped = false
            val saved = requireNotNull(expected)
            val slot = scheduled
            val recorder = RunRecorder(applicationContext, RunReport.start(saved, slot != null))
            activeReportId = recorder.id
            val final = try {
                recorder.begin()
                val web = requireNotNull(target.get())
                val store = DeliveryStore(this@QueueService, recorder = recorder)
                val dao = FriendsDb.dao(this@QueueService)
                suspend fun selected(plan: Delivery) = plan.matches(RecipientSelection(dao.observe().first()))
                if (slot != null) {
                    wake = getSystemService(PowerManager::class.java)
                        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ZakzStreak:DailyQueue")
                        .apply { acquire(30 * 60_000L) }
                    web.onResume()
                }
                val bridge = DeliveryBridge.attach(web, slot?.sender) { owns(web) }
                val plan = if (slot == null) saved else {
                    val now = ZonedDateTime.now()
                    if (!slot.due(now) || !selected(saved)) throw PageInterrupted("Jadwal atau pilihan berubah.")
                    if (bridge.account() != slot.sender) throw PageInterrupted("Akun TikTok berubah.")
                    store.dailyPlan(saved, now).also { store.replace(saved, it) }
                }
                val skipped = plan.sent
                val result = if (plan.complete) "" else QueueRunner(store, bridge,
                    allowed = { selected(it) },
                    gate = {
                        currentCoroutineContext().ensureActive()
                        while (paused) delay(200)
                        if (!owns(web)) throw PageInterrupted("Halaman tidak tersedia.")
                        if (slot != null && (!slot.sameDay(ZonedDateTime.now()) || !DailySchedule.exact(this@QueueService)))
                            throw PageInterrupted("Hari berganti atau izin alarm berubah.")
                    },
                    report = {
                        status = it
                        manager.notify(ID, notification())
                    }
                ).run(plan)
                currentCoroutineContext().ensureActive()
                success = store.load()?.complete == true
                if (slot != null && success) "${plan.targets.size - skipped} terkirim · $skipped dilewati" else result
            } catch (e: RejectedAction) {
                "Dijeda · ${e.reason}"
            } catch (e: PageInterrupted) {
                "Dijeda · ${e.message}"
            } catch (_: CancellationException) {
                stopped = true
                "Dihentikan · periksa status terakhir"
            } catch (e: PageUnavailable) {
                e.note
            } catch (_: Exception) {
                "Dijeda · buka kembali antrean dan periksa hasil."
            }
            val state = when {
                success -> RunState.FINISHED
                stopped -> RunState.STOPPED
                else -> RunState.PAUSED
            }
            withContext(NonCancellable) { recorder.finish(state, final) }
            finish(final, success)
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

    private fun finish(note: String, success: Boolean = false) {
        if (runId != session) return
        val web = target.get()
        if (web != null && web.isAttachedToWindow && web.windowVisibility != View.VISIBLE) web.onPause()
        releaseWakeLock()
        clear(this, note, success)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseWakeLock() {
        wake?.takeIf { it.isHeld }?.release()
        wake = null
    }

    override fun onDestroy() {
        releaseWakeLock()
        if (instance === this) {
            instance = null
            if (active && runId == session) clear(this, "Dijeda · layanan terhenti")
        }
        scope.cancel(PageInterrupted("Layanan terhenti"))
        super.onDestroy()
    }
}

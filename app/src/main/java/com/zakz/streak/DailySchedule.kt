package com.zakz.streak

import android.Manifest
import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.webkit.WebView
import androidx.compose.runtime.*
import java.lang.ref.WeakReference
import java.time.ZonedDateTime

internal data class ScheduleState(
    val minute: Int = 7 * 60,
    val slot: DailySlot? = null,
    val running: Boolean = false,
    val note: String = "",
)

class DailyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED ->
                DailySchedule.interrupt(context, "Jam atau zona waktu berubah. Periksa kembali jadwal.")
            DailySchedule.ALARM -> DailySchedule.fire(context, intent.data?.lastPathSegment?.toLongOrNull() ?: return)
        }
    }
}

// The signed-in page and the approved snapshot are deliberately process-local.
// An alarm cannot silently adopt a new WebView, account or changed queue.
internal object DailySchedule {
    const val ALARM = "com.zakz.streak.DAILY"
    private const val REPORT = 28
    private var page = WeakReference<WebView>(null)
    private var approved: Delivery? = null
    private var loaded = false
    var state by mutableStateOf(ScheduleState())
        private set

    fun exact(context: Context) = Build.VERSION.SDK_INT < 31 ||
        context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("daily", Context.MODE_PRIVATE)

    private fun save(ctx: Context, value: ScheduleState) {
        check(prefs(ctx).edit().putInt("minute", value.minute)
            .putLong("at", value.slot?.at ?: 0L).putString("note", value.note).commit())
        state = value
        loaded = true
    }

    fun restore(ctx: Context) {
        if (!loaded) {
            val saved = prefs(ctx)
            state = ScheduleState(saved.getInt("minute", 420), note = saved.getString("note", "").orEmpty())
            loaded = true
            val at = saved.getLong("at", 0)
            if (at > 0) {
                cancel(ctx, at)
                pause(ctx, "Sesi WebView terhenti. Buka Pesan dan aktifkan ulang.")
            }
        }
        val slot = state.slot ?: return
        if (!exact(ctx) || !QueueService.notifications(ctx)) interrupt(ctx, "Periksa izin alarm dan notifikasi.")
        else if (!state.running && System.currentTimeMillis() > slot.at + 900_000L)
            interrupt(ctx, "Waktu pengiriman terlewat. Periksa jadwal.")
    }

    private fun alarm(ctx: Context, at: Long): PendingIntent =
        PendingIntent.getBroadcast(ctx, 0, Intent(ctx, DailyReceiver::class.java)
            .setAction(ALARM).setData(Uri.parse("zakz://daily/$at")), PendingIntent.FLAG_IMMUTABLE)

    private fun cancel(ctx: Context, at: Long) {
        ctx.getSystemService(AlarmManager::class.java).cancel(alarm(ctx, at))
    }

    private fun arm(ctx: Context, slot: DailySlot, note: String): Boolean {
        try {
            val manager = ctx.getSystemService(AlarmManager::class.java)
            if (Build.VERSION.SDK_INT >= 31 && !manager.canScheduleExactAlarms())
                throw SecurityException()
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, slot.at, alarm(ctx, slot.at))
            save(ctx, ScheduleState(slot.minute, slot, note = note))
            return true
        } catch (_: RuntimeException) {
            cancel(ctx, slot.at)
            pause(ctx, "Alarm tidak dapat dipasang. Periksa izin Alarm & pengingat.")
            return false
        }
    }

    fun enable(web: WebView, plan: Delivery, minute: Int, sender: String): Boolean {
        val ctx = web.context
        if (state.slot != null || QueueService.active || ProbeService.report.active ||
            !web.isAttachedToWindow || !TikTokSite.isMessagesPage(web.url.orEmpty()) ||
            !QueueService.notifications(ctx) || plan.blocked != null || DeliveryStore(ctx).load() != plan) return false
        val now = ZonedDateTime.now()
        ctx.getSystemService(NotificationManager::class.java).cancel(REPORT)
        approved = plan
        page = WeakReference(web)
        return arm(ctx, DailySlot(minute, sender, now.zone.id, nextAlarm(minute, now)), "")
    }

    fun disable(ctx: Context) {
        if (state.running) return
        state.slot?.let { cancel(ctx, it.at) }
        ctx.getSystemService(NotificationManager::class.java).cancel(REPORT)
        clear(ctx, "")
    }

    private fun clear(ctx: Context, note: String) {
        page.clear()
        approved = null
        save(ctx, ScheduleState(state.minute, note = note))
    }

    fun detached(web: WebView, note: String) {
        if (page.get() === web) interrupt(web.context, note)
    }

    fun interrupt(ctx: Context, reason: String) {
        val slot = state.slot ?: return
        if (state.running) {
            page.get()?.let { QueueService.interrupt(it, reason) }
        } else {
            cancel(ctx, slot.at)
            pause(ctx, reason)
        }
    }

    fun fire(ctx: Context, at: Long) {
        restore(ctx)
        val slot = state.slot ?: return
        if (state.running || slot.at != at) return
        val web = page.get()
        val plan = approved
        val reason = when {
            !slot.due(ZonedDateTime.now()) -> "Jam berubah atau jadwal terlewat."
            web == null || !web.isAttachedToWindow || !TikTokSite.isMessagesPage(web.url.orEmpty()) ->
                "Halaman Pesan tidak tersedia."
            plan == null || plan != DeliveryStore(ctx).load() -> "Antrean berubah."
            QueueService.active || ProbeService.report.active -> "Sesi lain masih berjalan."
            else -> null
        }
        if (reason != null) return pause(ctx, reason)
        state = state.copy(running = true, note = "")
        QueueService.begin(requireNotNull(web), requireNotNull(plan), slot)
        if (!QueueService.active && state.running) pause(ctx, QueueService.status)
    }

    fun finish(ctx: Context, slot: DailySlot, success: Boolean, note: String) {
        if (state.slot != slot || !state.running) return
        val now = ZonedDateTime.now()
        if (!success) return pause(ctx, note.removePrefix("Dijeda · "))
        val plan = DeliveryStore(ctx).load()
        if (plan == null || !plan.complete || page.get()?.isAttachedToWindow != true ||
            !slot.sameDay(now) || !QueueService.notifications(ctx))
            return pause(ctx, "Periksa hasil dan aktifkan ulang jadwal.")
        approved = plan
        val next = slot.copy(at = nextAlarm(slot.minute, now))
        if (arm(ctx, next, note)) notify(ctx, "Jadwal selesai", note)
    }

    private fun pause(ctx: Context, reason: String) {
        clear(ctx, "Dijeda · $reason")
        notify(ctx, "Jadwal dijeda", reason)
    }

    private fun notify(ctx: Context, title: String, note: String) {
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return
        val open = Intent(ctx, MainActivity::class.java).setAction("com.zakz.streak.SHOW_QUEUE")
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val report = Notification.Builder(ctx, QueueService.CHANNEL)
            .setSmallIcon(R.drawable.ic_probe).setContentTitle(title).setContentText(note)
            .setStyle(Notification.BigTextStyle().bigText(note)).setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(PendingIntent.getActivity(ctx, REPORT,
                if (state.slot != null) Intent(ctx, TikTokBrowser::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra("messages", true).putExtra("delivery", true) else open,
                PendingIntent.FLAG_IMMUTABLE)).build()
        ctx.getSystemService(NotificationManager::class.java).notify(REPORT, report)
    }
}

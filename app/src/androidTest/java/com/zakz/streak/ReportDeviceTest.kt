package com.zakz.streak

import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.time.ZonedDateTime

class ReportDeviceTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = instrumentation.targetContext
    private val person = Destination("rio.uji", "Rio")
    private val group = Destination("group:tim uji 🔥", "Tim Uji 🔥")
    private val plan = Delivery(listOf("secret-test-value"), listOf(person, group))

    @Test fun archiveRoundTripsWithBoundedRetentionAndScopedDeletion() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ctx, ReportDb::class.java).build()
        try {
            val dao = db.reports()
            val reports = List(REPORT_LIMIT + 2) { RunReport.start(plan, it % 2 == 0, it.toLong()) }
            reports.forEach { dao.begin(it) }
            assertEquals(reports.takeLast(REPORT_LIMIT).reversed(), dao.observe().first())
            assertFalse(ContactConverter().write(reports.last().contacts).contains(plan.messages.single()))
            val updated = reports.last().progress(plan.reserve(person), 500)
            dao.update(updated)
            dao.confirm(updated.id, person.key, 600)
            assertEquals(updated.confirm(person.key, 600), dao.get(updated.id))
            val visible = dao.observe().first().map { it.id }
            val newRun = RunReport.start(plan, false)
            dao.begin(newRun)
            dao.delete(visible)
            assertEquals(listOf(newRun), dao.observe().first())
        } finally {
            db.close()
        }
    }

    // Only run on an isolated test emulator. No signed-in WebView is needed.
    @Test fun confirmationAndHistoryDeletionLeaveQueueAndDailyMarksIntact() = runBlocking {
        assumeTrue(Build.HARDWARE == "ranchu" && InstrumentationRegistry.getArguments().getString("historyFixture") == "true")
        val file = "report-test-session"
        ctx.deleteSharedPreferences(file)
        val dao = ReportDb.dao(ctx)
        val recorder = RunRecorder(ctx, RunReport.start(plan, false))
        val store = DeliveryStore(ctx, file, recorder)
        val review = DeliveryStore(ctx, file)
        try {
            store.replace(null, plan)
            recorder.begin()
            val pending = plan.reserve(person)
            store.replace(plan, pending)
            recorder.finish(RunState.PAUSED, "Periksa chat")
            val confirmed = pending.update(person.key, Outcome.SENT, "Dikonfirmasi manual")
            review.replace(pending, confirmed)
            val report = requireNotNull(dao.get(recorder.id))
            assertEquals(RunState.PAUSED, report.state)
            assertEquals(Receipt.SENT, report.contacts.first().status)
            review.replace(confirmed, null)
            assertEquals(report, dao.get(recorder.id))
            review.replace(null, plan)
            dao.delete(listOf(recorder.id))
            assertEquals(plan, review.load())
            assertEquals(1, review.dailyPlan(plan, ZonedDateTime.now()).sent)
        } finally {
            dao.delete(listOf(recorder.id))
            ctx.deleteSharedPreferences(file)
        }
    }

    @Test fun historyOpensFromHomeAndShowsSessionAndRecipientDetails() {
        assumeTrue(Build.HARDWARE == "ranchu" && InstrumentationRegistry.getArguments().getString("historyFixture") == "true")
        val dao = ReportDb.dao(ctx)
        val sent = plan.reserve(person).update(person.key, Outcome.SENT, OUTGOING_NOTE)
        val failed = sent.reserve(group).update(group.key, Outcome.FAILED, "Pengiriman gagal")
        val report = RunReport.start(plan, true).progress(failed, System.currentTimeMillis())
            .copy(state = RunState.PAUSED, note = "Periksa hasil di TikTok")
        val automation = instrumentation.uiAutomation
        fun find(root: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
            if (root.text?.toString()?.contains(text) == true) return root
            for (i in 0 until root.childCount) {
                find(root.getChild(i) ?: continue, text)?.let { return it }
            }
            return null
        }
        fun expect(text: String, click: Boolean = false) {
            repeat(65) {
                var node = automation.rootInActiveWindow?.let { find(it, text) }
                if (!click && node != null) return
                while (node != null && !node.isClickable) node = node.parent
                if (node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return
                Thread.sleep(125)
            }
            fail("Missing $text")
        }
        runBlocking { dao.begin(report) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                expect("Riwayat", click = true)
                expect("Hari ini", click = true)
                expect("Periksa hasil di TikTok")
                expect("Terjadwal", click = true)
                expect("Detail sesi")
                expect("@rio.uji")
                expect("Tim Uji 🔥")
                assertNull(find(automation.rootInActiveWindow, plan.messages.first()))
            }
        } finally {
            runBlocking { dao.delete(listOf(report.id)) }
        }
    }
}

package com.zakz.streak

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class DeliveryTest {
    private val choices = RecipientSelection(List(13) { Friend("u$it", "Nama", selected = true) })
    private val plan = Delivery.create("🔥\nHalo 👋", choices)

    @Test fun sourceIsOptionalAndNeverCountedTwice() {
        assertEquals("u0", plan.next?.key)
        assertEquals(5, plan.batchSize)
        assertEquals(13, plan.targets.size)
        val prioritized = RecipientSelection(choices.contacts.map { it.copy(isSource = it.key == "u4") })
        assertEquals("u4", Delivery.create("A", prioritized).next?.key)
        assertFalse(plan.matches(prioritized))
        assertThrows(IllegalArgumentException::class.java) { plan.copy(targets = plan.targets + plan.targets.first()) }
    }

    @Test fun checksBatchSettingsAndChoices() {
        assertThrows(IllegalArgumentException::class.java) { plan.copy(batchSize = 4) }
        assertThrows(IllegalArgumentException::class.java) { plan.copy(batchSize = 9) }
        assertThrows(IllegalArgumentException::class.java) { plan.copy(extraSeconds = -1) }
        assertThrows(IllegalArgumentException::class.java) { Delivery.create(" ", choices) }
        assertThrows(IllegalArgumentException::class.java) { Delivery.create("A", RecipientSelection(emptyList())) }
        assertFalse(plan.matches(RecipientSelection(choices.contacts.drop(1))))
        assertFalse(plan.matches(RecipientSelection(choices.contacts.map { it.copy(missing = true) })))
    }

    @Test fun delaysApplyBetweenContactsWithExtraOnlyAtBatchBoundary() {
        val random = Random(17)
        for (batch in 5..8) {
            var queue = plan.copy(batchSize = batch, extraSeconds = 30)
            for (i in 1..13) {
                val row = queue.next!!
                queue = queue.reserve(row).update(row.key, Outcome.SENT, "ok")
                if (i < 13) repeat(100) {
                    assertTrue(queue.delaySeconds(random) in if (i % batch == 0) 33..38 else 3..8)
                }
            }
            assertTrue(queue.complete)
            assertNull(queue.next)
            assertThrows(IllegalArgumentException::class.java) { queue.delaySeconds(random) }
        }
    }

    @Test fun uncertainSubmissionBlocksReplayAndRetriesAreExplicit() {
        val next = plan.next!!
        val check = plan.reserve(next)
        assertNull(check.next)
        assertEquals(Outcome.NEEDS_RETRY, check.blocked!!.outcome)
        assertThrows(IllegalArgumentException::class.java) { check.reserve(next) }
        val failed = check.update(next.key, Outcome.FAILED, "failed")
        assertNull(failed.next)
        val retry = failed.update(next.key, Outcome.PENDING, "retry")
        assertEquals(next.key, retry.next!!.key)
        val sent = retry.reserve(retry.next!!).update(next.key, Outcome.SENT, "sent")
        assertEquals("u1", sent.next!!.key)
        assertThrows(IllegalArgumentException::class.java) { sent.update(next.key, Outcome.PENDING, "retry") }
        assertEquals(6, sent.log.size)
    }

    @Test fun optionalVariationsStayBoundToTheRecipient() {
        assertEquals("🔥\nHalo 👋", plan.messageFor(plan.next!!))
        val group = Friend("group:tim", "Tim", selected = true)
        val several = Delivery.create("🔥\nHalo 👋\n🔥", RecipientSelection(listOf(group) + choices.contacts), variants = true)
        assertEquals(2, several.messages.size)
        assertEquals("🔥", several.messageFor(several.targets[0]))
        assertEquals("Halo 👋", several.messageFor(several.targets[1]))
        assertEquals("🔥", several.messageFor(several.targets[2]))
        assertTrue(several.next!!.group)
    }

    @Test fun interruptedPageBeforeSubmissionBlocksNextContact() {
        val paused = plan.update(plan.next!!.key, Outcome.NOT_SENT, "Halaman berubah")
        assertNull(paused.next)
        assertEquals(1, paused.targets.count { it.blocked })
        assertEquals(12, paused.targets.count { it.outcome == Outcome.PENDING })
        assertThrows(IllegalArgumentException::class.java) { paused.update("u0", Outcome.SENT, "Konfirmasi manual") }
        val restored = paused.update("u0", Outcome.PENDING, "Periksa ulang")
        assertEquals("u0", restored.next!!.key)
        assertEquals(0, restored.sent)
    }
}

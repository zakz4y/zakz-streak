package com.zakz.streak

import org.junit.Assert.*
import org.junit.Test

class DeliveryTest {
    private val choices = RecipientSelection(List(31) {
        Friend("friend_$it", "Teman", selected = true, isSource = it == 9)
    })
    private val plan = Delivery.create("🔥\nHalo 👋", choices)
    private fun sentToSource() = plan.reserve(plan.next()).resolve(setOf("friend_9"), true)

    @Test fun requiresValidChoicesAndNonemptyMessage() {
        assertThrows(IllegalArgumentException::class.java) { Delivery.create("   ", choices) }
        assertThrows(IllegalArgumentException::class.java) { Delivery.create("A", RecipientSelection(emptyList())) }
        assertThrows(IllegalArgumentException::class.java) {
            Delivery.create("A", RecipientSelection(listOf(Friend("a", selected=true, isSource=true, missing=true))))
        }
        assertThrows(IllegalArgumentException::class.java) { plan.copy(targets = plan.targets + plan.source) }
    }

    @Test fun sourceIsSentOnceAndOnlyConfirmedSourceAllowsForward() {
        assertEquals("🔥\nHalo 👋", plan.text)
        assertEquals(listOf("friend_9"), plan.next().map { it.key })
        assertTrue(plan.reserve(plan.next()).next().isEmpty())
        val failed = plan.reserve(plan.next()).resolve(setOf(plan.source.key), false)
        assertTrue(failed.next().isEmpty())
        assertEquals(plan.next(), failed.requeueFailures().next())
    }

    @Test fun thirtyForwardsInThreeGroupsWithoutSourceOrDuplicate() {
        var current = sentToSource()
        repeat(3) {
            val batch = current.next()
            assertEquals(10, batch.size)
            assertTrue(batch.none { it.key == "friend_9" })
            current = current.reserve(batch).resolve(batch.map { it.key }.toSet(), true)
        }
        assertTrue(current.complete)
        assertTrue(current.next().isEmpty())
    }

    @Test fun subsetFailuresMustBeExplicitlyRequeuedAndDoNotRepeatSuccesses() {
        val start = sentToSource()
        val batch = start.next(4)
        var current = start.reserve(batch).resolve(setOf(batch.first().key), false)
        assertTrue(current.next().isEmpty())
        assertThrows(IllegalArgumentException::class.java) { current.requeueFailures() }
        current = current.resolve(current.pending.map { it.key }.toSet(), true)
        assertEquals(1, current.failed)
        assertEquals(4, current.confirmed)
        val retry = current.requeueFailures()
        assertEquals(batch.first().key, retry.next().first().key)
        assertFalse(retry.next().any { it in batch.drop(1) })
        assertThrows(IllegalArgumentException::class.java) { current.reserve(batch) }
    }

    @Test fun limitAndChangedSelectionBlockIncorrectDelivery() {
        assertThrows(IllegalArgumentException::class.java) { plan.next(11) }
        assertThrows(IllegalArgumentException::class.java) { plan.next(0) }
        assertTrue(plan.matches(choices))
        assertFalse(plan.matches(RecipientSelection(choices.contacts.drop(1))))
        assertFalse(plan.matches(RecipientSelection(choices.contacts.map { it.copy(isSource = it.key == "friend_1") })))
    }

    @Test fun groupCanBeTheOnlyRecipient() {
        val group = Friend("group:tim", "Tim", selected = true, isSource = true)
        val single = Delivery.create("👋", RecipientSelection(listOf(group)))
        assertTrue(single.source.group)
        assertTrue(single.reserve(single.next()).resolve(setOf(group.key), true).complete)
    }
}

package com.zakz.streak

import org.junit.Assert.*
import org.junit.Test

class RecipientsTest {
    private val first = Friend("satu", "Ayu", selected = true, isSource = true)
    private val second = Friend("dua", "Ayu")
    private val group = Friend("group:tim pagi", "Tim Pagi", selected = true)
    private val missing = Friend("tiga", "Sore", selected = true, missing = true)
    private val all = listOf(first, second, group, missing)

    @Test fun searchMatchesAccountUsernameDisplayNameAndGroups() {
        assertEquals(listOf(first), all.matching(" @SATU ", RecipientFilter.ALL))
        assertEquals(listOf(first, second), all.matching("ayu", RecipientFilter.ALL))
        assertEquals(listOf(group), all.matching("PAGI", RecipientFilter.SELECTED))
        assertEquals(listOf(first), all.matching("ay", RecipientFilter.SELECTED))
        assertEquals(listOf(missing), all.matching("", RecipientFilter.CHECK))
        assertTrue(all.matching("group:", RecipientFilter.ALL).isEmpty())
    }

    @Test fun sourceCountsOnlyOnceAndRequiresAllSelectedIdentities() {
        val selection = RecipientSelection(all)
        assertEquals(3, selection.selected.size)
        assertEquals(first, selection.source)
        assertFalse(selection.ready)
        assertEquals(listOf(missing), selection.needsCheck)
        assertTrue(RecipientSelection(all.dropLast(1)).ready)
        assertFalse(RecipientSelection(listOf(group)).ready)
        assertFalse(RecipientSelection(listOf(first, group.copy(isSource = true))).ready)
    }

    @Test fun namesAloneNeverReassignAnAccountOrGroup() {
        val selected = RecipientSelection(all)
        val newName = Friend("satu", "Nama Baru")
        assertEquals(listOf(first, group, missing), selected.unmatched(listOf(second)))
        val saved = mergeScan(all, listOf(newName, group), replace = true, compareInbox = true)
        assertEquals(first.copy(displayName = "Nama Baru"), saved.first())
        assertEquals(group, saved.last())
        assertEquals(2, saved.size)
        assertFalse(mergeScan(all, listOf(second), true, true).single().isSource)
    }

    @Test fun onlyCompletedInboxComparisonsFlagMissingAndRescansRecover() {
        val old = listOf(first, second)
        assertEquals(listOf(second), mergeScan(old, listOf(second), false, false))
        val after = mergeScan(old, listOf(second), false, true)
        val absent = after.single { it.key == first.key }
        assertTrue(absent.missing && absent.isSource && absent.selected)
        assertFalse(absent.canChoose)
        assertEquals(first, mergeScan(after, listOf(Friend("satu", "Ayu")), false, false).single())
    }

    @Test fun invalidKeysAndUntrustedSelectionFlagsAreRejected() {
        assertFalse(Friend("group:x", "Y").canChoose)
        assertFalse(Friend("invalid key").canChoose)
        assertFalse(Friend("wrong.").canChoose)
        val fresh = mergeScan(emptyList(), listOf(first), false, false).single()
        assertFalse(fresh.isSource || fresh.selected)
        assertThrows(IllegalArgumentException::class.java) { mergeScan(all, emptyList(), true, true) }
    }
}

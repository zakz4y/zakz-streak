package com.zakz.streak

import org.junit.Assert.*
import org.junit.Test

class FriendBatchTest {
    @Test fun scanAllows100AccountsButNeverMore() {
        val batch = FriendBatch(100)
        repeat(100) { assertTrue(batch.accept("account_$it", "", "")) }
        assertFalse(batch.accept("extra", "", ""))
        assertEquals(100, batch.size)
        assertThrows(IllegalArgumentException::class.java) { FriendBatch(101) }
    }

    @Test fun duplicateDoesNotUseAnotherSlot() {
        val batch = FriendBatch(2)
        batch.accept("@Ayu.1", "Ayu", "https://p.tiktokcdn.com/a")
        batch.accept("ayu.1", "Ayu Baru", "")
        batch.accept("ayu_2", "Ayu Baru", "")
        assertFalse(batch.accept("extra", "", ""))
        assertEquals(listOf(
            Friend("ayu.1", "Ayu Baru", "https://p.tiktokcdn.com/a"),
            Friend("ayu_2", "Ayu Baru"),
        ), batch.snapshot())
    }

    @Test fun groupsUseSeparateKeysAndKeepTheirDisplayNames() {
        val batch = FriendBatch(3)
        assertTrue(batch.accept("pagi", "Pagi", ""))
        assertTrue(batch.acceptGroup("Pagi", ""))
        assertTrue(batch.acceptGroup("  PAGI  ", ""))
        assertTrue(batch.acceptGroup("Tim   Pagi 🔥", "file:///bad"))
        assertFalse(batch.acceptGroup("Lain", ""))
        val rows = batch.snapshot()
        assertEquals("1 akun dan 2 grup", rows.counts())
        assertEquals(listOf("pagi", "group:pagi", "group:tim pagi 🔥"), rows.map { it.key })
        assertEquals("PAGI", rows[1].displayName)
        assertNull(rows[1].username)
        assertNull(rows[2].photo)
        assertEquals("2 grup", rows.drop(1).counts())
    }

    @Test fun invalidGroupTitlesAreRejected() {
        val batch = FriendBatch(10)
        for (title in listOf("", "  ", "\u202e", "@handle", "x".repeat(101))) {
            assertFalse(batch.acceptGroup(title, ""))
        }
        assertFalse(batch.accept("group:abc", "abc", ""))
        assertEquals(0, batch.size)
    }

    @Test fun invalidRowsCannotBecomeFriends() {
        val batch = FriendBatch(20)
        listOf("", "@", "a.", "Ayu Baru", "name/other", "a".repeat(25), "user@name").forEach {
            assertFalse(batch.accept(it, "display", ""))
        }
        assertEquals(0, batch.size)
    }

    @Test fun untrustedImagesAreNotLoaded() {
        val batch = FriendBatch(1)
        listOf("file:///a", "http://p.tiktokcdn.com/a", "https://tiktokcdn.com.other.org/a",
            "https://tiktokcdn.com@other.org/a", "https://127.0.0.1/a").forEach {
            batch.accept("sample", "Sample", it)
            assertNull(batch.snapshot().first().photo)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun zeroLimitIsInvalid() { FriendBatch(0) }
}

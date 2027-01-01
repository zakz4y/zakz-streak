package com.zakz.streak

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RecipientDeviceTest {
    @Test fun migrateFrom035AndPreserveChoicesAcrossReopenAndRescan() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "migration-04-test.db"
        fun open() = Room.databaseBuilder(context, FriendsDb::class.java, name)
            .addMigrations(FriendsDb.MIGRATION_1_2).build()
        suspend fun withDatabase(test: suspend (FriendsDb) -> Unit) {
            val db = open()
            try { test(db) } finally { db.close() }
        }
        context.deleteDatabase(name)
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                old.execSQL("CREATE TABLE friends (username TEXT NOT NULL PRIMARY KEY, displayName TEXT NOT NULL, photo TEXT)")
                old.execSQL("INSERT INTO friends VALUES ('abc','Sama',NULL),('def','Sama',NULL),('group:tim','Tim',NULL)")
                old.version = 1
            }
            withDatabase { db ->
                val dao = db.friends()
                val contacts = dao.observe().first()
                assertEquals(3, contacts.size)
                assertTrue(contacts.none { it.selected || it.isSource || it.missing })
                dao.select(contacts.map { it.key }, true)
                dao.chooseSource("abc")
                dao.chooseSource("group:tim")
                dao.select(listOf("def"), false)
            }
            withDatabase { db ->
                val dao = db.friends()
                suspend fun current() = RecipientSelection(dao.observe().first())
                assertEquals(listOf("abc", "group:tim"), current().selected.map { it.key })
                assertEquals("group:tim", current().source?.key)
                assertTrue(runCatching { dao.chooseSource("def") }.isFailure)
                assertEquals("group:tim", current().source?.key)
                dao.save(listOf(Friend("abc", "Baru")), replace = false, compareInbox = true)
                assertEquals("group:tim", current().needsCheck.single().key)
                assertFalse(current().ready)
                dao.save(listOf(Friend("group:tim", "Tim")), replace = false)
                assertTrue(current().ready)
                dao.select(listOf("group:tim"), false)
                assertNull(current().source)
                dao.chooseSource("abc")
                dao.save(listOf(Friend("abc", "Baru")), replace = true)
                assertEquals("abc", current().source?.key)
                dao.select(listOf("abc"), false)
                assertTrue(current().selected.isEmpty())
                assertTrue(current().contacts.none { it.isSource })
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}

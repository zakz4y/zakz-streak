package com.zakz.streak

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.net.URI
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "friends")
internal data class Friend(
    // Keep the existing Room column. A colon cannot occur in a TikTok handle.
    @PrimaryKey @ColumnInfo(name = "username") val key: String,
    val displayName: String = "",
    val photo: String? = null,
    @ColumnInfo(defaultValue = "0") val selected: Boolean = false,
    @ColumnInfo(defaultValue = "0") val isSource: Boolean = false,
    @ColumnInfo(defaultValue = "0") val missing: Boolean = false,
) {
    val isGroup get() = key.startsWith(GROUP_PREFIX)
    val username get() = if (isGroup) null else key
}

private const val GROUP_PREFIX = "group:"
internal fun String.asGroupKey() = if (isBlank()) "" else GROUP_PREFIX + lowercase()

internal fun List<Friend>.counts(): String {
    val groups = count { it.isGroup }
    return when (groups) {
        0 -> "$size akun"
        size -> "$groups grup"
        else -> "${size - groups} akun dan $groups grup"
    }
}

@Dao
internal abstract class FriendsDao {
    @Query("SELECT * FROM friends ORDER BY username")
    abstract fun observe(): Flow<List<Friend>>

    @Query("SELECT * FROM friends")
    protected abstract suspend fun stored(): List<Friend>

    @Query("UPDATE friends SET selected = :value, isSource = CASE WHEN :value THEN isSource ELSE 0 END WHERE username IN (:keys)")
    protected abstract suspend fun updateSelection(keys: List<String>, value: Boolean)

    @Transaction
    open suspend fun select(keys: List<String>, value: Boolean) {
        val requested = keys.toSet()
        val eligible = stored().filter { it.key in requested && (!value || it.canChoose) }
        for (part in eligible.chunked(500)) updateSelection(part.map { it.key }, value)
    }

    @Query("UPDATE friends SET isSource = CASE WHEN username = :key THEN 1 ELSE 0 END")
    protected abstract suspend fun setSource(key: String?)

    @Transaction
    open suspend fun chooseSource(key: String?) {
        require(key == null || stored().any { it.key == key && it.selected && it.canChoose })
        setSource(key)
    }

    @Query("DELETE FROM friends")
    abstract suspend fun clear()

    @Upsert
    protected abstract suspend fun upsert(rows: List<Friend>)

    @Transaction
    open suspend fun save(rows: List<Friend>, replace: Boolean, compareInbox: Boolean = false) {
        val updates = mergeScan(stored(), rows, replace, compareInbox)
        if (replace) clear()
        upsert(updates)
    }
}

@Database(entities = [Friend::class], version = 2)
internal abstract class FriendsDb : RoomDatabase() {
    abstract fun friends(): FriendsDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (column in listOf("selected", "isSource", "missing")) {
                    db.execSQL("ALTER TABLE friends ADD COLUMN $column INTEGER NOT NULL DEFAULT 0")
                }
            }
        }

        private var instance: FriendsDb? = null

        @Synchronized fun dao(context: Context): FriendsDao {
            val db = instance ?: Room.databaseBuilder(
                context.applicationContext, FriendsDb::class.java, "friends.db"
            ).addMigrations(MIGRATION_1_2).build().also { instance = it }
            return db.friends()
        }
    }
}

internal const val MAX_FRIENDS = 100

internal class FriendBatch(val limit: Int) {
    init { require(limit in 1..MAX_FRIENDS) }
    private val rows = linkedMapOf<String, Friend>()
    val size get() = rows.size
    fun snapshot() = rows.values.toList()

    fun accept(username: String, name: String, photo: String): Boolean {
        val key = username.trim().removePrefix("@").lowercase()
        if (!key.isUsername()) return false
        return store(key, name.replace(unsafe, "").trim().take(80), photo)
    }

    // Only the inbox header reader can nominate a group. An invalid username
    // from a profile list is never a reason to create one.
    fun acceptGroup(name: String, photo: String): Boolean {
        val label = name.replace(unsafe, "").trim().replace(spaces, " ")
        if (label.isBlank() || label.length > 100 || label.startsWith('@')) return false
        return store(label.asGroupKey(), label, photo)
    }

    private fun store(key: String, label: String, photo: String): Boolean {
        val old = rows[key]
        if (old == null && size >= limit) return false
        rows[key] = Friend(key, label.ifBlank { old?.displayName.orEmpty() }, safePhoto(photo) ?: old?.photo)
        return true
    }

    private companion object {
        val spaces = Regex("\\s+")
        val unsafe = Regex("[\\p{Cc}\\u202a-\\u202e\\u2066-\\u2069]")
        fun safePhoto(url: String): String? {
            if (url.isBlank() || url.length > 2048) return null
            val uri = runCatching { URI(url) }.getOrNull() ?: return null
            val host = uri.host?.lowercase() ?: return null
            if (uri.scheme != "https" || uri.rawUserInfo != null || uri.port !in listOf(-1, 443)) return null
            return url.takeIf {
                listOf("tiktokcdn.com", "tiktokcdn-us.com", "tiktokcdn-eu.com", "tiktok.com").any {
                    domain -> host == domain || host.endsWith(".$domain")
                }
            }
        }
    }
}

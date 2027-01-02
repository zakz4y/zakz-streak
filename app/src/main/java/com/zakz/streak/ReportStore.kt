package com.zakz.streak

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

// The archive has no message, draft, avatar, raw DOM or queue log fields.
internal class ContactConverter {
    @TypeConverter
    fun write(items: List<ReportContact>): String {
        val array = JSONArray()
        items.forEach { item ->
            array.put(JSONObject().put("key", item.key).put("identity", item.identity)
                .put("status", item.status.name).put("time", item.time).put("note", item.note))
        }
        return array.toString()
    }

    @TypeConverter
    fun read(json: String): List<ReportContact> {
        val array = JSONArray(json)
        return List(array.length()) { i ->
            val row = array.getJSONObject(i)
            ReportContact(row.getString("key"), row.getString("identity"),
                Receipt.valueOf(row.getString("status")), row.getString("note"), row.getLong("time"))
        }
    }
}

@Dao
internal abstract class ReportDao {
    @Query("SELECT * FROM reports ORDER BY started DESC, rowid DESC")
    abstract fun observe(): Flow<List<RunReport>>

    @Query("SELECT * FROM reports WHERE id = :id")
    abstract suspend fun get(id: String): RunReport?

    @Insert
    protected abstract suspend fun insert(report: RunReport)

    @Update
    abstract suspend fun update(report: RunReport)

    @Query("DELETE FROM reports WHERE id NOT IN (SELECT id FROM reports ORDER BY rowid DESC LIMIT :limit)")
    protected abstract suspend fun prune(limit: Int)

    @Transaction
    open suspend fun begin(report: RunReport) {
        insert(report)
        prune(REPORT_LIMIT)
    }

    @Transaction
    open suspend fun confirm(id: String, key: String, now: Long) {
        val old = get(id) ?: return
        update(old.confirm(key, now))
    }

    // Delete exactly the sessions shown in the confirmation dialog. A new
    // alarm may start between displaying that dialog and confirming it.
    @Query("DELETE FROM reports WHERE id IN (:ids)")
    abstract suspend fun delete(ids: List<String>)
}

@Database(entities = [RunReport::class], version = 1)
@TypeConverters(ContactConverter::class)
internal abstract class ReportDb : RoomDatabase() {
    abstract fun reports(): ReportDao
    companion object {
        private var instance: ReportDb? = null
        @Synchronized fun dao(ctx: Context): ReportDao {
            val db = instance ?: Room.databaseBuilder(ctx.applicationContext,
                ReportDb::class.java, "reports.db").build().also { instance = it }
            return db.reports()
        }
    }
}

// Archive failures must never turn an acknowledged click into a retry.
internal val archiveWarning = MutableStateFlow(false)
internal suspend fun recordSafely(write: suspend () -> Unit) {
    try {
        write()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        archiveWarning.value = true
    }
}

internal class RunRecorder(private val context: Context, private var report: RunReport) {
    val id get() = report.id
    suspend fun begin() = recordSafely { ReportDb.dao(context).begin(report) }
    suspend fun progress(plan: Delivery) = recordSafely {
        val next = report.progress(plan, System.currentTimeMillis())
        if (next !== report) {
            report = next
            ReportDb.dao(context).update(next)
        }
    }
    suspend fun finish(state: RunState, note: String) = recordSafely {
        report = report.copy(state = state, updated = System.currentTimeMillis(),
            note = if (state == RunState.FINISHED) "" else note)
        ReportDb.dao(context).update(report)
    }
}

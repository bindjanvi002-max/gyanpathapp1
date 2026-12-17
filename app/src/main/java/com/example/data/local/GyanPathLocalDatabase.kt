package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

const val LOCAL_STUDENT_UID = "local_student"

@Entity(
    tableName = "local_records",
    primaryKeys = ["collection", "recordId"],
    indices = [Index(value = ["collection", "createdAtMs"])]
)
data class LocalRecordEntity(
    val collection: String,
    val recordId: String,
    val payloadJson: String,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

@Dao
interface LocalRecordDao {
    @Query("SELECT * FROM local_records WHERE collection = :collection ORDER BY createdAtMs DESC")
    fun observeCollection(collection: String): Flow<List<LocalRecordEntity>>

    @Query("SELECT * FROM local_records WHERE collection = :collection AND recordId = :recordId LIMIT 1")
    fun observeRecord(collection: String, recordId: String): Flow<LocalRecordEntity?>

    @Query("SELECT * FROM local_records WHERE collection = :collection AND recordId = :recordId LIMIT 1")
    suspend fun getRecord(collection: String, recordId: String): LocalRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: LocalRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(records: List<LocalRecordEntity>)

    @Query("DELETE FROM local_records WHERE collection = :collection AND recordId = :recordId")
    suspend fun delete(collection: String, recordId: String)
}

@Database(
    entities = [LocalRecordEntity::class],
    version = 1,
    exportSchema = false
)
abstract class GyanPathLocalDatabase : RoomDatabase() {
    abstract fun recordDao(): LocalRecordDao

    companion object {
        @Volatile
        private var instance: GyanPathLocalDatabase? = null

        fun getInstance(context: Context): GyanPathLocalDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    GyanPathLocalDatabase::class.java,
                    "gyanpath_local_store.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}

class LocalStudentProfileStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _displayName = MutableStateFlow(loadName())
    val displayName: StateFlow<String> = _displayName.asStateFlow()

    private fun loadName(): String =
        prefs.getString(KEY_DISPLAY_NAME, DEFAULT_NAME)?.trim().orEmpty().ifBlank { DEFAULT_NAME }

    fun setDisplayName(name: String) {
        val clean = name.trim().take(60).ifBlank { DEFAULT_NAME }
        prefs.edit().putString(KEY_DISPLAY_NAME, clean).apply()
        _displayName.value = clean
    }

    companion object {
        private const val PREFS_NAME = "gyanpath_local_profile"
        private const val KEY_DISPLAY_NAME = "student_display_name"
        const val DEFAULT_NAME = "Student"
    }
}

internal object LocalJsonHelpers {
    fun stringListToJson(items: List<String>): JSONArray =
        JSONArray().apply { items.forEach { put(it) } }

    fun jsonToStringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList(array.length()) {
            for (i in 0 until array.length()) {
                add(array.optString(i, ""))
            }
        }
    }

    fun stringIntMapToJson(map: Map<String, Int>): JSONObject =
        JSONObject().apply { map.forEach { (k, v) -> put(k, v) } }

    fun jsonToStringIntMap(obj: JSONObject?): Map<String, Int> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<String, Int>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = obj.optInt(k, 0)
        }
        return out
    }

    fun stringLongMapToJson(map: Map<String, Long>): JSONObject =
        JSONObject().apply { map.forEach { (k, v) -> put(k, v) } }

    fun jsonToStringLongMap(obj: JSONObject?): Map<String, Long> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<String, Long>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = obj.optLong(k, 0L)
        }
        return out
    }

    fun stringMapToJson(map: Map<String, String>): JSONObject =
        JSONObject().apply { map.forEach { (k, v) -> put(k, v) } }

    fun jsonToStringMap(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = obj.optString(k, "")
        }
        return out
    }

    fun JSONObject.optNullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    fun JSONObject.optNullableInt(key: String): Int? =
        if (!has(key) || isNull(key)) null else optInt(key)
}

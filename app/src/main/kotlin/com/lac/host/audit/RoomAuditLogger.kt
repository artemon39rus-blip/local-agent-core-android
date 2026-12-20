package com.lac.host.audit

import android.content.Context
import androidx.room.*
import com.lac.core.AuditEntry
import com.lac.core.AuditLogger
import com.lac.core.SCHEMA_VERSION
import com.lac.core.TRUST_MODE

@Entity(tableName = "audit_log")
data class AuditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long,
    val trustMode: String,
    val pluginId: String,
    val action: String,
    val argsHash: String,
    val result: String,
    val approved: Boolean,
    val taskId: String?,
    val stageId: String?,
    val runId: String?,
    val evidenceHash: String?,
)

@Dao
interface AuditDao {
    @Insert suspend fun insert(e: AuditEntity)
    @Query("SELECT * FROM audit_log ORDER BY ts DESC, id DESC LIMIT :n")
    suspend fun latest(n: Int): List<AuditEntity>
}

@Database(entities = [AuditEntity::class], version = SCHEMA_VERSION, exportSchema = false)
abstract class AuditDatabase : RoomDatabase() {
    abstract fun dao(): AuditDao

    companion object {
        fun create(context: Context): AuditDatabase =
            Room.databaseBuilder(context, AuditDatabase::class.java, "lac_audit.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}

class RoomAuditLogger(private val dao: AuditDao) : AuditLogger {
    override suspend fun log(entry: AuditEntry) {
        dao.insert(AuditEntity(
            ts = entry.ts,
            trustMode = entry.trustMode,
            pluginId = entry.pluginId,
            action = entry.action,
            argsHash = entry.argsHash,
            result = entry.result,
            approved = entry.approved,
            taskId = entry.taskId,
            stageId = entry.stageId,
            runId = entry.runId,
            evidenceHash = entry.evidenceHash,
        ))
    }

    override suspend fun latest(limit: Int): List<AuditEntry> =
        dao.latest(limit).map {
            AuditEntry(
                id = it.id,
                ts = it.ts,
                trustMode = it.trustMode,
                pluginId = it.pluginId,
                action = it.action,
                argsHash = it.argsHash,
                result = it.result,
                approved = it.approved,
                taskId = it.taskId,
                stageId = it.stageId,
                runId = it.runId,
                evidenceHash = it.evidenceHash,
            )
        }
}

package com.brickstudy.app.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** 错题文件夹 */
@Entity(tableName = "folders")
data class StudyFolder(@PrimaryKey val name: String)

/** 一道错题。复习状态同时保存两套算法的数据，切换算法时不会丢进度。 */
@Entity(tableName = "mistakes")
data class Mistake(
    @ColumnInfo(defaultValue = "''") val folder: String = "",
    @ColumnInfo(defaultValue = "''") val topic: String = "",
    @ColumnInfo(defaultValue = "''") val question: String = "",
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subject: String,
    /** 图片文件名，用 | 分隔，文件在 filesDir/images/ */
    val images: String,
    /** 错因类别，例如「概念不清」 */
    val reasonType: String,
    /** 自己写的错因说明 */
    val reasonNote: String,
    /** 是否属于低级错误 */
    val careless: Boolean,
    /** 低级错误的具体类型，例如「计算失误」 */
    val carelessType: String,
    /** 要点总结（目前手写，以后可以由 AI 生成） */
    val keyPoints: String,
    /** AI 生成的要点总结，预留 */
    val aiSummary: String = "",
    /** 是否加入复习推送 */
    val inReview: Boolean = true,
    /** 打钩：已掌握，不再推送 */
    val mastered: Boolean = false,
    val masteredAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val lastReviewAt: Long? = null,
    /** 下次复习时间；为 null 表示没有待复习安排 */
    val nextReviewAt: Long? = null,
    val reviewCount: Int = 0,
    /** 艾宾浩斯：当前处于第几轮 */
    val ebStage: Int = 0,
    /** SM-2：连续答对次数 / 当前间隔（天）/ 难度系数 */
    val smReps: Int = 0,
    val smInterval: Double = 0.0,
    val smEase: Double = 2.5,
    /** 星标：重点难点题标记 */
    @ColumnInfo(defaultValue = "0") val starred: Boolean = false,
)

fun Mistake.imageNames(): List<String> = images.split('|').filter { it.isNotBlank() }

@Entity(tableName = "review_logs")
data class ReviewLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mistakeId: Long,
    val reviewedAt: Long,
    /** 0 忘了 1 模糊 2 记得 3 很熟 */
    val rating: Int,
)

@Entity(tableName = "focus_sessions")
data class FocusSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val startAt: Long,
    val plannedMinutes: Int,
    val endAt: Long? = null,
    /** 实际专注的毫秒数（不含暂停） */
    val focusedMs: Long = 0,
    /** RUNNING / DONE / UNLOCKED */
    val status: String = "RUNNING",
    val pausesUsed: Int = 0,
)

@Entity(tableName = "unlock_logs")
data class UnlockLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val time: Long,
    val answer1: String,
    val answer2: String,
    val answer3: String,
    val remainingMs: Long,
)

/** 今日待办 */
@Entity(tableName = "todos")
data class Todo(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val done: Boolean = false,
    /** 属于哪一天（Scheduler.dayStart 的值） */
    val day: Long,
    val createdAt: Long = System.currentTimeMillis(),
)

@Dao
interface TodoDao {
    @Insert suspend fun insert(t: Todo): Long
    @Update suspend fun update(t: Todo)
    @Query("DELETE FROM todos WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM todos WHERE done = 1") suspend fun clearCompleted()

    /** 今天的 + 以前没做完的（自动顺延） */
    @Query("SELECT * FROM todos WHERE day = :today OR (done = 0 AND day < :today) ORDER BY done, createdAt")
    fun observeToday(today: Long): Flow<List<Todo>>
}

@Dao
interface MistakeDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addFolder(folder: StudyFolder): Long
    @Query("SELECT name FROM folders ORDER BY name") fun folders(): Flow<List<String>>
    @Query("DELETE FROM folders WHERE name = :name") suspend fun deleteFolderRow(name: String)
    @Query("UPDATE mistakes SET folder = :newName WHERE folder = :oldName") suspend fun updateMistakeFolder(oldName: String, newName: String)

    @Transaction
    suspend fun renameFolder(oldName: String, newName: String) {
        if (oldName == newName || newName.isBlank()) return
        addFolder(StudyFolder(newName))
        updateMistakeFolder(oldName, newName)
        deleteFolderRow(oldName)
    }

    @Transaction
    suspend fun deleteFolder(name: String) {
        updateMistakeFolder(name, "")
        deleteFolderRow(name)
    }

    @Query("UPDATE mistakes SET folder = :folder WHERE id IN (:ids)") suspend fun moveChunk(ids: List<Long>, folder: String)

    @Transaction
    suspend fun moveToFolder(ids: List<Long>, folder: String) {
        ids.chunked(500).forEach { moveChunk(it, folder) }
    }

    @Query("UPDATE mistakes SET starred = :starred WHERE id = :id")
    suspend fun setStarred(id: Long, starred: Boolean)

    @Query("UPDATE mistakes SET starred = :starred WHERE id IN (:ids)")
    suspend fun setStarredChunk(ids: List<Long>, starred: Boolean)

    @Transaction
    suspend fun setStarredBatch(ids: List<Long>, starred: Boolean) {
        ids.chunked(500).forEach { setStarredChunk(it, starred) }
    }

    @Insert suspend fun insert(m: Mistake): Long
    @Update suspend fun update(m: Mistake)
    @Query("DELETE FROM mistakes WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM review_logs WHERE mistakeId = :id") suspend fun deleteLogs(id: Long)

    @Transaction
    suspend fun deleteWithLogs(id: Long) {
        deleteLogs(id)
        delete(id)
    }

    @Query("DELETE FROM mistakes WHERE id IN (:ids)") suspend fun deleteChunk(ids: List<Long>)
    @Query("DELETE FROM review_logs WHERE mistakeId IN (:ids)") suspend fun deleteLogsChunk(ids: List<Long>)

    @Transaction
    suspend fun deleteBatchWithLogs(ids: List<Long>) {
        ids.chunked(500).forEach {
            deleteLogsChunk(it)
            deleteChunk(it)
        }
    }

    @Query("SELECT * FROM mistakes WHERE id = :id") fun observe(id: Long): Flow<Mistake?>
    @Query("SELECT * FROM mistakes WHERE id = :id") suspend fun get(id: Long): Mistake?

    @Query("SELECT * FROM mistakes ORDER BY createdAt DESC") fun observeAll(): Flow<List<Mistake>>

    @Query("SELECT * FROM mistakes WHERE starred = 1 ORDER BY createdAt DESC")
    fun observeStarred(): Flow<List<Mistake>>

    @Query("SELECT * FROM mistakes WHERE starred = 1 ORDER BY mastered ASC, nextReviewAt ASC, createdAt DESC")
    suspend fun allStarred(): List<Mistake>

    @Query("SELECT * FROM mistakes WHERE careless = 1 ORDER BY createdAt DESC")
    fun observeCareless(): Flow<List<Mistake>>

    @Query("SELECT * FROM mistakes WHERE careless = 1 ORDER BY createdAt DESC LIMIT :n")
    suspend fun recentCareless(n: Int): List<Mistake>

    @Query(
        "SELECT * FROM mistakes WHERE mastered = 0 AND inReview = 1 " +
            "AND nextReviewAt IS NOT NULL AND nextReviewAt <= :now ORDER BY starred DESC, nextReviewAt ASC"
    )
    suspend fun due(now: Long): List<Mistake>

    @Query(
        "SELECT COUNT(*) FROM mistakes WHERE mastered = 0 AND inReview = 1 " +
            "AND nextReviewAt IS NOT NULL AND nextReviewAt <= :now"
    )
    fun observeDueCount(now: Long): Flow<Int>

    @Query("SELECT * FROM mistakes WHERE mastered = 0")
    suspend fun allUnmastered(): List<Mistake>

    @Insert suspend fun insertLog(l: ReviewLog)
    @Query("SELECT * FROM review_logs WHERE reviewedAt >= :since") fun weeklyLogs(since: Long): Flow<List<ReviewLog>>
    @Query("SELECT reviewedAt FROM review_logs WHERE reviewedAt >= :since") fun reviewTimestampsSince(since: Long): Flow<List<Long>>
    @Insert suspend fun insertBatch(rows: List<Mistake>)

    @Query("SELECT * FROM review_logs WHERE mistakeId = :id ORDER BY reviewedAt DESC")
    fun observeLogs(id: Long): Flow<List<ReviewLog>>
}

@Dao
interface FocusDao {
    @Insert suspend fun insert(s: FocusSession): Long
    @Update suspend fun update(s: FocusSession)
    @Query("SELECT * FROM focus_sessions WHERE id = :id") suspend fun get(id: Long): FocusSession?

    @Query("SELECT * FROM focus_sessions ORDER BY startAt DESC LIMIT 50")
    fun observeRecent(): Flow<List<FocusSession>>

    @Query("SELECT * FROM focus_sessions WHERE startAt >= :from ORDER BY startAt")
    fun observeSince(from: Long): Flow<List<FocusSession>>

    @Insert suspend fun insertUnlock(u: UnlockLog)

    @Query("SELECT * FROM unlock_logs ORDER BY time DESC LIMIT 30")
    fun observeUnlocks(): Flow<List<UnlockLog>>
}

@Database(
    entities = [Mistake::class, ReviewLog::class, FocusSession::class, UnlockLog::class, Todo::class, StudyFolder::class],
    version = 5,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun mistakes(): MistakeDao
    abstract fun focus(): FocusDao
    abstract fun todos(): TodoDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        /** v1 → v2：新增待办表，旧数据原样保留 */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `todos` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`text` TEXT NOT NULL, `done` INTEGER NOT NULL, `day` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)"
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE mistakes ADD COLUMN topic TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE mistakes ADD COLUMN question TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS folders (name TEXT NOT NULL PRIMARY KEY)")
                db.execSQL("ALTER TABLE mistakes ADD COLUMN folder TEXT NOT NULL DEFAULT ''")
            }
        }

        /** v4 → v5：错题增加星标字段 */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE mistakes ADD COLUMN starred INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun get(ctx: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(ctx.applicationContext, AppDatabase::class.java, "brick.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .build().also { instance = it }
        }
    }
}

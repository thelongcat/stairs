package com.stairs.habit

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val emoji: String,
    val mini: String,
    val more: String,
    val max: String,
    val reminderEnabled: Boolean = false,
    val reminderMinuteOfDay: Int? = null,
    val createdOn: String,
    @ColumnInfo(defaultValue = "'1970-01-01'") val startDate: String = createdOn,
    val endDate: String? = null,
    val archived: Boolean = false,
    val miniTasksJson: String? = null,
    val moreTasksJson: String? = null,
    val maxTasksJson: String? = null,
    @ColumnInfo(defaultValue = "'ALL'") val miniCondition: String = "ALL",
    @ColumnInfo(defaultValue = "'ALL'") val moreCondition: String = "ALL",
    @ColumnInfo(defaultValue = "'ALL'") val maxCondition: String = "ALL",
    @ColumnInfo(defaultValue = "'#3478F6'") val accentColorHex: String = "#3478F6",
    @ColumnInfo(defaultValue = "0") val sortOrder: Int = 0
)

@Entity(tableName = "schedules", indices = [Index("habitId")])
data class ScheduleEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val habitId: String,
    val effectiveFrom: String,
    /** Exclusive end date; null means this is the current schedule version. */
    val effectiveUntil: String? = null,
    /** DAILY, WEEKLY, EVERY_N_WEEKS, or EVERY_N_MONTHS */
    val frequency: String,
    val interval: Int = 1,
    /** ISO weekday numbers 1..7, comma separated. */
    val weekdays: String = "",
    /** DAY_OF_MONTH, LAST_DAY, or NTH_WEEKDAY */
    val monthlyMode: String = "DAY_OF_MONTH",
    val monthDay: Int = 1,
    val weekdayOrdinal: Int = 1,
    val weekday: Int = 6
)

@Entity(tableName = "daily_logs", indices = [Index(value = ["habitId", "date"], unique = true)])
data class DailyLogEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val habitId: String,
    /** Local calendar date in ISO-8601 format; intentionally not a UTC timestamp. */
    val date: String,
    val level: String,
    val note: String = "",
    @ColumnInfo(defaultValue = "'[]'") val completedTasksJson: String = "[]",
    @ColumnInfo(defaultValue = "''") val taskSnapshotJson: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits WHERE archived = 0 ORDER BY sortOrder, createdOn, id")
    fun activeHabits(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits ORDER BY sortOrder, createdOn, id")
    suspend fun allHabits(): List<HabitEntity>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM habits")
    suspend fun nextHabitSortOrder(): Int

    @Query("UPDATE habits SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateHabitSortOrder(id: String, sortOrder: Int)

    @Query("SELECT * FROM schedules ORDER BY effectiveFrom")
    fun schedules(): Flow<List<ScheduleEntity>>

    @Query("SELECT * FROM schedules WHERE habitId = :habitId ORDER BY effectiveFrom")
    suspend fun schedulesFor(habitId: String): List<ScheduleEntity>

    @Query("SELECT * FROM schedules ORDER BY effectiveFrom")
    suspend fun allSchedules(): List<ScheduleEntity>

    @Query("SELECT * FROM daily_logs ORDER BY date DESC")
    fun logs(): Flow<List<DailyLogEntity>>

    @Query("SELECT * FROM daily_logs")
    suspend fun allLogs(): List<DailyLogEntity>

    @Query("SELECT * FROM daily_logs WHERE habitId = :habitId AND date BETWEEN :fromDate AND :untilDate ORDER BY date")
    suspend fun logsForHabitInRange(habitId: String, fromDate: String, untilDate: String): List<DailyLogEntity>

    @Query("SELECT * FROM daily_logs WHERE habitId = :habitId AND date = :date LIMIT 1")
    suspend fun logFor(habitId: String, date: String): DailyLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putHabit(habit: HabitEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putSchedule(schedule: ScheduleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putLog(log: DailyLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putHabits(habits: List<HabitEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putSchedules(schedules: List<ScheduleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putLogs(logs: List<DailyLogEntity>)

    @Query("UPDATE schedules SET effectiveUntil = :date WHERE id = :id")
    suspend fun closeSchedule(id: String, date: String)

    @Query("DELETE FROM schedules WHERE habitId IN (:habitIds)")
    suspend fun clearSchedulesFor(habitIds: List<String>)

    @Query("UPDATE habits SET archived = 1 WHERE id = :id")
    suspend fun archiveHabit(id: String)

    @Query("DELETE FROM daily_logs")
    suspend fun clearLogs()

    @Query("DELETE FROM schedules")
    suspend fun clearSchedules()

    @Query("DELETE FROM habits")
    suspend fun clearHabits()

    @Transaction
    suspend fun replaceAll(habits: List<HabitEntity>, schedules: List<ScheduleEntity>, logs: List<DailyLogEntity>) {
        clearLogs(); clearSchedules(); clearHabits()
        putHabits(habits); putSchedules(schedules); putLogs(logs)
    }
}

@Database(entities = [HabitEntity::class, ScheduleEntity::class, DailyLogEntity::class], version = 5, exportSchema = false)
abstract class HabitDatabase : RoomDatabase() {
    abstract fun dao(): HabitDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE habits ADD COLUMN miniTasksJson TEXT")
                db.execSQL("ALTER TABLE habits ADD COLUMN moreTasksJson TEXT")
                db.execSQL("ALTER TABLE habits ADD COLUMN maxTasksJson TEXT")
                db.execSQL("ALTER TABLE habits ADD COLUMN miniCondition TEXT NOT NULL DEFAULT 'ALL'")
                db.execSQL("ALTER TABLE habits ADD COLUMN moreCondition TEXT NOT NULL DEFAULT 'ALL'")
                db.execSQL("ALTER TABLE habits ADD COLUMN maxCondition TEXT NOT NULL DEFAULT 'ALL'")
                db.execSQL("ALTER TABLE daily_logs ADD COLUMN completedTasksJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE daily_logs ADD COLUMN taskSnapshotJson TEXT NOT NULL DEFAULT ''")
            }
        }
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE habits ADD COLUMN accentColorHex TEXT NOT NULL DEFAULT '#3478F6'")
            }
        }
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE habits ADD COLUMN startDate TEXT NOT NULL DEFAULT '1970-01-01'")
                db.execSQL("UPDATE habits SET startDate = createdOn")
                db.execSQL("ALTER TABLE habits ADD COLUMN endDate TEXT")
            }
        }
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE habits ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
            }
        }
        @Volatile private var instance: HabitDatabase? = null
        fun get(context: Context): HabitDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, HabitDatabase::class.java, "stairs.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build().also { instance = it }
        }
    }
}

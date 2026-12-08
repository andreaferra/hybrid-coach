package it.andreaferra.hybridcoach.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** Una riga = un esercizio fatto in un giorno (es. squat 4x6 a 100 kg). */
@Entity(tableName = "gym_entries")
data class GymEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val exercise: String,
    val sets: Int,
    val reps: Int,
    val weightKg: Double?,
    val rpe: Int? = null,
)

@Dao
interface GymDao {
    @Query("SELECT * FROM gym_entries ORDER BY epochDay DESC, id DESC")
    fun observeAll(): Flow<List<GymEntry>>

    @Query("SELECT * FROM gym_entries WHERE epochDay >= :fromEpochDay ORDER BY epochDay, id")
    suspend fun since(fromEpochDay: Long): List<GymEntry>

    @Insert
    suspend fun insert(entry: GymEntry)

    @Delete
    suspend fun delete(entry: GymEntry)
}

/**
 * Attività inserita a mano (es. uscita senza Garmin, corsa, nuoto).
 * [kind]: "RIDE", "STRENGTH" o "OTHER". [startMinute]: minuti dalla mezzanotte, facoltativo
 * (serve a riconoscere un doppione se la stessa attività arriva anche da un'altra fonte).
 */
@Entity(tableName = "manual_activities")
data class ManualActivity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val startMinute: Int?,
    val kind: String,
    val title: String,
    val durationMin: Int,
    val distanceKm: Double?,
    val rpe: Int?,
)

@Dao
interface ManualActivityDao {
    @Query("SELECT * FROM manual_activities ORDER BY epochDay DESC, startMinute DESC, id DESC")
    fun observeAll(): Flow<List<ManualActivity>>

    @Query("SELECT * FROM manual_activities WHERE epochDay >= :fromEpochDay")
    suspend fun since(fromEpochDay: Long): List<ManualActivity>

    @Insert
    suspend fun insert(a: ManualActivity)

    @Delete
    suspend fun delete(a: ManualActivity)
}

/** v1 → v2: aggiunge la tabella delle attività manuali; i dati della palestra restano. */
private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS manual_activities (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                epochDay INTEGER NOT NULL,
                startMinute INTEGER,
                kind TEXT NOT NULL,
                title TEXT NOT NULL,
                durationMin INTEGER NOT NULL,
                distanceKm REAL,
                rpe INTEGER
            )"""
        )
    }
}

@Database(entities = [GymEntry::class, ManualActivity::class], version = 2, exportSchema = false)
abstract class GymDatabase : RoomDatabase() {
    abstract fun gymDao(): GymDao
    abstract fun manualActivityDao(): ManualActivityDao

    companion object {
        @Volatile private var instance: GymDatabase? = null

        fun get(context: Context): GymDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, GymDatabase::class.java, "gym.db")
                .addMigrations(MIGRATION_1_2)
                .build()
                .also { instance = it }
        }
    }
}

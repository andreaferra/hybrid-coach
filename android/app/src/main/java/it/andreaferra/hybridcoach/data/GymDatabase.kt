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

@Database(entities = [GymEntry::class], version = 1, exportSchema = false)
abstract class GymDatabase : RoomDatabase() {
    abstract fun gymDao(): GymDao

    companion object {
        @Volatile private var instance: GymDatabase? = null

        fun get(context: Context): GymDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, GymDatabase::class.java, "gym.db")
                .build()
                .also { instance = it }
        }
    }
}

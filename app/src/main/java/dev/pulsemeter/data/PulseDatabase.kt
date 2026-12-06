package dev.pulsemeter.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import android.content.Context
import javax.inject.Singleton

@Entity(tableName = "firewall_rules")
data class FirewallRule(
    @PrimaryKey val packageName: String,
    val blockWifi: Boolean = false,
    val blockMobile: Boolean = false,
    val blockBackgroundOnly: Boolean = false,
    val dailyLimitBytes: Long? = null,
    val weeklyLimitBytes: Long? = null,
    val monthlyLimitBytes: Long? = null,
    val customWindowStart: Long? = null,
    val customWindowEnd: Long? = null,
    val temporaryPassUntil: Long? = null
)

@Entity(tableName = "usage_sessions")
data class UsageSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long? = null,
    val network: String,
    val rxBytes: Long = 0,
    val txBytes: Long = 0
)

@Dao
interface FirewallDao {
    @Query("SELECT * FROM firewall_rules") suspend fun rules(): List<FirewallRule>
    @Query("SELECT * FROM firewall_rules WHERE packageName = :packageName LIMIT 1") suspend fun rule(packageName: String): FirewallRule?
    @Upsert suspend fun upsert(rule: FirewallRule)
    @Query("DELETE FROM firewall_rules WHERE packageName = :packageName") suspend fun delete(packageName: String)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addSession(session: UsageSession): Long
    @Query("SELECT * FROM usage_sessions WHERE startedAt >= :from AND startedAt < :until ORDER BY startedAt") suspend fun sessions(from: Long, until: Long): List<UsageSession>
}

@Database(entities = [FirewallRule::class, UsageSession::class], version = 1, exportSchema = true)
abstract class PulseDatabase : RoomDatabase() { abstract fun firewallDao(): FirewallDao }

@Module
@InstallIn(SingletonComponent::class)
object StorageModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): PulseDatabase =
        androidx.room.Room.databaseBuilder(context, PulseDatabase::class.java, "pulse-local.db").build()

    @Provides fun dao(database: PulseDatabase): FirewallDao = database.firewallDao()
}

package dev.pulsemeter.data

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Process
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UsageRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private val manager = context.getSystemService(NetworkStatsManager::class.java)

    fun hasUsageAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    }

    suspend fun dailyUsage(): List<UsageTotal> = withContext(Dispatchers.IO) {
        val start = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        queryTotals(start, System.currentTimeMillis())
    }

    suspend fun monthlyUsage(): List<UsageTotal> = withContext(Dispatchers.IO) {
        val start = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        queryTotals(start, System.currentTimeMillis())
    }

    private fun queryTotals(start: Long, end: Long): List<UsageTotal> {
        if (!hasUsageAccess()) return emptyList()
        return listOf(
            UsageTotal("Mobile", NetworkStats.Bucket.DEFAULT_NETWORK_ALL, querySummary(ConnectivityManager.TYPE_MOBILE, start, end)),
            UsageTotal("Wi-Fi", NetworkStats.Bucket.DEFAULT_NETWORK_ALL, querySummary(ConnectivityManager.TYPE_WIFI, start, end))
        )
    }

    private fun querySummary(type: Int, start: Long, end: Long): Long = try {
        manager.querySummaryForDevice(type, null, start, end)?.let { it.rxBytes + it.txBytes } ?: 0L
    } catch (_: SecurityException) { 0L }

    suspend fun perAppUsage(start: Long, end: Long): List<AppNetworkUsage> = withContext(Dispatchers.IO) {
        if (!hasUsageAccess()) return@withContext emptyList()
        val packages = context.packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
        packages.mapNotNull { app ->
            val mobile = queryUid(ConnectivityManager.TYPE_MOBILE, app.uid, start, end)
            val wifi = queryUid(ConnectivityManager.TYPE_WIFI, app.uid, start, end)
            if (mobile.total + wifi.total == 0L) null else AppNetworkUsage(
                packageName = app.packageName,
                label = context.packageManager.getApplicationLabel(app).toString(),
                mobileRx = mobile.rx, mobileTx = mobile.tx, wifiRx = wifi.rx, wifiTx = wifi.tx,
                foregroundBytes = mobile.foreground + wifi.foreground,
                backgroundBytes = mobile.background + wifi.background
            )
        }.sortedByDescending { it.mobileRx + it.mobileTx + it.wifiRx + it.wifiTx }
    }

    private fun queryUid(type: Int, uid: Int, start: Long, end: Long): UidUsage = try {
        val stats = manager.queryDetailsForUid(type, null, start, end, uid)
        var rx = 0L; var tx = 0L; var fg = 0L; var bg = 0L
        val bucket = NetworkStats.Bucket()
        while (stats.hasNextBucket()) {
            stats.getNextBucket(bucket)
            val total = bucket.rxBytes + bucket.txBytes
            rx += bucket.rxBytes; tx += bucket.txBytes
            if (bucket.state == NetworkStats.Bucket.STATE_FOREGROUND) fg += total else bg += total
        }
        stats.close()
        UidUsage(rx, tx, fg, bg)
    } catch (_: Exception) { UidUsage() }

    private data class UidUsage(val rx: Long = 0, val tx: Long = 0, val foreground: Long = 0, val background: Long = 0) { val total get() = rx + tx }
}

data class UsageTotal(val network: String, val networkType: Int, val bytes: Long)
data class AppNetworkUsage(
    val packageName: String, val label: String,
    val mobileRx: Long, val mobileTx: Long, val wifiRx: Long, val wifiTx: Long,
    val foregroundBytes: Long, val backgroundBytes: Long
)

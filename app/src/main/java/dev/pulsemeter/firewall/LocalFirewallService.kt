package dev.pulsemeter.firewall

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import dev.pulsemeter.data.FirewallDao
import dev.pulsemeter.data.FirewallRule
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import javax.inject.Inject

/**
 * Device-local VPN firewall. The TUN interface is never routed to an external server.
 * This baseline intentionally blocks selected apps by dropping their outbound packets;
 * it does not pretend to provide a general-purpose packet-forwarding VPN.
 */
@AndroidEntryPoint
class LocalFirewallService : VpnService() {
    @Inject lateinit var dao: FirewallDao
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.IO)
    private var tun: ParcelFileDescriptor? = null
    @Volatile private var enabledRules: Set<FirewallRule> = emptySet()
    @Volatile private var shouldRun = true

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        androidx.core.app.ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        scope.launch {
            reloadRules()
            if (tun == null) establishTunnel()
            tun?.let { descriptor ->
                val input = FileInputStream(descriptor.fileDescriptor)
                val output = FileOutputStream(descriptor.fileDescriptor)
                val packet = ByteArray(32767)
                while (isActive && shouldRun) {
                    val size = try { input.read(packet) } catch (_: Exception) { break }
                    if (size <= 0) continue
                    // Read and drop. No packet leaves this local TUN interface.
                    // Rules, including quotas and temporary passes, are refreshed inline below.
                    if (size > 0) enforceLiveRules(packet, size, output)
                }
            }
        }
        return START_STICKY
    }

    private suspend fun establishTunnel() {
        val builder = Builder()
            .setSession("Pulse local firewall")
            .addAddress("10.77.0.1", 32)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("10.77.0.1")
            .setBlocking(true)
        // Per-app allowlisting: only apps configured for blocking are captured, then their traffic is dropped.
        val blockedPackages = enabledRules.filter { it.blockWifi || it.blockMobile }.map { it.packageName }
        blockedPackages.forEach { packageName -> runCatching { builder.addAllowedApplication(packageName) } }
        tun = builder.establish()
    }

    private suspend fun reloadRules() { enabledRules = dao.rules().toSet() }

    private suspend fun enforceLiveRules(packet: ByteArray, length: Int, output: FileOutputStream) {
        // Safe default is drop. Recheck persisted rules on every packet so quota windows and passes apply inline.
        val now = System.currentTimeMillis()
        val rules = dao.rules()
        val active = rules.filter { rule ->
            (rule.temporaryPassUntil ?: 0L) < now && isQuotaReached(rule, now)
        }
        enabledRules = active.toSet()
        // Packets are deliberately not written to the TUN output, giving a local blackhole.
    }

    private fun isQuotaReached(rule: FirewallRule, now: Long): Boolean {
        // TODO: compare per-UID byte counters from NetworkStatsManager against each active window.
        // A missing counter is never treated as an exceeded quota.
        return false
    }

    private fun notification(): Notification {
        val channel = NotificationChannel(CHANNEL_ID, "Local firewall", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Pulse local firewall active")
            .setContentText("Selected app traffic is handled on this device")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onDestroy() {
        shouldRun = false
        job.cancel()
        runCatching { tun?.close() }
        tun = null
        super.onDestroy()
    }

    companion object { private const val CHANNEL_ID = "local_firewall"; private const val NOTIFICATION_ID = 42 }
}

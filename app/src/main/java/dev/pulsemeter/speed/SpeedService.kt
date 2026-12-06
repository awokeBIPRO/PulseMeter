package dev.pulsemeter.speed

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.graphics.drawable.IconCompat
import dev.pulsemeter.MainActivity
import dev.pulsemeter.R
import kotlinx.coroutines.*

/** A device-local speed indicator. Start only from a visible activity or a valid exemption. */
class SpeedService : Service() {
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.Default)
    private lateinit var connectivity: ConnectivityManager
    @Volatile private var paused = false
    private var screenOn = true
    private var networkAvailable = false
    private var registered = false
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOn = intent.action == Intent.ACTION_SCREEN_ON
            if (!screenOn) update(0L, 0L)
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            networkAvailable = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
        override fun onLost(network: Network) { networkAvailable = false; update(0L, 0L) }
        override fun onAvailable(network: Network) { networkAvailable = true }
    }

    override fun onCreate() {
        super.onCreate()
        connectivity = getSystemService(ConnectivityManager::class.java)
        networkAvailable = connectivity.activeNetwork?.let { network ->
            connectivity.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        } ?: false
        val filter = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(screenReceiver, filter)
        registered = true
        connectivity.registerDefaultNetworkCallback(networkCallback)
        createChannel()
        startForegroundCompat(notification("0 B/s", "0 B/s"))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        if (intent?.action == ACTION_PAUSE) { paused = !paused; update(0L, 0L); return START_STICKY }
        scope.launch {
            var rx = android.net.TrafficStats.getTotalRxBytes()
            var tx = android.net.TrafficStats.getTotalTxBytes()
            while (isActive) {
                delay(1_000)
                if (!screenOn || !networkAvailable || paused) continue
                val nextRx = android.net.TrafficStats.getTotalRxBytes()
                val nextTx = android.net.TrafficStats.getTotalTxBytes()
                val down = if (rx < 0 || nextRx < rx) 0 else nextRx - rx
                val up = if (tx < 0 || nextTx < tx) 0 else nextTx - tx
                rx = nextRx; tx = nextTx
                update(down, up)
            }
        }
        return START_STICKY
    }

    private fun update(down: Long, up: Long) {
        val d = formatRate(down); val u = formatRate(up)
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, notification(d, u))
    }

    private fun formatRate(bytes: Long): String = when {
        bytes >= 1_000_000 -> String.format(java.util.Locale.US, "%.1f MB/s", bytes / 1_000_000.0)
        bytes >= 1_000 -> String.format(java.util.Locale.US, "%.0f KB/s", bytes / 1_000.0)
        else -> "$bytes B/s"
    }

    private fun notification(download: String, upload: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val pause = PendingIntent.getService(this, 1, Intent(this, SpeedService::class.java).setAction(ACTION_PAUSE), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 2, Intent(this, SpeedService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val visibleRate = if (paused) "Paused" else download
        val icon = IconCompat.createWithBitmap(makeSpeedIcon(visibleRate))
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(icon)
            .setContentTitle("↓ $download    ↑ $upload")
            .setContentText("Live network speed · device-local tracking")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(if (paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause, if (paused) "Resume" else "Pause", pause)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stop)
            .build()
    }

    private fun makeSpeedIcon(rate: String): Bitmap {
        val bitmap = Bitmap.createBitmap(96, 48, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 25f; typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD) }
        val compact = when {
            rate.contains("MB/s") -> rate.substringBefore(" ") + "M"
            rate.contains("KB/s") -> rate.substringBefore(" ") + "K"
            else -> rate.substringBefore(" ")
        }
        canvas.drawText(compact.take(5), 1f, 34f, paint)
        return bitmap
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else startForeground(NOTIFICATION_ID, notification)
    }

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Live speed meter", NotificationManager.IMPORTANCE_LOW).apply { description = "Persistent live network throughput" }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onDestroy() {
        job.cancel()
        if (registered) unregisterReceiver(screenReceiver)
        runCatching { connectivity.unregisterNetworkCallback(networkCallback) }
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "dev.pulsemeter.speed.STOP"
        const val ACTION_PAUSE = "dev.pulsemeter.speed.PAUSE"
        private const val CHANNEL_ID = "speed_meter"
        private const val NOTIFICATION_ID = 41
        fun start(context: Context) {
            val intent = Intent(context, SpeedService::class.java)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
        }
    }
}

object BackgroundPermissionHelper {
    fun isIgnoringBatteryOptimizations(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    fun isBackgroundRestricted(context: Context): Boolean =
        context.getSystemService(ActivityManager::class.java).isBackgroundRestricted

    /** Launch only in response to a user action from a visible Activity. */
    fun requestUnrestrictedBattery(context: Context) {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply { data = android.net.Uri.parse("package:${context.packageName}") }
        context.startActivity(intent)
    }

    fun appBatterySettings(context: Context) {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}")))
    }
}

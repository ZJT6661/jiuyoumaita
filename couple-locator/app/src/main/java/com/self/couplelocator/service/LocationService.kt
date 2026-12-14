package com.self.couplelocator.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.self.couplelocator.MainActivity
import com.self.couplelocator.R
import com.self.couplelocator.data.AppState
import com.self.couplelocator.data.Config
import com.self.couplelocator.data.ConfigStore
import com.self.couplelocator.data.Crypto
import com.self.couplelocator.data.MqttSync
import com.self.couplelocator.data.Snapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class LocationService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var store: ConfigStore
    private lateinit var locationManager: LocationManager
    private var loopJob: Job? = null
    private var updatesStarted = false

    private var mqtt: MqttSync? = null
    private var mqttSignature = ""
    private var linkState = "未连接"
    private var lastEvent = "等待启动"
    private var lastPublishAt = 0L
    private var lastPublishedTs = -1L

    private val listener = LocationListener { location -> publishLocation(location) }

    override fun onCreate() {
        super.onCreate()
        store = ConfigStore(this)
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        createChannel()
        startInForeground("正在与 ${store.load().peerName} 同步位置")
        AppState.running.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                store.setSharing(false)
                AppState.status.value = "正在停止…"
                scope.launch {
                    publishStopped()
                    stopEverything()
                }
                return START_NOT_STICKY
            }

            ACTION_SYNC_NOW -> scope.launch { tick() }
        }
        startLocationUpdates()
        startLoop()
        return START_STICKY
    }

    private fun startLocationUpdates() {
        if (updatesStarted) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            AppState.status.value = "缺少定位权限，无法共享"
            return
        }
        try {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER, 30_000L, 30f, listener, Looper.getMainLooper()
                )
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER, 60_000L, 100f, listener, Looper.getMainLooper()
                )
            }
            updatesStarted = true
            val last = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            last?.let { publishLocation(it) }
        } catch (e: SecurityException) {
            AppState.status.value = "定位权限被拒绝"
        }
    }

    private fun publishLocation(location: Location) {
        val cfg = store.load()
        val snapshot = Snapshot(
            name = cfg.myName,
            lat = location.latitude,
            lng = location.longitude,
            acc = if (location.hasAccuracy()) location.accuracy else null,
            ts = System.currentTimeMillis(),
            battery = batteryLevel(),
            sharing = true
        )
        AppState.me.value = snapshot
    }

    private fun startLoop() {
        if (loopJob?.isActive == true) return
        loopJob = scope.launch {
            while (isActive) {
                try {
                    tick()
                } catch (e: Exception) {
                    lastEvent = "异常：${e.message}"
                    refreshStatus()
                }
                delay(5_000)
            }
        }
    }

    private fun tick() {
        val cfg = store.load()
        if (!cfg.ready) {
            AppState.status.value = "请先完成配对设置"
            return
        }
        val sync = ensureConnection(cfg)
        if (sync == null) {
            refreshStatus()
            return
        }

        val mine = AppState.me.value
        val now = System.currentTimeMillis()
        val changed = mine != null && mine.ts != lastPublishedTs
        val due = changed && now - lastPublishAt > 8_000
        val heartbeat = mine != null && now - lastPublishAt > 30_000
        if (mine != null && (due || heartbeat)) {
            val payload = Crypto.encrypt(mine.toJson(), cfg.pairCode, cfg.salt)
            val ok = sync.publish(payload)
            lastPublishAt = now
            lastPublishedTs = mine.ts
            lastEvent = if (ok) "已发送位置" else "发送失败，检查网络"
            refreshStatus()
        }
    }

    private fun ensureConnection(cfg: Config): MqttSync? {
        val signature = "${cfg.broker}|${cfg.pairCode}|${cfg.role}"
        val existing = mqtt
        if (existing != null && mqttSignature == signature) {
            return existing
        }
        existing?.close()
        val sync = MqttSync(cfg.broker, cfg.pairCode, cfg.role)
        val connected = sync.connect(
            onMessage = { raw ->
                val plain = Crypto.decrypt(raw, cfg.pairCode, cfg.salt)
                val peer = plain?.let { Snapshot.fromJson(it) }
                if (peer == null) {
                    lastEvent = "收到数据但解密失败，配对码不一致"
                } else {
                    AppState.peer.value = peer
                    AppState.lastSync.value = System.currentTimeMillis()
                    lastEvent = "已收到对方位置"
                }
                refreshStatus()
            },
            onState = { state ->
                linkState = state
                refreshStatus()
            }
        )
        if (!connected) {
            linkState = "未连接"
            return null
        }
        mqtt = sync
        mqttSignature = signature
        return sync
    }

    private fun refreshStatus() {
        AppState.status.value = "连接：$linkState\n$lastEvent"
    }

    private fun publishStopped() {
        val cfg = store.load()
        if (!cfg.ready) return
        val sync = mqtt ?: return
        val stopped = Snapshot(
            name = cfg.myName,
            lat = null,
            lng = null,
            acc = null,
            ts = System.currentTimeMillis(),
            battery = null,
            sharing = false
        )
        runCatching {
            sync.publish(Crypto.encrypt(stopped.toJson(), cfg.pairCode, cfg.salt))
        }
        runCatching { sync.close() }
        mqtt = null
        mqttSignature = ""
    }

    private fun stopEverything() {
        runCatching { locationManager.removeUpdates(listener) }
        updatesStarted = false
        loopJob?.cancel()
        runCatching { mqtt?.close() }
        mqtt = null
        mqttSignature = ""
        AppState.running.value = false
        AppState.status.value = "已停止共享"
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun batteryLevel(): Int? {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) level * 100 / scale else null
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "位置共享",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "共享位置期间的常驻通知"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun startInForeground(text: String) {
        val notification = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LocationService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_location)
            .setContentTitle("位置共享中")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, "停止共享", stopIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onDestroy() {
        runCatching { locationManager.removeUpdates(listener) }
        loopJob?.cancel()
        runCatching { mqtt?.close() }
        scope.cancel()
        AppState.running.value = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val ACTION_START = "com.self.couplelocator.START"
        private const val ACTION_STOP = "com.self.couplelocator.STOP"
        private const val ACTION_SYNC_NOW = "com.self.couplelocator.SYNC"
        private const val CHANNEL_ID = "location_sharing"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, LocationService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, LocationService::class.java).setAction(ACTION_STOP)
                )
            }
        }

        fun syncNow(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, LocationService::class.java).setAction(ACTION_SYNC_NOW)
                )
            }
        }
    }
}

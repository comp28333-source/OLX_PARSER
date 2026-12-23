package com.parser.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.parser.R
import com.parser.config.ConfigManager
import com.parser.telegram.TelegramBotController
import com.parser.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MonitorForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var engine: MonitorEngine
    private var monitorJob: Job? = null
    private var tgJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        engine = MonitorEngine.getInstance(this)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                engine.setServiceRunning(false, null)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SCAN_NOW -> {
                startForegroundCompat("Выполняется ручное сканирование...")
                scope.launch {
                    engine.runScanCycle()
                    updateFgNotification()
                }
                return START_STICKY
            }
        }

        startForegroundCompat("Мониторинг активен")
        engine.setServiceRunning(true)

        if (monitorJob?.isActive != true) {
            monitorJob = scope.launch {
                while (isActive) {
                    updateFgNotification("Идёт проверка объявлений...")
                    val deals = engine.runScanCycle()
                    val mins = engine.configManager.current.globalSettings.checkIntervalMinutes.coerceAtLeast(1)
                    val waitMs = mins * 60_000L
                    engine.updateNextScan(System.currentTimeMillis() + waitMs)
                    updateFgNotification("След. проверка через $mins мин • Найдено: $deals")
                    delay(waitMs)
                }
            }
        }

        if (tgJob?.isActive != true) {
            val tgController = TelegramBotController(
                engine.configManager, engine.db, engine.telegramNotifier
            ) { engine.status.value.lastScanAt }
            tgJob = scope.launch { tgController.runPollingLoop() }
        }

        return START_STICKY
    }

    private fun startForegroundCompat(text: String) {
        val n = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(FG_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(FG_ID, n)
        }
    }

    private fun updateFgNotification(text: String = "Мониторинг активен") {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(FG_ID, buildNotification(text))
    }

    private fun buildNotification(text: String): Notification {
        val openPi = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val scanPi = PendingIntent.getService(
            this, 2, Intent(this, MonitorForegroundService::class.java).setAction(ACTION_SCAN_NOW),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPi = PendingIntent.getService(
            this, 3, Intent(this, MonitorForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CH_FG)
            .setSmallIcon(R.drawable.ic_launcher_logo)
            .setContentTitle("О-Парсер • Фоновый монитор")
            .setContentText(text)
            .setContentIntent(openPi)
            .setOngoing(true)
            .addAction(0, "Скан сейчас", scanPi)
            .addAction(0, "Стоп", stopPi)
            .build()
    }

    private fun createChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CH_FG, "Фоновый мониторинг", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onDestroy() {
        engine.setServiceRunning(false, null)
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CH_FG = "olx_fg_monitor"
        const val FG_ID = 4040
        const val ACTION_START = "com.parser.ACTION_START"
        const val ACTION_STOP = "com.parser.ACTION_STOP"
        const val ACTION_SCAN_NOW = "com.parser.ACTION_SCAN_NOW"

        fun start(context: Context) {
            val i = Intent(context, MonitorForegroundService::class.java).setAction(ACTION_START)
            context.startForegroundService(i)
        }

        fun stop(context: Context) {
            val i = Intent(context, MonitorForegroundService::class.java).setAction(ACTION_STOP)
            context.startService(i)
        }

        fun scanNow(context: Context) {
            val i = Intent(context, MonitorForegroundService::class.java).setAction(ACTION_SCAN_NOW)
            context.startForegroundService(i)
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            if (ConfigManager.getInstance(context).current.globalSettings.autoStartOnBoot) {
                MonitorForegroundService.start(context)
            }
        }
    }
}

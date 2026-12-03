package com.gozuin.maze.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.gozuin.maze.MainActivity
import com.gozuin.maze.R
import com.gozuin.maze.automation.BattleSignal
import com.gozuin.maze.automation.MainLoop
import com.gozuin.maze.automation.SkipWatcher
import com.gozuin.maze.capture.CaptureController
import com.gozuin.maze.capture.FrameStore
import com.gozuin.maze.util.AutomationLog
import com.gozuin.maze.vision.TemplateRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class AutomationService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val frameStore = FrameStore()
    private val battleSignal = BattleSignal()
    private val paused = AtomicBoolean(false)
    private var projection: MediaProjection? = null
    private var captureController: CaptureController? = null
    private var mainJob: Job? = null
    private var skipJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAutomation()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_PAUSE -> {
                paused.set(!paused.get())
                updateNotification()
                AutomationLog.add(if (paused.get()) "已暂停" else "已继续")
                return START_STICKY
            }
            ACTION_START -> startAutomation(intent)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopAutomation()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startAutomation(intent: Intent) {
        if (projection != null) return
        startForegroundCompat()
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val data = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        } ?: run {
            AutomationLog.add("启动失败: 缺少 MediaProjection 数据")
            stopSelf()
            return
        }

        val manager = getSystemService(MediaProjectionManager::class.java)
        val mediaProjection = manager.getMediaProjection(resultCode, data)
        projection = mediaProjection
        mediaProjection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                AutomationLog.add("系统停止屏幕投影")
                stopSelf()
            }
        }, null)

        val repository = TemplateRepository(applicationContext)
        captureController = CaptureController(applicationContext, mediaProjection, frameStore).also {
            it.start()
        }
        val mainLoop = MainLoop(
            applicationContext,
            frameStore,
            repository,
            battleSignal,
            paused::get
        )
        val skipWatcher = SkipWatcher(
            frameStore,
            repository,
            battleSignal,
            paused::get
        )
        mainJob = serviceScope.launch { mainLoop.run() }
        skipJob = serviceScope.launch { skipWatcher.run() }
        AutomationLog.add("自动化服务启动")
    }

    private fun stopAutomation() {
        battleSignal.disarm()
        mainJob?.cancel()
        skipJob?.cancel()
        mainJob = null
        skipJob = null
        captureController?.stop()
        captureController = null
        runCatching { projection?.stop() }
        projection = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        AutomationLog.add("自动化服务已停止")
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val toggleIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AutomationService::class.java).setAction(ACTION_TOGGLE_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, AutomationService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("少女庭园迷宫冒险")
            .setContentText(if (paused.get()) "已暂停" else "迷宫循环运行中")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, if (paused.get()) "继续" else "暂停", toggleIntent)
            .addAction(0, "停止", stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "自动化运行状态",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "显示截图与点击自动化状态"
            enableLights(false)
            lightColor = Color.TRANSPARENT
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "maze-automation"
        private const val NOTIFICATION_ID = 4101
        private const val ACTION_START = "com.gozuin.maze.action.START"
        private const val ACTION_STOP = "com.gozuin.maze.action.STOP"
        private const val ACTION_TOGGLE_PAUSE = "com.gozuin.maze.action.TOGGLE_PAUSE"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, AutomationService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, AutomationService::class.java).setAction(ACTION_STOP)
            )
        }
    }
}


package com.example.alarmclock.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.alarmclock.AlarmApplication
import com.example.alarmclock.R
import com.example.alarmclock.ui.FloatingTimerView
import com.example.alarmclock.ui.MainActivity
import com.example.alarmclock.util.TimerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 悬浮计时小窗。
 *
 * - 用前台服务托管，进程优先级高，倒计时不容易被系统回收；
 * - 窗口是 TYPE_APPLICATION_OVERLAY，半透明、可拖动、点一下回到 App；
 * - App 自己在前台时不挂窗口（主界面已有整圈倒计时，别挡按钮），退到后台立刻出现；
 * - 没有倒计时在跑的时候当小挂钟显示当前时刻，不至于挂一块黑圆在屏幕上。
 */
class FloatingTimerService : Service() {

    companion object {
        private const val TAG = "FloatingTimer"

        const val ACTION_START = "com.example.alarmclock.FLOATING_START"
        const val ACTION_STOP = "com.example.alarmclock.FLOATING_STOP"
        const val ACTION_HOST_FOREGROUND = "com.example.alarmclock.FLOATING_HOST_FOREGROUND"
        const val ACTION_HOST_BACKGROUND = "com.example.alarmclock.FLOATING_HOST_BACKGROUND"

        private const val CHANNEL_ID = "floating_timer"
        private const val NOTIFICATION_ID = 2002
        private const val PREFS = "floating_window"
        private const val KEY_X = "x"
        private const val KEY_Y = "y"

        /** 服务是否活着。Activity 用它判断要不要发前后台指令，避免白起一个服务。 */
        @Volatile
        var isRunning: Boolean = false
            private set

        fun canDrawOverlays(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

        fun start(context: Context) {
            if (!canDrawOverlays(context)) return
            val intent = Intent(context, FloatingTimerService::class.java).setAction(ACTION_START)
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { Log.e(TAG, "启动悬浮窗服务失败", it) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingTimerService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
                .onFailure { Log.e(TAG, "停止悬浮窗服务失败", it) }
        }

        /** App 回到前台就把小窗收起来，退到后台再挂出来。 */
        fun setHostInForeground(context: Context, foreground: Boolean) {
            if (!isRunning) return
            val action = if (foreground) ACTION_HOST_FOREGROUND else ACTION_HOST_BACKGROUND
            val intent = Intent(context, FloatingTimerService::class.java).setAction(action)
            runCatching { context.startService(intent) }
                .onFailure { Log.e(TAG, "切换悬浮窗可见性失败", it) }
        }

        private fun hostInForeground(): Boolean =
            ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loopJob: Job? = null
    private var windowManager: WindowManager? = null

    /** 视图常驻，只是按前后台决定加不加入 WindowManager（viewport 不能只是 GONE，否则会吞触摸）。 */
    private var overlayView: FloatingTimerView? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var overlayAttached = false

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        ensureChannel()
        goForeground()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                persistEnabled(false)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_HOST_FOREGROUND -> detachOverlay()

            ACTION_HOST_BACKGROUND -> attachOverlay()

            else -> {
                syncOverlay()
                startLoop()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isRunning = false
        loopJob?.cancel()
        loopJob = null
        detachOverlay()
        overlayView = null
        overlayParams = null
        scope.cancel()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- 悬浮窗

    private fun syncOverlay() {
        if (hostInForeground()) detachOverlay() else attachOverlay()
    }

    private fun attachOverlay() {
        if (overlayAttached) return
        if (!canDrawOverlays(this)) {
            Log.w(TAG, "没有悬浮窗权限，退出服务")
            stopSelf()
            return
        }

        val view = overlayView ?: FloatingTimerView(this).apply {
            onClick = { openApp() }
            onPositionChanged = { x, y -> savePosition(x, y) }
            render(TimerEngine.state.value, System.currentTimeMillis())
        }.also { overlayView = it }

        val params = overlayParams ?: buildParams(view).also { overlayParams = it }

        val added = runCatching { windowManager?.addView(view, params) }.isSuccess
        if (!added) {
            Log.e(TAG, "添加悬浮窗失败（可能权限被回收）")
            stopSelf()
            return
        }
        overlayAttached = true
        startLoop()
    }

    private fun detachOverlay() {
        if (!overlayAttached) return
        overlayParams?.let { savePosition(it.x, it.y) }
        overlayView?.let { view -> runCatching { windowManager?.removeView(view) } }
        overlayAttached = false
    }

    private fun buildParams(view: FloatingTimerView): WindowManager.LayoutParams {
        val size = view.windowSizePx
        val metrics = resources.displayMetrics
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val defaultX = metrics.widthPixels - size - (12 * metrics.density).toInt()
        val defaultY = (metrics.heightPixels * 0.34f).toInt()

        return WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt(KEY_X, defaultX)
                .coerceIn(0, (metrics.widthPixels - size).coerceAtLeast(0))
            y = prefs.getInt(KEY_Y, defaultY)
                .coerceIn(0, (metrics.heightPixels - size).coerceAtLeast(0))
        }
    }

    private fun startLoop() {
        if (loopJob?.isActive == true) return
        loopJob = scope.launch {
            while (isActive) {
                val state = TimerEngine.state.value
                val now = System.currentTimeMillis()
                overlayView?.render(state, now)
                // 运行中要跟秒，250ms 足够跟手；空闲时是挂钟，对齐到下一个整秒再刷，
                // 否则固定 delay(1000) 会慢慢漂移，秒数偶尔跳两格
                delay(if (state.running) 250L else 1_000L - now % 1_000L)
            }
        }
    }

    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { startActivity(intent) }
    }

    private fun savePosition(x: Int, y: Int) {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_X, x).putInt(KEY_Y, y).apply()
    }

    private fun persistEnabled(enabled: Boolean) {
        val app = application as? AlarmApplication
        Log.d(TAG, "persistEnabled($enabled) app=${app != null}")
        if (app == null) return
        app.appScope.launch {
            runCatching { app.settings.setFloatingTimer(enabled) }
                .onSuccess { Log.d(TAG, "开关状态已写为 $enabled") }
                .onFailure { Log.e(TAG, "写入开关状态失败", it) }
        }
    }

    // ---------------------------------------------------------------- 通知

    private fun goForeground() {
        val notification = buildNotification()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure {
            // 后台启动前台服务被系统拒绝时不要崩，安静退出，用户下次进 App 再试
            Log.e(TAG, "转前台失败", it)
            stopSelf()
        }
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "悬浮计时小窗", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "显示悬浮窗时出现的常驻通知"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
        )
    }

    private fun buildNotification(): android.app.Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingTimerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm_notification)
            .setContentTitle("悬浮计时小窗已开启")
            .setContentText("倒计时会一直显示在屏幕上")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, "关闭悬浮窗", stopIntent)
            .build()
    }
}

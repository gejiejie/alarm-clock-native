package com.example.alarmclock.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.alarmclock.R

/**
 * 倒计时结束的响铃服务。
 *
 * 提醒只在**通知栏顶部横幅**出现，不再拉全屏页：
 * - 到点后先有 [GRACE_MS] 宽限期：不出声，屏幕任何位置碰一下就直接取消（人在用手机就不用吵）；
 * - 宽限期没人理会才开始循环响铃 + 震动，直到用户处理（最长 120 秒兜底）；
 * - 顶部弹出一条高优先级通知，带「关闭铃声」按钮，点通知本体回 App 倒计时页；
 * - **按音量键**（改的是闹钟音量，服务监听 VOLUME_CHANGED_ACTION）或
 *   **按电源键**（息屏广播）也能直接停掉。
 */
class TimerRingService : Service() {

    companion object {
        private const val TAG = "TimerRingService"

        /**
         * 用 v2 通道：通知渠道的重要性创建后不能再改，换 id 才能保证「横幅弹出」生效。
         * 旧版本装过的 timer_ringing 通道会留在系统里，不影响使用。
         */
        private const val CHANNEL_ID = "timer_ringing_v2"
        private const val NOTIFICATION_ID = 2003

        const val ACTION_START = "com.example.alarmclock.TIMER_RING_START"
        const val ACTION_STOP = "com.example.alarmclock.TIMER_RING_STOP"

        const val EXTRA_TITLE = "extra_title"

        /** 兜底：没人理会也不能一直响 */
        private const val RING_TIMEOUT_MS = 120_000L

        /** 停止铃声后通知再多留几秒，避免用户没看到就消失 */
        private const val LINGER_MS = 4_000L

        /**
         * 宽限期：到点后先不出声，留 2 秒。
         * 这 2 秒内用户碰一下屏幕（说明人就在旁边、正在用手机）就直接取消，不吵人；
         * 没人理会才真正开始响铃。
         */
        private const val GRACE_MS = 2_000L

        /** 音量轮询间隔 */
        private const val VOLUME_POLL_MS = 400L

        // AudioManager.VOLUME_CHANGED_ACTION 在 SDK 里是 @hide，只能按字符串收
        private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        private const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"

        @Volatile
        var isRinging: Boolean = false
            private set

        fun start(context: Context, title: String) {
            val intent = Intent(context, TimerRingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TITLE, title)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { Log.e(TAG, "启动响铃服务失败", it) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, TimerRingService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
                .onFailure { Log.e(TAG, "停止响铃服务失败", it) }
        }
    }

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())
    private val timeoutRunnable = Runnable { silenceAndLinger() }

    /** 覆盖全屏的透明触摸层：摸一下屏幕就停，不用去找按钮 */
    private var touchCatcher: View? = null
    private var touchHint: TextView? = null

    /** 还在 2 秒宽限期里（没出声），此时触摸 = 取消这次响铃 */
    private var gracePending = false
    private val beginRingRunnable = Runnable { beginRinging() }

    /** 是否已经静音（铃声停了，通知还在收尾） */
    private var silenced = false
    private var lastTitle = "倒计时结束"

    /** 响铃开始时的音量基线，按键期间用来对比 */
    private var baseAlarmVolume = -1
    private var baseMusicVolume = -1
    private var baseAlarmMuted = false
    private var baseMusicMuted = false

    /**
     * 兜底：有些机型 / 场景收不到 VOLUME_CHANGED_ACTION（广播被系统拦、或第一次按键只是
     * 取消静音），所以直接盯着音量值，一变就停。
     */
    private val volumeWatchRunnable = object : Runnable {
        override fun run() {
            val am = getSystemService(AudioManager::class.java)
            if (am == null) {
                handler.postDelayed(this, VOLUME_POLL_MS)
                return
            }
            val alarm = am.getStreamVolume(AudioManager.STREAM_ALARM)
            val music = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val alarmMuted = am.isStreamMute(AudioManager.STREAM_ALARM)
            val musicMuted = am.isStreamMute(AudioManager.STREAM_MUSIC)
            val changed = alarm != baseAlarmVolume ||
                    music != baseMusicVolume ||
                    alarmMuted != baseAlarmMuted ||
                    musicMuted != baseMusicMuted
            if (changed) {
                Log.d(TAG, "音量变化，停止响铃")
                silenceAndLinger()
                return
            }
            handler.postDelayed(this, VOLUME_POLL_MS)
        }
    }

    /** 音量键 / 电源键：两个都走这里 */
    private val keyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_VOLUME_CHANGED -> {
                    val stream = intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, -1)
                    // 响铃用的是闹钟音量；部分机型调音量时会上报 MUSIC，一并认了
                    if (stream == AudioManager.STREAM_ALARM || stream == AudioManager.STREAM_MUSIC) {
                        Log.d(TAG, "音量键按下，停止响铃")
                        silenceAndLinger()
                    }
                }

                Intent.ACTION_SCREEN_OFF -> {
                    Log.d(TAG, "电源键息屏，停止响铃")
                    silenceAndLinger()
                }

                // 用户解锁手机 = 已经在操作屏幕了，直接停
                Intent.ACTION_USER_PRESENT -> {
                    Log.d(TAG, "解锁屏幕，停止响铃")
                    silenceAndLinger()
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        val filter = IntentFilter().apply {
            addAction(ACTION_VOLUME_CHANGED)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        // 必须用 EXPORTED：音量变化广播是 system_server 发的，NOT_EXPORTED 的接收器会被过滤掉，
        // 之前音量键按了没反应就是这个原因。这里只认下面两个 action，风险可忽略。
        runCatching {
            ContextCompat.registerReceiver(this, keyReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        }.onFailure { Log.w(TAG, "注册按键监听失败", it) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            silenceAndLinger()
            return START_NOT_STICKY
        }

        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "倒计时结束"
        lastTitle = title
        silenced = false
        gracePending = true

        // 必须先转前台，否则 startForegroundService 5 秒内不转会被系统干掉
        val notification = buildNotification(title, ringing = false)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type) }
            .onFailure {
                Log.e(TAG, "转前台失败", it)
                stopSelf()
                return START_NOT_STICKY
            }

        isRinging = true
        // 先只出画面和提示，不出声：铺触摸层，2 秒后才响
        showTouchCatcher(grace = true)
        // 通知已经由 startForeground 发出，系统会按渠道重要性在顶部弹横幅；
        // 再多发一次通知可以让横幅重新冒头（避免和前台通知那次被合并吞掉）。
        handler.postDelayed({ notifyHeadsUp(title) }, 300L)

        // 音量轮询兜底：0.4 秒一次，几乎无开销。宽限期内也生效——按音量键同样算「在操作」。
        val am = getSystemService(AudioManager::class.java)
        baseAlarmVolume = am?.getStreamVolume(AudioManager.STREAM_ALARM) ?: -1
        baseMusicVolume = am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: -1
        baseAlarmMuted = am?.isStreamMute(AudioManager.STREAM_ALARM) ?: false
        baseMusicMuted = am?.isStreamMute(AudioManager.STREAM_MUSIC) ?: false
        handler.removeCallbacks(volumeWatchRunnable)
        handler.postDelayed(volumeWatchRunnable, VOLUME_POLL_MS)

        // 2 秒宽限期：没人碰屏幕才真正开响
        handler.removeCallbacks(beginRingRunnable)
        handler.postDelayed(beginRingRunnable, GRACE_MS)
        Log.d(TAG, "进入 ${GRACE_MS}ms 宽限期，触摸可取消")

        return START_NOT_STICKY
    }

    /** 宽限期结束：真正开始响铃 + 震动。 */
    private fun beginRinging() {
        if (silenced) return
        gracePending = false
        startRinging()
        startVibrating()
        setTouchHint("轻触屏幕任意处停止铃声")
        // 把通知从「可取消」更新成「正在响铃」；onlyAlertOnce 让它别再弹一次横幅
        notifyHeadsUp(lastTitle)
        handler.removeCallbacks(timeoutRunnable)
        handler.postDelayed(timeoutRunnable, RING_TIMEOUT_MS)
        Log.d(TAG, "宽限期结束，开始响铃")
    }

    override fun onDestroy() {
        isRinging = false
        handler.removeCallbacksAndMessages(null)
        stopRinging()
        hideTouchCatcher()
        runCatching { unregisterReceiver(keyReceiver) }
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }

    // ---------------------------------------------------------------- 声音/震动

    private fun startRinging() {
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: run {
                Log.w(TAG, "系统没有可用的铃声")
                return
            }

        player?.let { runCatching { it.release() } }
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@TimerRingService, uri)
                isLooping = true
                prepare()
                start()
            }
        }.onFailure { Log.e(TAG, "播放铃声失败", it) }.getOrNull()
    }

    private fun startVibrating() {
        vibrator = getSystemService(Vibrator::class.java)
        val pattern = longArrayOf(0L, 700L, 500L)
        runCatching {
            vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
        }.onFailure { Log.w(TAG, "震动失败", it) }
    }

    private fun stopRinging() {
        player?.let {
            runCatching {
                if (it.isPlaying) it.stop()
                it.release()
            }
        }
        player = null
        runCatching { vibrator?.cancel() }
        vibrator = null
    }

    // ---------------------------------------------------------------- 静音收尾

    /**
     * 停掉铃声和震动，但通知再留 [LINGER_MS] 才消失。
     * 触摸屏幕 / 按音量键 / 按电源键 / 点通知 都走这里：
     * 声音立刻没，通知不会一闪就没，让人知道刚才响过、已经停了。
     *
     * 宽限期内被取消时也会走这里（此时本来就没出声），文案换成「已取消响铃」。
     */
    private fun silenceAndLinger() {
        if (silenced) return
        val wasGrace = gracePending
        silenced = true
        gracePending = false
        isRinging = false
        handler.removeCallbacks(beginRingRunnable)
        stopRinging()
        hideTouchCatcher()
        handler.removeCallbacks(volumeWatchRunnable)
        handler.removeCallbacks(timeoutRunnable)
        updateSilencedNotification(if (wasGrace) "已取消响铃" else "铃声已停止")
        handler.postDelayed({ stopSelf() }, LINGER_MS)
    }

    private fun updateSilencedNotification(statusText: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm_notification)
            .setContentTitle(lastTitle)
            .setContentText(statusText)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(false)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        runCatching {
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
        }.onFailure { Log.w(TAG, "更新停止通知失败", it) }
    }

    // ---------------------------------------------------------------- 通知

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "倒计时结束提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "倒计时结束时在通知栏顶部弹横幅"
                setSound(null, null)        // 声音由 MediaPlayer 播，避免双份
                enableVibration(false)      // 震动由 Vibrator 控制
                setShowBadge(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
    }

    private fun notifyHeadsUp(title: String) {
        runCatching {
            getSystemService(NotificationManager::class.java)
                ?.notify(NOTIFICATION_ID, buildNotification(title, ringing = !gracePending))
        }.onFailure { Log.w(TAG, "补发横幅通知失败", it) }
    }

    private fun buildNotification(title: String, ringing: Boolean): Notification {
        // 点通知本体就是「关掉铃声」，不用再进 App 找按钮；宽限期内点则是取消
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, TimerRingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm_notification)
            .setContentTitle(title)
            .setContentText(
                if (ringing) "触摸屏幕任意处，或点这里停止铃声"
                else "2 秒内轻触屏幕可取消响铃"
            )
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(stopIntent)
            .addAction(0, if (ringing) "关闭铃声" else "取消响铃", stopIntent)
            .build()
    }

    // ---------------------------------------------------------------- 触摸即停

    /**
     * 铺一层全屏透明窗口，用户在响铃期间碰到屏幕的任何位置都算「在处理了」，
     * 立刻停止响铃并撤掉这层窗口。屏幕底部同时放一条小提示，避免用户不知道能这么操作。
     *
     * 需要悬浮窗权限（用户在设置里开过悬浮球就有了）；没有权限时不影响其它停止方式。
     */
    private fun showTouchCatcher(grace: Boolean = false) {
        if (touchCatcher != null) {
            setTouchHint(if (grace) "轻触屏幕取消响铃" else "轻触屏幕任意处停止铃声")
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Log.w(TAG, "没有悬浮窗权限，触摸停止不可用")
            return
        }
        val wm = getSystemService(WindowManager::class.java) ?: return

        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val hint = TextView(this).apply {
            text = if (grace) "轻触屏幕取消响铃" else "轻触屏幕任意处停止铃声"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
            setPadding(dp(22), dp(14), dp(22), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = dp(26).toFloat()
                setColor(Color.parseColor("#E6212121"))
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            addView(
                hint,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(140)
                }
            )
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    if (gracePending) {
                        Log.d(TAG, "宽限期内被触摸，取消响铃")
                    } else {
                        Log.d(TAG, "屏幕被触摸，停止响铃")
                    }
                    silenceAndLinger()
                }
                true
            }
        }

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        runCatching {
            wm.addView(root, params)
            touchCatcher = root
            touchHint = hint
        }.onFailure { Log.w(TAG, "添加触摸层失败", it) }
    }

    private fun setTouchHint(text: String) {
        touchHint?.text = text
    }

    private fun hideTouchCatcher() {
        val view = touchCatcher ?: return
        touchCatcher = null
        touchHint = null
        runCatching {
            getSystemService(WindowManager::class.java)?.removeView(view)
        }.onFailure { Log.w(TAG, "移除触摸层失败", it) }
    }
}

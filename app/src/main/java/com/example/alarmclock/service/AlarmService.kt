package com.example.alarmclock.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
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
import com.example.alarmclock.receiver.AlarmReceiver
import java.lang.ref.WeakReference

/**
 * 前台响铃服务：到点后先静默 [GRACE_MS]（有人碰屏幕就取消），再循环播放铃声 + 震动。
 * 亮屏解锁时只弹通知横幅，锁屏/息屏才用全屏 Intent 拉起铃响页。
 * 停止方式：通知上的「关闭」、铃响页的按钮、触摸屏幕，或系统回收。
 */
class AlarmService : Service() {

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())

    /** 覆盖全屏的透明触摸层：摸一下屏幕就停，不用去找按钮 */
    private var touchCatcher: View? = null
    private var touchHint: TextView? = null

    /** 还在 2 秒宽限期里（没出声），此时触摸 = 取消这次响铃 */
    private var gracePending = false
    private val beginRingRunnable = Runnable { beginRinging() }
    private var pendingSound = "SYSTEM_DEFAULT"
    private var pendingVibrate = true

    /** 是否已经静音（铃声停了，通知还在收尾） */
    private var silenced = false
    private var lastTitle = "闹钟"

    /** 刷新通知要用到的原始参数 */
    private var lastAlarmId = ""
    private var lastLabel = "闹钟"
    private var lastTimeText = ""
    private var lastSnooze = 5

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instanceRef = WeakReference(this)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_SILENCE) {
            silenceAndLinger()
            return START_NOT_STICKY
        }

        val alarmId = intent?.getStringExtra(EXTRA_ALARM_ID)
        if (alarmId.isNullOrEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }

        val label = intent.getStringExtra(EXTRA_LABEL) ?: "闹钟"
        val timeText = intent.getStringExtra(EXTRA_TIME) ?: ""
        val soundName = intent.getStringExtra(EXTRA_SOUND) ?: "SYSTEM_DEFAULT"
        val shouldVibrate = intent.getBooleanExtra(EXTRA_VIBRATE, true)
        val snoozeMinutes = intent.getIntExtra(EXTRA_SNOOZE, 5)

        silenced = false
        gracePending = true
        lastTitle = "$timeText  $label"
        lastAlarmId = alarmId
        lastLabel = label
        lastTimeText = timeText
        lastSnooze = snoozeMinutes
        pendingSound = soundName
        pendingVibrate = shouldVibrate

        val notification = buildNotification(alarmId, label, timeText, snoozeMinutes)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)

        // 宽限期：先点亮/通知，不出声。2 秒内有人碰屏幕就取消，没人理会才响。
        acquireWakeLock()
        showTouchCatcher(grace = true)
        handler.removeCallbacks(beginRingRunnable)
        handler.postDelayed(beginRingRunnable, GRACE_MS)

        Log.d(TAG, "进入 ${GRACE_MS}ms 宽限期：$timeText $label")
        return START_STICKY
    }

    /** 宽限期结束：真正开始响铃 + 震动，并刷新通知文案。 */
    private fun beginRinging() {
        if (silenced) return
        gracePending = false
        startRinging(pendingSound)
        if (pendingVibrate) startVibrating()
        setTouchHint("轻触屏幕任意处停止铃声")
        refreshNotification()
        Log.d(TAG, "宽限期结束，开始响铃")
    }

    override fun onDestroy() {
        instanceRef = null
        handler.removeCallbacksAndMessages(null)
        hideTouchCatcher()
        stopRinging()
        super.onDestroy()
    }

    // ---------------- 铃声 ----------------

    private fun startRinging(soundName: String) {
        val uri = when (soundName) {
            "RINGTONE" -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            "NOTIFICATION" -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            else -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        } ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

        if (uri == null) {
            Log.w(TAG, "系统没有可用的铃声")
            return
        }

        player?.let { runCatching { it.release() } }
        player = try {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@AlarmService, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e(TAG, "播放铃声失败", e)
            null
        }
    }

    private fun startVibrating() {
        vibrator = getSystemService(Vibrator::class.java)
        val pattern = longArrayOf(0L, 700L, 500L)
        try {
            vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
        } catch (e: Exception) {
            Log.e(TAG, "震动失败", e)
        }
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AlarmClock:ringing").apply {
            setReferenceCounted(false)
            acquire(10 * 60 * 1000L)
        }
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

        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    // ---------------------------------------------------------------- 静音收尾

    /**
     * 停掉铃声和震动，但通知再留 [LINGER_MS] 才消失。
     * 触摸屏幕 / 点通知 / 锁屏页里随便点一下 都走这里，声音立刻停，通知不会一闪就没。
     */
    private fun silenceAndLinger() {
        if (silenced) return
        // 宽限期内就停 = 用户主动取消，通知文案区分一下
        val wasGrace = gracePending
        silenced = true
        gracePending = false
        hideTouchCatcher()
        stopRinging()
        // 顺带清掉还没触发的 beginRingRunnable，2 秒后不会再响
        handler.removeCallbacksAndMessages(null)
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

    // ---------------------------------------------------------------- 触摸即停

    /**
     * 铺一层全屏透明窗口，响铃期间碰到屏幕任何位置都算「在处理了」，立刻停声；
     * 底部放一条小提示，免得用户不知道能这么操作。需要悬浮窗权限。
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

    /** 宽限期结束、真正开始响铃后，把通知从「可取消」换成「正在响铃」。 */
    private fun refreshNotification() {
        if (lastAlarmId.isEmpty()) return
        runCatching {
            getSystemService(NotificationManager::class.java)?.notify(
                NOTIFICATION_ID,
                buildNotification(lastAlarmId, lastLabel, lastTimeText, lastSnooze)
            )
        }.onFailure { Log.w(TAG, "刷新通知失败", it) }
    }

    // ---------------------------------------------------------------- 通知

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.channel_alarm_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.channel_alarm_desc)
            setSound(null, null)      // 声音由 MediaPlayer 播放，避免双份
            enableVibration(false)    // 震动由 Vibrator 控制
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(
        alarmId: String,
        label: String,
        timeText: String,
        snoozeMinutes: Int
    ): Notification {
        val pageIntent = PendingIntent.getActivity(
            this,
            alarmId.hashCode(),
            Intent(this, com.example.alarmclock.ui.RingingActivity::class.java).apply {
                putExtra(RingingActivityKeys.EXTRA_ALARM_ID, alarmId)
                putExtra(RingingActivityKeys.EXTRA_LABEL, label)
                putExtra(RingingActivityKeys.EXTRA_TIME, timeText)
                putExtra(RingingActivityKeys.EXTRA_SNOOZE, snoozeMinutes)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = actionPendingIntent(AlarmReceiver.ACTION_SNOOZE, alarmId, snoozeMinutes, 1)
        val dismissIntent = actionPendingIntent(AlarmReceiver.ACTION_DISMISS, alarmId, snoozeMinutes, 2)
        // 点通知本体 = 直接停声（不延时），免得还要在屏幕里找按钮
        val silenceIntent = PendingIntent.getService(
            this,
            alarmId.hashCode() + 3,
            Intent(this, AlarmService::class.java).setAction(ACTION_SILENCE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm_notification)
            .setContentTitle("$timeText  $label")
            .setContentText(
                if (gracePending) "2 秒内轻触屏幕可取消响铃"
                else "触摸屏幕任意处，或点这里停止铃声"
            )
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(silenceIntent)
            .addAction(0, "${getString(R.string.action_snooze)} ${snoozeMinutes}分钟", snoozeIntent)
            .addAction(0, getString(R.string.action_dismiss), dismissIntent)

        // 只有锁屏 / 息屏时才用全屏 Intent 直接点亮并拉起铃响页；
        // 亮屏解锁状态下它会被系统直接拉起全屏，那就只在顶部弹横幅。
        if (isScreenLockedOrOff()) {
            builder.setFullScreenIntent(pageIntent, true)
        }

        return builder.build()
    }

    /** 息屏或锁屏都算「不在使用中」，这两种情况才允许直接上全屏页。 */
    private fun isScreenLockedOrOff(): Boolean {
        val powerManager = getSystemService(PowerManager::class.java)
        if (powerManager?.isInteractive != true) return true
        val keyguardManager = getSystemService(android.app.KeyguardManager::class.java)
        return keyguardManager?.isKeyguardLocked == true
    }

    private fun actionPendingIntent(
        action: String,
        alarmId: String,
        snoozeMinutes: Int,
        offset: Int
    ): PendingIntent {
        val intent = Intent(this, AlarmReceiver::class.java).apply {
            this.action = action
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmReceiver.EXTRA_SNOOZE, snoozeMinutes)
        }
        return PendingIntent.getBroadcast(
            this,
            alarmId.hashCode() + offset,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private const val TAG = "AlarmService"
        private const val CHANNEL_ID = "alarm_ringing"
        private const val NOTIFICATION_ID = 1001

        /** 停止铃声后通知再留几秒，避免一闪就没 */
        private const val LINGER_MS = 4_000L

        /**
         * 宽限期：闹钟到点先不出声，留 2 秒。
         * 这 2 秒内用户碰一下屏幕（说明人就在旁边）就取消，不吵人；没人理会才真正响铃。
         */
        private const val GRACE_MS = 2_000L

        /** 只静音（停声 + 停震动），通知收尾后自己消失 */
        const val ACTION_SILENCE = "com.example.alarmclock.ALARM_SILENCE"

        const val EXTRA_ALARM_ID = "extra_alarm_id"
        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_TIME = "extra_time"
        const val EXTRA_SOUND = "extra_sound"
        const val EXTRA_VIBRATE = "extra_vibrate"
        const val EXTRA_SNOOZE = "extra_snooze"

        private var instanceRef: WeakReference<AlarmService>? = null

        fun silence(context: Context) {
            // 服务没在跑就没必要为了静音把它拉起来
            if (instanceRef?.get() == null) return
            runCatching {
                context.startService(
                    Intent(context, AlarmService::class.java).setAction(ACTION_SILENCE)
                )
            }.onFailure { Log.w(TAG, "静音失败", it) }
        }

        /** 响铃页盖上来时先撤掉触摸层，否则页面上的按钮第一次点会被吞掉 */
        fun onPageShown() {
            instanceRef?.get()?.hideTouchCatcher()
        }

        /** 页面走了还在响的话，把触摸层放回去 */
        fun onPageHidden() {
            val service = instanceRef?.get() ?: return
            if (!service.silenced) service.showTouchCatcher(grace = service.gracePending)
        }

        fun start(
            context: Context,
            alarmId: String,
            label: String,
            timeText: String,
            soundName: String,
            vibrate: Boolean,
            snoozeMinutes: Int
        ) {
            val intent = Intent(context, AlarmService::class.java).apply {
                putExtra(EXTRA_ALARM_ID, alarmId)
                putExtra(EXTRA_LABEL, label)
                putExtra(EXTRA_TIME, timeText)
                putExtra(EXTRA_SOUND, soundName)
                putExtra(EXTRA_VIBRATE, vibrate)
                putExtra(EXTRA_SNOOZE, snoozeMinutes)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AlarmService::class.java))
        }
    }
}

/** 铃响页与响铃服务之间共享的 extra 键，单独放一个对象避免两边写错。 */
object RingingActivityKeys {
    const val EXTRA_ALARM_ID = "extra_alarm_id"
    const val EXTRA_LABEL = "extra_label"
    const val EXTRA_TIME = "extra_time"
    const val EXTRA_SNOOZE = "extra_snooze"
}

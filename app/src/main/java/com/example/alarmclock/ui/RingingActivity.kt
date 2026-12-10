package com.example.alarmclock.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.alarmclock.receiver.AlarmReceiver
import com.example.alarmclock.service.AlarmService
import com.example.alarmclock.service.RingingActivityKeys
import com.example.alarmclock.ui.theme.AccentColor
import com.example.alarmclock.ui.theme.AppIcons
import com.example.alarmclock.ui.theme.AlarmTheme
import com.example.alarmclock.ui.theme.BgColor
import com.example.alarmclock.ui.theme.SurfaceColor
import com.example.alarmclock.ui.theme.TextPrimaryColor
import com.example.alarmclock.ui.theme.TextSecondaryColor

/** 锁屏点亮 + 覆盖锁屏的响铃页。 */
class RingingActivity : ComponentActivity() {

    /** 页面上随便点一下就算在操作了，只静音一次 */
    private var touchSilenced = false

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }

        // 页面自己接管触摸，先把服务铺的那层透明触摸层撤掉，按钮才点得动
        AlarmService.onPageShown()

        val alarmId = intent.getStringExtra(RingingActivityKeys.EXTRA_ALARM_ID).orEmpty()
        val label = intent.getStringExtra(RingingActivityKeys.EXTRA_LABEL) ?: "闹钟"
        val timeText = intent.getStringExtra(RingingActivityKeys.EXTRA_TIME) ?: ""
        val snoozeMinutes = intent.getIntExtra(RingingActivityKeys.EXTRA_SNOOZE, 5)

        setContent {
            AlarmTheme {
                RingingScreen(
                    timeText = timeText,
                    label = label,
                    snoozeMinutes = snoozeMinutes,
                    onSnooze = { dispatch(AlarmReceiver.ACTION_SNOOZE, alarmId, snoozeMinutes) },
                    onDismiss = { dispatch(AlarmReceiver.ACTION_DISMISS, alarmId, snoozeMinutes) }
                )
            }
        }
    }

    /** 屏幕任何位置被按下就算「人在操作」，立刻停声；本次点击仍然正常传给按钮。 */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!touchSilenced && ev.actionMasked == MotionEvent.ACTION_DOWN) {
            touchSilenced = true
            AlarmService.silence(this)
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onDestroy() {
        AlarmService.onPageHidden()
        super.onDestroy()
    }

    private fun dispatch(action: String, alarmId: String, snoozeMinutes: Int) {
        sendBroadcast(
            Intent(this, AlarmReceiver::class.java).apply {
                this.action = action
                putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
                putExtra(AlarmReceiver.EXTRA_SNOOZE, snoozeMinutes)
            }
        )
        finish()
    }
}

@Composable
private fun RingingScreen(
    timeText: String,
    label: String,
    snoozeMinutes: Int,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgColor),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp)
        ) {
            Icon(
                imageVector = AppIcons.Alarm,
                contentDescription = null,
                tint = AccentColor,
                modifier = Modifier.size(72.dp)
            )

            Spacer(Modifier.height(24.dp))

            Text(
                text = timeText,
                fontSize = 64.sp,
                fontWeight = FontWeight.Light,
                color = TextPrimaryColor,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = label,
                fontSize = 20.sp,
                color = TextSecondaryColor,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(64.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OutlinedButton(
                    onClick = onSnooze,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("延时 ${snoozeMinutes} 分钟", color = AccentColor, fontSize = 16.sp)
                }

                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SurfaceColor,
                        contentColor = TextPrimaryColor
                    )
                ) {
                    Text("关闭", fontSize = 16.sp)
                }
            }
        }
    }
}

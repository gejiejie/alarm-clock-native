package com.example.alarmclock.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alarmclock.AlarmApplication
import com.example.alarmclock.data.Alarm
import com.example.alarmclock.model.RepeatType
import com.example.alarmclock.util.AlarmScheduler
import com.example.alarmclock.ui.components.DigitTextStyle
import com.example.alarmclock.ui.theme.AccentColor
import com.example.alarmclock.ui.theme.BgColor
import com.example.alarmclock.ui.theme.SurfaceColor
import com.example.alarmclock.ui.theme.TextPrimaryColor
import com.example.alarmclock.ui.theme.TextSecondaryColor
import com.example.alarmclock.ui.theme.WarningColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

@Composable
fun AlarmListScreen(
    onAddClick: () -> Unit,
    onEditClick: (String) -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as AlarmApplication
    val alarms by app.repository.alarms.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()

    var exactOk by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        exactOk = AlarmScheduler.canScheduleExact(context)
    }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddClick,
                containerColor = AccentColor,
                contentColor = BgColor
            ) {
                Icon(Icons.Filled.Add, contentDescription = "新建闹钟")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = "闹钟",
                fontSize = 28.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimaryColor,
                modifier = Modifier.padding(top = 16.dp, bottom = 2.dp)
            )

            // 首页中间：实时时间，秒数单独用强调色，一眼能看出还在走
            HomeClock()

            if (!exactOk) {
                ExactAlarmCard(
                    onOpenSettings = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }
                    }
                )
                Spacer(Modifier.height(8.dp))
            }

            if (alarms.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "还没有闹钟\n点右下角 + 新建一个",
                        color = TextSecondaryColor,
                        fontSize = 15.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(alarms, key = { it.id }) { alarm ->
                        AlarmRow(
                            alarm = alarm,
                            onToggle = { enabled ->
                                scope.launch { app.repository.setEnabled(alarm, enabled) }
                            },
                            onClick = { onEditClick(alarm.id) },
                            onDelete = {
                                scope.launch { app.repository.delete(alarm) }
                            }
                        )
                    }
                    item { Spacer(Modifier.height(88.dp)) }
                }
            }
        }
    }
}

@Composable
private fun HomeClock() {
    var now by remember { mutableStateOf(LocalTime.now()) }

    // 对齐到整秒再刷新，避免每秒漂一点点
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay(1000L - System.currentTimeMillis() % 1000L)
        }
    }

    val today = LocalDate.now()
    val weekday = when (today.dayOfWeek) {
        DayOfWeek.MONDAY -> "周一"
        DayOfWeek.TUESDAY -> "周二"
        DayOfWeek.WEDNESDAY -> "周三"
        DayOfWeek.THURSDAY -> "周四"
        DayOfWeek.FRIDAY -> "周五"
        DayOfWeek.SATURDAY -> "周六"
        DayOfWeek.SUNDAY -> "周日"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = String.format(Locale.US, "%02d:%02d", now.hour, now.minute),
                style = DigitTextStyle,
                fontSize = 62.sp,
                color = TextPrimaryColor
            )
            Text(
                text = String.format(Locale.US, ":%02d", now.second),
                style = DigitTextStyle,
                fontSize = 26.sp,
                color = AccentColor,
                modifier = Modifier.padding(start = 2.dp, bottom = 10.dp)
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = "${today.monthValue} 月 ${today.dayOfMonth} 日 · $weekday",
            fontSize = 12.sp,
            color = TextSecondaryColor
        )
    }
}

@Composable
private fun ExactAlarmCard(onOpenSettings: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                text = "精确闹钟权限未开启",
                color = WarningColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "未开启时，系统可能延迟几分钟才响铃。",
                color = TextSecondaryColor,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
            TextButton(onClick = onOpenSettings, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                Text("去开启", color = AccentColor, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun AlarmRow(
    alarm: Alarm,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = alarm.timeString(),
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Light,
                    color = if (alarm.enabled) TextPrimaryColor else TextSecondaryColor
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = alarm.label,
                        fontSize = 13.sp,
                        color = TextSecondaryColor
                    )
                    if (alarm.repeatType != RepeatType.ONCE) {
                        Text(
                            text = "  ·  " + alarm.repeatLabel(),
                            fontSize = 13.sp,
                            color = TextSecondaryColor
                        )
                    }
                }
                if (alarm.enabled && alarm.nextTriggerAt > 0L) {
                    Text(
                        text = "下次 " + formatNextTrigger(alarm.nextTriggerAt),
                        fontSize = 12.sp,
                        color = AccentColor,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }

            Switch(
                checked = alarm.enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = BgColor,
                    checkedTrackColor = AccentColor
                )
            )

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "删除",
                    tint = TextSecondaryColor
                )
            }
        }
    }
}

private fun formatNextTrigger(timestamp: Long): String {
    val zone = ZoneId.systemDefault()
    val dt = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDateTime()
    val today = LocalDate.now(zone)
    val dayText = when (dt.toLocalDate()) {
        today -> "今天"
        today.plusDays(1) -> "明天"
        else -> "周" + Alarm.weekLabel(dt.dayOfWeek.value)
    }
    return "$dayText " + String.format(Locale.US, "%02d:%02d:%02d", dt.hour, dt.minute, dt.second)
}

package com.example.alarmclock.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.alarmclock.AlarmApplication
import com.example.alarmclock.data.Alarm
import com.example.alarmclock.model.AlarmSound
import com.example.alarmclock.model.RepeatType
import com.example.alarmclock.ui.components.TimeDigits
import com.example.alarmclock.ui.theme.AccentColor
import com.example.alarmclock.ui.theme.BgColor
import com.example.alarmclock.ui.theme.DangerColor
import com.example.alarmclock.ui.theme.SurfaceColor
import com.example.alarmclock.ui.theme.TextPrimaryColor
import com.example.alarmclock.ui.theme.TextSecondaryColor
import kotlinx.coroutines.launch

@Composable
fun AddEditAlarmScreen(
    alarmId: String?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as AlarmApplication
    val scope = rememberCoroutineScope()

    var loaded by remember { mutableStateOf(alarmId == null) }
    var existing by remember { mutableStateOf<Alarm?>(null) }

    var hour by remember { mutableIntStateOf(7) }
    var minute by remember { mutableIntStateOf(0) }
    var second by remember { mutableIntStateOf(0) }
    var label by remember { mutableStateOf("闹钟") }
    var repeatType by remember { mutableStateOf(RepeatType.ONCE) }
    var daysMask by remember { mutableIntStateOf(0) }
    var snoozeMinutes by remember { mutableIntStateOf(5) }
    var sound by remember { mutableStateOf(AlarmSound.SYSTEM_DEFAULT) }
    var vibrate by remember { mutableStateOf(true) }

    LaunchedEffect(alarmId) {
        if (alarmId != null) {
            val a = app.repository.getById(alarmId)
            if (a != null) {
                existing = a
                hour = a.hour
                minute = a.minute
                second = a.second
                label = a.label
                repeatType = a.repeatType
                daysMask = a.repeatDaysMask
                snoozeMinutes = a.snoozeMinutes
                sound = a.sound
                vibrate = a.vibrate
            }
        }
        loaded = true
    }

    if (!loaded) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = AccentColor)
        }
    } else {

    val onSave: () -> Unit = {
        val base = existing
        val alarm = if (base != null) {
            base.copy(
                hour = hour,
                minute = minute,
                second = second,
                label = label.ifBlank { "闹钟" },
                repeatType = repeatType,
                repeatDaysMask = daysMask,
                snoozeMinutes = snoozeMinutes,
                sound = sound,
                vibrate = vibrate,
                enabled = true
            )
        } else {
            Alarm(
                hour = hour,
                minute = minute,
                second = second,
                label = label.ifBlank { "闹钟" },
                repeatType = repeatType,
                repeatDaysMask = daysMask,
                snoozeMinutes = snoozeMinutes,
                sound = sound,
                vibrate = vibrate
            )
        }
        scope.launch {
            app.repository.save(alarm)
            onBack()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        // 顶部操作栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "返回", tint = TextPrimaryColor)
            }
            Text(
                text = if (existing == null) "新建闹钟" else "编辑闹钟",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimaryColor
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onSave) {
                Text("保存", color = AccentColor, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }

        // 时间：数字本身就是输入框——点哪段直接敲，或者上下滑/滚轮拨
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 26.dp, bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TimeDigits(
                hours = hour,
                minutes = minute,
                seconds = second,
                onHours = { hour = it },
                onMinutes = { minute = it },
                onSeconds = { second = it },
                fontSize = 54.sp,
                color = AccentColor
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "点数字可改",
                color = TextSecondaryColor.copy(alpha = 0.8f),
                fontSize = 11.sp
            )
        }

        // 标签
        SectionTitle("标签")
        OutlinedTextField(
            value = label,
            onValueChange = { label = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TextPrimaryColor,
                unfocusedTextColor = TextPrimaryColor,
                focusedBorderColor = AccentColor,
                unfocusedBorderColor = SurfaceColor
            )
        )

        // 重复
        SectionTitle("重复")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip("仅一次", repeatType == RepeatType.ONCE) { repeatType = RepeatType.ONCE }
            ChoiceChip("每天", repeatType == RepeatType.DAILY) { repeatType = RepeatType.DAILY }
            ChoiceChip("工作日", repeatType == RepeatType.WEEKDAYS) { repeatType = RepeatType.WEEKDAYS }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip("周末", repeatType == RepeatType.WEEKENDS) { repeatType = RepeatType.WEEKENDS }
            ChoiceChip("自定义", repeatType == RepeatType.CUSTOM) { repeatType = RepeatType.CUSTOM }
        }

        if (repeatType == RepeatType.CUSTOM) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                (1..7).forEach { day ->
                    val bit = 1 shl (day - 1)
                    val selected = (daysMask and bit) != 0
                    ChoiceChip(
                        text = Alarm.weekLabel(day),
                        selected = selected,
                        onClick = { daysMask = daysMask xor bit }
                    )
                }
            }
        }

        // 延时
        SectionTitle("延时")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0, 5, 10, 15, 30).forEach { min ->
                ChoiceChip(
                    text = if (min == 0) "不延时" else "${min}分",
                    selected = snoozeMinutes == min,
                    onClick = { snoozeMinutes = min }
                )
            }
        }

        // 铃声
        SectionTitle("铃声")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AlarmSound.values().forEach { s ->
                ChoiceChip(
                    text = when (s) {
                        AlarmSound.SYSTEM_DEFAULT -> "系统闹钟"
                        AlarmSound.RINGTONE -> "来电铃声"
                        AlarmSound.NOTIFICATION -> "通知音"
                    },
                    selected = sound == s,
                    onClick = { sound = s }
                )
            }
        }

        // 震动
        SectionTitle("震动")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("响铃时震动", color = TextPrimaryColor, fontSize = 14.sp)
            Spacer(Modifier.weight(1f))
            Switch(
                checked = vibrate,
                onCheckedChange = { vibrate = it },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = BgColor,
                    checkedTrackColor = AccentColor
                )
            )
        }

        // 删除
        if (existing != null) {
            Spacer(Modifier.height(24.dp))
            TextButton(
                onClick = {
                    scope.launch {
                        existing?.let { app.repository.delete(it) }
                        onBack()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("删除这个闹钟", color = DangerColor, fontSize = 14.sp)
            }
        }

        Spacer(Modifier.height(40.dp))
    }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = TextSecondaryColor,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(top = 22.dp, bottom = 8.dp)
    )
}

@Composable
private fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text, fontSize = 13.sp) },
        shape = RoundedCornerShape(10.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = AccentColor,
            selectedLabelColor = BgColor,
            containerColor = SurfaceColor,
            labelColor = TextSecondaryColor
        )
    )
}

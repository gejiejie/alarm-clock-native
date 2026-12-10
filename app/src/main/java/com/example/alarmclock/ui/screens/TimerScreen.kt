package com.example.alarmclock.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alarmclock.ui.components.TimeDigits
import com.example.alarmclock.ui.theme.AccentColor
import com.example.alarmclock.ui.theme.AppIcons
import com.example.alarmclock.ui.theme.BgColor
import com.example.alarmclock.ui.theme.DangerColor
import com.example.alarmclock.ui.theme.SurfaceColor
import com.example.alarmclock.ui.theme.SurfaceHigh
import com.example.alarmclock.ui.theme.TextPrimaryColor
import com.example.alarmclock.ui.theme.TextSecondaryColor
import com.example.alarmclock.ui.theme.WarningColor
import com.example.alarmclock.util.TimerEngine
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

// 固定常用时长（分钟）：只留一键可选的几档，具体时长点环中间的数字改
private val QuickDurations = listOf(1, 3, 5, 10, 15, 25, 30)

private val DigitStyle = TextStyle(
    fontWeight = FontWeight.Light,
    letterSpacing = (-1).sp,
    fontFeatureSettings = "tnum"   // 等宽数字：走字时不会左右抖动
)

@Composable
fun TimerScreen() {
    val state by TimerEngine.state.collectAsStateWithLifecycle()
    var showTargetPicker by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Text(
            text = "倒计时",
            fontSize = 28.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimaryColor,
            modifier = Modifier.padding(top = 16.dp)
        )

        Text(
            text = "设定时长，或者倒着数到某个时刻",
            fontSize = 12.sp,
            color = TextSecondaryColor.copy(alpha = 0.8f),
            modifier = Modifier.padding(top = 5.dp)
        )

        Spacer(Modifier.height(16.dp))

        ModeSwitch(state.mode) { TimerEngine.setMode(it) }

        Spacer(Modifier.height(10.dp))

        TimerRing(state)

        Spacer(Modifier.height(16.dp))

        Controls(state) { showTargetPicker = true }

        // 只在「暂停/已结束」时出现：这时才有重置的意义
        if (state.mode == TimerEngine.Mode.DURATION && !state.running &&
            (state.remainingMs < state.totalMs || state.finished)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .clickable { TimerEngine.reset() },
                contentAlignment = Alignment.Center
            ) {
                Text("重置", fontSize = 12.sp, color = TextSecondaryColor)
            }
        }

        Spacer(Modifier.height(26.dp))

        when (state.mode) {
            TimerEngine.Mode.DURATION -> PresetSection(
                selectedMs = state.totalMs,
                onPick = { TimerEngine.selectDuration(it) }
            )

            TimerEngine.Mode.POINT -> TargetCard(state) { showTargetPicker = true }
        }

        Spacer(Modifier.height(14.dp))
    }

    if (showTargetPicker) {
        TargetTimeDialog(
            initialHour = state.targetHour,
            initialMinute = state.targetMinute,
            initialSecond = state.targetSecond,
            onDismiss = { showTargetPicker = false },
            onConfirm = { hour, minute, second ->
                showTargetPicker = false
                TimerEngine.selectTarget(hour, minute, second)
            }
        )
    }
}

// ---------------------------------------------------------------- 模式切换

@Composable
private fun ModeSwitch(mode: TimerEngine.Mode, onSelect: (TimerEngine.Mode) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceColor)
            .padding(4.dp)
    ) {
        ModeSegment(
            text = "到时间点",
            selected = mode == TimerEngine.Mode.POINT,
            modifier = Modifier.weight(1f)
        ) { onSelect(TimerEngine.Mode.POINT) }

        ModeSegment(
            text = "按时长",
            selected = mode == TimerEngine.Mode.DURATION,
            modifier = Modifier.weight(1f)
        ) { onSelect(TimerEngine.Mode.DURATION) }
    }
}

@Composable
private fun RowScope.ModeSegment(
    text: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val background by animateColorAsState(
        targetValue = if (selected) AccentColor.copy(alpha = 0.15f) else Color.Transparent,
        label = "segmentBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) AccentColor else TextSecondaryColor,
        label = "segmentFg"
    )

    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .border(
                width = 1.dp,
                color = if (selected) AccentColor.copy(alpha = 0.35f) else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = contentColor
        )
    }
}

// ---------------------------------------------------------------- 进度环

@Composable
private fun TimerRing(state: TimerEngine.State) {
    val ringColor = when {
        state.finished -> DangerColor
        // 待机/暂停时压暗，按下开始时才亮起来
        !state.running -> AccentColor.copy(alpha = 0.5f)
        state.remainingMs <= 10_000L -> DangerColor
        // 剩余不足一分钟、且确实快走完了才转黄：1 分钟的倒计时不该整程发黄
        state.remainingMs <= 60_000L && state.fraction <= 0.35f -> WarningColor
        else -> AccentColor
    }
    val animatedColor by animateColorAsState(ringColor, label = "ringColor")
    val animatedFraction by animateFloatAsState(
        targetValue = if (state.finished) 0f else state.fraction,
        animationSpec = tween(durationMillis = 320),
        label = "ringFraction"
    )

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.size(280.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val outer = size.minDimension / 2f
                val strokeWidth = 10.dp.toPx()
                val ringRadius = outer - 20.dp.toPx()

                // 环内一点点渐隐底色，让中间的文字有“陷进去”的层次
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(SurfaceHigh.copy(alpha = 0.6f), Color.Transparent),
                        center = center,
                        radius = ringRadius - strokeWidth
                    ),
                    radius = ringRadius - strokeWidth,
                    center = center
                )

                // 轨道
                drawArc(
                    color = SurfaceHigh,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                    size = Size(ringRadius * 2, ringRadius * 2),
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )

                // 剩余进度（从 12 点逆时针铺开）
                val sweep = 360f * animatedFraction
                if (sweep > 0.4f) {
                    drawArc(
                        color = animatedColor,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                        size = Size(ringRadius * 2, ringRadius * 2),
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
            }

            RingText(state)
        }
    }
}

@Composable
private fun RingText(state: TimerEngine.State) {
    val hasHours = state.remainingMs >= 3600_000L
    val mainColor = when {
        state.finished -> DangerColor
        state.running && state.remainingMs <= 10_000L -> DangerColor
        else -> TextPrimaryColor
    }
    // 待机时，环中间这串数字本身就是控件：点一段直接敲数字，上下滑/滚轮微调
    val editable = state.mode == TimerEngine.Mode.DURATION &&
        !state.running && !state.finished && state.remainingMs >= state.totalMs

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = statusLabel(state),
            fontSize = 11.sp,
            letterSpacing = 2.sp,
            color = TextSecondaryColor
        )
        Spacer(Modifier.height(6.dp))

        if (editable) {
            val totalSec = state.totalMs / 1000L
            val h = (totalSec / 3600).toInt()
            val m = ((totalSec % 3600) / 60).toInt()
            val s = (totalSec % 60).toInt()
            TimeDigits(
                hours = h,
                minutes = m,
                seconds = s,
                showHours = totalSec >= 3600L,
                fontSize = if (totalSec >= 3600L) 38.sp else 48.sp,
                onHours = { TimerEngine.setDurationExact(secondsToMs(it, m, s)) },
                onMinutes = { TimerEngine.setDurationExact(secondsToMs(h, it, s)) },
                onSeconds = { TimerEngine.setDurationExact(secondsToMs(h, m, it)) }
            )
        } else {
            Text(
                text = formatRemaining(state.remainingMs),
                style = DigitStyle.copy(fontSize = if (hasHours) 42.sp else 56.sp),
                color = mainColor,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = detailLabel(state),
            fontSize = 12.sp,
            color = if (state.mode == TimerEngine.Mode.POINT && !state.finished) AccentColor else TextSecondaryColor
        )
    }
}

private fun statusLabel(state: TimerEngine.State): String = when {
    state.finished -> "时间到"
    state.mode == TimerEngine.Mode.POINT ->
        "距离 " + formatClock(state.targetHour, state.targetMinute, state.targetSecond)
    state.running -> "剩余"
    state.remainingMs < state.totalMs -> "已暂停"
    else -> "倒计时"
}

private fun detailLabel(state: TimerEngine.State): String = when {
    state.finished && state.mode == TimerEngine.Mode.POINT ->
        "目标 " + formatClock(state.targetHour, state.targetMinute, state.targetSecond)

    state.finished -> "点 ▶ 再来一次"

    state.mode == TimerEngine.Mode.POINT -> "共 " + describeDuration(state.totalMs)

    state.running -> "结束于 " + formatClockOfEpoch(state.endAt)

    state.remainingMs < state.totalMs -> "共 " + describeDuration(state.totalMs)

    // 待机：提示数字可以直接改
    else -> "点数字可改"
}

// ---------------------------------------------------------------- 控制区

@Composable
private fun Controls(state: TimerEngine.State, onEditTarget: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            when (state.mode) {
                TimerEngine.Mode.DURATION -> SideTextButton("−1 分") {
                    TimerEngine.addMinutes(-1)
                }

                TimerEngine.Mode.POINT -> SideIconButton(Icons.Filled.Edit, "换时间", onEditTarget)
            }
        }

        PrimaryOrb(state)

        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            when (state.mode) {
                TimerEngine.Mode.DURATION -> SideTextButton("+1 分") {
                    TimerEngine.addMinutes(1)
                }

                TimerEngine.Mode.POINT -> Spacer(Modifier.size(56.dp))
            }
        }
    }
}

@Composable
private fun PrimaryOrb(state: TimerEngine.State) {
    val runningBackground = Brush.linearGradient(
        colors = listOf(SurfaceHigh, SurfaceHigh)
    )
    val idleBackground = Brush.linearGradient(
        colors = listOf(AccentColor, Color(0xFF57E7C6))
    )

    Box(
        modifier = Modifier
            .size(88.dp)
            .clip(CircleShape)
            .background(if (state.running) runningBackground else idleBackground)
            .border(
                width = 1.dp,
                color = if (state.running) SurfaceHigh else AccentColor.copy(alpha = 0.5f),
                shape = CircleShape
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                when {
                    state.running -> TimerEngine.pause()
                    else -> TimerEngine.start()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = when {
                state.running && state.mode == TimerEngine.Mode.POINT -> AppIcons.Stop
                state.running -> AppIcons.Pause
                state.finished -> AppIcons.Replay
                else -> Icons.Filled.PlayArrow
            },
            contentDescription = when {
                state.running && state.mode == TimerEngine.Mode.POINT -> "停止"
                state.running -> "暂停"
                state.finished -> "重新开始"
                else -> "开始"
            },
            tint = if (state.running) TextPrimaryColor else BgColor,
            modifier = Modifier.size(38.dp)
        )
    }
}

@Composable
private fun SideTextButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(SurfaceColor)
            .border(1.dp, SurfaceHigh, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 12.sp, color = TextSecondaryColor, textAlign = TextAlign.Center)
    }
}

@Composable
private fun SideIconButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(SurfaceColor)
            .border(1.dp, SurfaceHigh, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = TextSecondaryColor, modifier = Modifier.size(22.dp))
    }
}

// ---------------------------------------------------------------- 常用时长

@Composable
private fun PresetSection(selectedMs: Long, onPick: (Long) -> Unit) {
    Column {
        Text("常用时长", fontSize = 13.sp, color = TextSecondaryColor)

        Spacer(Modifier.height(10.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(QuickDurations, key = { it }) { minutes ->
                PresetChip(
                    title = "$minutes 分",
                    selected = minutes * 60_000L == selectedMs,
                    onClick = { onPick(minutes * 60_000L) }
                )
            }
        }
    }
}

@Composable
private fun PresetChip(title: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val background by animateColorAsState(
        targetValue = if (selected) AccentColor.copy(alpha = 0.14f) else SurfaceColor,
        label = "chipBg"
    )

    Box(
        modifier = Modifier
            .clip(shape)
            .background(background)
            .border(
                width = 1.dp,
                color = if (selected) AccentColor else SurfaceHigh,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp)
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) AccentColor else TextPrimaryColor,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

// ---------------------------------------------------------------- 到点卡片

@Composable
private fun TargetCard(state: TimerEngine.State, onEdit: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("倒计时到", fontSize = 11.sp, letterSpacing = 1.sp, color = TextSecondaryColor)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = formatClock(state.targetHour, state.targetMinute, state.targetSecond),
                    style = DigitStyle.copy(fontSize = 30.sp),
                    color = TextPrimaryColor
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (state.targetDayOffset > 0) "明天" else "今天",
                    fontSize = 12.sp,
                    color = AccentColor
                )
            }

            TextButton(onClick = onEdit) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = null,
                    tint = AccentColor,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("修改时间", fontSize = 13.sp, color = AccentColor)
            }
        }
    }
}

// ---------------------------------------------------------------- 对话框

@Composable
private fun TargetTimeDialog(
    initialHour: Int,
    initialMinute: Int,
    initialSecond: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int, Int) -> Unit
) {
    var hour by remember { mutableIntStateOf(initialHour) }
    var minute by remember { mutableIntStateOf(initialMinute) }
    var second by remember { mutableIntStateOf(initialSecond) }
    val preview = remember(hour, minute, second) { previewTarget(hour, minute, second) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = SurfaceColor
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "倒计时到某个时刻",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimaryColor
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "精确到秒，选好立即走字，过了点自动算到明天",
                    fontSize = 12.sp,
                    color = TextSecondaryColor
                )

                Spacer(Modifier.height(18.dp))

                TimeDigits(
                    hours = hour,
                    minutes = minute,
                    seconds = second,
                    onHours = { hour = it },
                    onMinutes = { minute = it },
                    onSeconds = { second = it },
                    fontSize = 40.sp
                )

                Spacer(Modifier.height(10.dp))

                Text(
                    text = "点数字可改",
                    fontSize = 11.sp,
                    color = TextSecondaryColor.copy(alpha = 0.8f)
                )

                Spacer(Modifier.height(14.dp))

                // 常用时刻快捷入口：省得为了到 8:00 点几十下
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickTargetChip("下一个整点") {
                        hour = (LocalTime.now().hour + 1) % 24
                        minute = 0
                        second = 0
                    }
                    QuickTargetChip("08:00") { hour = 8; minute = 0; second = 0 }
                    QuickTargetChip("18:00") { hour = 18; minute = 0; second = 0 }
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceHigh.copy(alpha = 0.7f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${preview.dayText} ${formatClock(hour, minute, second)}",
                        fontSize = 13.sp,
                        color = TextPrimaryColor,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "还有 " + preview.durationText,
                        fontSize = 12.sp,
                        color = AccentColor
                    )
                }

                Spacer(Modifier.height(18.dp))

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text("取消", color = TextSecondaryColor, fontSize = 14.sp)
                    }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = { onConfirm(hour, minute, second) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentColor,
                            contentColor = BgColor
                        )
                    ) {
                        Text("开始", fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 文本工具

private fun formatRemaining(ms: Long): String {
    val totalSeconds = (ms + 999) / 1000   // 向上取整：还剩 0.4 秒显示 1 秒
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

private fun formatClock(hour: Int, minute: Int, second: Int = 0): String =
    String.format(Locale.US, "%02d:%02d:%02d", hour, minute, second)

private fun formatClockOfEpoch(epochMs: Long): String {
    val time = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalTime()
    return formatClock(time.hour, time.minute, time.second)
}

private fun secondsToMs(hour: Int, minute: Int, second: Int): Long =
    (hour * 3600L + minute * 60L + second) * 1000L

private fun describeDuration(ms: Long): String {
    val totalMinutes = (ms + 59_999L) / 60_000L
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 && minutes > 0 -> "$hours 小时 $minutes 分钟"
        hours > 0 -> "$hours 小时"
        else -> "$minutes 分钟"
    }
}

private data class TargetPreview(val dayText: String, val durationText: String)

@Composable
private fun QuickTargetChip(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .border(1.dp, SurfaceHigh, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(text, fontSize = 12.sp, color = TextSecondaryColor)
    }
}

/** 选定时刻的预览：今天还是明天、距现在还有多久 */
private fun previewTarget(hour: Int, minute: Int, second: Int): TargetPreview {
    val zone = ZoneId.systemDefault()
    val now = System.currentTimeMillis()
    val today = LocalDate.now(zone)

    var target = today.atTime(hour, minute, second).atZone(zone).toInstant().toEpochMilli()
    var dayText = "今天"
    if (target <= now) {
        target = today.plusDays(1).atTime(hour, minute, second)
            .atZone(zone).toInstant().toEpochMilli()
        dayText = "明天"
    }
    return TargetPreview(dayText, describeDuration(target - now))
}

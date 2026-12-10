package com.example.alarmclock.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alarmclock.AlarmApplication
import com.example.alarmclock.service.FloatingTimerService
import com.example.alarmclock.ui.theme.AccentColor
import com.example.alarmclock.ui.theme.BgColor
import com.example.alarmclock.ui.theme.DangerColor
import com.example.alarmclock.ui.theme.SurfaceColor
import com.example.alarmclock.ui.theme.TextPrimaryColor
import com.example.alarmclock.ui.theme.TextSecondaryColor
import com.example.alarmclock.ui.theme.WarningColor
import com.example.alarmclock.util.AlarmScheduler
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val app = context.applicationContext as AlarmApplication
    val scope = rememberCoroutineScope()

    val defaultSnooze by app.settings.defaultSnooze.collectAsStateWithLifecycle(initialValue = 5)
    val vibrateEnabled by app.settings.vibrate.collectAsStateWithLifecycle(initialValue = true)
    val floatingEnabled by app.settings.floatingTimer.collectAsStateWithLifecycle(initialValue = false)

    var exactOk by remember { mutableStateOf(true) }
    var batteryOk by remember { mutableStateOf(true) }
    var overlayOk by remember { mutableStateOf(FloatingTimerService.canDrawOverlays(context)) }
    var pendingFloating by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }

    fun enableFloating() {
        scope.launch { app.settings.setFloatingTimer(true) }
        FloatingTimerService.start(context)
    }

    fun disableFloating() {
        scope.launch { app.settings.setFloatingTimer(false) }
        FloatingTimerService.stop(context)
    }

    fun requestOverlayPermission() {
        pendingFloating = true
        val launched = runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
            )
        }.isSuccess
        if (!launched) pendingFloating = false
    }

    // 从系统授权页回来时重新判断权限；刚才是因为没权限才跳走的，如果现在有了就直接开
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                overlayOk = FloatingTimerService.canDrawOverlays(context)
                if (pendingFloating && overlayOk) {
                    pendingFloating = false
                    enableFloating()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        exactOk = AlarmScheduler.canScheduleExact(context)
        batteryOk = isIgnoringBatteryOptimizations(context)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Text(
            text = "设置",
            fontSize = 28.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimaryColor,
            modifier = Modifier.padding(top = 16.dp, bottom = 16.dp)
        )

        // 精确闹钟权限
        StatusCard(
            title = "精确闹钟权限",
            subtitle = if (exactOk) "已开启，可以秒级准时响铃" else "未开启，系统可能延迟几分钟响铃",
            ok = exactOk,
            onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    }
                }
            }
        )

        Spacer(Modifier.height(10.dp))

        // 电池优化
        StatusCard(
            title = "忽略电池优化",
            subtitle = if (batteryOk) "已忽略，后台不易被清理" else "未设置，部分手机可能杀掉响铃进程",
            ok = batteryOk,
            onClick = {
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}")
                        )
                    )
                }
            }
        )

        // 默认延时
        Text(
            text = "默认延时",
            color = TextSecondaryColor,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 22.dp, bottom = 8.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0, 5, 10, 15, 30).forEach { minutes ->
                FilterChip(
                    selected = defaultSnooze == minutes,
                    onClick = { scope.launch { app.settings.setDefaultSnooze(minutes) } },
                    label = {
                        Text(if (minutes == 0) "不延时" else "${minutes}分", fontSize = 13.sp)
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentColor,
                        selectedLabelColor = BgColor,
                        containerColor = SurfaceColor,
                        labelColor = TextSecondaryColor
                    )
                )
            }
        }

        // 震动
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("响铃震动", color = TextPrimaryColor, fontSize = 14.sp)
                Text(
                    "闹钟响铃时同时震动",
                    color = TextSecondaryColor,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Switch(
                checked = vibrateEnabled,
                onCheckedChange = { scope.launch { app.settings.setVibrate(it) } },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = BgColor,
                    checkedTrackColor = AccentColor
                )
            )
        }

        // 悬浮计时小窗
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("悬浮计时小窗", color = TextPrimaryColor, fontSize = 14.sp)
                    if (floatingEnabled && !overlayOk) {
                        Spacer(Modifier.width(6.dp))
                        Text("未授权", color = WarningColor, fontSize = 11.sp)
                    }
                }
                Text(
                    text = when {
                        !overlayOk -> "需要打开「显示在其他应用上层」才能显示小窗"
                        floatingEnabled -> "已开启 · 半透明、可拖动，点一下回到这里"
                        else -> "在别的应用里也能看到倒计时剩余时间"
                    },
                    color = TextSecondaryColor,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Switch(
                checked = floatingEnabled,
                onCheckedChange = { want ->
                    when {
                        !want -> disableFloating()
                        overlayOk -> enableFloating()
                        else -> requestOverlayPermission()
                    }
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = BgColor,
                    checkedTrackColor = AccentColor
                )
            )
        }

        Spacer(Modifier.height(28.dp))

        TextButton(
            onClick = { showClearDialog = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("清除所有闹钟", color = DangerColor, fontSize = 14.sp)
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = "精准闹钟 v1.14 · 秒级精度 · 本地存储",
            color = TextSecondaryColor,
            fontSize = 11.sp,
            modifier = Modifier.padding(bottom = 24.dp)
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("清除所有闹钟") },
            text = { Text("所有已设置的闹钟都会被删除，且无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { app.repository.clearAll() }
                    showClearDialog = false
                }) {
                    Text("确定清除", color = DangerColor)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("取消", color = TextSecondaryColor)
                }
            }
        )
    }
}

@Composable
private fun StatusCard(
    title: String,
    subtitle: String,
    ok: Boolean,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceColor),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = TextPrimaryColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (ok) "已开启" else "去设置",
                    color = if (ok) AccentColor else WarningColor,
                    fontSize = 12.sp
                )
            }
            Text(
                text = subtitle,
                color = TextSecondaryColor,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

package com.example.alarmclock.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.alarmclock.AlarmApplication
import com.example.alarmclock.service.FloatingTimerService
import com.example.alarmclock.ui.screens.AddEditAlarmScreen
import com.example.alarmclock.ui.screens.AlarmListScreen
import com.example.alarmclock.ui.screens.SettingsScreen
import com.example.alarmclock.ui.screens.TimerScreen
import com.example.alarmclock.ui.theme.AccentColor
import com.example.alarmclock.ui.theme.AppIcons
import com.example.alarmclock.ui.theme.AlarmTheme
import com.example.alarmclock.ui.theme.SurfaceColor
import com.example.alarmclock.ui.theme.TextSecondaryColor
import kotlinx.coroutines.flow.first

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AlarmTheme {
                AlarmApp()
            }
        }
    }
}

private data class BottomTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val tabs = listOf(
    BottomTab("alarm", "闹钟", AppIcons.Alarm),
    BottomTab("timer", "倒计时", AppIcons.Hourglass),
    BottomTab("settings", "设置", Icons.Filled.Settings)
)

@Composable
private fun AlarmApp() {
    val context = LocalContext.current
    val navController = rememberNavController()

    // Android 13+ 需要运行时申请通知权限，否则闹钟响了看不到通知
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* 用户拒绝也不阻塞闹钟，只是看不到通知 */ }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        // 上次开着悬浮窗的话，回到前台顺手把它挂回来（活动在前台时才允许起前台服务）
        val app = context.applicationContext as? AlarmApplication
        if (app != null && app.settings.floatingTimer.first()) {
            FloatingTimerService.start(context)
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = tabs.any { it.route == currentRoute }

    Scaffold(
        containerColor = com.example.alarmclock.ui.theme.BgColor,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = SurfaceColor) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                if (currentRoute != tab.route) {
                                    navController.navigate(tab.route) {
                                        popUpTo("alarm") { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = AccentColor,
                                selectedTextColor = AccentColor,
                                unselectedIconColor = TextSecondaryColor,
                                unselectedTextColor = TextSecondaryColor,
                                indicatorColor = AccentColor.copy(alpha = 0.15f)
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "alarm",
            modifier = Modifier.padding(innerPadding)
        ) {
            composable("alarm") {
                AlarmListScreen(
                    onAddClick = { navController.navigate("edit") },
                    onEditClick = { id -> navController.navigate("edit?alarmId=$id") }
                )
            }
            composable("timer") { TimerScreen() }
            composable("settings") { SettingsScreen() }
            composable(
                route = "edit?alarmId={alarmId}",
                arguments = listOf(
                    navArgument("alarmId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { entry ->
                AddEditAlarmScreen(
                    alarmId = entry.arguments?.getString("alarmId"),
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}

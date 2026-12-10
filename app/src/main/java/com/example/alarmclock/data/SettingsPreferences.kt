package com.example.alarmclock.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// 必须是顶层扩展属性委托，不能写在类内部
private val Context.settingsDataStore by preferencesDataStore(name = "settings")

class SettingsPreferences(private val context: Context) {

    private object Keys {
        val DEFAULT_SNOOZE = intPreferencesKey("default_snooze")
        val VIBRATE = booleanPreferencesKey("vibrate")
        val DEFAULT_SOUND = intPreferencesKey("default_sound")
        val FLOATING_TIMER = booleanPreferencesKey("floating_timer")
    }

    /** 悬浮计时小窗是否开启（真正的显示还要看系统悬浮窗权限） */
    val floatingTimer: Flow<Boolean> =
        context.settingsDataStore.data.map { it[Keys.FLOATING_TIMER] ?: false }

    suspend fun setFloatingTimer(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.FLOATING_TIMER] = enabled }
    }

    val defaultSnooze: Flow<Int> =
        context.settingsDataStore.data.map { it[Keys.DEFAULT_SNOOZE] ?: 5 }

    val vibrate: Flow<Boolean> =
        context.settingsDataStore.data.map { it[Keys.VIBRATE] ?: true }

    val defaultSoundOrdinal: Flow<Int> =
        context.settingsDataStore.data.map { it[Keys.DEFAULT_SOUND] ?: 0 }

    suspend fun setDefaultSnooze(minutes: Int) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_SNOOZE] = minutes }
    }

    suspend fun setVibrate(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.VIBRATE] = enabled }
    }

    suspend fun setDefaultSound(ordinal: Int) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_SOUND] = ordinal }
    }
}

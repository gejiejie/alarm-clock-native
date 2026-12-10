package com.example.alarmclock.data

import android.content.Context
import com.example.alarmclock.util.AlarmScheduler
import kotlinx.coroutines.flow.Flow

/**
 * 闹钟仓库。所有写操作都会顺带更新系统 AlarmManager 的调度，
 * 界面层只管调用，不需要关心重复闹钟如何计算下一次。
 */
class AlarmRepository(
    private val dao: AlarmDao,
    private val context: Context
) {

    val alarms: Flow<List<Alarm>> = dao.observeAll()

    suspend fun getById(id: String): Alarm? = dao.getById(id)

    fun observeById(id: String): Flow<Alarm?> = dao.observeById(id)

    /** 保存并根据当前时间重新计算下一次触发。 */
    suspend fun save(alarm: Alarm) {
        val next = if (alarm.enabled) alarm.nextTriggerMillis() else 0L
        val saved = alarm.copy(nextTriggerAt = next)
        dao.upsert(saved)
        if (saved.enabled) AlarmScheduler.schedule(context, saved) else AlarmScheduler.cancel(context, saved)
    }

    /** 保存但沿用调用方给的 nextTriggerAt（延时闹钟用）。 */
    suspend fun saveWithFixedTrigger(alarm: Alarm) {
        dao.upsert(alarm)
        if (alarm.enabled) AlarmScheduler.schedule(context, alarm) else AlarmScheduler.cancel(context, alarm)
    }

    suspend fun setEnabled(alarm: Alarm, enabled: Boolean) {
        val next = if (enabled) alarm.nextTriggerMillis() else 0L
        val updated = alarm.copy(enabled = enabled, nextTriggerAt = next)
        dao.upsert(updated)
        if (enabled) AlarmScheduler.schedule(context, updated) else AlarmScheduler.cancel(context, updated)
    }

    suspend fun delete(alarm: Alarm) {
        AlarmScheduler.cancel(context, alarm)
        dao.delete(alarm)
    }

    suspend fun clearAll() {
        dao.getAll().forEach { AlarmScheduler.cancel(context, it) }
        dao.deleteAll()
    }

    /** 开机、改时间、应用升级后重建全部调度。 */
    suspend fun rescheduleAll() {
        dao.getEnabled().forEach { alarm ->
            val refreshed = alarm.copy(nextTriggerAt = alarm.nextTriggerMillis())
            dao.upsert(refreshed)
            AlarmScheduler.schedule(context, refreshed)
        }
    }
}

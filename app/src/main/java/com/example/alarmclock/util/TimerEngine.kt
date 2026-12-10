package com.example.alarmclock.util

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * 倒计时状态机。
 *
 * 状态放在单例里而不是 Composable 里：切到「闹钟/秒表」tab 时 Compose 会销毁
 * 倒计时页，如果状态跟着 Composable 走，计时就会静默停掉、回来还剩原来的数。
 */
object TimerEngine {

    enum class Mode {
        /** 按时长倒计时（可选常用时长、±1 分钟、暂停） */
        DURATION,

        /** 到某个时间点倒计时（例如到 18:00），天然不接受暂停 */
        POINT
    }

    data class State(
        val mode: Mode = Mode.DURATION,
        val totalMs: Long = 5 * 60_000L,
        val remainingMs: Long = 5 * 60_000L,
        val running: Boolean = false,
        val finished: Boolean = false,
        val endAt: Long = 0L,
        val targetHour: Int = 18,
        val targetMinute: Int = 0,
        val targetSecond: Int = 0,
        /** 目标时刻是今天(0) 还是明天(1) */
        val targetDayOffset: Int = 0
    ) {
        /** 剩余比例，进度环用它 */
        val fraction: Float
            get() = if (totalMs <= 0L) 0f else (remainingMs.toFloat() / totalMs).coerceIn(0f, 1f)
    }

    private const val MIN_MS = 1_000L              // 至少 1 秒（数字能点到秒，就不再限制成整分）
    private const val MAX_MS = 24 * 3600_000L   // 最多 24 小时

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ticker: Job? = null
    private var appContext: Context? = null
    private var lastDurationMs: Long = 5 * 60_000L

    /** 开局默认停在「到时间点」：目标摆到下一个整点，待机状态，等用户按 ▶ */
    private fun initialState(): State = pointState(
        hour = (LocalTime.now().hour + 1) % 24,
        minute = 0,
        second = 0,
        running = false
    )

    fun attach(context: Context) {
        appContext = context.applicationContext
    }

    // ---------------- 时长模式 ----------------

    fun selectDuration(ms: Long) {
        val total = ms.coerceIn(MIN_MS, MAX_MS)
        lastDurationMs = total
        stopTicker()
        _state.value = State(mode = Mode.DURATION, totalMs = total, remainingMs = total)
    }

    /**
     * 直接改时长（环形中间那串数字点/滑出来的结果）。
     * 只在待机时生效：跑着的时候改总时长语义不清，先停再改。
     */
    fun setDurationExact(ms: Long) {
        val s = _state.value
        if (s.mode != Mode.DURATION || s.running) return
        val total = ms.coerceIn(MIN_MS, MAX_MS)
        if (total == s.totalMs && !s.finished) return
        lastDurationMs = total
        _state.value = s.copy(
            totalMs = total,
            remainingMs = total,
            finished = false,
            endAt = 0L
        )
    }

    /** ±1 分钟：运行中挪结束时刻；暂停时剩余和总时长一起加；待机时直接改总时长 */
    fun addMinutes(minutes: Int) {
        val s = _state.value
        if (s.mode != Mode.DURATION) return

        val delta = minutes * 60_000L
        val newTotal = (s.totalMs + delta).coerceIn(MIN_MS, MAX_MS)
        if (newTotal == s.totalMs) return

        _state.value = when {
            s.running -> {
                val newEnd = s.endAt + (newTotal - s.totalMs)
                s.copy(
                    totalMs = newTotal,
                    endAt = newEnd,
                    remainingMs = (newEnd - System.currentTimeMillis()).coerceAtLeast(0L)
                )
            }

            s.remainingMs < s.totalMs -> s.copy(
                totalMs = newTotal,
                remainingMs = (s.remainingMs + delta).coerceIn(1_000L, newTotal),
                finished = false
            )

            else -> s.copy(totalMs = newTotal, remainingMs = newTotal, finished = false)
        }
    }

    // ---------------- 到点模式 ----------------

    /** 选定目标时刻后立即开始走字：到点倒计时本来就是「现在到那个时刻还有多久」。 */
    fun selectTarget(hour: Int, minute: Int, second: Int = 0) {
        stopTicker()
        _state.value = pointState(hour, minute, second, running = true)
        startTicker()
    }

    /** 切到「到点」但没有明确目标时，默认给下一个整点。 */
    fun selectNextWholeHour() {
        selectTarget((LocalTime.now().hour + 1) % 24, 0, 0)
    }

    /**
     * 把目标时刻换算成一份状态。
     *
     * 关键：running 由调用方决定。只是「摆好目标」时绝不能顺手开始走字——之前在
     * 模式切换里直接调 selectTarget，用户点一下「到时间点」倒计时就自己跑起来了。
     */
    private fun pointState(hour: Int, minute: Int, second: Int, running: Boolean): State {
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()

        val today = LocalDate.now(zone)
        var target = today.atTime(hour, minute, second).atZone(zone).toInstant().toEpochMilli()
        var dayOffset = 0
        if (target <= now + 1_000L) {
            target = today.plusDays(1).atTime(hour, minute, second)
                .atZone(zone).toInstant().toEpochMilli()
            dayOffset = 1
        }

        val total = (target - now).coerceAtLeast(MIN_MS)
        return State(
            mode = Mode.POINT,
            totalMs = total,
            remainingMs = total,
            running = running,
            endAt = target,
            targetHour = hour,
            targetMinute = minute,
            targetSecond = second,
            targetDayOffset = dayOffset
        )
    }

    fun setMode(mode: Mode) {
        val current = _state.value
        if (current.mode == mode) return

        stopTicker()
        when (mode) {
            Mode.DURATION -> _state.value = State(
                mode = Mode.DURATION,
                totalMs = lastDurationMs,
                remainingMs = lastDurationMs
            )

            // 只把目标时刻摆好（默认下一个整点），走不走由用户按 ▶ 决定
            Mode.POINT -> _state.value = pointState(
                hour = (LocalTime.now().hour + 1) % 24,
                minute = 0,
                second = 0,
                running = false
            )
        }
    }

    // ---------------- 通用控制 ----------------

    fun start() {
        val s = _state.value
        if (s.running) return
        val now = System.currentTimeMillis()

        if (s.mode == Mode.POINT) {
            // 目标可能是待机时提前摆好的：按目标时分重新算最近的一次（今天/明天）
            stopTicker()
            _state.value = pointState(s.targetHour, s.targetMinute, s.targetSecond, running = true)
            startTicker()
            return
        }

        val rem = if (s.remainingMs > 0L) s.remainingMs else s.totalMs
        _state.value = s.copy(
            running = true,
            finished = false,
            remainingMs = rem,
            endAt = now + rem
        )
        startTicker()
    }

    fun pause() {
        val s = _state.value
        if (!s.running) return
        stopTicker()
        val left = (s.endAt - System.currentTimeMillis()).coerceAtLeast(0L)
        _state.value = s.copy(running = false, remainingMs = left, finished = left == 0L)
    }

    fun reset() {
        val s = _state.value
        if (s.mode != Mode.DURATION) return
        stopTicker()
        _state.value = s.copy(running = false, remainingMs = s.totalMs, finished = false, endAt = 0L)
    }

    // ---------------- 计时循环 ----------------

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (true) {
                val s = _state.value
                if (!s.running) break

                val left = s.endAt - System.currentTimeMillis()
                if (left <= 0L) {
                    _state.value = s.copy(running = false, remainingMs = 0L, finished = true)
                    appContext?.let { ctx ->
                        FinishNotifier.notify(
                            ctx,
                            if (s.mode == Mode.POINT) {
                                "到点了 · " + formatClock(s.targetHour, s.targetMinute, s.targetSecond)
                            } else {
                                "倒计时结束"
                            }
                        )
                    }
                    break
                }

                _state.value = s.copy(remainingMs = left)
                delay(100)
            }
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }

    private fun formatClock(hour: Int, minute: Int, second: Int = 0): String =
        String.format(java.util.Locale.US, "%02d:%02d:%02d", hour, minute, second)
}

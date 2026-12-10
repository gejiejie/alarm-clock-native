package com.example.alarmclock.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.alarmclock.ui.theme.AccentColor
import com.example.alarmclock.ui.theme.SurfaceHigh
import com.example.alarmclock.ui.theme.TextPrimaryColor
import com.example.alarmclock.ui.theme.TextSecondaryColor
import java.util.Locale

/** 等宽数字样式：走字或者输入时宽度不变 */
val DigitTextStyle = TextStyle(
    fontWeight = FontWeight.Light,
    letterSpacing = (-0.5).sp,
    fontFeatureSettings = "tnum"
)

/**
 * 可直接编辑的时间数字：时分秒三段各自独立。
 *
 * 两种改法，随时可用：
 * 1. **点**某一段数字 → 变成输入框，直接敲数字（两位自动收工）
 * 2. **上下滑**或**鼠标滚轮**扫过数字 → 每格 ±1，到 59 回到 0 循环
 *
 * 没有步进器、没有滑块、也没有"点击修改"的按钮，数字本身就是控件。
 */
@Composable
fun TimeDigits(
    hours: Int,
    minutes: Int,
    seconds: Int,
    onHours: (Int) -> Unit,
    onMinutes: (Int) -> Unit,
    onSeconds: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showHours: Boolean = true,
    showSeconds: Boolean = true,
    fontSize: TextUnit = 56.sp,
    color: Color = TextPrimaryColor,
    colonColor: Color = TextSecondaryColor,
    enabled: Boolean = true
) {
    // 0=时 1=分 2=秒；同一时刻只有一段处于输入态
    var editing by remember { mutableIntStateOf(-1) }
    val style = DigitTextStyle.copy(fontSize = fontSize, color = color)

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (showHours) {
            DigitSegment(
                value = hours,
                max = 23,
                style = style,
                fontSize = fontSize,
                enabled = enabled,
                editing = editing == 0,
                onStartEdit = { editing = 0 },
                onFinishEdit = { editing = -1 },
                onChange = onHours
            )
            Colon(colonColor, fontSize)
        }

        DigitSegment(
            value = minutes,
            max = 59,
            style = style,
            fontSize = fontSize,
            enabled = enabled,
            editing = editing == 1,
            onStartEdit = { editing = 1 },
            onFinishEdit = { editing = -1 },
            onChange = onMinutes
        )

        if (showSeconds) {
            Colon(colonColor, fontSize)
            DigitSegment(
                value = seconds,
                max = 59,
                style = style,
                fontSize = fontSize,
                enabled = enabled,
                editing = editing == 2,
                onStartEdit = { editing = 2 },
                onFinishEdit = { editing = -1 },
                onChange = onSeconds
            )
        }
    }
}

@Composable
private fun Colon(color: Color, fontSize: TextUnit) {
    Text(
        text = ":",
        style = DigitTextStyle.copy(fontSize = fontSize * 0.9f),
        color = color.copy(alpha = 0.55f),
        modifier = Modifier.padding(horizontal = 1.dp)
    )
}

@Composable
private fun DigitSegment(
    value: Int,
    max: Int,
    style: TextStyle,
    fontSize: TextUnit,
    enabled: Boolean,
    editing: Boolean,
    onStartEdit: () -> Unit,
    onFinishEdit: () -> Unit,
    onChange: (Int) -> Unit
) {
    // pointerInput 的闭包是长驻的，不能直接捕获 value / onChange，否则滑几下就用到旧值
    val latest by rememberUpdatedState(value)
    val emit by rememberUpdatedState(onChange)
    val focusRequester = remember { FocusRequester() }
    // 记录"曾经拿到过焦点"，用于避免输入法弹出时的短暂失焦把编辑态关掉
    var field by remember { mutableStateOf(TextFieldValue(pad(value))) }

    // 进入编辑：把原数字全选，敲第一位就直接顶替，不用先删
    LaunchedEffect(editing) {
        if (editing) {
            val text = pad(value)
            field = TextFieldValue(text, selection = TextRange(0, text.length))
        }
    }

    // 没在编辑时（比如滑动改了值）跟着外面同步
    LaunchedEffect(value) {
        if (!editing) field = TextFieldValue(pad(value))
    }

    val segmentWidth = (fontSize.value * 1.24f).dp

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape((fontSize.value * 0.18f).dp))
            .background(
                if (editing) SurfaceHigh.copy(alpha = 0.9f) else Color.Transparent
            )
            .then(
                if (!enabled || editing) Modifier else Modifier
                    .pointerInput(max) {
                        detectTapGestures(onTap = { onStartEdit() })
                    }
                    .pointerInput(max) {
                        // 上下拖：每 26dp 走一格
                        val stepPx = 26.dp.toPx()
                        var acc = 0f
                        detectVerticalDragGestures(
                            onDragStart = { acc = 0f },
                            onVerticalDrag = { change, dy ->
                                change.consume()
                                acc += dy
                                while (acc <= -stepPx) {
                                    acc += stepPx
                                    emit(wrap(latest + 1, max))
                                }
                                while (acc >= stepPx) {
                                    acc -= stepPx
                                    emit(wrap(latest - 1, max))
                                }
                            }
                        )
                    }
                    .pointerInput(max) {
                        // 鼠标滚轮（模拟器上就是滚轮，真机上没有）
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.type == PointerEventType.Scroll) {
                                    val dy = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                    if (dy != 0f) {
                                        emit(wrap(latest + if (dy > 0f) -1 else 1, max))
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            }
                        }
                    }
            )
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        if (editing && enabled) {
            BasicTextField(
                value = field,
                onValueChange = { new ->
                    val digits = new.text.filter { it.isDigit() }.take(2)
                    field = TextFieldValue(digits, selection = TextRange(digits.length))
                    if (digits.isNotEmpty()) {
                        onChange(digits.toInt().coerceIn(0, max))
                    }
                    // 敲满两位就自动结束，不用再点"确定"
                    if (digits.length >= 2) onFinishEdit()
                },
                textStyle = style.copy(textAlign = TextAlign.Center),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { onFinishEdit() }),
                cursorBrush = SolidColor(AccentColor),
                modifier = Modifier
                    .width(segmentWidth)
                    .focusRequester(focusRequester)
            )
            LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
        } else {
            Text(
                text = pad(value),
                style = style,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(segmentWidth)
            )
        }
    }
}

private fun pad(value: Int): String = String.format(Locale.US, "%02d", value)

private fun wrap(value: Int, max: Int): Int = when {
    value < 0 -> max
    value > max -> 0
    else -> value
}

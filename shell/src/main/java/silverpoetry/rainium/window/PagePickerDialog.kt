package silverpoetry.rainium.window

import androidx.compose.foundation.lazy.rememberLazyListState
import silverpoetry.rainium.design.scrollSemantics
import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.CategoryChip
import silverpoetry.rainium.design.ActionStyle
import silverpoetry.rainium.design.BrowserButton
import silverpoetry.rainium.design.BrowserField
import silverpoetry.rainium.design.BrowserDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.design.BrowserModal
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.browser.PageField
import silverpoetry.rainium.browser.PageField.Kind.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

@Composable
internal fun PagePickerDialog(field: PageField, dismiss: () -> Unit) {
    fun cancel() {
        dismiss()
        field.cancel()
    }
    fun choose(value: Double) {
        if (!field.permits(value)) return
        dismiss()
        field.choose(value)
    }
    BrowserModal(::cancel, maxBodyWidth = 408.dp) { _, _, _ ->
        when (field) {
            is PageField.Calendar -> CalendarPicker(field, ::choose, ::cancel)
            is PageField.Colour -> ColourPicker(field, ::choose, ::cancel)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalendarPicker(field: PageField.Calendar, choose: (Double) -> Unit, cancel: () -> Unit) {
    val initial = remember { field.initialValue(LocalDateTime.now()) }
    val kind = field.kind
    val hasDate = kind == DATE || kind == DATE_TIME || kind == WEEK
    var clock by remember { mutableStateOf(kind == TIME) }
    var dial by remember { mutableStateOf(true) }
    val dates = if (hasDate) rememberDatePickerState(
        initialSelectedDateMillis = initial.toLocalDate().toEpochDay() * DAY_MS, yearRange = 1..9999,
        selectableDates = remember(field) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    val raw = utcTimeMillis.toDouble()
                    return when (kind) {
                        DATE_TIME -> !(raw > field.max || raw + DAY_MS - 1 < field.min)
                        WEEK -> field.permits(field.encode(field.decode(raw)))
                        else -> field.permits(raw)
                    }
                }
            }
        }) else null
    val time = if (kind == TIME || kind == DATE_TIME) rememberTimePickerState(initial.hour, initial.minute, true) else null
    var month by remember { mutableStateOf(YearMonth.from(initial)) }
    var seconds by remember { mutableStateOf(initial.second.toString().padStart(2, '0')) }
    var ms by remember { mutableStateOf((initial.nano / 1000000).toString().padStart(3, '0')) }
    val date = when {
        dates != null -> dates.selectedDateMillis?.let { LocalDate.ofEpochDay(it / DAY_MS) }
        kind == MONTH -> month.atDay(1)
        else -> initial.toLocalDate()
    }
    val second = seconds.toIntOrNull()?.takeIf { it in 0..59 }
    val milli = ms.toIntOrNull()?.takeIf { it in 0..999 }
    val value = if (date != null && second != null && milli != null) {
        val at = if (time == null) LocalTime.MIDNIGHT else
            LocalTime.of(time.hour, time.minute, second, milli * 1000000)
        field.encode(date.atTime(at))
    } else null
    val valid = value != null && field.permits(value)
    Column(Modifier.fillMaxWidth()) {
        val heading = when (kind) {
            DATE -> "选择日期"
            DATE_TIME -> if (clock) "选择时间" else "选择日期"
            MONTH -> "选择月份"
            TIME -> "选择时间"
            WEEK -> date?.let { field.weekDescription(it.atStartOfDay()) } ?: "选择周"
        }
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 14.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(heading, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            if (clock) {
                IconButton(onClick = { dial = !dial }) {
                    if (dial) Icon(Icons.Outlined.Keyboard, "用键盘输入时间")
                    else Icon(Icons.Outlined.AccessTime, "用表盘选择时间")
                }
            } else if (dates != null) {
                val editing = dates.displayMode == DisplayMode.Input
                IconButton(onClick = { dates.displayMode = if (editing) DisplayMode.Picker else DisplayMode.Input }) {
                    if (editing) Icon(Icons.Outlined.CalendarMonth, "打开日历")
                    else Icon(Icons.Outlined.EditCalendar, "用键盘输入日期")
                }
            }
            if (kind == DATE_TIME) {
                TextButton(onClick = { clock = !clock }) {
                    Text(if (clock) date?.toString() ?: "日期" else time?.let {
                        it.hour.toString().padStart(2, '0') + ":" + it.minute.toString().padStart(2, '0')
                    } ?: "时间")
                }
            }
        }
        key(clock) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).browserVerticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally) {
                val suggestions = rememberLazyListState()
                if (field.suggestions.isNotEmpty()) LazyRow(Modifier.fillMaxWidth().scrollSemantics(suggestions),
                    state = suggestions,
                    horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 24.dp)) {
                    items(field.suggestions) { item ->
                        if (LocalMiuix.current) CategoryChip(item.label, false,
                            enabled = field.permits(item.value)) { choose(item.value) }
                        else SuggestionChip(onClick = { choose(item.value) }, enabled = field.permits(item.value),
                            label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                    }
                }
                when {
                    kind == MONTH -> MonthGrid(field, month) { month = it }
                    clock && time != null -> {
                        Spacer(Modifier.height(16.dp))
                        if (dial) TimePicker(state = time, layoutType = TimePickerLayoutType.Vertical)
                        else TimeInput(state = time, modifier = Modifier.padding(horizontal = 16.dp))
                        if (field.seconds || field.millis) Row(Modifier.widthIn(max = 300.dp).padding(horizontal = 18.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            NumberInput(seconds, "秒", 2, second == null, Modifier.weight(1f)) { seconds = it }
                            if (field.millis) NumberInput(ms, "毫秒", 3, milli == null, Modifier.weight(1f)) { ms = it }
                        }
                    }
                    dates != null -> DatePicker(dates, title = null, headline = null, showModeToggle = false,
                        colors = DatePickerDefaults.colors(containerColor = if (LocalMiuix.current) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.surfaceContainerHigh))
                }
            }
        }
        if (!valid) Text("请选择网页允许的范围和间隔", Modifier.padding(horizontal = 24.dp),
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { choose(Double.NaN) }) { Text("清空") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = cancel) { Text("取消") }
            val next = kind == DATE_TIME && !clock
            TextButton(enabled = if (next) date != null else valid, onClick = {
                if (next) clock = true else value?.let(choose)
            }) { Text(if (next) "下一步" else "确定") }
        }
    }
}

private const val DAY_MS = 86400000L

@Composable
private fun NumberInput(text: String, hint: String, limit: Int, invalid: Boolean, modifier: Modifier,
                        change: (String) -> Unit) {
    BrowserField(text, { change(it.filter { c -> c in '0'..'9' }.take(limit)) }, modifier,
        label = hint, singleLine = true, isError = invalid,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@Composable
private fun MonthGrid(field: PageField.Calendar, current: YearMonth, set: (YearMonth) -> Unit) {
    var year by remember { mutableIntStateOf(current.year) }
    var edit by remember { mutableStateOf(false) }
    fun display(value: Int) {
        year = value
        val candidate = current.withYear(year)
        if (field.permits(field.encode(candidate.atDay(1).atStartOfDay()))) set(candidate)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = { display(year - 1) }, enabled = year > 1) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "上一年")
            }
            TextButton(onClick = { edit = true }) {
                Text(year.toString() + " 年", style = MaterialTheme.typography.titleMedium)
                Icon(Icons.Outlined.EditCalendar, "输入年份", Modifier.padding(start = 8.dp).size(18.dp))
            }
            IconButton(onClick = { display(year + 1) }, enabled = year < 9999) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "下一年")
            }
        }
        if (edit) {
            var text by remember { mutableStateOf("") }
            val chosen = text.toIntOrNull()?.takeIf { it in 1..9999 }
            BrowserDialog(onDismissRequest = { edit = false }, title = { Text("跳转到年份") },
                text = { NumberInput(text, "年份", 4, text.isNotEmpty() && chosen == null, Modifier.fillMaxWidth()) { text = it } },
                confirmButton = { Action(enabled = chosen != null, onClick = {
                    chosen?.let(::display)
                    edit = false
                }) { Text("跳转") } },
                dismissButton = { Action(onClick = { edit = false }) { Text("取消") } })
        }
        repeat(4) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(3) { col ->
                    val item = YearMonth.of(year, row * 3 + col + 1)
                    val enabled = field.permits(field.encode(item.atDay(1).atStartOfDay()))
                    val text = item.monthValue.toString() + " 月"
                    if (current == item) BrowserButton(style = ActionStyle.Tonal, onClick = { set(item) }, enabled = enabled,
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { Text(text) }
                    else TextButton(onClick = { set(item) }, enabled = enabled, modifier = Modifier.weight(1f)) { Text(text) }
                }
            }
        }
    }
}

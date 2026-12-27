package silverpoetry.rainium.browser

import java.time.*
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.function.Consumer

/** One browser-managed HTML input. Null cancels, NaN explicitly clears a date/time. */
sealed class PageField(
    val suggestions: List<Suggestion>,
    private var completion: Consumer<Double?>?,
) {
    class Suggestion(val value: Double, val label: String)
    abstract fun permits(value: Double): Boolean

    fun choose(value: Double): Boolean {
        if (!permits(value)) return false
        return finish(value)
    }

    fun cancel() = finish(null)
    fun withdraw() { completion = null }
    private fun finish(result: Double?): Boolean {
        val once = completion ?: return false
        withdraw()
        once.accept(result)
        return true
    }

    class Colour(val initial: Int, choices: List<Suggestion>, reply: Consumer<Double?>) :
        PageField(choices.toList(), reply) {
        override fun permits(value: Double) = value.isFinite() && value == value.toInt().toDouble() &&
            value.toInt() ushr 24 == 255
    }

    enum class Kind { DATE, DATE_TIME, MONTH, TIME, WEEK }

    /**
     * HTML dates and local date-times encode wall time at UTC. Never round-trip
     * those numbers through the device time zone. Month zero is January 1970.
     */
    class Calendar(
        val kind: Kind, val initial: Double, val min: Double, val max: Double, val step: Double,
        choices: List<Suggestion>, reply: Consumer<Double?>,
    ) : PageField(choices.toList(), reply) {
        private val epoch = LocalDate.of(1970, 1, 1)
        private val monday = TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)
        private val minutes get() = step.isFinite() && step > 0 && step % 60000.0 == 0.0
        val seconds get() = !minutes || initial.isFinite() && initial % 60000.0 != 0.0
        val millis get() = step > 0 && step % 1000.0 != 0.0 || initial.isFinite() && initial % 1000.0 != 0.0

        fun initialValue(now: LocalDateTime): LocalDateTime {
            if (initial.isFinite()) return decode(initial)
            val suggested = now.withNano(0).withSecond(0)
            val value = encode(suggested)
            val lower = min.takeIf(Double::isFinite)
            val upper = max.takeIf(Double::isFinite)
            val valid = when {
                lower != null && value < lower -> lower
                upper != null && value > upper -> upper
                else -> value
            }
            return decode(valid)
        }

        fun encode(value: LocalDateTime): Double {
            val date = value.toLocalDate()
            return when (kind) {
                Kind.DATE -> date.toEpochDay() * DAY
                Kind.WEEK -> date.with(monday).toEpochDay() * DAY
                Kind.MONTH -> ChronoUnit.MONTHS.between(epoch, date.withDayOfMonth(1)).toDouble()
                Kind.TIME -> (value.toLocalTime().toNanoOfDay() / 1_000_000L).toDouble()
                Kind.DATE_TIME -> value.toInstant(ZoneOffset.UTC).toEpochMilli().toDouble()
            }
        }

        fun decode(value: Double): LocalDateTime = when (kind) {
            Kind.MONTH -> epoch.plusMonths(value.toLong().coerceIn(-23628L, 96359L)).atStartOfDay()
            Kind.TIME -> epoch.atTime(LocalTime.ofNanoOfDay(value.toLong().coerceIn(0, 86399999) * 1_000_000))
            else -> LocalDateTime.ofInstant(Instant.ofEpochMilli(
                value.toLong().coerceIn(-62135596800000L, 253402300799999L)), ZoneOffset.UTC)
        }

        fun weekDescription(value: LocalDateTime): String {
            val date = value.toLocalDate()
            return date.get(WeekFields.ISO.weekBasedYear()).toString() + " 年 第 " +
                date.get(WeekFields.ISO.weekOfWeekBasedYear()) + " 周"
        }

        override fun permits(value: Double): Boolean {
            if (value.isNaN()) return true
            if (!value.isFinite() || value != encode(decode(value))) return false
            if (kind == Kind.TIME && min > max) {
                if (value > max && value < min) return false
            } else if (value < min || value > max) return false
            // The input can define its step base via value when min is omitted.
            // Chromium remains authoritative for constraint validation on submit.
            if (step > 1 && step.isFinite() && min.isFinite() && min == encode(decode(min))) {
                val steps = (value - min) / step
                if (kotlin.math.abs(steps - kotlin.math.round(steps)) > 1e-6) return false
            }
            return true
        }

        companion object { const val DAY = 86_400_000.0 }
    }
}

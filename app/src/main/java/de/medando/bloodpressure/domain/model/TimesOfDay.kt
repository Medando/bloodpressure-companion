package de.medando.bloodpressure.domain.model

import java.time.LocalTime

/** In the order they follow each other through the day. */
enum class TimeOfDay { MORNING, AFTERNOON, EVENING, NIGHT }

/**
 * When each [TimeOfDay] starts. One lasts from its start (inclusive) to the next one's (exclusive), so the last
 * one runs past midnight until the first starts again.
 */
data class TimesOfDay(
    val morning: LocalTime = LocalTime.of(5, 0),
    val afternoon: LocalTime = LocalTime.of(11, 0),
    val evening: LocalTime = LocalTime.of(17, 0),
    val night: LocalTime = LocalTime.of(23, 0),
) {
    fun start(timeOfDay: TimeOfDay): LocalTime = when (timeOfDay) {
        TimeOfDay.MORNING -> morning
        TimeOfDay.AFTERNOON -> afternoon
        TimeOfDay.EVENING -> evening
        TimeOfDay.NIGHT -> night
    }

    fun withStart(timeOfDay: TimeOfDay, start: LocalTime): TimesOfDay = when (timeOfDay) {
        TimeOfDay.MORNING -> copy(morning = start)
        TimeOfDay.AFTERNOON -> copy(afternoon = start)
        TimeOfDay.EVENING -> copy(evening = start)
        TimeOfDay.NIGHT -> copy(night = start)
    }

    /**
     * The starts are distinct and keep the order morning, afternoon, evening, night around the clock, so no time of
     * day is empty. Any one of them may lie before midnight and its successors after it.
     */
    val isValid: Boolean
        get() {
            val starts = TimeOfDay.entries.map(::start)
            val wraps = starts.indices.count { starts[it] >= starts[(it + 1) % starts.size] }
            return wraps == 1
        }

    /** The time of day [time] falls in: the one with the latest start at or before it, else the latest overall. */
    fun timeOfDayAt(time: LocalTime): TimeOfDay {
        val byStart = TimeOfDay.entries.sortedBy(::start)
        return byStart.lastOrNull { start(it) <= time } ?: byStart.last()
    }
}

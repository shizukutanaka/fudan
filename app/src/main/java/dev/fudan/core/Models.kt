package dev.fudan.core

/**
 * One day of health data, aggregated. Every metric is nullable: a missing
 * value means "no data", never zero. Dates are epoch days (LocalDate).
 */
data class DayRecord(
    val epochDay: Long,
    val steps: Int? = null,
    val sleepMinutes: Int? = null,
    val restingHeartRate: Int? = null,
    val exerciseMinutes: Int? = null,
)

/** Merges two record lists by day; records in [updates] win. Result is sorted by day. */
fun mergeDayRecords(base: List<DayRecord>, updates: List<DayRecord>): List<DayRecord> {
    val byDay = base.associateBy { it.epochDay }.toMutableMap()
    for (u in updates) byDay[u.epochDay] = u
    return byDay.values.sortedBy { it.epochDay }
}

enum class Metric {
    STEPS, SLEEP_MINUTES, RESTING_HEART_RATE, EXERCISE_MINUTES;

    fun of(record: DayRecord): Double? = when (this) {
        STEPS -> record.steps?.toDouble()
        SLEEP_MINUTES -> record.sleepMinutes?.toDouble()
        RESTING_HEART_RATE -> record.restingHeartRate?.toDouble()
        EXERCISE_MINUTES -> record.exerciseMinutes?.toDouble()
    }
}

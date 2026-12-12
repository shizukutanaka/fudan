package dev.fudan.core

/**
 * The user's own "usual" for one metric: a median over recent days, with a
 * robust spread (median absolute deviation). A baseline is only trusted
 * once enough days have been seen; before that the app says so honestly
 * instead of pretending to know the user.
 */
data class Baseline(
    val metric: Metric,
    val median: Double,
    val mad: Double,
    val sampleDays: Int,
) {
    val ready: Boolean get() = sampleDays >= MIN_SAMPLES

    companion object {
        const val MIN_SAMPLES = 5
        const val WINDOW_DAYS = 28
    }
}

/** Baseline for [metric] from the [Baseline.WINDOW_DAYS] days before [todayEpochDay]. */
fun computeBaseline(records: List<DayRecord>, todayEpochDay: Long, metric: Metric): Baseline? {
    val values = records
        .filter { it.epochDay < todayEpochDay && it.epochDay >= todayEpochDay - Baseline.WINDOW_DAYS }
        .mapNotNull { metric.of(it) }
        .sorted()
    if (values.isEmpty()) return null
    val median = medianOf(values)
    val mad = medianOf(values.map { kotlin.math.abs(it - median) }.sorted())
    return Baseline(metric, median, mad, values.size)
}

fun medianOf(sorted: List<Double>): Double {
    require(sorted.isNotEmpty())
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
}

/** All four baselines at once, keyed by metric; absent when no data at all. */
fun computeBaselines(records: List<DayRecord>, todayEpochDay: Long): Map<Metric, Baseline> =
    Metric.entries.mapNotNull { m -> computeBaseline(records, todayEpochDay, m)?.let { m to it } }.toMap()

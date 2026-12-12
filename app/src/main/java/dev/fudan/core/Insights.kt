package dev.fudan.core

enum class InsightKind { SLEEP_DEBT, RESTING_HR_DRIFT, ACTIVITY_DROP }

/**
 * A detected difference from the user's own baseline. Every insight carries
 * the numbers behind it (actual, baseline, delta, days) so the advice text
 * can always show its reasons — advice without numbers is never produced.
 */
data class Insight(
    val kind: InsightKind,
    val metric: Metric,
    val actual: Double,
    val baseline: Double,
    val delta: Double,
    val days: Int,
)

/** The most recent [n] records at or before [epochDay] that have a value for [metric], newest first. */
private fun recentValues(records: List<DayRecord>, metric: Metric, epochDay: Long, n: Int): List<Double> =
    records.filter { it.epochDay <= epochDay }
        .sortedByDescending { it.epochDay }
        .mapNotNull { metric.of(it) }
        .take(n)

/**
 * Detect differences from the user's own baseline. Rules are deterministic
 * and conservative: each needs a ready baseline and three days pointing the
 * same way, so a single odd day never raises an insight.
 */
fun detectInsights(records: List<DayRecord>, todayEpochDay: Long): List<Insight> {
    val baselines = computeBaselines(records, todayEpochDay)
    val out = mutableListOf<Insight>()

    // Sleep debt: the last 3 nights together fall well short of the usual.
    baselines[Metric.SLEEP_MINUTES]?.takeIf { it.ready }?.let { b ->
        val last3 = recentValues(records, Metric.SLEEP_MINUTES, todayEpochDay, 3)
        if (last3.size == 3) {
            val shortfall = last3.sumOf { maxOf(0.0, b.median - it) }
            if (shortfall >= 120.0 && last3.all { it < b.median }) {
                out += Insight(InsightKind.SLEEP_DEBT, Metric.SLEEP_MINUTES, last3.average(), b.median, shortfall, 3)
            }
        }
    }

    // Resting heart rate drift: 3 days in a row clearly above the usual.
    baselines[Metric.RESTING_HEART_RATE]?.takeIf { it.ready }?.let { b ->
        val last3 = recentValues(records, Metric.RESTING_HEART_RATE, todayEpochDay, 3)
        if (last3.size == 3 && last3.all { it >= b.median + 3.0 } && last3.average() >= b.median + 4.0) {
            out += Insight(InsightKind.RESTING_HR_DRIFT, Metric.RESTING_HEART_RATE, last3.average(), b.median, last3.average() - b.median, 3)
        }
    }

    // Activity drop: the last 3 full days average well below the usual steps.
    // Today is excluded because it is still in progress.
    baselines[Metric.STEPS]?.takeIf { it.ready }?.let { b ->
        val last3 = recentValues(records, Metric.STEPS, todayEpochDay - 1, 3)
        if (last3.size == 3 && last3.average() <= b.median * 0.6) {
            out += Insight(InsightKind.ACTIVITY_DROP, Metric.STEPS, last3.average(), b.median, b.median - last3.average(), 3)
        }
    }

    return out
}

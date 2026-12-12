package dev.fudan.core

enum class Lang { JA, EN }

/**
 * Turns an [Insight] into one short piece of advice. The numbers that led
 * to the insight are always part of the sentence: advice in this app must
 * show its reasons. No diagnosis, no treatment — support for daily life.
 */
object Advice {
    fun text(insight: Insight, lang: Lang): String {
        val actual = Math.round(insight.actual)
        val base = Math.round(insight.baseline)
        val delta = Math.round(insight.delta)
        return when (insight.kind) {
            InsightKind.SLEEP_DEBT -> when (lang) {
                Lang.JA -> "この${insight.days}日の睡眠は、あなたの普段（約${base}分）と比べて合計${delta}分ほど不足しています。今夜は少し早めに休むのがおすすめです。"
                Lang.EN -> "Over the last ${insight.days} days you slept about $delta minutes less than your usual (about $base min). An earlier night tonight would help."
            }
            InsightKind.RESTING_HR_DRIFT -> when (lang) {
                Lang.JA -> "安静時心拍が${insight.days}日続けて普段より高めです（普段 約${base} → この${insight.days}日 約${actual}）。疲れがたまっているサインのことがあります。今日は無理をしないでください。"
                Lang.EN -> "Your resting heart rate has been higher than usual for ${insight.days} days (usual about $base, now about $actual). It can be a sign of built-up fatigue — take today gently."
            }
            InsightKind.ACTIVITY_DROP -> when (lang) {
                Lang.JA -> "この${insight.days}日の歩数は普段の約6割以下です（普段 約${base}歩 → 約${actual}歩）。短い散歩から戻していきましょう。"
                Lang.EN -> "Your steps over the last ${insight.days} days are below 60% of your usual (about $base → about $actual). A short walk is a good way back."
            }
        }
    }

    /** One-line label for a metric, used by the today card. */
    fun metricLabel(metric: Metric, lang: Lang): String = when (lang) {
        Lang.JA -> when (metric) {
            Metric.STEPS -> "歩数"
            Metric.SLEEP_MINUTES -> "睡眠"
            Metric.RESTING_HEART_RATE -> "安静時心拍"
            Metric.EXERCISE_MINUTES -> "運動"
        }
        Lang.EN -> when (metric) {
            Metric.STEPS -> "Steps"
            Metric.SLEEP_MINUTES -> "Sleep"
            Metric.RESTING_HEART_RATE -> "Resting HR"
            Metric.EXERCISE_MINUTES -> "Exercise"
        }
    }

    /** Formats a value of [metric] for display, e.g. steps with separators, sleep as h:mm. */
    fun formatValue(metric: Metric, value: Double): String = when (metric) {
        Metric.STEPS, Metric.EXERCISE_MINUTES -> String.format("%,d", Math.round(value))
        Metric.RESTING_HEART_RATE -> Math.round(value).toString()
        Metric.SLEEP_MINUTES -> {
            val m = Math.round(value)
            "${m / 60}:${String.format("%02d", m % 60)}"
        }
    }

    fun unit(metric: Metric, lang: Lang): String = when (metric) {
        Metric.STEPS -> if (lang == Lang.JA) "歩" else "steps"
        Metric.SLEEP_MINUTES -> ""
        Metric.RESTING_HEART_RATE -> "bpm"
        Metric.EXERCISE_MINUTES -> if (lang == Lang.JA) "分" else "min"
    }
}

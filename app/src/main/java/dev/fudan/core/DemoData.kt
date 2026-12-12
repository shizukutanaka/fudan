package dev.fudan.core

/**
 * Deterministic sample history, shown until real data arrives (and clearly
 * labelled as sample data in the UI). It exists so the very first launch
 * already shows what the app does: a baseline, a today card, and advice
 * with reasons. The last three days are deliberately tired — short sleep
 * and a rising resting heart rate — so the insight rules have something
 * real to find.
 */
object DemoData {
    fun history(todayEpochDay: Long, days: Int = 21): List<DayRecord> {
        val out = mutableListOf<DayRecord>()
        // A tiny deterministic generator (LCG) so the sample is stable.
        var state = 0x2F6E2B1L + todayEpochDay
        fun next(bound: Int): Int {
            state = state * 6364136223846793005L + 1442695040888963407L
            return ((state ushr 33) % bound).toInt()
        }
        for (back in days - 1 downTo 0) {
            val day = todayEpochDay - back
            val tired = back <= 2 // the most recent three days, today included
            val steps = if (tired) 4200 + next(600) else 7600 + next(1600)
            val sleep = if (tired) 330 + next(30) else 420 + next(50)
            val rhr = if (tired) 66 + next(3) else 58 + next(3)
            val exercise = if (tired) 5 + next(8) else 25 + next(20)
            out += DayRecord(day, steps, sleep, rhr, exercise)
        }
        return out
    }
}

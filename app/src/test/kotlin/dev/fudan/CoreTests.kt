package dev.fudan

import dev.fudan.core.Advice
import dev.fudan.core.Baseline
import dev.fudan.core.CryptoBox
import dev.fudan.core.DayRecord
import dev.fudan.core.DemoData
import dev.fudan.core.InsightKind
import dev.fudan.core.Lang
import dev.fudan.core.Metric
import dev.fudan.core.RecordCodec
import dev.fudan.core.computeBaseline
import dev.fudan.core.detectInsights
import javax.crypto.KeyGenerator

private var passed = 0
private var failed = 0

private fun expect(name: String, cond: Boolean) {
    if (cond) { passed++; println("PASS $name") } else { failed++; println("FAIL $name") }
}

private fun <T> expectEq(name: String, want: T, got: T) =
    expect("$name (want=$want got=$got)", want == got)

private fun record(day: Long, steps: Int? = 8000, sleep: Int? = 450, rhr: Int? = 58, ex: Int? = 30) =
    DayRecord(day, steps, sleep, rhr, ex)

fun main() {
    val today = 20000L

    // Baseline: median and readiness.
    run {
        val records = (1..10).map { record(today - it, steps = 7000 + it * 100) }
        val b = computeBaseline(records, today, Metric.STEPS)!!
        expectEq("baseline median", 7550.0, b.median)
        expect("baseline ready at 10 samples", b.ready)
        expectEq("baseline sample count", 10, b.sampleDays)
    }
    run {
        val records = (1..3).map { record(today - it) }
        val b = computeBaseline(records, today, Metric.STEPS)!!
        expect("baseline not ready at 3 samples", !b.ready)
        expectEq("baseline min samples", 5, Baseline.MIN_SAMPLES)
    }
    run {
        // Today itself and days outside the window are excluded.
        val records = listOf(record(today, steps = 99999), record(today - 40, steps = 99999)) +
            (1..6).map { record(today - it, steps = 8000) }
        val b = computeBaseline(records, today, Metric.STEPS)!!
        expectEq("baseline excludes today and old days", 8000.0, b.median)
        expectEq("baseline window samples", 6, b.sampleDays)
    }
    run {
        // Missing values are skipped, not treated as zero.
        val records = (1..6).map { record(today - it, steps = null, sleep = 400) }
        expect("baseline null when metric absent", computeBaseline(records, today, Metric.STEPS) == null)
        expect("baseline present for present metric", computeBaseline(records, today, Metric.SLEEP_MINUTES) != null)
    }

    // Insights: calm history raises nothing.
    run {
        val records = (0..13).map { record(today - it) }
        expectEq("no insights on a calm history", 0, detectInsights(records, today).size)
    }
    // Sleep debt fires with numbers attached.
    run {
        val records = (3..13).map { record(today - it) } + (0..2).map { record(today - it, sleep = 330) }
        val insights = detectInsights(records, today)
        val debt = insights.firstOrNull { it.kind == InsightKind.SLEEP_DEBT }
        expect("sleep debt detected", debt != null)
        expectEq("sleep debt shortfall", 360.0, debt!!.delta)
        expectEq("sleep debt days", 3, debt.days)
    }
    // One short night alone is not a debt.
    run {
        val records = (1..13).map { record(today - it) } + listOf(record(today, sleep = 200))
        expect("single short night raises nothing",
            detectInsights(records, today).none { it.kind == InsightKind.SLEEP_DEBT })
    }
    // Resting heart rate drift.
    run {
        val records = (3..13).map { record(today - it) } + (0..2).map { record(today - it, rhr = 66) }
        val drift = detectInsights(records, today).firstOrNull { it.kind == InsightKind.RESTING_HR_DRIFT }
        expect("rhr drift detected", drift != null)
        expectEq("rhr drift delta", 8.0, drift!!.delta)
    }
    // Activity drop uses full days only (today excluded).
    run {
        val records = (4..13).map { record(today - it) } + (1..3).map { record(today - it, steps = 3000) } +
            listOf(record(today, steps = 100))
        val drop = detectInsights(records, today).firstOrNull { it.kind == InsightKind.ACTIVITY_DROP }
        expect("activity drop detected", drop != null)
    }
    // Not enough history: no insights even when values look bad.
    run {
        val records = (0..2).map { record(today - it, sleep = 200, rhr = 90, steps = 100) }
        expectEq("no insights without a ready baseline", 0, detectInsights(records, today).size)
    }

    // Advice always carries the numbers, in both languages.
    run {
        val records = (3..13).map { record(today - it) } + (0..2).map { record(today - it, sleep = 330) }
        val debt = detectInsights(records, today).first { it.kind == InsightKind.SLEEP_DEBT }
        val ja = Advice.text(debt, Lang.JA)
        val en = Advice.text(debt, Lang.EN)
        expect("advice ja contains shortfall minutes", ja.contains("360"))
        expect("advice en contains shortfall minutes", en.contains("360"))
        expectEq("sleep formatting", "7:30", Advice.formatValue(Metric.SLEEP_MINUTES, 450.0))
        expectEq("steps formatting", "8,000", Advice.formatValue(Metric.STEPS, 8000.0))
    }

    // Codec round-trip, including nulls and ordering.
    run {
        val records = listOf(
            DayRecord(20002, 8123, 420, 58, 30),
            DayRecord(20001, null, 400, null, null),
            DayRecord(20003, 100, null, 70, 0),
        )
        val decoded = RecordCodec.decode(RecordCodec.encode(records))!!
        expectEq("codec round trip sorts and preserves", records.sortedBy { it.epochDay }, decoded)
        expect("codec rejects garbage", RecordCodec.decode("{\"v\":1,\"days\":[{\"d\":\"x\"}]}") == null)
        expect("codec rejects trailing junk", RecordCodec.decode(RecordCodec.encode(records) + "x") == null)
        expectEq("codec empty list", emptyList(), RecordCodec.decode("{\"v\":1,\"days\":[]}")!!)
    }

    // CryptoBox round-trip and tamper failure.
    run {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val plain = "ふだん health cache".toByteArray(Charsets.UTF_8)
        val sealed = CryptoBox.seal(key, plain)
        expect("sealed differs from plain", !sealed.contentEquals(plain))
        expect("crypto round trip", CryptoBox.open(key, sealed)?.contentEquals(plain) == true)
        val tampered = sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        expect("tampered ciphertext is rejected", CryptoBox.open(key, tampered) == null)
    }

    // Demo data: stable for a given day, and it exercises the insight rules.
    run {
        val a = DemoData.history(today)
        val b = DemoData.history(today)
        expectEq("demo data is deterministic", a, b)
        expectEq("demo data length", 21, a.size)
        val kinds = detectInsights(a, today).map { it.kind }.toSet()
        expect("demo triggers sleep debt", InsightKind.SLEEP_DEBT in kinds)
        expect("demo triggers rhr drift", InsightKind.RESTING_HR_DRIFT in kinds)
    }

    // Merge: updates win per day, output sorted.
    run {
        val base = listOf(DayRecord(3, steps = 1), DayRecord(1, steps = 2))
        val updates = listOf(DayRecord(3, steps = 9), DayRecord(2, steps = 5))
        val merged = dev.fudan.core.mergeDayRecords(base, updates)
        expectEq("merge size", 3, merged.size)
        expectEq("merge update wins", 9, merged.first { it.epochDay == 3L }.steps)
        expectEq("merge sorted", listOf(1L, 2L, 3L), merged.map { it.epochDay })
    }

    println("RESULT passed=$passed failed=$failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}

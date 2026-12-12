package dev.fudan.core

/**
 * Compact JSON codec for the on-device cache of [DayRecord]s. The schema is
 * fixed and tiny, so the codec is hand-written and strict: malformed input
 * decodes to null (the caller then falls back to re-reading the source)
 * instead of producing half-broken records.
 *
 * Format: {"v":1,"days":[{"d":20000,"s":8123,"sl":420,"hr":58,"ex":30}]}
 * Null metrics are omitted.
 */
object RecordCodec {
    fun encode(records: List<DayRecord>): String {
        val sb = StringBuilder()
        sb.append("{\"v\":1,\"days\":[")
        records.sortedBy { it.epochDay }.forEachIndexed { i, r ->
            if (i > 0) sb.append(',')
            sb.append("{\"d\":").append(r.epochDay)
            r.steps?.let { sb.append(",\"s\":").append(it) }
            r.sleepMinutes?.let { sb.append(",\"sl\":").append(it) }
            r.restingHeartRate?.let { sb.append(",\"hr\":").append(it) }
            r.exerciseMinutes?.let { sb.append(",\"ex\":").append(it) }
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString()
    }

    fun decode(text: String): List<DayRecord>? {
        val days = mutableListOf<DayRecord>()
        var i = 0
        fun skipWs() { while (i < text.length && text[i].isWhitespace()) i++ }
        fun expect(c: Char): Boolean { skipWs(); return if (i < text.length && text[i] == c) { i++; true } else false }
        fun number(): Long? {
            skipWs()
            val start = i
            if (i < text.length && text[i] == '-') i++
            while (i < text.length && text[i].isDigit()) i++
            if (i == start || (i == start + 1 && text[start] == '-')) return null
            return text.substring(start, i).toLongOrNull()
        }
        fun key(): String? {
            skipWs()
            if (i >= text.length || text[i] != '"') return null
            i++
            val start = i
            while (i < text.length && text[i] != '"') i++
            if (i >= text.length) return null
            val k = text.substring(start, i)
            i++
            return k
        }
        if (!expect('{')) return null
        if (key() != "v") return null
        if (!expect(':')) return null
        if (number() != 1L) return null
        if (!expect(',')) return null
        if (key() != "days") return null
        if (!expect(':')) return null
        if (!expect('[')) return null
        if (!expect(']')) {
            while (true) {
                if (!expect('{')) return null
                var d: Long? = null; var s: Int? = null; var sl: Int? = null; var hr: Int? = null; var ex: Int? = null
                while (true) {
                    val k = key() ?: return null
                    if (!expect(':')) return null
                    val v = number() ?: return null
                    when (k) {
                        "d" -> d = v
                        "s" -> s = v.toInt()
                        "sl" -> sl = v.toInt()
                        "hr" -> hr = v.toInt()
                        "ex" -> ex = v.toInt()
                        else -> return null
                    }
                    if (expect(',')) continue
                    if (expect('}')) break
                    return null
                }
                val day = d ?: return null
                days += DayRecord(day, s, sl, hr, ex)
                if (expect(',')) continue
                if (expect(']')) break
                return null
            }
        }
        if (!expect('}')) return null
        skipWs()
        if (i != text.length) return null
        return days
    }
}

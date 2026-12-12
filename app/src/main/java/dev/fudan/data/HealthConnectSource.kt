package dev.fudan.data

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import dev.fudan.core.DayRecord
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Reads the last [days] days from Health Connect and aggregates them into
 * [DayRecord]s. Read-only: this class never writes to Health Connect, and
 * the app holds no INTERNET permission, so nothing read here can leave
 * the device.
 */
class HealthConnectSource(private val context: Context) {

    companion object {
        val PERMISSIONS: Set<String> = setOf(
            HealthPermission.getReadPermission(StepsRecord::class),
            HealthPermission.getReadPermission(SleepSessionRecord::class),
            HealthPermission.getReadPermission(RestingHeartRateRecord::class),
            HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        )

        fun sdkStatus(context: Context): Int = HealthConnectClient.getSdkStatus(context)
    }

    fun clientOrNull(): HealthConnectClient? = try {
        HealthConnectClient.getOrCreate(context)
    } catch (e: Exception) {
        null
    }

    suspend fun readDays(client: HealthConnectClient, days: Int): List<DayRecord> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val startDay = today.minusDays(days.toLong() - 1)
        val range = TimeRangeFilter.between(
            startDay.atStartOfDay(zone).toInstant(),
            today.plusDays(1).atStartOfDay(zone).toInstant(),
        )

        val stepsByDay = mutableMapOf<Long, Int>()
        client.readRecords(ReadRecordsRequest(StepsRecord::class, range)).records.forEach { r ->
            val day = r.startTime.atZone(zone).toLocalDate().toEpochDay()
            stepsByDay[day] = (stepsByDay[day] ?: 0) + r.count.toInt()
        }

        val sleepByDay = mutableMapOf<Long, Int>()
        client.readRecords(ReadRecordsRequest(SleepSessionRecord::class, range)).records.forEach { r ->
            // A sleep session belongs to the morning it ends on.
            val day = r.endTime.atZone(zone).toLocalDate().toEpochDay()
            val minutes = Duration.between(r.startTime, r.endTime).toMinutes().toInt()
            if (minutes > 0) sleepByDay[day] = (sleepByDay[day] ?: 0) + minutes
        }

        val rhrByDay = mutableMapOf<Long, Long>()
        client.readRecords(ReadRecordsRequest(RestingHeartRateRecord::class, range)).records.forEach { r ->
            val day = r.time.atZone(zone).toLocalDate().toEpochDay()
            rhrByDay[day] = r.beatsPerMinute // keep the latest reading of the day
        }

        val exerciseByDay = mutableMapOf<Long, Int>()
        client.readRecords(ReadRecordsRequest(ExerciseSessionRecord::class, range)).records.forEach { r ->
            val day = r.startTime.atZone(zone).toLocalDate().toEpochDay()
            val minutes = Duration.between(r.startTime, r.endTime).toMinutes().toInt()
            if (minutes > 0) exerciseByDay[day] = (exerciseByDay[day] ?: 0) + minutes
        }

        val allDays = (stepsByDay.keys + sleepByDay.keys + rhrByDay.keys + exerciseByDay.keys).toSortedSet()
        return allDays.map { day ->
            DayRecord(
                epochDay = day,
                steps = stepsByDay[day],
                sleepMinutes = sleepByDay[day],
                restingHeartRate = rhrByDay[day]?.toInt(),
                exerciseMinutes = exerciseByDay[day],
            )
        }
    }
}

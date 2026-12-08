package io.insulinriver.cairn.test.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.ZoneId

object HealthConnectReader {
    val permissions = setOf(
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
    )

    suspend fun read(context: Context, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): ActivityContext {
        val millis = now.toEpochMilli()
        return try {
            when (HealthConnectClient.getSdkStatus(context)) {
                HealthConnectClient.SDK_UNAVAILABLE ->
                    return plain("not_available", millis, zone)
                HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
                    return plain("needs_update", millis, zone)
            }
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            val keys = keys(granted)
            if (keys.isEmpty()) return plain("access_off", millis, zone)
            val start = now.minusSeconds(24 * 60 * 60)
            val range = TimeRangeFilter.between(start, now)
            val midnight = now.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant()
            val today = TimeRangeFilter.between(midnight, now)
            val failed = ArrayList<String>()
            var first: Throwable? = null
            fun note(type: String, error: Throwable) {
                failed += type
                if (first == null) first = error
            }
            val exercise = if ("exercise" !in keys) null else try {
                client.readRecords(
                    ReadRecordsRequest(ExerciseSessionRecord::class, timeRangeFilter = range),
                ).records.maxByOrNull { it.endTime }
            } catch (error: Throwable) {
                note("exercise", error)
                null
            }
            val sleep = if ("sleep" !in keys) null else try {
                client.readRecords(
                    ReadRecordsRequest(SleepSessionRecord::class, timeRangeFilter = range),
                ).records.maxByOrNull { it.endTime }
            } catch (error: Throwable) {
                note("sleep", error)
                null
            }
            val steps = if ("steps" !in keys) null else try {
                client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), today))[StepsRecord.COUNT_TOTAL]
            } catch (error: Throwable) {
                note("steps", error)
                null
            }
            val calories = if ("calories" !in keys) null else try {
                client.aggregate(
                    AggregateRequest(setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL), today),
                )[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
            } catch (error: Throwable) {
                note("calories", error)
                null
            }
            val heart = if ("heart_rate" !in keys) null else try {
                client.readRecords(
                    ReadRecordsRequest(HeartRateRecord::class, timeRangeFilter = range),
                ).records.flatMap { record -> record.samples.map { it.time to it.beatsPerMinute } }
                    .maxByOrNull { it.first }?.second?.toInt()
            } catch (error: Throwable) {
                note("heart_rate", error)
                null
            }
            val origins = LinkedHashSet<String>()
            var originFailed = false
            if (keys.size == 5) {
                try {
                    client.readRecords(ReadRecordsRequest(StepsRecord::class, timeRangeFilter = range)).records.forEach { record ->
                        val pkg = record.metadata.dataOrigin.packageName
                        if (pkg.isNotBlank()) origins += pkg
                    }
                } catch (_: Throwable) {
                    originFailed = true
                }
                try {
                    client.readRecords(ReadRecordsRequest(SleepSessionRecord::class, timeRangeFilter = range)).records.forEach { record ->
                        val pkg = record.metadata.dataOrigin.packageName
                        if (pkg.isNotBlank()) origins += pkg
                    }
                } catch (_: Throwable) {
                    originFailed = true
                }
            }
            val view = mapActivity(
                "available",
                keys,
                exercise?.let { exerciseName(it.exerciseType) },
                exercise?.startTime?.toEpochMilli(),
                exercise?.endTime?.toEpochMilli(),
                sleep?.startTime?.toEpochMilli(),
                sleep?.endTime?.toEpochMilli(),
                steps,
                calories,
                heart,
                millis,
                zone.id,
            )
            val failure = first
            val shaped = if (failure == null) view else applyReadFailures(view, failed.toTypedArray(), failure.javaClass.simpleName)
            val packages = origins.toTypedArray()
            val labels = Array<String?>(packages.size) { index -> applicationLabel(context, packages[index]) }
            withHealthSetup(shaped, keys.size, packages, originFailed || failure != null && packages.isEmpty(), labels)
        } catch (error: Throwable) {
            plain("read_failed", millis, zone).copy(debug = "Health Connect: read failed (${error.javaClass.simpleName})")
        }
    }

    private fun keys(granted: Set<String>): Array<String> {
        val out = ArrayList<String>()
        if (HealthPermission.getReadPermission(ExerciseSessionRecord::class) in granted) out += "exercise"
        if (HealthPermission.getReadPermission(SleepSessionRecord::class) in granted) out += "sleep"
        if (HealthPermission.getReadPermission(StepsRecord::class) in granted) out += "steps"
        if (HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class) in granted) out += "calories"
        if (HealthPermission.getReadPermission(HeartRateRecord::class) in granted) out += "heart_rate"
        return out.toTypedArray()
    }

    private fun exerciseName(type: Int): String = when (type) {
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Walk"
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "Run"
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "Bike"
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "Hike"
        ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "Yoga"
        else -> "Exercise"
    }

    private fun plain(kind: String, now: Long, zone: ZoneId) =
        mapActivity(kind, emptyArray(), null, null, null, null, null, null, null, null, now, zone.id)

    private fun applicationLabel(context: Context, packageName: String): String? = try {
        val info = context.packageManager.getApplicationInfo(packageName, 0)
        context.packageManager.getApplicationLabel(info)?.toString()
    } catch (_: Throwable) {
        null
    }
}

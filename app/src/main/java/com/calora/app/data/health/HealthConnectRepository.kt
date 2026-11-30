package com.calora.app.data.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.calora.app.data.repo.DiaryRepository
import com.calora.app.data.repo.ProfileRepository
import com.calora.app.data.repo.WeightRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

enum class HealthStatus { AVAILABLE, NOT_INSTALLED, UPDATE_REQUIRED, UNSUPPORTED }

/**
 * Reads steps, active calories and weight from Health Connect (Google Fit, Samsung Health,
 * watches and smart scales write there). Read-only: Calora never writes to it.
 * Active calories replace the day's manual activity; weights are imported only for
 * days without a measurement already in Calora.
 */
class HealthConnectRepository(
    private val context: Context,
    private val diary: DiaryRepository,
    private val weights: WeightRepository,
    private val profiles: ProfileRepository,
) {
    private val prefs = context.getSharedPreferences("calora_health", Context.MODE_PRIVATE)
    private val _lastSync = MutableStateFlow(prefs.getLong("lastSync", 0))
    val lastSync = _lastSync.asStateFlow()

    val permissions: Set<String> = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
    )

    fun status(): HealthStatus = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> HealthStatus.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthStatus.UPDATE_REQUIRED
        else -> if (android.os.Build.VERSION.SDK_INT >= 28) HealthStatus.NOT_INSTALLED else HealthStatus.UNSUPPORTED
    }

    fun isEnabled(userId: String) = prefs.getBoolean("enabled.$userId", false)
    fun setEnabled(userId: String, on: Boolean) = prefs.edit().putBoolean("enabled.$userId", on).apply()

    private val client get() = HealthConnectClient.getOrCreate(context)

    suspend fun hasPermissions(): Boolean =
        status() == HealthStatus.AVAILABLE && runCatching { client.permissionController.getGrantedPermissions().containsAll(permissions) }.getOrDefault(false)

    /** Quiet sync for app start: does nothing unless the user connected Health Connect. */
    suspend fun syncIfEnabled(userId: String) {
        if (isEnabled(userId) && hasPermissions()) runCatching { sync(userId) }
    }

    /** Pulls the last [days] days; returns a short summary for the UI. */
    suspend fun sync(userId: String, days: Long = 7): String {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        var stepsToday = 0
        for (i in 0 until days) {
            val d = today.minusDays(i)
            val start = d.atStartOfDay(zone).toInstant()
            val end = if (i == 0L) Instant.now() else d.plusDays(1).atStartOfDay(zone).toInstant()
            val agg = client.aggregate(
                AggregateRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL, ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                )
            )
            val steps = (agg[StepsRecord.COUNT_TOTAL] ?: 0L).toInt()
            val kcal = agg[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories?.roundToInt()?.takeIf { it > 0 }
            if (i == 0L) stepsToday = steps
            if (steps > 0 || kcal != null) diary.setHealth(userId, d, steps, kcal?.coerceAtMost(5000))
        }

        val since = Instant.ofEpochMilli(prefs.getLong("weightSince.$userId", today.minusDays(30).atStartOfDay(zone).toInstant().toEpochMilli()))
        val records = client.readRecords(ReadRecordsRequest(WeightRecord::class, TimeRangeFilter.after(since))).records
        var imported = 0
        records.groupBy { it.time.atZone(zone).toLocalDate() }.forEach { (date, list) ->
            val kg = list.maxBy { it.time }.weight.inKilograms
            if (!date.isAfter(today) && kg in 25.0..350.0 && !weights.hasOnDate(userId, date)) {
                weights.log(userId, date, kg, "Health Connect"); imported++
            }
        }
        records.maxOfOrNull { it.time }?.let { prefs.edit().putLong("weightSince.$userId", it.toEpochMilli() + 1).apply() }
        if (imported > 0) weights.all(userId).filter { !it.deleted }.maxByOrNull { it.date }?.let { profiles.onWeightLogged(userId, it.weightKg) }

        val now = System.currentTimeMillis()
        prefs.edit().putLong("lastSync", now).apply(); _lastSync.value = now
        return buildString {
            append("Сегодня $stepsToday шагов")
            if (imported > 0) append(", импортировано измерений веса: $imported")
        }
    }
}

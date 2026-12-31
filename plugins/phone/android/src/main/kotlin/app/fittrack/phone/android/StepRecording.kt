package app.fittrack.phone.android

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import app.fittrack.shared.android.OwnSteps
import java.time.Instant

/** Steps taken between two moments (ms). */
data class StepSpan(val fromMs: Long, val toMs: Long, val steps: Int)

/** Somebody else on the phone who writes the steps down all day, so that the app need not run. */
interface StepRecording {
    /** The phone can do it. */
    fun supported(): Boolean
    /** It does, and the app may read it. */
    fun available(): Boolean
    suspend fun read(fromMs: Long, toMs: Long): List<StepSpan>
}

/**
 * Health Connect, part of Android: since Android 14 the phone counts its steps into it, without a notification and with
 * every app closed, from when the first app may read steps there. Only what the phone itself counted is read: a band's
 * steps come in through its own plugin. Android lets the app read it while it is open.
 */
class HealthConnectSteps(private val context: Context) : StepRecording {
    override fun supported() = OwnSteps.supported()

    override fun available() = supported() && ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

    override suspend fun read(fromMs: Long, toMs: Long): List<StepSpan> {
        val client = HealthConnectClient.getOrCreate(context)
        val phones = OwnSteps.origin(context)
        val found = ArrayList<StepSpan>()
        var page: String? = null
        do {
            val answer = client.readRecords(ReadRecordsRequest(
                StepsRecord::class, TimeRangeFilter.between(Instant.ofEpochMilli(fromMs), Instant.ofEpochMilli(toMs)), pageSize = 1000, pageToken = page,
            ))
            answer.records.filter { phones(it.metadata.dataOrigin.packageName) }
                .mapTo(found) { StepSpan(it.startTime.toEpochMilli(), it.endTime.toEpochMilli(), it.count.toInt()) }
            page = answer.pageToken
        } while (page != null)
        return found
    }

    companion object {
        val PERMISSION = HealthPermission.getReadPermission(StepsRecord::class)
    }
}

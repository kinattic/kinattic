package app.fittrack.healthconnect.android

import app.fittrack.plugin.tr

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseRoute
import androidx.health.connect.client.records.ExerciseRouteResult
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import app.fittrack.shared.health.HealthDay
import app.fittrack.shared.health.HealthExercise
import app.fittrack.shared.health.HealthKind
import app.fittrack.shared.health.HealthSample
import app.fittrack.shared.health.HealthSleep
import app.fittrack.shared.health.HealthSnapshot
import app.fittrack.shared.health.SleepStage
import app.fittrack.shared.health.TrackState
import app.fittrack.shared.health.TrackStore
import app.fittrack.shared.health.WorkoutTrack
import app.fittrack.plugin.ActivityType
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
import kotlin.reflect.KClass

/** Reads Health Connect into a plain [HealthSnapshot]. Only kinds with a granted permission are read. */
class HealthConnectReader(
    private val client: HealthConnectClient,
    /** Our own package: anything we wrote is skipped (we write nothing today, but stay safe). */
    private val ownPackage: String,
    private val zone: ZoneId = ZoneId.systemDefault(),
    /** Where workout routes and heart rate are saved; null skips them. */
    private val tracks: TrackStore? = null,
    /** Tells the steps this phone counted itself: those are the phone plugin's, and must not pass for a band's. */
    private val phones: suspend () -> (String) -> Boolean = { { false } },
) {
    suspend fun read(fromDay: LocalDate, now: Instant, granted: Set<String>): HealthSnapshot {
        val kinds = KINDS.filterTo(HashSet()) { kindPermission(it) in granted }
        val from = fromDay.atStartOfDay(zone).toInstant()
        val days = if (kinds.any { it in DAY_KINDS }) days(fromDay, now, kinds) else emptyList()
        return HealthSnapshot(
            fromEpochMs = from.toEpochMilli(),
            toEpochMs = now.toEpochMilli(),
            days = days,
            exercises = if (HealthKind.EXERCISE in kinds) exercises(from, now, granted) else emptyList(),
            sleeps = if (HealthKind.SLEEP in kinds) sleeps(from, now) else emptyList(),
            weights = if (HealthKind.WEIGHT in kinds) readAll(WeightRecord::class, from, now).map { HealthSample(it.metadata.id, it.time.toEpochMilli(), it.weight.inKilograms, it.metadata.dataOrigin.packageName) } else emptyList(),
            bodyFat = if (HealthKind.BODY_FAT in kinds) readAll(BodyFatRecord::class, from, now).map { HealthSample(it.metadata.id, it.time.toEpochMilli(), it.percentage.value, it.metadata.dataOrigin.packageName) } else emptyList(),
            kinds = kinds,
        )
    }

    private suspend fun days(fromDay: LocalDate, now: Instant, kinds: Set<HealthKind>): List<HealthDay> {
        val metrics = buildSet<AggregateMetric<*>> {
            if (HealthKind.DISTANCE in kinds) add(DistanceRecord.DISTANCE_TOTAL)
            if (HealthKind.HEART_RATE in kinds) { add(HeartRateRecord.BPM_AVG); add(HeartRateRecord.BPM_MIN); add(HeartRateRecord.BPM_MAX) }
            if (HealthKind.RESTING_HEART_RATE in kinds) add(RestingHeartRateRecord.BPM_AVG)
        }
        val end = LocalDateTime.ofInstant(now, zone)
        val groups = if (metrics.isEmpty()) emptyList() else client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(metrics, TimeRangeFilter.between(fromDay.atStartOfDay(), end), Period.ofDays(1)),
        )
        val worn = if (HealthKind.STEPS in kinds) wornSteps(fromDay, end, now) else emptyMap()
        // Blood oxygen has no aggregate: average the day's readings ourselves.
        val oxygen = if (HealthKind.OXYGEN in kinds) {
            readAll(OxygenSaturationRecord::class, fromDay.atStartOfDay(zone).toInstant(), now)
                .groupBy { LocalDate.ofInstant(it.time, zone) }
                .mapValues { (_, v) -> v.map { it.percentage.value }.average() }
        } else emptyMap()

        val byDate = groups.associateBy { it.startTime.toLocalDate() }
        val dates = generateSequence(fromDay) { it.plusDays(1) }.takeWhile { !it.isAfter(end.toLocalDate()) }
        return dates.map { date ->
            val r = byDate[date]?.result
            HealthDay(
                date = date,
                startEpochMs = date.atStartOfDay(zone).toInstant().toEpochMilli(),
                steps = worn[date],
                distanceM = r?.get(DistanceRecord.DISTANCE_TOTAL)?.inMeters,
                heartRateAvg = r?.get(HeartRateRecord.BPM_AVG)?.toDouble(),
                heartRateMin = r?.get(HeartRateRecord.BPM_MIN)?.toDouble(),
                heartRateMax = r?.get(HeartRateRecord.BPM_MAX)?.toDouble(),
                restingHeartRate = r?.get(RestingHeartRateRecord.BPM_AVG)?.toDouble(),
                oxygenPct = oxygen[date],
            )
        }.toList()
    }

    /** The steps of each day without the phone's own. Health Connect can only be told which apps to add up, so those are looked up first. */
    private suspend fun wornSteps(fromDay: LocalDate, end: LocalDateTime, now: Instant): Map<LocalDate, Long> {
        val phone = phones()
        val apps = readAll(StepsRecord::class, fromDay.atStartOfDay(zone).toInstant(), now).map { it.metadata.dataOrigin }.filterNot { phone(it.packageName) }.toSet()
        if (apps.isEmpty()) return emptyMap()
        return client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(fromDay.atStartOfDay(), end), Period.ofDays(1), apps),
        ).mapNotNull { g -> g.result[StepsRecord.COUNT_TOTAL]?.let { g.startTime.toLocalDate() to it } }.toMap()
    }

    private suspend fun exercises(from: Instant, now: Instant, granted: Set<String>): List<HealthExercise> =
        readAll(ExerciseSessionRecord::class, from, now).map { s ->
            val origin = s.metadata.dataOrigin
            val metrics = buildSet<AggregateMetric<*>> {
                if (perm(ActiveCaloriesBurnedRecord::class) in granted) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
                if (perm(DistanceRecord::class) in granted) add(DistanceRecord.DISTANCE_TOTAL)
                if (perm(HeartRateRecord::class) in granted) { add(HeartRateRecord.BPM_AVG); add(HeartRateRecord.BPM_MAX) }
                if (perm(StepsRecord::class) in granted) add(StepsRecord.COUNT_TOTAL)
            }
            // Totals from the same app that wrote the session, so a phone's own step count doesn't mix in.
            val r = if (metrics.isEmpty() || !s.endTime.isAfter(s.startTime)) null else runCatching {
                client.aggregate(AggregateRequest(metrics, TimeRangeFilter.between(s.startTime, s.endTime), setOf(DataOrigin(origin.packageName))))
            }.getOrNull()
            val type = activityType(s.exerciseType)
            val track = tracks?.let { track(s, it, perm(HeartRateRecord::class) in granted) }
            val routeState = when {
                track?.hasRoute == true -> TrackState.ROUTE
                s.exerciseRouteResult is ExerciseRouteResult.ConsentRequired -> TrackState.ROUTE_NEEDS_CONSENT
                track?.heartRate?.isNotEmpty() == true -> TrackState.HEART_RATE
                else -> TrackState.NONE
            }
            HealthExercise(
                id = s.metadata.id,
                type = type,
                treadmill = s.exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL,
                title = s.title?.takeIf { it.isNotBlank() } ?: exerciseName(s.exerciseType),
                startEpochMs = s.startTime.toEpochMilli(),
                endEpochMs = s.endTime.toEpochMilli(),
                activeKcal = r?.get(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)?.inKilocalories,
                distanceM = r?.get(DistanceRecord.DISTANCE_TOTAL)?.inMeters,
                heartRateAvg = r?.get(HeartRateRecord.BPM_AVG)?.toDouble(),
                heartRateMax = r?.get(HeartRateRecord.BPM_MAX)?.toDouble(),
                steps = r?.get(StepsRecord.COUNT_TOTAL),
                source = origin.packageName,
                track = routeState,
                routeDistanceM = track?.takeIf { it.hasRoute }?.distanceM(),
                elevationGainM = track?.takeIf { it.hasRoute }?.elevationGainM(),
            )
        }

    /**
     * The saved route and heart rate of a workout, reading them from Health Connect the first time
     * (and the route again once the person allowed it). Null when there is neither.
     */
    private suspend fun track(s: ExerciseSessionRecord, store: TrackStore, heartRateAllowed: Boolean): WorkoutTrack? {
        val id = s.metadata.id
        val saved = store.load(id)
        val route = (s.exerciseRouteResult as? ExerciseRouteResult.Data)?.exerciseRoute?.trackPoints()
        val needRoute = saved?.hasRoute != true && route != null && route.size >= 2
        val needHr = saved?.heartRate.isNullOrEmpty() && heartRateAllowed
        if (!needRoute && !needHr) return saved
        val beats = if (needHr) runCatching {
            heartRateSamples(s.startTime, s.endTime)
                .filter { it.third == s.metadata.dataOrigin.packageName }
                .map { WorkoutTrack.Beat(it.first, it.second.toInt()) }
        }.getOrDefault(emptyList()) else saved?.heartRate.orEmpty()
        val fresh = WorkoutTrack(
            hcId = id,
            points = if (needRoute) route.orEmpty() else saved?.points.orEmpty(),
            heartRate = beats.ifEmpty { saved?.heartRate.orEmpty() },
        )
        if (fresh.points.isEmpty() && fresh.heartRate.isEmpty()) return saved
        if (fresh != saved) store.save(fresh)
        return fresh
    }

    private suspend fun sleeps(from: Instant, now: Instant): List<HealthSleep> =
        // A night that began before the window still belongs to its first morning.
        readAll(SleepSessionRecord::class, from.minus(Duration.ofHours(18)), now).map { s ->
            val minutes = HashMap<SleepStage, Double>()
            s.stages.forEach { st ->
                val m = Duration.between(st.startTime, st.endTime).toMillis() / 60_000.0
                minutes.merge(sleepStage(st.stage), m, Double::plus)
            }
            HealthSleep(s.metadata.id, s.startTime.toEpochMilli(), s.endTime.toEpochMilli(), minutes, s.metadata.dataOrigin.packageName)
        }

    /** Every heart rate sample between [from] and [to] (what a band measured during a workout), oldest first, with the app it came through. */
    suspend fun heartRateSamples(from: Instant, to: Instant): List<Triple<Long, Double, String>> =
        readAll(HeartRateRecord::class, from, to)
            .flatMap { r -> r.samples.map { Triple(it.time.toEpochMilli(), it.beatsPerMinute.toDouble(), r.metadata.dataOrigin.packageName) } }
            .sortedBy { it.first }

    /** The newest blood oxygen reading between [from] and [to] (time, %), or null. */
    suspend fun latestOxygen(from: Instant, to: Instant): Pair<Long, Double>? =
        readAll(OxygenSaturationRecord::class, from, to).maxByOrNull { it.time }?.let { it.time.toEpochMilli() to it.percentage.value }

    private suspend fun <T : Record> readAll(type: KClass<T>, from: Instant, to: Instant): List<T> {
        val out = ArrayList<T>()
        var page: String? = null
        do {
            val res = client.readRecords(ReadRecordsRequest(type, TimeRangeFilter.between(from, to), pageSize = 1000, pageToken = page))
            out += res.records.filter { it.metadata.dataOrigin.packageName != ownPackage }
            page = res.pageToken
        } while (page != null)
        return out
    }

    companion object {
        private val KINDS = HealthKind.entries - HealthKind.WELLNESS
        private val DAY_KINDS = setOf(HealthKind.STEPS, HealthKind.DISTANCE, HealthKind.HEART_RATE, HealthKind.RESTING_HEART_RATE, HealthKind.OXYGEN)

        fun perm(type: KClass<out Record>): String = HealthPermission.getReadPermission(type)

        fun kindPermission(kind: HealthKind): String = perm(
            when (kind) {
                HealthKind.STEPS -> StepsRecord::class
                HealthKind.DISTANCE -> DistanceRecord::class
                HealthKind.HEART_RATE -> HeartRateRecord::class
                HealthKind.RESTING_HEART_RATE -> RestingHeartRateRecord::class
                HealthKind.OXYGEN -> OxygenSaturationRecord::class
                HealthKind.EXERCISE -> ExerciseSessionRecord::class
                HealthKind.SLEEP -> SleepSessionRecord::class
                HealthKind.WEIGHT -> WeightRecord::class
                HealthKind.BODY_FAT -> BodyFatRecord::class
                HealthKind.WELLNESS -> error("not read from Health Connect")
            },
        )

        /** Everything the plugin asks for. Active calories has no kind of its own: it feeds workouts. */
        /**
         * Lets Health Connect hand over routes other apps (Gadgetbridge) saved, without asking per
         * workout. Android ignores it in a permission request: the person turns it on by hand in
         * Health Connect (KinAttic › Exercise routes › Allow all), so it is not in [PERMISSIONS].
         * Without it, each route is allowed once from the workout screen.
         */
        const val READ_EXERCISE_ROUTES = "android.permission.health.READ_EXERCISE_ROUTES"

        /** What the permission screen can grant. */
        val PERMISSIONS: Set<String> = KINDS.map { kindPermission(it) }.toSet() + perm(ActiveCaloriesBurnedRecord::class)

        /** Everything KinAttic reads, the routes switch included where the phone has it (Android 15+). */
        val ALL_PERMISSIONS: Set<String> = PERMISSIONS + (if (android.os.Build.VERSION.SDK_INT >= 35) setOf(READ_EXERCISE_ROUTES) else emptySet())

        fun activityType(t: Int): ActivityType = when (t) {
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> ActivityType.CYCLING
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> ActivityType.CYCLING_INDOOR
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> ActivityType.RUNNING
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> ActivityType.WALKING
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> ActivityType.HIKING
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL, ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> ActivityType.SWIMMING
            ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING,
            ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS -> ActivityType.STRENGTH
            else -> ActivityType.OTHER
        }

        fun exerciseName(t: Int): String = when (t) {
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> tr("Cycling")
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> tr("Indoor cycling")
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> tr("Run")
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> tr("Treadmill run")
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> tr("Walk")
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> tr("Hike")
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL -> tr("Pool swim")
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> tr("Open water swim")
            ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> tr("Strength training")
            ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS -> tr("Calisthenics")
            ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> tr("Yoga")
            ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE -> tr("Rowing machine")
            ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL -> tr("Elliptical")
            ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "HIIT"
            else -> tr("Workout")
        }

        fun sleepStage(s: Int): SleepStage = when (s) {
            SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED -> SleepStage.AWAKE
            SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> SleepStage.OUT_OF_BED
            SleepSessionRecord.STAGE_TYPE_LIGHT -> SleepStage.LIGHT
            SleepSessionRecord.STAGE_TYPE_DEEP -> SleepStage.DEEP
            SleepSessionRecord.STAGE_TYPE_REM -> SleepStage.REM
            SleepSessionRecord.STAGE_TYPE_SLEEPING -> SleepStage.SLEEPING
            else -> SleepStage.UNKNOWN
        }
    }
}

internal fun ExerciseRoute.trackPoints(): List<WorkoutTrack.Point> =
    route.map { WorkoutTrack.Point(it.time.toEpochMilli(), it.latitude, it.longitude, it.altitude?.inMeters) }

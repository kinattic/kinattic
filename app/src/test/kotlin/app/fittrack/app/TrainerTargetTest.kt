package app.fittrack.app

import app.fittrack.shared.android.GattClient
import app.fittrack.shared.android.GattException
import app.fittrack.shared.android.GattLink
import app.fittrack.shared.ble.GattUuids
import app.fittrack.smarttrainer.android.FtmsTrainer
import app.fittrack.smarttrainer.android.TargetProblem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

/** The trainer gets every power target, on every ride of a connection. */
@OptIn(ExperimentalCoroutinesApi::class)
class TrainerTargetTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))

    /** Follows targets only while started, as real trainers do. */
    private class PretendTrainer(val range: ByteArray = byteArrayOf(0, 0, 0xD0.toByte(), 7, 1, 0), val targetsInFeatures: Boolean = true) : GattLink {
        override val notifications = MutableSharedFlow<GattClient.Notification>(extraBufferCapacity = 64)
        var started = false
        var answer = 1
        @Volatile var watts: Int? = null
        @Volatile var sent = 0

        override fun properties(service: UUID, characteristic: UUID) = 0x20
        override fun has(service: UUID, characteristic: UUID) = true
        override suspend fun read(service: UUID, characteristic: UUID) = when (characteristic) {
            GattUuids.SUPPORTED_POWER_RANGE -> range
            GattUuids.FTMS_FEATURE -> byteArrayOf(0, 0, 0, 0, if (targetsInFeatures) 8 else 0, 0, 0, 0)
            else -> throw GattException("no such characteristic")
        }
        override suspend fun subscribe(service: UUID, characteristic: UUID, indicate: Boolean) = Unit
        override suspend fun write(service: UUID, characteristic: UUID, value: ByteArray, withResponse: Boolean) {
            when (value[0].toInt()) {
                0x07 -> started = true
                0x08 -> { started = false; watts = null }
                0x05 -> { sent++; if (started && answer == 1) watts = (value[1].toInt() and 0xFF) or (value[2].toInt() shl 8) }
            }
            val result = if (value[0].toInt() == 0x05) answer else 1
            notifications.tryEmit(GattClient.Notification(GattUuids.FTMS_CONTROL_POINT, byteArrayOf(0x80.toByte(), value[0], result.toByte())))
        }
        fun status(code: Int) = notifications.tryEmit(GattClient.Notification(GattUuids.FTMS_STATUS, byteArrayOf(code.toByte(), 1)))
    }

    private var problem: TargetProblem? = null

    private suspend fun connect(p: PretendTrainer) = FtmsTrainer(p, scope, {}) { problem = it }.also { withContext(scope.coroutineContext) { it.setUp() } }

    private suspend fun until(what: String, check: () -> Boolean) =
        try { withTimeout(8_000) { while (!check()) delay(10) } } catch (e: Exception) { throw AssertionError("never: $what", e) }

    @After fun close() = scope.cancel()

    @Test fun changesReachTheTrainerOnTheSecondRideToo() = runBlocking {
        val p = PretendTrainer()
        val t = connect(p)
        t.setTargetPower(50); until("first target") { p.watts == 50 }
        t.setTargetPower(60); until("raised") { p.watts == 60 }
        withContext(scope.coroutineContext) { t.stop() }
        assertEquals(null, p.watts)
        t.setTargetPower(100); until("second ride") { p.watts == 100 }
        t.setTargetPower(110); until("raised on the second ride") { p.watts == 110 }
    }

    @Test fun aTrainerThatStoppedByItselfIsStartedAgain() = runBlocking {
        val p = PretendTrainer()
        val t = connect(p)
        t.setTargetPower(80); until("target") { p.watts == 80 }
        p.started = false; p.status(0x02)
        delay(100)
        t.setTargetPower(90); until("after a stop") { p.watts == 90 }
    }

    @Test fun theTargetIsRepeatedUntilTheRideEnds() = runBlocking {
        val p = PretendTrainer()
        val t = connect(p)
        t.setTargetPower(80); until("repeated") { p.sent >= 3 }
        withContext(scope.coroutineContext) { t.stop() }
        val before = p.sent
        delay(FtmsTrainer.REPEAT_MS + 500)
        assertEquals(before, p.sent)
        assertEquals(null, p.watts)
    }

    @Test fun emptyRangeAndFeaturesDoNotHoldTargetsBack() = runBlocking {
        val p = PretendTrainer(range = ByteArray(6), targetsInFeatures = false)
        val t = connect(p)
        t.setTargetPower(150); until("target") { p.watts == 150 }
    }

    @Test fun aRefusedTargetIsReported() = runBlocking {
        val p = PretendTrainer()
        val t = connect(p)
        p.answer = 4
        t.setTargetPower(150); until("refused") { problem == TargetProblem.REFUSED }
        p.answer = 2
        t.setTargetPower(160); until("not supported") { problem == TargetProblem.READ_ONLY }
        p.answer = 1
        t.setTargetPower(170); until("taken again") { p.watts == 170 && problem == null }
    }
}

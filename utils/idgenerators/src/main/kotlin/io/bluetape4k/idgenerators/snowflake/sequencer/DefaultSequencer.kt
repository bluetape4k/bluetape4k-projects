package io.bluetape4k.idgenerators.snowflake.sequencer

import io.bluetape4k.idgenerators.getMachineId
import io.bluetape4k.idgenerators.snowflake.MAX_MACHINE_ID
import io.bluetape4k.idgenerators.snowflake.MAX_SEQUENCE
import io.bluetape4k.idgenerators.snowflake.SnowflakeId
import io.bluetape4k.idgenerators.snowflake.makeId
import io.bluetape4k.logging.KLogging
import java.util.concurrent.locks.ReentrantLock
import java.util.function.LongSupplier
import kotlin.concurrent.withLock
import kotlin.math.absoluteValue

internal class DefaultSequencer(machineId: Int = getMachineId(MAX_MACHINE_ID)): Sequencer, SnowflakeValueSequencer {

    companion object: KLogging() {
        @JvmSynthetic
        internal fun withClock(machineId: Int, clock: LongSupplier): DefaultSequencer =
            DefaultSequencer(machineId).apply { this.clock = clock }
    }

    private var clock = LongSupplier(System::currentTimeMillis)

    override val machineId: Int = machineId.absoluteValue % MAX_MACHINE_ID

    @Volatile
    private var lastTimestamp: Long = -1L

    private var sequence: Int = 0

    private val lock = ReentrantLock()

    /** 시계가 역행하면 마지막 논리 시각에서 발급을 이어갑니다. */
    override fun nextSequence(): SnowflakeId =
        lock.withLock {
            nextSequenceInternal()
        }

    override fun nextValue(): Long =
        lock.withLock {
            updateState()
            makeId(lastTimestamp, machineId, sequence)
        }

    override fun nextSequences(size: Int): Sequence<SnowflakeId> =
        generateSequence { nextSequence() }.take(size)

    private fun nextSequenceInternal(): SnowflakeId {
        updateState()
        return SnowflakeId(lastTimestamp, machineId, sequence)
    }

    private fun updateState() {
        val now = clock.asLong
        when {
            now > lastTimestamp -> {
                lastTimestamp = now
                sequence = 0
            }
            sequence < MAX_SEQUENCE - 1 -> sequence++
            else -> {
                lastTimestamp++
                sequence = 0
            }
        }
    }
}

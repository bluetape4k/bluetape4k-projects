package io.bluetape4k.idgenerators.snowflake.sequencer

import io.bluetape4k.idgenerators.snowflake.MAX_MACHINE_ID
import io.bluetape4k.idgenerators.snowflake.MAX_SEQUENCE
import io.bluetape4k.idgenerators.snowflake.SnowflakeId
import io.bluetape4k.idgenerators.snowflake.makeId
import io.bluetape4k.logging.KLogging
import java.util.concurrent.locks.ReentrantLock
import java.util.function.LongSupplier
import kotlin.concurrent.withLock

/**
 * 순번이 소진되면 다음 머신 번호를 사용합니다. 한 논리 밀리초의 모든 조합을
 * 사용하면 시스템 시각을 기다리지 않고 논리 시각을 1ms 전진시킵니다.
 * 시계가 역행하거나 발급량이 많으면 ID 시각이 실제 시각보다 앞설 수 있습니다.
 *
 * ```kotlin
 * val sequencer = GlobalSequencer()
 * val sid: SnowflakeId = sequencer.nextSequence()
 * // sid.value > 0L
 * val sids: List<SnowflakeId> = sequencer.nextSequences(10).toList()
 * // sids.size == 10
 * ```
 */
class GlobalSequencer: Sequencer, SnowflakeValueSequencer {

    companion object: KLogging() {
        @JvmSynthetic
        internal fun withClock(clock: LongSupplier): GlobalSequencer =
            GlobalSequencer().apply { this.clock = clock }
    }

    private var clock = LongSupplier(System::currentTimeMillis)

    @Volatile
    private var lastTimestamp: Long = -1L

    @Volatile
    override var machineId: Int = 0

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

    /**
     * 지정한 개수만큼 [SnowflakeId]를 지연 생성합니다.
     *
     * ```kotlin
     * val sequencer = GlobalSequencer()
     * val sids: List<SnowflakeId> = sequencer.nextSequences(5).toList()
     * // sids.size == 5
     * ```
     *
     * @param size 생성할 SnowflakeId 수
     */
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
                machineId = 0
                sequence = 0
            }
            sequence < MAX_SEQUENCE - 1 -> sequence++
            machineId < MAX_MACHINE_ID - 1 -> {
                machineId++
                sequence = 0
            }
            else -> {
                lastTimestamp++
                machineId = 0
                sequence = 0
            }
        }
    }
}

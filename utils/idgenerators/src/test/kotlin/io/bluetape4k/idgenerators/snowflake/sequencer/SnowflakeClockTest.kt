package io.bluetape4k.idgenerators.snowflake.sequencer

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.idgenerators.snowflake.EPOCH
import io.bluetape4k.idgenerators.snowflake.MAX_MACHINE_ID
import io.bluetape4k.idgenerators.snowflake.MAX_SEQUENCE
import io.bluetape4k.idgenerators.snowflake.makeId
import io.bluetape4k.junit5.concurrency.MultithreadingTester
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.util.concurrent.ConcurrentHashMap
import java.util.function.LongSupplier

class SnowflakeClockTest {

    private val start = EPOCH + 1_000L

    private fun sequencer(global: Boolean, clock: LongSupplier): Sequencer =
        if (global) GlobalSequencer.withClock(clock) else DefaultSequencer.withClock(7, clock)

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `시계가 역행하고 회복해도 이미 발급한 조합을 재사용하지 않는다`(global: Boolean) {
        val times = longArrayOf(start, start + 1, start, start + 1, start + 2).iterator()
        val source = sequencer(global) { times.nextLong() }
        val values = source as SnowflakeValueSequencer
        val machine = source.machineId

        source.nextSequence().value shouldBeEqualTo makeId(start, machine, 0)
        values.nextValue() shouldBeEqualTo makeId(start + 1, machine, 0)
        source.nextSequence().value shouldBeEqualTo makeId(start + 1, machine, 1)
        values.nextValue() shouldBeEqualTo makeId(start + 1, machine, 2)
        source.nextSequence().value shouldBeEqualTo makeId(start + 2, machine, 0)
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `시계가 멈춰도 모든 조합 소진 후 논리 시각으로 진행한다`(global: Boolean) {
        val capacity = if (global) MAX_MACHINE_ID * MAX_SEQUENCE else MAX_SEQUENCE
        var reads = 0
        var now = start
        val source = sequencer(global) {
            check(++reads <= capacity + 4) { "시계가 바뀔 때까지 반복 조회했습니다." }
            now
        }
        val values = source as SnowflakeValueSequencer
        val machine = source.machineId
        repeat(MAX_SEQUENCE) { values.nextValue() }
        if (global) {
            values.nextValue() shouldBeEqualTo makeId(start, 1, 0)
            repeat(capacity - MAX_SEQUENCE - 1) { values.nextValue() }
        }
        source.nextSequence().value shouldBeEqualTo makeId(start + 1, machine, 0)
        values.nextValue() shouldBeEqualTo makeId(start + 1, machine, 1)
        now = start + 1
        values.nextValue() shouldBeEqualTo makeId(start + 1, machine, 2)
        now = start + 2
        values.nextValue() shouldBeEqualTo makeId(start + 2, machine, 0)
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `시계 역행 중 동시 호출에도 ID가 중복되지 않는다`(global: Boolean) {
        var reads = 0
        val source = sequencer(global) { start - (reads++ % 2) }
        val ids = ConcurrentHashMap.newKeySet<Long>()
        MultithreadingTester()
            .workers(4)
            .rounds(256)
            .add { ids.add(source.nextSequence().value) }
            .run()
        ids.size shouldBeEqualTo 4 * 256
    }
}

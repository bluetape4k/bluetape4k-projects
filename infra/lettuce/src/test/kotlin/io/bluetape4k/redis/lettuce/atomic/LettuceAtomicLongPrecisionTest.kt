package io.bluetape4k.redis.lettuce.atomic

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.junit5.coroutines.runSuspendIO
import io.bluetape4k.redis.lettuce.AbstractLettuceTest
import io.bluetape4k.redis.lettuce.LettuceClients
import io.bluetape4k.redis.lettuce.LettuceTestUtils
import io.lettuce.core.codec.StringCodec
import kotlinx.coroutines.future.await
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullSource
import org.junit.jupiter.params.provider.ValueSource

class LettuceAtomicLongPrecisionTest: AbstractLettuceTest() {

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = [
        -9_007_199_254_740_993L, -9_007_199_254_740_992L, -9_007_199_254_740_991L,
        9_007_199_254_740_991L, 9_007_199_254_740_992L, 9_007_199_254_740_993L,
    ])
    fun `모든 증가와 감소 연산은 변경 전 정수를 정확히 반환한다`(initial: Long?) = runSuspendIO {
        LettuceClients.connect(LettuceTestUtils.client, StringCodec.UTF8).use { connection ->
            val key = randomName()
            val counter = LettuceAtomicLong(connection, key)
            val suspending = LettuceSuspendAtomicLong(connection, key)
            val commands = connection.async()

            suspend fun verify(delta: Long, operation: suspend () -> Long) {
                if (initial == null) commands.del(key).await() else commands.set(key, initial.toString()).await()
                val previous = initial ?: 0L
                operation() shouldBeEqualTo previous
                commands.get(key).await() shouldBeEqualTo (previous + delta).toString()
            }

            try {
                verify(1) { counter.getAndIncrement() }
                verify(-1) { counter.getAndDecrement() }
                verify(7) { counter.getAndAdd(7) }
                verify(1) { counter.getAndIncrementAsync().await() }
                verify(-1) { counter.getAndDecrementAsync().await() }
                verify(7) { counter.getAndAddAsync(7).await() }
                verify(1) { suspending.getAndIncrement() }
                verify(-1) { suspending.getAndDecrement() }
                verify(7) { suspending.getAndAdd(7) }
            } finally {
                commands.del(key).await()
            }
        }
    }
}

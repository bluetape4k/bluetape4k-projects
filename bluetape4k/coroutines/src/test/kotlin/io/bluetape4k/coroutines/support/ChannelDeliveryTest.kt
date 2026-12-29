package io.bluetape4k.coroutines.support

import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.channels.toList
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration

class ChannelDeliveryTest {

    private val transforms: List<suspend (Channel<Int>) -> ReceiveChannel<Int>> = listOf(
        { it.distinctUntilChanged(EmptyCoroutineContext) },
        { it.distinctUntilChanged(EmptyCoroutineContext) { a, b -> a == b } },
        { it.concatWith(Channel<Int>().also { tail -> tail.close() }, EmptyCoroutineContext) },
        { it.debounce(Duration.ZERO) },
    )

    @Test
    fun `버퍼 경계 전후에서 반환과 수집이 교착되지 않는다`() = runTest {
        for (transform in transforms) {
            for (size in listOf(63, 64, 65, 100)) {
                val input = Channel<Int>(Channel.UNLIMITED)
                repeat(size) { input.send(it) }
                input.close()
                withTimeout(500) { transform(input).toList() } shouldBeEqualTo (0 until size).toList()
            }
        }
    }

    @Test
    fun `열린 입력의 첫 값을 받고 소비를 취소하면 원본도 정리된다`() = runTest {
        for (transform in transforms) {
            withTimeout(500) {
                val input = Channel<Int>(1)
                input.send(1)
                val output = transform(input)
                output.receive() shouldBeEqualTo 1
                output.cancel()
                testScheduler.runCurrent()
                input.trySend(2).isClosed shouldBeEqualTo true
            }
        }
    }

    @Test
    fun `시작 전 concat 취소로 두 입력 모두 정리한다`() = runTest {
        withTimeout(500) {
            val first = Channel<Int>()
            val second = Channel<Int>()
            concat(first, second, EmptyCoroutineContext).cancel()
            testScheduler.runCurrent()
            first.trySend(1).isClosed shouldBeEqualTo true
            second.trySend(1).isClosed shouldBeEqualTo true
        }
    }
}

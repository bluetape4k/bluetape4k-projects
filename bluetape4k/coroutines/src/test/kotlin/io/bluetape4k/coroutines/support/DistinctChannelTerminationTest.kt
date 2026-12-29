package io.bluetape4k.coroutines.support

import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.coroutines.EmptyCoroutineContext

class DistinctChannelTerminationTest {

    @Test
    fun `첫 수신 전 실패와 취소는 빈 결과로 끝나지 않는다`() = runTest {
        for (cause in listOf(IllegalStateException("failed"), CancellationException("cancelled"))) {
            val input = Channel<Int>()
            input.close(cause)
            val output = input.distinctUntilChanged(EmptyCoroutineContext) { a, b -> a == b }
            val failure = output.receiveCatching().exceptionOrNull()
            failure?.message shouldBeEqualTo cause.message
            failure?.javaClass shouldBeEqualTo cause.javaClass
        }
    }

    @Test
    fun `빈 입력과 첫 null을 구분한다`() = runTest {
        val input = Channel<Int?>(3)
        input.send(null)
        input.send(null)
        input.send(1)
        input.close()
        input.distinctUntilChanged(EmptyCoroutineContext) { a, b -> a == b }.toList() shouldBeEqualTo listOf(null, 1)
        val empty = Channel<Int?>()
        empty.close()
        empty.distinctUntilChanged(EmptyCoroutineContext) { a, b -> a == b }.toList() shouldBeEqualTo emptyList()
    }
}

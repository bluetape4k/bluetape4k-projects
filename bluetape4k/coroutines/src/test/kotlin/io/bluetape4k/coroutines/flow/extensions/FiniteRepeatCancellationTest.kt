package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

class FiniteRepeatCancellationTest {

    @Test
    fun `빈 원본에서 취소된 뒤 남은 반복을 실행하지 않는다`() = runTest {
        var calls = 0
        val source = flow<Int> {
            calls++
            if (calls == 1) currentCoroutineContext().cancel()
        }
        val job = launch { source.repeat(10_000).toList() }
        job.join()
        calls shouldBeEqualTo 1
        job.isCancelled shouldBeEqualTo true
    }

    @Test
    fun `원본에서 취소되면 가변 지연 함수도 호출하지 않는다`() = runTest {
        var delays = 0
        val source = flow<Int> { currentCoroutineContext().cancel() }
        val job = launch {
            source.repeat(10_000) {
                delays++
                Duration.ZERO
            }.toList()
        }
        job.join()
        delays shouldBeEqualTo 0
    }

    @Test
    fun `고정 지연 중 외부 취소는 다음 수집을 막고 원인을 유지한다`() = runTest {
        var calls = 0
        val source = flow<Int> { calls++ }
        val terminal = CompletableDeferred<Throwable?>()
        val job = launch { source.repeat(10, 5.milliseconds).toList() }
        job.invokeOnCompletion { terminal.complete(it) }
        testScheduler.runCurrent()
        job.cancel(CancellationException("caller"))
        job.join()
        calls shouldBeEqualTo 1
        terminal.await()?.message shouldBeEqualTo "caller"
    }

    @Test
    fun `정상 반복 횟수와 지연 인덱스를 유지한다`() = runTest {
        val source = flowOf(1)
        val indices = mutableListOf<Int>()
        source.repeat(0).toList() shouldBeEqualTo emptyList()
        source.repeat(3).toList() shouldBeEqualTo listOf(1, 1, 1)
        source.repeat(3, 1.milliseconds).toList() shouldBeEqualTo listOf(1, 1, 1)
        source.repeat(3) {
            indices.add(it)
            Duration.ZERO
        }.toList() shouldBeEqualTo listOf(1, 1, 1)
        indices shouldBeEqualTo listOf(0, 1, 2)
    }
}

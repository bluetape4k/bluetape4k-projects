package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test

class TakeUntilTerminationTest {

    @Test
    fun `즉시 알림은 다음 값을 기다리지 않는다`() = runTest {
        withTimeout(300) {
            flow<Int> { awaitCancellation() }.takeUntil(flowOf(Unit)).toList() shouldBeEqualTo emptyList()
        }
    }

    @Test
    fun `지연 알림이 오면 대기 중인 원본의 정리까지 기다린다`() = runTest {
        var cleaned = false
        val source = flow {
            try {
                emit(1)
                awaitCancellation()
            } finally {
                cleaned = true
            }
        }
        withTimeout(300) {
            source.takeUntil(flow { delay(10); emit(null) }).toList() shouldBeEqualTo listOf(1)
        }
        cleaned shouldBeEqualTo true
    }

    @Test
    fun `빈 알림과 원본 자체 취소를 구분한다`() = runTest {
        flowOf(1, 2).takeUntil(emptyFlow()).toList() shouldBeEqualTo listOf(1, 2)
        val error = assertFailsWith<CancellationException> {
            flow<Int> { throw CancellationException("source") }.takeUntil(emptyFlow()).toList()
        }
        error.message shouldBeEqualTo "source"
    }

    @Test
    fun `외부 취소 시 원본과 알림을 모두 정리한다`() = runTest {
        val cleaned = mutableSetOf<String>()
        fun waiting(name: String) = flow<Int> {
            try {
                awaitCancellation()
            } finally {
                cleaned.add(name)
            }
        }
        val cause = CompletableDeferred<Throwable?>()
        val job = launch { waiting("source").takeUntil(waiting("notifier")).toList() }
        job.invokeOnCompletion { cause.complete(it) }
        testScheduler.runCurrent()
        job.cancel(CancellationException("external"))
        job.join()
        cause.await()?.message shouldBeEqualTo "external"
        cleaned shouldBeEqualTo setOf("source", "notifier")
    }
}

package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Test

class ProducerTerminationTest {

    private fun TestScope.operators(): List<(Flow<Int>) -> Flow<Int>> = listOf(
        { it.startCollectOn(StandardTestDispatcher(testScheduler)) },
        { it.onBackpressureDrop() },
    )

    @Test
    fun `첫 값 전 생산자 취소를 대기 중인 소비자에게 전파한다`() = runTest {
        for (operator in operators()) {
            val source = flow<Int> { throw CancellationException("before") }
            val cause = assertFailsWith<CancellationException> {
                withTimeout(300) { operator(source).toList() }
            }
            cause.message shouldBeEqualTo "before"
        }
    }

    @Test
    fun `첫 값 전달 후 생산자가 자체 취소되면 수집도 취소된다`() = runTest {
        for (operator in operators()) {
            val values = mutableListOf<Int>()
            val source = flow {
                yield()
                emit(1)
                yield()
                currentCoroutineContext().cancel(CancellationException("after"))
            }
            val cause = assertFailsWith<CancellationException> {
                withTimeout(300) { operator(source).toList(values) }
            }
            cause.message shouldBeEqualTo "after"
            values shouldBeEqualTo listOf(1)
        }
    }

    @Test
    fun `외부 취소 원인을 유지하고 생산자 정리까지 기다린다`() = runTest {
        for (operator in operators()) {
            val started = CompletableDeferred<Unit>()
            var cleaned = false
            val source = flow<Int> {
                try {
                    started.complete(Unit)
                    awaitCancellation()
                } finally {
                    cleaned = true
                }
            }
            val terminal = CompletableDeferred<Throwable?>()
            val job = launch { operator(source).toList() }
            job.invokeOnCompletion { terminal.complete(it) }
            started.await()
            job.cancel(CancellationException("caller"))
            job.join()
            terminal.await()?.message shouldBeEqualTo "caller"
            cleaned shouldBeEqualTo true
        }
    }

    @Test
    fun `정상 종료와 일반 오류를 구분한다`() = runTest {
        for (operator in operators()) {
            operator(flow { yield(); emit(1) }).toList() shouldBeEqualTo listOf(1)
            val cause = assertFailsWith<IllegalArgumentException> {
                operator(flow { throw IllegalArgumentException("failure") }).toList()
            }
            cause.message shouldBeEqualTo "failure"
        }
    }
}

package io.bluetape4k.coroutines.flow.extensions.parallel

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test

class ParallelFlowCancellationTest {

    @Test
    fun `한 작업이 취소되면 부분 결과를 정상 완료로 반환하지 않는다`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val failure = assertFailsWith<CancellationException> {
            flowOf(1, 2, 3).parallel(2) { dispatcher }.map {
                if (it == 1) throw CancellationException("rail")
                it
            }.sequential().toList()
        }
        failure.message shouldBeEqualTo "rail"
    }

    @Test
    fun `작업 자체 취소와 실패가 대기 중인 형제와 입력을 정리한다`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        for (cancelRail in listOf(true, false)) {
            val sibling = CompletableDeferred<Unit>()
            val cleaned = mutableSetOf<String>()
            val source = flow {
                try {
                    emit(1)
                    emit(2)
                    awaitCancellation()
                } finally {
                    cleaned.add("source")
                }
            }
            val cause = assertFailsWith<IllegalStateException> {
                withTimeout(1000) {
                    source.parallel(2) { dispatcher }.map {
                        if (it == 1) {
                            sibling.await()
                            if (!cancelRail) error("failure")
                            currentCoroutineContext().cancel(CancellationException("self"))
                        } else {
                            try {
                                sibling.complete(Unit)
                                awaitCancellation()
                            } finally {
                                cleaned.add("sibling")
                            }
                        }
                        it
                    }.sequential().toList()
                }
            }
            cause.message shouldBeEqualTo if (cancelRail) "self" else "failure"
            cleaned shouldBeEqualTo setOf("source", "sibling")
        }
    }

    @Test
    fun `외부 수집 취소의 원인과 take의 정상 종료를 보존한다`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val started = CompletableDeferred<Unit>()
        val terminal = CompletableDeferred<Throwable?>()
        val job = launch {
            flowOf(1).parallel(2) { dispatcher }.map {
                started.complete(Unit)
                awaitCancellation()
            }.sequential().toList()
        }
        job.invokeOnCompletion { terminal.complete(it) }
        started.await()
        job.cancel(CancellationException("caller"))
        job.join()
        terminal.await()?.message shouldBeEqualTo "caller"
        flowOf(1, 2).parallel(1) { dispatcher }.sequential().take(1).toList() shouldBeEqualTo listOf(1)
    }
}

package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class InnerCancellationTest {

    private val operators = listOf<(List<Flow<Int>>) -> Flow<Int>>(
        { it.asFlow().concatMapEager { inner -> inner } },
        { it.asFlow().concatMapEager(2, 1) { inner -> inner } },
        { it.concatFlows() },
        { it.merge() },
    )

    @Test
    fun `내부 취소는 선행 Flow가 종료되지 않아도 원인을 전파하고 형제를 정리한다`() = runTest {
        for (combine in operators) {
            val started = CompletableDeferred<Unit>()
            var stopped = false
            val first = flow<Int> {
                try {
                    started.complete(Unit)
                    awaitCancellation()
                } finally {
                    stopped = true
                }
            }
            val failure = CancellationException("내부 취소")
            val second = flow<Int> {
                started.await()
                throw failure
            }
            val caught = assertFailsWith<CancellationException> {
                withTimeout(1_000) { combine(listOf(first, second)).toList() }
            }
            assertTrue(generateSequence<Throwable>(caught) { it.cause }.any { it === failure })
            stopped shouldBeEqualTo true
        }
    }

    @Test
    fun `내부 작업이 직접 취소한 뒤 반환해도 정상 완료로 처리하지 않는다`() = runTest {
        for (combine in operators) {
            val failure = CancellationException("작업 취소")
            val source = flow<Int> { currentCoroutineContext().cancel(failure) }
            val caught = assertFailsWith<CancellationException> {
                combine(listOf(source)).toList()
            }
            assertTrue(generateSequence<Throwable>(caught) { it.cause }.any { it === failure })
        }
    }

    @Test
    fun `외부 취소와 take 중단 시 내부 수집 작업이 남지 않는다`() = runTest {
        for (combine in operators) {
            val started = CompletableDeferred<Unit>()
            var active = 0
            val source = flow {
                active++
                try {
                    started.complete(Unit)
                    emit(1)
                    awaitCancellation()
                } finally {
                    active--
                }
            }
            val job = launch { combine(listOf(source, source)).collect {} }
            started.await()
            job.cancelAndJoin()
            active shouldBeEqualTo 0
            combine(listOf(source, source)).take(1).toList() shouldBeEqualTo listOf(1)
            active shouldBeEqualTo 0
            combine(listOf(flowOf(1, 2).take(1))).toList() shouldBeEqualTo listOf(1)
        }
    }
}

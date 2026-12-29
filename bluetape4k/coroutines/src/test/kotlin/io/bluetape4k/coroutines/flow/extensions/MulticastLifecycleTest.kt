package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.coroutines.flow.extensions.subject.PublishSubject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test

class MulticastLifecycleTest {

    private fun variants(selector: suspend (Flow<Int>) -> Flow<Int>): List<(Flow<Int>) -> Flow<Int>> =
        listOf(
            { it.multicast({ PublishSubject() }, selector) },
            { it.publish(selector) },
            { it.publish(1, selector) },
            { it.replay(2, selector) },
        )

    @Test
    fun `빈 결과는 멈춰 있는 원본을 기다리지 않는다`() = runTest {
        for (share in variants { emptyFlow() }) {
            val source = flow<Int> { awaitCancellation() }
            withTimeout(350) { share(source).toList() } shouldBeEqualTo emptyList()
        }
    }

    @Test
    fun `첫 값에서 결과가 끝나면 원본 정리까지 기다린다`() = runTest {
        for (share in variants { it.take(1) }) {
            var cleaned = false
            val source = flow {
                try {
                    emit(1)
                    awaitCancellation()
                } finally {
                    cleaned = true
                }
            }
            withTimeout(350) { share(source).toList() } shouldBeEqualTo listOf(1)
            cleaned shouldBeEqualTo true
        }
    }

    @Test
    fun `결과 실패와 자체 취소의 원인을 보존하고 원본을 정리한다`() = runTest {
        for (cause in listOf(IllegalArgumentException("failed"), CancellationException("cancelled"))) {
            for (share in variants { it.map { throw cause } }) {
                var cleaned = false
                val source = flow {
                    try {
                        emit(1)
                        awaitCancellation()
                    } finally {
                        cleaned = true
                    }
                }
                val caught = assertFailsWith<Exception> { withTimeout(350) { share(source).toList() } }
                caught::class shouldBeEqualTo cause::class
                caught.message shouldBeEqualTo cause.message
                cleaned shouldBeEqualTo true
            }
        }
    }

    @Test
    fun `외부 취소 시 원본이 종료된다`() = runTest {
        for (share in variants { it }) {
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
            val job = launch { share(source).toList() }
            started.await()
            job.cancelAndJoin()
            cleaned shouldBeEqualTo true
        }
    }
}

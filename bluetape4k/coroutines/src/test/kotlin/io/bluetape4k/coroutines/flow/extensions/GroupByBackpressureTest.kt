package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flatMapMerge
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Test

class GroupByBackpressureTest {

    @Test
    fun `수집 중인 그룹은 5초 전후에도 키별 순서와 모든 값을 유지한다`() = runTest {
        val input = (1..9).toList()
        for (keys in listOf(1, 2)) {
            for (wait in listOf(4_999L, 5_000L, 6_000L)) {
                val values = input.asFlow().groupBy { it % keys }
                    .flatMapMerge { group -> group.onEach { delay(wait) } }
                    .toList()
                values.groupBy { it % keys } shouldBeEqualTo input.groupBy { it % keys }
            }
        }
    }

    @Test
    fun `미구독 그룹 대기 중 상위 시간 제한은 다음 원소 처리를 중단한다`() = runTest {
        var advanced = false
        val result = withTimeoutOrNull(100) {
            flow {
                emit(1)
                advanced = true
            }.groupBy { it }.collect {}
            true
        }
        (result == null) shouldBeEqualTo true
        advanced shouldBeEqualTo false
    }

    @Test
    fun `소비자가 취소되면 준비 신호를 기다리던 생산자가 깨어난다`() = runTest {
        val started = CompletableDeferred<Unit>()
        val consumer = CompletableDeferred<Job>()
        val producer = launch {
            (1..2).asFlow().groupBy { 0 }.collect { group ->
                consumer.complete(launch {
                    group.collect {
                        started.complete(Unit)
                        awaitCancellation()
                    }
                })
            }
        }
        started.await()
        consumer.await().cancelAndJoin()
        withTimeout(100) { producer.join() }
    }

    @Test
    fun `소비자가 준비되거나 양보해도 키별 신호가 중복되거나 유실되지 않는다`() = runTest {
        for (keys in listOf(1, 8)) {
            val counts = IntArray(keys)
            (0 until 10_000).asFlow().groupBy { it % keys }
                .flatMapMerge { group ->
                    group.onEach { value ->
                        value shouldBeEqualTo group.key + keys * counts[group.key]++
                        if (value % 10 == 0) yield()
                    }
                }
                .collect {}
            counts.sum() shouldBeEqualTo 10_000
        }
    }
}

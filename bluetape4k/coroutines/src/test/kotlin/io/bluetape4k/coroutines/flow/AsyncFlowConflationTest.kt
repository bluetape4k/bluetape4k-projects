package io.bluetape4k.coroutines.flow

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class AsyncFlowConflationTest {

    @Test
    fun `현재 계산 중에는 최신 입력만 보존하고 폐기한 입력은 실행하지 않는다`() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val effects = mutableListOf<Int>()
        val results = mutableListOf<Int>()
        var active = 0
        var peak = 0
        val source = flow {
            emit(1)
            started.await()
            for (value in 2..1000) emit(value)
        }
        val job = launch {
            source.async {
                effects.add(it)
                active++
                peak = maxOf(peak, active)
                started.complete(Unit)
                release.await()
                active--
                it
            }.map { it * 2 }.collect(Channel.CONFLATED) { results.add(it) }
        }
        testScheduler.runCurrent()
        val beforeRelease = active
        release.complete(Unit)
        job.join()
        beforeRelease shouldBeEqualTo 1
        peak shouldBeEqualTo 1
        effects shouldBeEqualTo listOf(1, 1000)
        results shouldBeEqualTo listOf(2, 2000)
    }

    @Test
    fun `수집 취소 시 현재 계산을 정리하고 대기 중인 입력을 시작하지 않는다`() = runTest {
        val effects = mutableListOf<Int>()
        var cleaned = 0
        val job = launch {
            (1..20).asFlow().async {
                effects.add(it)
                try {
                    awaitCancellation()
                } finally {
                    cleaned++
                }
            }.collect(Channel.CONFLATED)
        }
        testScheduler.runCurrent()
        job.cancelAndJoin()
        effects.size shouldBeEqualTo 1
        cleaned shouldBeEqualTo 1
    }

    @Test
    fun `계산 실패를 전파하고 일반 버퍼는 원래 순서를 유지한다`() = runTest {
        val source = (1..20).asFlow()
        assertFailsWith<IllegalStateException> {
            source.async { error("failed") }.collect(Channel.CONFLATED)
        }.message shouldBeEqualTo "failed"
        for (capacity in listOf(0, 1, Channel.BUFFERED)) {
            val results = mutableListOf<Int>()
            source.async { it }.collect(capacity) { results.add(it) }
            results shouldBeEqualTo (1..20).toList()
        }
    }
}

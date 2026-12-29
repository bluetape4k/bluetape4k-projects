package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeLessOrEqualTo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.test.assertFailsWith

class FlowBackpressureTest {

    @Test
    fun `제한형은 출력 대기 중인 빈 그룹과 완료된 그룹도 동시성 한도에 포함한다`() = runTest {
        for (capacity in listOf(0, 1, 8)) {
            val gate = CompletableDeferred<Unit>()
            var started = 0
            val result = async {
                (1..1_000).asFlow().concatMapEager(3, capacity) { index ->
                    started++
                    flow {
                        if (index == 1) gate.await()
                        if (index % 2 == 1) emit(index)
                    }
                }.toList()
            }
            runCurrent()
            val beforeRelease = started
            gate.complete(Unit)
            result.await() shouldBeEqualTo (1..1_000 step 2).toList()
            beforeRelease shouldBeEqualTo 3
        }
    }

    @Test
    fun `merge는 첫 값에서 소비가 멈춰도 생산을 제한하고 take 이후 생산자를 정리한다`() = runTest {
        var produced = 0
        var stopped = false
        val source = flow {
            try {
                repeat(100_000) {
                    emit(it)
                    produced++
                }
            } finally {
                stopped = true
            }
        }
        val gate = CompletableDeferred<Unit>()
        val result = async { listOf(source).merge().take(1).collect { gate.await() } }
        runCurrent()
        val ahead = produced - 1
        gate.complete(Unit)
        result.await()
        stopped shouldBeEqualTo true
        ahead shouldBeLessOrEqualTo 64
    }

    @Test
    fun `merge는 소스별 순서와 전체 값을 유지하고 실패를 전파한다`() = runTest {
        val values = merge((1..500).asFlow(), (501..1_000).asFlow()).toList()
        values.filter { it <= 500 } shouldBeEqualTo (1..500).toList()
        values.filter { it > 500 } shouldBeEqualTo (501..1_000).toList()
        assertFailsWith<IllegalStateException> {
            merge(flow<Int> { error("실패") }).toList()
        }
    }

    @Test
    fun `concatArrayEager는 모든 소스를 시작하고 뒤쪽 값의 적재량을 제한한다`() = runTest {
        checkEager { sources -> sources.concatFlows() }
    }

    @Test
    fun `기본 concatMapEager는 모든 소스를 시작하고 뒤쪽 값의 적재량을 제한한다`() = runTest {
        checkEager { sources -> sources.asFlow().concatMapEager { it } }
    }

    private suspend fun TestScope.checkEager(
        combine: (List<Flow<Int>>) -> Flow<Int>,
    ) {
        val gate = CompletableDeferred<Unit>()
        var produced = 0
        var started = 0
        val first = flow {
            started++
            gate.await()
            emit(0)
        }
        val later = flow {
            started++
            repeat(10_000) {
                emit(it + 1)
                produced++
            }
        }
        val last = flow {
            started++
            emit(10_001)
        }
        val result = async { combine(listOf(first, emptyFlow(), later, last)).toList() }
        runCurrent()
        val subscriptions = started
        val ahead = produced
        gate.complete(Unit)
        result.await() shouldBeEqualTo (0..10_001).toList()
        subscriptions shouldBeEqualTo 3
        ahead shouldBeLessOrEqualTo 64
    }
}

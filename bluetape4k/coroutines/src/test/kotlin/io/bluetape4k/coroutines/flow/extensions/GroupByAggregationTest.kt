package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.coroutines.flow.exceptions.FlowOperationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.eclipse.collections.impl.factory.Multimaps
import org.junit.jupiter.api.Test
import kotlin.test.assertFailsWith

class GroupByAggregationTest {

    private fun groups(size: Int) = (1..size).asFlow().groupBy { it }

    @Test
    fun `toMap은 동시 수집 한도를 넘어도 모든 그룹을 수집한다`() = runTest {
        for (size in listOf(15, 16, 17, 1_000)) {
            withTimeout(10_000) { groups(size).toMap() }.size shouldBeEqualTo size
        }
    }

    @Test
    fun `toUnifiedMap은 동시 수집 한도를 넘어도 모든 그룹을 수집한다`() = runTest {
        for (size in listOf(15, 16, 17, 1_000)) {
            withTimeout(10_000) { groups(size).toUnifiedMap() }.size shouldBeEqualTo size
        }
    }

    @Test
    fun `toListMultiMap은 동시 수집 한도를 넘어도 모든 그룹을 수집한다`() = runTest {
        for (size in listOf(15, 16, 17, 1_000)) {
            withTimeout(10_000) { groups(size).toListMultiMap() }.keysView().size() shouldBeEqualTo size
        }
    }

    @Test
    fun `전달한 맵에 키별 순서와 중복을 유지하고 빈 입력은 기존 값을 보존한다`() = runTest {
        val input = listOf(3, 2, 1, 3).asFlow().groupBy { it % 2 }
        val empty = emptyFlow<Int>().groupBy { it }
        val map = mutableMapOf(7 to listOf(7), 1 to listOf(9))
        input.toMap(map) shouldBeSameInstanceAs map
        map shouldBeEqualTo mapOf(7 to listOf(7), 1 to listOf(3, 1, 3), 0 to listOf(2))
        empty.toMap(map) shouldBeSameInstanceAs map
        val other = mutableMapOf(7 to listOf(7))
        input.toUnifiedMap(other) shouldBeSameInstanceAs other
        empty.toUnifiedMap(other) shouldBeSameInstanceAs other
        other shouldBeEqualTo map

        val multi = Multimaps.mutable.list.with<Int, Int>()
        multi.put(1, 9)
        input.toListMultiMap(multi) shouldBeSameInstanceAs multi
        empty.toListMultiMap(multi) shouldBeSameInstanceAs multi
        multi[1] shouldBeEqualTo listOf(9, 3, 1, 3)
    }

    @Test
    fun `원본 실패와 상위 취소는 그룹 수집을 종료한다`() = runTest {
        val failure = IllegalStateException("원본 실패")
        val source = flow {
            repeat(20) { emit(it) }
            throw failure
        }
        val error = assertFailsWith<FlowOperationException> {
            withTimeout(10_000) { source.groupBy { it }.toMap() }
        }
        generateSequence<Throwable>(error) { it.cause }.last() shouldBeSameInstanceAs failure

        var stopped = false
        val result = withTimeoutOrNull(100) {
            flow {
                repeat(20) { emit(it) }
                try {
                    awaitCancellation()
                } finally {
                    stopped = true
                }
            }.groupBy { it }.toListMultiMap()
        }
        (result == null) shouldBeEqualTo true
        stopped shouldBeEqualTo true
    }
}

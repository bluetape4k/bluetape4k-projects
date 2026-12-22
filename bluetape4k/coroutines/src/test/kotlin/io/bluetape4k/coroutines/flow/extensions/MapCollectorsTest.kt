package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class MapCollectorsTest {

    @Test
    fun `빈 입력과 단일 원소를 처리한다`() = runTest {
        emptyFlow<Int>().associateByUnique { it } shouldBeEqualTo emptyMap<Int, Int>()
        emptyFlow<Int>().associateByMerging({ it }, { it }, Int::plus) shouldBeEqualTo emptyMap<Int, Int>()
        emptyFlow<Pair<Int, Int>>().toMapBounded(0) shouldBeEqualTo emptyMap<Int, Int>()
        flowOf(1).associateByMerging({ it }, { it }) { _, _ -> error("unexpected merge") } shouldBeEqualTo mapOf(1 to 1)
    }

    @Test
    fun `고유 키는 최초 순서를 유지하고 null도 중복으로 감지한다`() = runTest {
        val result = flowOf("bb", "a", null).associateByUnique { it?.length }
        result.toList() shouldBeEqualTo listOf(2 to "bb", 1 to "a", null to null)

        var closed = false
        val source = flow<String?> {
            try {
                emit(null)
                emit(null)
                error("unexpected collection")
            } finally {
                closed = true
            }
        }
        assertFailsWith<IllegalArgumentException> { source.associateByUnique { it } }
        closed.shouldBeTrue()
    }

    @Test
    fun `키와 값을 한 번씩 계산하고 null 누적값도 순서대로 병합한다`() = runTest {
        var keys = 0
        var values = 0
        val result = flowOf("b1", "a2", "b3", "b4").associateByMerging(
            keySelector = {
                keys++
                it.first()
            },
            valueTransform = {
                values++
                it.drop(1).takeUnless { value -> value == "1" }
            },
            merge = { previous, current -> "$previous-$current" }
        )
        result.toList() shouldBeEqualTo listOf('b' to "null-3-4", 'a' to "2")
        keys shouldBeEqualTo 4
        values shouldBeEqualTo 4
    }

    @Test
    fun `상한에 도달해도 기존 키의 null 값은 갱신한다`() = runTest {
        val result = flowOf(null to null, "B" to 2, null to 3).toMapBounded(2)
        result.toList() shouldBeEqualTo listOf(null to 3, "B" to 2)
        assertFailsWith<IllegalStateException> { flowOf(1 to 1).toMapBounded(0) }
        assertFailsWith<IllegalStateException> {
            flow {
                emit("A" to 1)
                emit("B" to 2)
                emit("A" to 3)
                emit("C" to 4)
                throw AssertionError("collected past limit")
            }.toMapBounded(2)
        }
    }

    @Test
    fun `음수 상한은 수집 전에 거부한다`() = runTest {
        val source = flow<Pair<Int, Int>> { error("unexpected collection") }
        assertFailsWith<IllegalArgumentException> { source.toMapBounded(-1) }
    }

    @Test
    fun `선택 변환 병합 및 상류의 실패를 그대로 전파한다`() = runTest {
        val failure = IllegalStateException("failure")
        val source = flowOf(1, 1)
        assertFailsWith<IllegalStateException> {
            source.associateByUnique<Int, Int> { throw failure }
        } shouldBeSameInstanceAs failure
        assertFailsWith<IllegalStateException> {
            source.associateByMerging({ it }, { throw failure }, Int::plus)
        } shouldBeSameInstanceAs failure
        assertFailsWith<IllegalStateException> {
            source.associateByMerging({ it }, { it }) { _, _ -> throw failure }
        } shouldBeSameInstanceAs failure
        assertFailsWith<IllegalStateException> {
            flow<Pair<Int, Int>> { throw failure }.toMapBounded(1)
        } shouldBeSameInstanceAs failure
    }

    @Test
    fun `콜백의 취소를 삼키지 않는다`() = runTest {
        val source = flowOf(1, 1)
        assertFailsWith<CancellationException> {
            source.associateByUnique<Int, Int> { throw CancellationException() }
        }
        assertFailsWith<CancellationException> {
            source.associateByMerging({ it }, { it }) { _, _ -> throw CancellationException() }
        }
    }

    @Test
    fun `상한에 도달한 수집을 취소하면 상류를 정리한다`() = runTest {
        var closed = false
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            flow {
                try {
                    emit(1 to 1)
                    awaitCancellation()
                } finally {
                    closed = true
                }
            }.toMapBounded(1)
        }
        job.cancelAndJoin()
        closed.shouldBeTrue()
    }
}

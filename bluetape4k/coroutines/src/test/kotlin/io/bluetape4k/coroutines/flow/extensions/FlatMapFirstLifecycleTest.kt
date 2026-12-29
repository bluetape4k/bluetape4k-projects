package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class FlatMapFirstLifecycleTest {

    private fun variants(transform: suspend (Int) -> Flow<Int>): List<(Flow<Int>) -> Flow<Int>> =
        listOf({ it.flatMapFirst(transform) }, { it.exhaustMap(transform) }, { it.flatMapDrop(transform) })

    @Test
    fun `첫 내부 작업이 끝나기 전에는 변환을 한 번만 실행한다`() = runTest {
        var calls = 0
        for (apply in variants { value ->
            calls++
            flow { delay(20); emit(value) }
        }) {
            calls = 0
            apply((1..1000).asFlow()).toList() shouldBeEqualTo listOf(1)
            calls shouldBeEqualTo 1
        }
    }

    @Test
    fun `폐기할 입력의 예외를 피하고 내부 작업 종료 후 다시 변환한다`() = runTest {
        val source = flow {
            emit(1)
            emit(2)
            delay(30)
            emit(3)
        }
        for (apply in variants { value ->
            check(value != 2) { "discarded" }
            flow { delay(20); emit(value) }
        }) {
            apply(source).toList() shouldBeEqualTo listOf(1, 3)
        }
    }

    @Test
    fun `수락한 입력의 변환 실패와 취소는 수집자에게 전파한다`() = runTest {
        for (apply in variants { error("failed") }) {
            assertFailsWith<IllegalStateException> { apply(flowOf(1)).toList() }.message shouldBeEqualTo "failed"
        }
        for (apply in variants { throw CancellationException("cancelled") }) {
            assertFailsWith<CancellationException> { apply(flowOf(1)).toList() }.message shouldBeEqualTo "cancelled"
        }
    }

    @Test
    fun `즉시 완료하는 내부 Flow는 입력을 모두 처리한다`() = runTest {
        val source = flowOf(flowOf(1), flowOf(2))
        source.flattenFirst().toList() shouldBeEqualTo listOf(1, 2)
        source.exhaustAll().toList() shouldBeEqualTo listOf(1, 2)
    }
}

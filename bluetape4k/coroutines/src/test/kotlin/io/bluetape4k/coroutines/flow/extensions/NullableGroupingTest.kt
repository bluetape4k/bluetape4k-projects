package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class NullableGroupingTest {

    @Test
    fun `null 키와 다른 키의 경계를 구분한다`() = runTest {
        val groups = flowOf(null, 1, 1, null, null, 2, null).bufferUntilChanged { it }.toList()
        groups shouldBeEqualTo listOf(listOf(null), listOf(1, 1), listOf(null, null), listOf(2), listOf(null))
        flowOf(1, 2).bufferUntilChanged { null }.toList() shouldBeEqualTo listOf(listOf(1, 2))
        emptyFlow<Int>().bufferUntilChanged { it }.toList() shouldBeEqualTo emptyList<List<Int>>()
    }

    @Test
    fun `키 선택은 원소별로 한 번만 실행하고 실패와 취소를 전파한다`() = runTest {
        var calls = 0
        val source = flowOf(1, 2, 3, 4)
        val groups = source.bufferUntilChanged {
            calls++
            it.takeIf { n -> n > 2 }
        }.toList()
        groups shouldBeEqualTo listOf(listOf(1, 2), listOf(3), listOf(4))
        calls shouldBeEqualTo 4
        assertFailsWith<IllegalStateException> { source.bufferUntilChanged { error("key") }.toList() }
        assertFailsWith<CancellationException> { source.bufferUntilChanged { throw CancellationException() }.toList() }
    }
}

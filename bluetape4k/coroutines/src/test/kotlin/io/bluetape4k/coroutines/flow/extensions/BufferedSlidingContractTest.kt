package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class BufferedSlidingContractTest {

    @Test
    fun `짧은 입력과 반복 순환에서 이전 스냅샷과 꼬리 순서를 보존한다`() = runTest {
        emptyFlow<Int>().bufferedSliding(3).toList() shouldBeEqualTo emptyList<List<Int>>()
        for (size in listOf(0, 1)) {
            assertFailsWith<IllegalArgumentException> { emptyFlow<Int>().bufferedSliding(size).toList() }
        }
        flowOf(1, 2, 3).bufferedSliding(1_000_000).toList() shouldBeEqualTo
            listOf(listOf(1), listOf(1, 2), listOf(1, 2, 3), listOf(2, 3), listOf(3))
        val source = List(120) { it.takeUnless { n -> n % 3 == 0 } }
        for (size in listOf(2, 7, 17)) {
            val expected = (1 until source.size + size).map { end ->
                source.subList(maxOf(0, end - size), minOf(end, source.size))
            }
            source.asFlow().bufferedSliding(size).toList() shouldBeEqualTo expected
        }
    }

    @Test
    fun `조기 종료와 실패 및 취소에는 꼬리를 방출하지 않는다`() = runTest {
        val source = flow {
            emit(1)
            emit(2)
            error("upstream")
        }
        source.bufferedSliding(3).take(1).toList() shouldBeEqualTo listOf(listOf(1))
        val received = mutableListOf<List<Int>>()
        assertFailsWith<IllegalStateException> { source.bufferedSliding(3).toList(received) }
        received shouldBeEqualTo listOf(listOf(1), listOf(1, 2))
        received.clear()
        assertFailsWith<CancellationException> {
            flowOf(1, 2, 3).bufferedSliding(3).collect {
                received.add(it)
                throw CancellationException()
            }
        }
        received shouldBeEqualTo listOf(listOf(1))
    }
}

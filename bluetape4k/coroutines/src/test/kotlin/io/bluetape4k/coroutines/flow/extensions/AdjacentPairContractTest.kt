package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Test

class AdjacentPairContractTest {

    @Test
    fun `null 원소를 보존하고 수집마다 첫 쌍부터 다시 시작한다`() = runTest {
        for (source in listOf(emptyFlow<Int>(), flowOf(1))) {
            source.pairwise().toList() shouldBeEqualTo emptyList<Pair<Int, Int>>()
            source.zipWithNext().toList() shouldBeEqualTo emptyList<Pair<Int, Int>>()
        }
        val source = flowOf(null, 1, null, null, 2)
        val expected = listOf(null to 1, 1 to null, null to null, null to 2)
        for (pairs in listOf(source.pairwise(), source.zipWithNext())) {
            repeat(2) { pairs.toList() shouldBeEqualTo expected }
        }
    }

    @Test
    fun `변환 결과가 null인 쌍만 생략하고 조기 종료 뒤에는 변환하지 않는다`() = runTest {
        val calls = mutableListOf<Pair<Int, Int>>()
        val transform: suspend (Int, Int) -> Int? = { a, b ->
            yield()
            calls.add(a to b)
            b.takeIf { it > 2 }
        }
        val source = flowOf(1, 2, 3, 4)
        for (pairs in listOf(source.pairwise(transform), source.zipWithNext(transform))) {
            calls.clear()
            pairs.take(1).toList() shouldBeEqualTo listOf(3)
            calls shouldBeEqualTo listOf(1 to 2, 2 to 3)
        }
        assertFailsWith<IllegalStateException> { source.pairwise<Int, Int> { _, _ -> error("pair") }.toList() }
        assertFailsWith<CancellationException> {
            source.zipWithNext<Int, Int> { _, _ -> throw CancellationException() }.toList()
        }
    }
}

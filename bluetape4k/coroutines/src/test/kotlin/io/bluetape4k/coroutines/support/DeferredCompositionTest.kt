package io.bluetape4k.coroutines.support

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test

class DeferredCompositionTest {

    @Test
    fun `지연 합성은 시작하지 않은 자식을 반환하고 대기할 때 한 번만 계산한다`() = runTest {
        withTimeout(1_000) {
            val one = CompletableDeferred(1)
            val items = CompletableDeferred(listOf(1, 2))
            val lazy = CoroutineStart.LAZY
            var calls = 0
            val results = listOf(
                one.map(lazy) {
                    calls++
                    it + 1
                },
                zip(one, one, lazy) { a, b -> a + b },
                one.zipWith(one, lazy) { a, b -> a + b },
                items.mapAll(lazy) { listOf(it, it) },
                items.concatMap(lazy) { it + 1 },
            )
            results.forEach { it.isActive.shouldBeFalse() }
            calls shouldBeEqualTo 0
            results.first().start().shouldBeTrue()
            repeat(2) {
                results.map { it.await() } shouldBeEqualTo listOf(2, 2, 2, listOf(1, 1, 2, 2), listOf(2, 3))
            }
            calls shouldBeEqualTo 1
        }
    }

    @Test
    fun `기본 합성은 입력 완료 전에 반환한다`() = runTest {
        withTimeout(1_000) {
            val input = CompletableDeferred<Int>()
            val result = input.map { it + 1 }
            result.isCompleted.shouldBeFalse()
            input.complete(1)
            result.await() shouldBeEqualTo 2
        }
    }

    @Test
    fun `부모 취소는 합성 작업을 정리하고 독립 입력은 유지한다`() = runTest {
        val input = CompletableDeferred<Int>()
        val children = CompletableDeferred<List<Deferred<Int>>>()
        val parent = launch {
            children.complete(listOf(input.map { it }, input.zipWith(input, CoroutineStart.LAZY) { a, b -> a + b }))
            awaitCancellation()
        }
        val results = withTimeout(1_000) { children.await() }
        parent.cancelAndJoin()
        results.forEach { it.isCancelled.shouldBeTrue() }
        input.isActive.shouldBeTrue()
        input.cancel()
    }

    @Test
    fun `감독 스코프에서 입력 실패와 변환 실패가 결과로 전파된다`() = runTest {
        supervisorScope {
            val input = CompletableDeferred<Int>()
            input.completeExceptionally(IllegalStateException("source"))
            val first = input.map { it }
            val second = CompletableDeferred(1).map<Int, Int> { error("transform") }
            assertFailsWith<IllegalStateException> { first.await() }.message shouldBeEqualTo "source"
            assertFailsWith<IllegalStateException> { second.await() }.message shouldBeEqualTo "transform"
        }
    }
}

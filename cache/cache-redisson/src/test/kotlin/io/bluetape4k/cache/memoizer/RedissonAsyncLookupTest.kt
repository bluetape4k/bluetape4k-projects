package io.bluetape4k.cache.memoizer

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.redisson.api.RMap
import org.redisson.misc.CompletableFutureWrapper
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

class RedissonAsyncLookupTest {

    @Test
    fun `동기 조회 실패와 비동기 실패 뒤 같은 키 조회를 재시도한다`() {
        val map = mockk<RMap<Int, Int>>()
        val failure = IllegalStateException("lookup")
        val pending = CompletableFuture<Int>()
        val fresh = CompletableFuture<Int>()
        every { map.getAsync(1) } throws failure andThen
                CompletableFutureWrapper(pending) andThen CompletableFutureWrapper(fresh)
        val memo = RedissonAsyncMemoizer(map) { CompletableFuture.completedFuture(99) }

        val first = memo(1)
        assertFailsWith<ExecutionException> { first.get(5, TimeUnit.SECONDS) }
            .cause shouldBeSameInstanceAs failure

        val second = memo(1)
        memo(1) shouldBeSameInstanceAs second
        pending.completeExceptionally(failure)
        assertFailsWith<ExecutionException> { second.get(5, TimeUnit.SECONDS) }
            .cause shouldBeSameInstanceAs failure

        val third = memo(1)
        fresh.complete(20)
        third.get(5, TimeUnit.SECONDS) shouldBeEqualTo 20
        verify(exactly = 3) { map.getAsync(1) }
    }

    @Test
    fun `clear 이전 조회 실패가 새 조회를 제거하지 않는다`() {
        val map = mockk<RMap<Int, Int>>()
        val previous = CompletableFuture<Int>()
        val fresh = CompletableFuture<Int>()
        every { map.name } returns "test"
        every { map.getAsync(1) } returns CompletableFutureWrapper(previous) andThen CompletableFutureWrapper(fresh)
        every { map.clearAsync() } returns CompletableFutureWrapper(CompletableFuture.completedFuture(true))
        val memo = RedissonAsyncMemoizer(map) { CompletableFuture.completedFuture(99) }

        val old = memo(1)
        memo.clear()
        val current = memo(1)
        val error = IllegalStateException("previous")
        previous.completeExceptionally(error)
        assertFailsWith<ExecutionException> { old.get(5, TimeUnit.SECONDS) }
            .cause shouldBeSameInstanceAs error
        memo(1) shouldBeSameInstanceAs current
        fresh.complete(20)
        current.get(5, TimeUnit.SECONDS) shouldBeEqualTo 20
        verify(exactly = 2) { map.getAsync(1) }
    }
}

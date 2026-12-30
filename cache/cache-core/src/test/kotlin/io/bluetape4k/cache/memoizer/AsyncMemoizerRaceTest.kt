package io.bluetape4k.cache.memoizer

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.cache.memoizer.cache2k.Cache2kAsyncMemoizer
import io.bluetape4k.cache.memoizer.caffeine.CaffeineAsyncMemoizer
import io.bluetape4k.cache.memoizer.ehcache.EhCacheAsyncMemoizer
import io.bluetape4k.cache.memoizer.jcache.JCacheAsyncMemoizer
import io.mockk.every
import io.mockk.mockk
import org.awaitility.Awaitility.await
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class AsyncMemoizerRaceTest {

    enum class Backend { CACHE2K, CAFFEINE, EHCACHE, JCACHE }

    @ParameterizedTest
    @EnumSource(Backend::class)
    fun `저장 도중 clear가 호출되면 저장된 이전 값까지 지운다`(backend: Backend) {
        val writing = CountDownLatch(1)
        val release = CountDownLatch(1)
        val value = AtomicReference<Int>()
        val source = CompletableFuture<Int>()
        val memo = backend.memoizer(
            write = {
                writing.countDown()
                check(release.await(10, TimeUnit.SECONDS))
                value.set(it)
            },
            clear = { value.set(null) },
            evaluate = { source },
        )
        val first = memo(1)
        val writer = CompletableFuture.runAsync { source.complete(10) }
        try {
            writing.await(5, TimeUnit.SECONDS).shouldBeTrue()
            val cleared = CompletableFuture<Unit>()
            val clearer = Thread.startVirtualThread {
                runCatching { memo.clear() }.fold(cleared::complete, cleared::completeExceptionally)
            }
            // 이전 구현에서는 clear가 먼저 끝나고, 수정 후에는 저장 잠금에서 기다린다.
            await().atMost(5, TimeUnit.SECONDS).until {
                cleared.isDone || clearer.state == Thread.State.WAITING
            }
            release.countDown()
            cleared.get(5, TimeUnit.SECONDS)
            writer.get(5, TimeUnit.SECONDS)
            first.get(5, TimeUnit.SECONDS) shouldBeEqualTo 10
            (value.get() == null).shouldBeTrue()
        } finally {
            release.countDown()
        }
    }

    @ParameterizedTest
    @EnumSource(Backend::class)
    fun `clear 후 먼저 저장된 새 값을 이전 계산이 덮어쓰지 않는다`(backend: Backend) {
        val old = CompletableFuture<Int>()
        var calls = 0
        var stored: Int? = null
        val memo = backend.memoizer(
            write = { stored = it },
            clear = { stored = null },
            evaluate = { if (++calls == 1) old else CompletableFuture.completedFuture(20) },
        )
        val first = memo(1)
        memo.clear()
        memo(1).get(5, TimeUnit.SECONDS) shouldBeEqualTo 20
        old.complete(10)

        first.get(5, TimeUnit.SECONDS) shouldBeEqualTo 10
        stored shouldBeEqualTo 20
    }

    private fun Backend.memoizer(
        write: (Int) -> Unit,
        clear: () -> Unit = {},
        evaluate: (Int) -> CompletableFuture<Int>,
    ): AsyncMemoizer<Int, Int> = when (this) {
        Backend.CACHE2K -> {
            val cache = mockk<org.cache2k.Cache<Int, Int>>()
            every { cache.peek(any()) } returns null
            every { cache.put(any(), any()) } answers { write(secondArg()) }
            every { cache.clear() } answers { clear() }
            Cache2kAsyncMemoizer(cache, evaluate)
        }
        Backend.CAFFEINE -> {
            val cache = mockk<com.github.benmanes.caffeine.cache.Cache<Int, Int>>()
            every { cache.getIfPresent(any()) } returns null
            every { cache.put(any(), any()) } answers { write(secondArg()) }
            every { cache.invalidateAll() } answers { clear() }
            CaffeineAsyncMemoizer(cache, evaluate)
        }
        Backend.EHCACHE -> {
            val cache = mockk<org.ehcache.Cache<Int, Int>>()
            every { cache.get(any()) } returns null
            every { cache.put(any(), any()) } answers { write(secondArg()) }
            every { cache.clear() } answers { clear() }
            EhCacheAsyncMemoizer(cache, evaluate)
        }
        Backend.JCACHE -> {
            val cache = mockk<javax.cache.Cache<Int, Int>>()
            every { cache.get(any()) } returns null
            every { cache.put(any(), any()) } answers { write(secondArg()) }
            every { cache.clear() } answers { clear() }
            JCacheAsyncMemoizer(cache, evaluate)
        }
    }
}

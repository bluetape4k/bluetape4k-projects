package io.bluetape4k.cache.memoizer

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeSameInstanceAs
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
import java.util.concurrent.ExecutionException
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
                release.await(10, TimeUnit.SECONDS).shouldBeTrue()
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
            value.get().shouldBeNull()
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

    @ParameterizedTest
    @EnumSource(Backend::class)
    fun `저장 실패는 모든 대기자에게 원인을 전달하고 재시도를 허용한다`(backend: Backend) {
        val failure = IllegalStateException("put")
        val source = CompletableFuture<Int>()
        var attempts = 0
        var writes = 0
        val memo = backend.memoizer(
            write = { if (++writes == 1) throw failure },
            evaluate = { if (++attempts == 1) source else CompletableFuture.completedFuture(20) },
        )
        val first = memo(1)
        val waiting = memo(1)
        waiting shouldBeSameInstanceAs first
        source.complete(10)
        listOf(first, waiting).forEach { result ->
            val error = assertFailsWith<ExecutionException> { result.get(1, TimeUnit.SECONDS) }
            error.cause shouldBeSameInstanceAs failure
        }
        memo(1).get(5, TimeUnit.SECONDS) shouldBeEqualTo 20
        attempts shouldBeEqualTo 2
        writes shouldBeEqualTo 2
    }

    @ParameterizedTest
    @EnumSource(Backend::class)
    fun `평가 함수가 Future 반환 전에 실패해도 같은 키를 다시 계산할 수 있다`(backend: Backend) {
        val failure = IllegalArgumentException("evaluate")
        var calls = 0
        val memo = backend.memoizer(write = {}) {
            if (++calls == 1) throw failure
            CompletableFuture.completedFuture(20)
        }

        val error = assertFailsWith<ExecutionException> { memo(1).get(5, TimeUnit.SECONDS) }
        error.cause shouldBeSameInstanceAs failure
        memo(1).get(5, TimeUnit.SECONDS) shouldBeEqualTo 20
    }

    @ParameterizedTest
    @EnumSource(Backend::class)
    fun `평가 함수가 멈춰도 다른 키의 계산과 clear를 막지 않는다`(backend: Backend) {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val memo = backend.memoizer(write = {}) { key ->
            if (key == 1) {
                entered.countDown()
                release.await(10, TimeUnit.SECONDS).shouldBeTrue()
            }
            CompletableFuture.completedFuture(key)
        }
        val first = CompletableFuture.supplyAsync { memo(1).join() }
        try {
            entered.await(5, TimeUnit.SECONDS).shouldBeTrue()
            memo(2).get(5, TimeUnit.SECONDS) shouldBeEqualTo 2
            memo.clear()
        } finally {
            release.countDown()
        }
        first.get(5, TimeUnit.SECONDS) shouldBeEqualTo 1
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

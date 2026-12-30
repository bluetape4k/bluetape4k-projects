package io.bluetape4k.cache.memoizer.inmemory

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.concurrent.await
import io.bluetape4k.concurrent.get
import kotlinx.coroutines.runBlocking
import org.awaitility.kotlin.atMost
import org.awaitility.kotlin.await
import org.awaitility.kotlin.until
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

class InMemoryPublicationTest {

    @Test
    fun `동기 저장 도중 clear해도 이전 값이 남지 않는다`() {
        val memo = InMemoryMemoizer<Key, Int> { it.evaluate() }
        verifyClear(memo::invoke, memo::clear)
    }

    @Test
    fun `비동기 저장 도중 clear해도 이전 값이 남지 않는다`() {
        val memo = InMemoryAsyncMemoizer<Key, Int> { CompletableFuture.completedFuture(it.evaluate()) }
        verifyClear({ memo(it).get(5.seconds) }, memo::clear)
    }

    @Test
    fun `중단 함수 저장 도중 clear해도 이전 값이 남지 않는다`() {
        val memo = InMemorySuspendMemoizer<Key, Int> { it.evaluate() }
        verifyClear({ runBlocking { memo(it) } }, { runBlocking { memo.clear() } })
    }

    private fun verifyClear(get: (Key) -> Int, clear: () -> Unit) {
        val key = Key()
        val first = FutureTask { get(key) }
        Thread.startVirtualThread(first)
        try {
            key.saving.await(5.seconds).shouldBeTrue()
            val clearing = FutureTask { clear() }
            val thread = Thread.startVirtualThread(clearing)
            await atMost 5.seconds until { clearing.isDone || thread.state == Thread.State.WAITING }
            key.resume.countDown()
            first.get(5.seconds) shouldBeEqualTo 42
            clearing.get(5.seconds)
            get(key) shouldBeEqualTo 99
            get(key) shouldBeEqualTo 99
            key.calls.get() shouldBeEqualTo 2
        } finally {
            key.resume.countDown()
        }
    }

    private class Key {
        val saving = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val calls = AtomicInteger()

        fun evaluate(): Int = if (calls.incrementAndGet() == 1) 42 else 99

        override fun equals(other: Any?): Boolean = this === other

        // 평가 직후 첫 해시 계산에서 저장을 멈춰 세대 검사와 실제 쓰기 사이를 재현한다.
        override fun hashCode(): Int {
            if (calls.get() == 1 && saving.count > 0) {
                saving.countDown()
                resume.await(10.seconds).shouldBeTrue()
            }
            return 1
        }
    }
}

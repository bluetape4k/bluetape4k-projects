package io.bluetape4k.cache.memoizer.inmemory

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.cache.memoizer.AbstractMemoizerTest
import io.bluetape4k.cache.memoizer.FactorialProvider
import io.bluetape4k.cache.memoizer.FibonacciProvider
import io.bluetape4k.concurrent.await
import io.bluetape4k.concurrent.get
import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.trace
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds
import org.awaitility.kotlin.atMost
import org.awaitility.kotlin.await
import org.awaitility.kotlin.until
import org.junit.jupiter.api.Test

class InMemoryMemoizerTest: AbstractMemoizerTest() {

    companion object: KLogging()

    override val heavyFunc: (Int) -> Int = InMemoryMemoizer { x ->
        log.trace { "heavy($x)" }
        Thread.sleep(100)
        x * x
    }

    override val factorial: FactorialProvider = object: FactorialProvider {
        override val cachedCalc: (Long) -> Long by lazy { InMemoryMemoizer { calc(it) } }
    }

    override val fibonacci: FibonacciProvider = object: FibonacciProvider {
        override val cachedCalc: (Long) -> Long by lazy { InMemoryMemoizer { calc(it) } }
    }

    @Test
    fun `동시 호출 시 동일 키에 대해 evaluator는 한 번만 실행된다`() {
        val evalCount = AtomicInteger(0)
        val evalStarted = CountDownLatch(1)
        val evalProceed = CountDownLatch(1)
        val executor = Executors.newSingleThreadExecutor()
        val memo = InMemoryMemoizer<String, Int> { key ->
            evalCount.incrementAndGet()
            evalStarted.countDown()
            evalProceed.await(10.seconds).shouldBeTrue()
            key.length
        }

        try {
            val first = executor.submit<Int> { memo("hello") }

            evalStarted.await(2.seconds).shouldBeTrue()
            val second = FutureTask<Int> {
                memo("hello")
            }

            val secondThread = Thread.startVirtualThread(second)
            await atMost 2.seconds until { secondThread.state == Thread.State.WAITING }
            evalCount.get() shouldBeEqualTo 1

            evalProceed.countDown()

            first.get(10.seconds) shouldBeEqualTo 5
            second.get(10.seconds) shouldBeEqualTo 5
            evalCount.get() shouldBeEqualTo 1
        } finally {
            evalProceed.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun `clear 중 진행 중인 동기 결과는 캐시에 저장되지 않는다`() {
        val evalCount = AtomicInteger(0)
        val evalStarted = CountDownLatch(1)
        val evalProceed = CountDownLatch(1)
        val executor = Executors.newSingleThreadExecutor()
        val memo = InMemoryMemoizer<String, Int> { key ->
            evalCount.incrementAndGet()
            evalStarted.countDown()
            evalProceed.await(10.seconds).shouldBeTrue()
            key.length
        }

        try {
            val first = executor.submit<Int> { memo("hello") }
            evalStarted.await(2.seconds).shouldBeTrue()

            memo.clear()
            evalProceed.countDown()

            first.get(10.seconds) shouldBeEqualTo 5
            memo("hello") shouldBeEqualTo 5
            evalCount.get() shouldBeEqualTo 2
        } finally {
            evalProceed.countDown()
            executor.shutdownNow()
        }
    }
}

package io.bluetape4k.concurrent

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.concurrent.virtualthread.virtualFutureAll
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

class JavaDurationTimeoutTest {

    @Test
    fun `긴 대기 시간에도 즉시 가능한 작업이 성공한다`() {
        val timeout = Duration.ofDays(110_000)
        CountDownLatch(0).await(timeout).shouldBeTrue()
        Semaphore(1).tryAcquire(timeout).shouldBeTrue()
        val queue = LinkedBlockingQueue<Int>()
        queue.offer(42, timeout).shouldBeTrue()
        queue.poll(timeout) shouldBeEqualTo 42
        val lock = ReentrantLock()
        lock.tryLock(timeout).shouldBeTrue()
        lock.unlock()
        val completed = completableFutureOf(42)
        completed.get(timeout) shouldBeEqualTo 42
        completed.join(timeout) shouldBeEqualTo 42
        completed.joinOrNull(timeout) shouldBeEqualTo 42
        completed.join(timeout, 0) shouldBeEqualTo 42
    }

    @Test
    fun `밀리초로도 넘치는 제한 시간에서 작업 결과를 반환한다`() {
        val timeout = Duration.ofSeconds(Long.MAX_VALUE)
        val tasks = listOf({ 42 })
        Executors.newSingleThreadExecutor().use { executor ->
            executor.invokeAll(tasks, timeout).single().get() shouldBeEqualTo 42
            executor.invokeAny(tasks, timeout) shouldBeEqualTo 42
            virtualFutureAll(tasks, executor, timeout).await(Duration.ofSeconds(2)).single() shouldBeEqualTo 42
        }
        futureWithTimeout(timeout) { 42 }.get(2, TimeUnit.SECONDS) shouldBeEqualTo 42
    }

    @Test
    fun `실제로 대기하지 않고 나노초 정밀도와 양방향 포화 경계를 확인한다`() {
        Executors.newSingleThreadExecutor().use { delegate ->
            val executor = object: ExecutorService by delegate {
                var nanos = 0L
                override fun awaitTermination(timeout: Long, unit: TimeUnit): Boolean {
                    unit shouldBeEqualTo TimeUnit.NANOSECONDS
                    nanos = timeout
                    return true
                }
            }
            val max = Duration.ofNanos(Long.MAX_VALUE)
            val min = Duration.ofNanos(Long.MIN_VALUE)
            listOf(
                max.plusNanos(1) to Long.MAX_VALUE,
                max to Long.MAX_VALUE,
                max.minusNanos(1) to Long.MAX_VALUE - 1,
                Duration.ofNanos(1) to 1L,
                Duration.ZERO to 0L,
                Duration.ofNanos(-1) to -1L,
                min.plusNanos(1) to Long.MIN_VALUE + 1,
                min to Long.MIN_VALUE,
                min.minusNanos(1) to Long.MIN_VALUE,
            ).forEach { (duration, expected) ->
                executor.awaitTermination(duration).shouldBeTrue()
                executor.nanos shouldBeEqualTo expected
            }
        }
    }
}

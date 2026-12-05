package io.bluetape4k.coroutines.support

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.junit5.concurrency.MultithreadingTester
import io.bluetape4k.junit5.coroutines.SuspendedJobTester
import io.bluetape4k.junit5.coroutines.runSuspendDefault
import io.bluetape4k.logging.coroutines.KLoggingChannel
import io.bluetape4k.logging.debug
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.future.future
import kotlinx.coroutines.launch
import org.junit.jupiter.api.Test
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Future
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

class FutureSupportTest {

    companion object: KLoggingChannel() {
        private const val ITEM_COUNT = 128
        private const val DELAY_TIME = 100L
        private const val CANCEL_PROPAGATION_DELAY_MS = 50L
    }

    @Test
    fun `Massive future as CompletableFuture in multi-threads`() {
        val counter = AtomicInteger(0)

        MultithreadingTester()
            .workers(16)
            .rounds(ITEM_COUNT / 4)
            .add {
                val task: FutureTask<Int> = FutureTask {
                    // MultithreadingTester가 제공하는 worker에서 실제 blocking FutureTask를
                    // 실행해 Future.get 계약을 검증한다. runTest 가상 시간은 이 경계를 우회한다.
                    Thread.sleep(Random.nextLong(10))
                    log.debug { "counter=${counter.get()}" }
                    counter.incrementAndGet()
                }
                task.run()
                val result = task.get()
                log.debug { "result=$result" }
            }
            .run()

        counter.get() shouldBeEqualTo 16 * ITEM_COUNT / 4
    }

    @Test
    fun `Massive Future as CompletableFuture in Coroutines`() = runSuspendDefault {
        val counter = AtomicInteger(0)

        SuspendedJobTester()
            .workers(16)
            .rounds(16 * ITEM_COUNT / 4)
            .add {
                val task = this@runSuspendDefault.future(Dispatchers.Default, start = CoroutineStart.DEFAULT) {
                    delay(Random.nextLong(10).milliseconds)
                    log.debug { "counter=${counter.get()}" }
                    counter.incrementAndGet()
                }
                val result = task.awaitUntil()
                log.debug { "result=$result" }
            }
            .run()

        counter.get() shouldBeEqualTo 16 * ITEM_COUNT / 4
    }

    @Test
    fun `취소된 Future는 await 시 CancellationException을 던진다`() = runSuspendDefault {
        val cancelled = CompletableFuture<Int>()
        cancelled.cancel(true)

        assertFailsWith<CancellationException> {
            cancelled.awaitSuspending()
        }

        assertFailsWith<CancellationException> {
            cancelled.awaitUntil()
        }
    }

    @Test
    fun `awaitSuspending 취소 시 하위 Future도 취소된다`() = runSuspendDefault {
        // FutureTask that is never started — future.get() inside the wrapper blocks
        // until the task is started or cancelled.
        val task = FutureTask { "never" }

        val job = launch(Dispatchers.IO) {
            task.awaitUntil<String>()
        }

        // Give the wrapper's virtual thread time to start and block on task.get().
        delay(CANCEL_PROPAGATION_DELAY_MS.milliseconds)
        job.cancel()
        job.join()

        task.isCancelled.shouldBeTrue()
    }

    @Test
    fun `awaitUntilOrNull 시간 제한이 0이면 Future를 취소한다`() = runSuspendDefault {
        val task = FutureTask { "never" }
        val result = task.awaitUntilOrNull(0.milliseconds)

        result.shouldBeNull()
        task.isCancelled.shouldBeTrue()
    }

    @Test
    fun `awaitAllUntilOrNull 시간 제한이 0이면 미완료 Future들을 취소한다`() = runSuspendDefault {
        val task = FutureTask { "never" }
        val completion = CompletableFuture<String>()
        val futures = listOf<Future<String>>(task, completion)

        val result = futures.awaitAllUntilOrNull(0.milliseconds)

        result.shouldBeNull()
        task.isCancelled.shouldBeTrue()
        completion.isCancelled.shouldBeTrue()
    }
}

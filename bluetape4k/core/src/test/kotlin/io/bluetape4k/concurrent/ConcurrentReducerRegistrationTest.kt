package io.bluetape4k.concurrent

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import org.awaitility.kotlin.atMost
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilAsserted
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.RejectedExecutionException
import java.util.function.BiConsumer
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

class ConcurrentReducerRegistrationTest {

    @Test
    fun `등록 실패 원인을 전달하고 후속 작업을 실행한다`() {
        val failure = RejectedExecutionException("registration failed")
        concurrentReducerOf<Int>(1, 2).use { reducer ->
            val first = reducer.add { rejectingStage(failure) }
            val next = reducer.add { completableFutureOf(42) }

            assertFailsWith<ExecutionException> { first.get(3.seconds) }.cause shouldBeSameInstanceAs failure
            next.get(3.seconds) shouldBeEqualTo 42
            reducer.shouldBeIdle()
        }
    }

    @Test
    fun `콜백 실행 후 등록 예외가 발생해도 첫 결과를 유지하고 슬롯은 한 번만 반환한다`() {
        concurrentReducerOf<Int>(1, 2).use { reducer ->
            val first = reducer.add { rejectingStage { it.accept(7, null) } }
            val next = reducer.add { completableFutureOf(42) }

            first.get(3.seconds) shouldBeEqualTo 7
            next.get(3.seconds) shouldBeEqualTo 42
            reducer.shouldBeIdle()
        }
    }

    @Test
    fun `등록 도중 대기 작업을 취소하고 종료해도 뒤늦은 등록 실패로 슬롯을 중복 반환하지 않는다`() {
        val started = CompletableFuture<Thread>()
        val release = CountDownLatch(1)
        concurrentReducerOf<Int>(1, 2).use { reducer ->
            val running = reducer.add {
                rejectingStage {
                    started.complete(Thread.currentThread())
                    release.await(5.seconds)
                }
            }
            try {
                val worker = started.get(3.seconds)
                val queued = reducer.add { completableFutureOf(42) }
                queued.cancel(false).shouldBeTrue()
                reducer.close()
                release.countDown()
                worker.join(3.seconds.toJavaDuration()).shouldBeTrue()

                running.isCancelled.shouldBeTrue()
                queued.isCancelled.shouldBeTrue()
                reducer.shouldBeIdle()
            } finally {
                release.countDown()
            }
        }
    }

    private fun ConcurrentReducer<Int>.shouldBeIdle() {
        // 마지막 결과 전달 직후에도 큐를 확인하는 동안 슬롯을 잠시 획득할 수 있다.
        await atMost 3.seconds untilAsserted {
            activeCount shouldBeEqualTo 0
            queuedCount shouldBeEqualTo 0
            remainingActiveCapacity shouldBeEqualTo 1
        }
    }

    private fun rejectingStage(
        failure: RuntimeException = RejectedExecutionException(),
        beforeFailure: (BiConsumer<in Int?, in Throwable?>) -> Unit = {},
    ): CompletableFuture<Int> = object: CompletableFuture<Int>() {
        override fun whenComplete(action: BiConsumer<in Int?, in Throwable?>): CompletableFuture<Int> {
            beforeFailure(action)
            throw failure
        }
    }
}

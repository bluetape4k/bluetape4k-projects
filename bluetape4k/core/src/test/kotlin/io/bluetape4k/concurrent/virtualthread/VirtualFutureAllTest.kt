package io.bluetape4k.concurrent.virtualthread

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldContentEqual
import io.bluetape4k.concurrent.await
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.Duration
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

class VirtualFutureAllTest {

    private fun submit(
        timed: Boolean,
        executor: ExecutorService,
        tasks: List<() -> Int>,
    ): VirtualFuture<List<Int>> =
        if (timed) virtualFutureAll(tasks, executor, Duration.ofSeconds(30))
        else virtualFutureAll(tasks, executor)

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `직접 취소하면 완료된 작업 이후 실행 중인 작업을 인터럽트한다`(timed: Boolean) {
        val started = CountDownLatch(1)
        val interrupted = CountDownLatch(1)
        val release = CountDownLatch(1)
        Executors.newSingleThreadExecutor().use { executor ->
            val result = submit(timed, executor, listOf({ 1 }, {
                started.countDown()
                try {
                    release.await(10.seconds).shouldBeTrue()
                    2
                } catch (e: InterruptedException) {
                    interrupted.countDown()
                    throw e
                }
            }))
            try {
                started.await(5.seconds).shouldBeTrue()
                result.cancel(true).shouldBeTrue()
                result.isCancelled.shouldBeTrue()
                assertFailsWith<CancellationException> { result.await() }
                interrupted.await(3.seconds).shouldBeTrue()
            } finally {
                release.countDown()
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `정상 완료된 집계 결과는 취소로 바뀌지 않는다`(timed: Boolean) {
        Executors.newVirtualThreadPerTaskExecutor().use { executor ->
            val result = submit(timed, executor, listOf({ 1 }, { 2 }))
            result.get(5, TimeUnit.SECONDS) shouldContentEqual listOf(1, 2)
            result.cancel(true).shouldBeFalse()
            result.isCancelled.shouldBeFalse()
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `완료와 취소가 경합해도 최종 상태와 반환값이 일치한다`(timed: Boolean) {
        Executors.newVirtualThreadPerTaskExecutor().use { executor ->
            repeat(20) {
                val release = CountDownLatch(1)
                val result = submit(timed, executor, listOf({
                    release.await(5.seconds).shouldBeTrue()
                    42
                }))
                val cancellation = executor.submit<Boolean> {
                    release.await(5.seconds).shouldBeTrue()
                    result.cancel(true)
                }
                release.countDown()
                if (cancellation.get(5, TimeUnit.SECONDS)) {
                    assertFailsWith<CancellationException> { result.get(5, TimeUnit.SECONDS) }
                } else {
                    result.get(5, TimeUnit.SECONDS) shouldContentEqual listOf(42)
                }
            }
        }
    }
}

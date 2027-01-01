package io.bluetape4k.concurrent.virtualthread.api

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldContentEqual
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** 같은 시나리오에서 공통 사용법과 두 JDK의 선행 조건 차이를 검증합니다. */
abstract class ScopeLifecycleContractTest(
    private val provider: StructuredTaskScopeProvider,
    private val jdk21: Boolean,
) {
    private class SingleWorker: ThreadFactory {
        private lateinit var worker: Thread

        override fun newThread(task: Runnable): Thread =
            Thread.ofVirtual().unstarted(task).also { worker = it }

        fun awaitCompletion() {
            worker.join(Duration.ofSeconds(5)).shouldBeTrue()
        }
    }

    @Test
    fun `진행 중인 작업의 실패 검사는 완료를 기다리지 않는다`() {
        val release = CountDownLatch(1)
        provider.withAll { scope ->
            scope.fork { release.await(5, TimeUnit.SECONDS).shouldBeTrue() }
            try {
                if (jdk21) {
                    assertFailsWith<IllegalStateException> { scope.throwIfFailed() }
                } else {
                    scope.throwIfFailed() shouldBeSameInstanceAs scope
                }
            } finally {
                release.countDown()
            }
            scope.join().throwIfFailed()
        }
    }

    @Test
    fun `성공한 작업도 JDK 21에서는 join 후에 실패 검사를 허용한다`() {
        val factory = SingleWorker()
        provider.withAll(factory = factory) { scope ->
            val task = scope.fork { 42 }
            factory.awaitCompletion()
            if (jdk21) {
                assertFailsWith<IllegalStateException> { scope.throwIfFailed() }
            } else {
                scope.throwIfFailed() shouldBeSameInstanceAs scope
            }
            scope.join().throwIfFailed()
            task.get() shouldBeEqualTo 42
        }
    }

    @Test
    fun `실패한 작업은 join 후 원본 예외를 전파한다`() {
        val factory = SingleWorker()
        val failure = IllegalArgumentException("작업 실패")
        provider.withAll(factory = factory) { scope ->
            scope.fork<Int> { throw failure }
            factory.awaitCompletion()
            assertFailsWith<IllegalStateException> { scope.throwIfFailed() }
            assertFailsWith<IllegalArgumentException> {
                scope.join().throwIfFailed()
            } shouldBeSameInstanceAs failure
        }
    }

    @Test
    fun `첫 성공을 직접 조회하면 JDK 21은 거부하고 JDK 25는 결과를 기다린다`() {
        provider.withAny<Int> { scope ->
            scope.fork { 42 }
            if (jdk21) {
                assertFailsWith<IllegalStateException> { scope.result { UnsupportedOperationException(it) } }
                scope.join()
            }
            scope.result { UnsupportedOperationException(it) }
        } shouldBeEqualTo 42
    }

    @Test
    fun `모든 작업 실패 시 선행 조건을 지킨 조회만 매핑한다`() {
        val failure = IllegalArgumentException("작업 실패")
        provider.withAny<Unit> { scope ->
            scope.fork<Unit> { throw failure }
            if (jdk21) {
                assertFailsWith<IllegalStateException> { scope.result { UnsupportedOperationException(it) } }
                scope.join()
            }
            val mapped = assertFailsWith<UnsupportedOperationException> {
                scope.result { UnsupportedOperationException(it) }
            }
            mapped.cause shouldBeSameInstanceAs failure
        }
    }

    @Test
    fun `정상 대기 뒤 반복 join 지원 여부와 결과 재조회는 별개다`() {
        provider.withAll { scope ->
            val task = scope.fork { 42 }
            scope.join()
            verifyRepeatedJoin { scope.join() }
            scope.throwIfFailed()
            task.get() shouldBeEqualTo 42
        }
        provider.withAny<Int> { scope ->
            scope.fork { 42 }
            scope.join()
            verifyRepeatedJoin { scope.join() }
            scope.result { IllegalStateException(it) }
        } shouldBeEqualTo 42
        provider.withSupervised<Int, Unit> { scope ->
            scope.fork { 42 }
            scope.join()
            verifyRepeatedJoin { scope.join() }
            scope.successfulResults() shouldContentEqual listOf(42)
        }
    }

    @Test
    fun `대기 중 시간 초과 후 JDK 21만 같은 scope에서 다시 대기할 수 있다`() {
        provider.withAll { scope ->
            val release = CountDownLatch(1)
            val task = scope.fork { release.await(10, TimeUnit.SECONDS) }
            try {
                assertFailsWith<TimeoutException> { scope.joinUntil(Instant.now().plusMillis(200)) }
            } finally {
                release.countDown()
            }
            verifyRepeatedJoin { scope.join() }
            if (jdk21) task.get().shouldBeTrue()
        }
    }

    @Test
    fun `닫힌 scope에는 작업을 등록하거나 다시 대기할 수 없다`() {
        val closed = provider.withAll { scope ->
            scope.fork { 42 }
            scope.join()
        }
        assertFailsWith<IllegalStateException> { closed.join() }
        assertFailsWith<IllegalStateException> { closed.fork { 1 } }
    }

    @Test
    fun `미완료 작업에 이미 지난 기한을 주면 실제 대기를 시작하지 않아 다시 대기할 수 있다`() {
        provider.withAll { scope ->
            val release = CountDownLatch(1)
            val task = scope.fork { release.await(10, TimeUnit.SECONDS) }
            try {
                assertFailsWith<TimeoutException> { scope.joinUntil(Instant.EPOCH) }
            } finally {
                release.countDown()
            }
            scope.join().throwIfFailed()
            task.get().shouldBeTrue()
        }
    }

    private fun verifyRepeatedJoin(join: () -> Unit) {
        if (jdk21) {
            join()
        } else {
            assertFailsWith<IllegalStateException> { join() }
        }
    }
}

package io.bluetape4k.concurrent.virtualthread.api

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEmpty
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
    private class LastWorker: ThreadFactory {
        private lateinit var worker: Thread

        override fun newThread(task: Runnable): Thread =
            Thread.ofVirtual().unstarted(task).also { worker = it }

        fun awaitLastCompletion() {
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
        val factory = LastWorker()
        provider.withAll(factory = factory) { scope ->
            val task = scope.fork { 42 }
            factory.awaitLastCompletion()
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
        val factory = LastWorker()
        val failure = IllegalArgumentException("작업 실패")
        provider.withAll(factory = factory) { scope ->
            scope.fork<Int> { throw failure }
            factory.awaitLastCompletion()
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

    @Test
    fun `완료된 작업은 기한이 지나도 성공 결과를 반환한다`() {
        val factory = LastWorker()
        provider.withAll(factory = factory) { scope ->
            val task = scope.fork { 42 }
            factory.awaitLastCompletion()
            scope.joinUntil(Instant.EPOCH).throwIfFailed()
            task.get() shouldBeEqualTo 42
        }
        provider.withAny<Int>(factory = factory) { scope ->
            scope.fork { 42 }
            factory.awaitLastCompletion()
            scope.joinUntil(Instant.now()).result { IllegalStateException(it) }
        } shouldBeEqualTo 42
        provider.withSupervised<Int, Unit>(factory = factory) { scope ->
            scope.fork { 42 }
            factory.awaitLastCompletion()
            scope.joinUntil(Instant.EPOCH).successfulResults() shouldContentEqual listOf(42)
        }
    }

    @Test
    fun `완료된 실패는 기한이 지나도 시간 초과로 대체하지 않는다`() {
        val factory = LastWorker()
        val failure = IllegalArgumentException("작업 실패")
        provider.withAll(factory = factory) { scope ->
            scope.fork<Int> { throw failure }
            factory.awaitLastCompletion()
            scope.joinUntil(Instant.now())
            assertFailsWith<IllegalArgumentException> { scope.throwIfFailed() } shouldBeSameInstanceAs failure
        }
        provider.withAny<Unit>(factory = factory) { scope ->
            scope.fork<Unit> { throw failure }
            factory.awaitLastCompletion()
            scope.joinUntil(Instant.EPOCH)
            val mapped = assertFailsWith<UnsupportedOperationException> {
                scope.result { UnsupportedOperationException(it) }
            }
            mapped.cause shouldBeSameInstanceAs failure
        }
        provider.withSupervised<Int, Unit>(factory = factory) { scope ->
            scope.fork { throw failure }
            factory.awaitLastCompletion()
            scope.joinUntil(Instant.EPOCH).failedExceptions().single() shouldBeSameInstanceAs failure
        }
    }

    @Test
    fun `빈 스코프는 기한이 지나도 대기 없이 join한다`() {
        provider.withAll { it.joinUntil(Instant.EPOCH).throwIfFailed() }
        provider.withAny<Unit> { it.joinUntil(Instant.EPOCH) }
        provider.withSupervised<Int, Unit> { it.joinUntil(Instant.now()).results().shouldBeEmpty() }
    }

    @Test
    fun `현재 시각이 기한이면 미완료 작업은 즉시 시간 초과되고 다시 대기할 수 있다`() {
        val release = CountDownLatch(1)
        provider.withAny<Int> { scope ->
            scope.fork {
                release.await(10, TimeUnit.SECONDS).shouldBeTrue()
                42
            }
            try {
                assertFailsWith<TimeoutException> { scope.joinUntil(Instant.now()) }
            } finally {
                release.countDown()
            }
            scope.join().result { IllegalStateException(it) }
        } shouldBeEqualTo 42
    }

    @Test
    fun `첫 성공으로 다른 작업이 취소돼도 이미 결정된 결과를 반환한다`() {
        val factory = LastWorker()
        val started = CountDownLatch(1)
        provider.withAny<Int>(factory = factory) { scope ->
            scope.fork {
                started.countDown()
                CountDownLatch(1).await(10, TimeUnit.SECONDS)
                error("취소되지 않음")
            }
            started.await(5, TimeUnit.SECONDS).shouldBeTrue()
            scope.fork { 42 }
            factory.awaitLastCompletion()
            scope.joinUntil(Instant.EPOCH).result { IllegalStateException(it) }
        } shouldBeEqualTo 42
    }

    @Test
    fun `일부만 완료된 supervised는 기한이 지났으면 시간 초과를 반환한다`() {
        val factory = LastWorker()
        val release = CountDownLatch(1)
        provider.withSupervised<Int, Unit>(factory = factory) { scope ->
            scope.fork { 1 }
            factory.awaitLastCompletion()
            scope.fork {
                release.await(10, TimeUnit.SECONDS).shouldBeTrue()
                2
            }
            try {
                assertFailsWith<TimeoutException> { scope.joinUntil(Instant.EPOCH) }
            } finally {
                release.countDown()
            }
            scope.join().successfulResults() shouldContentEqual listOf(1, 2)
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

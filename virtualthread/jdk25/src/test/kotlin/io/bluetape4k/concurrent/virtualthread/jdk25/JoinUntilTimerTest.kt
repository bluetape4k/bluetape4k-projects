package io.bluetape4k.concurrent.virtualthread.jdk25

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldBeZero
import io.bluetape4k.concurrent.virtualthread.jdk25.Jdk25StructuredTaskScopeProvider.Companion.interruptJoinUntil
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

class JoinUntilTimerTest {

    @Test
    fun `완료한 호출의 타이머를 제거하고 데몬 스레드를 재사용한다`() {
        fun timer() = Thread.getAllStackTraces().keys.single { it.name == "jdk25-join-until" }
        interruptJoinUntil(Instant.MAX) {}
        val worker = timer()
        worker.isDaemon.shouldBeTrue()
        repeat(50) { interruptJoinUntil(Instant.MAX) {} }

        timer() shouldBeSameInstanceAs worker
        JoinTimeout.pendingCount.shouldBeZero()
    }

    @Test
    fun `완료 뒤 늦게 실행되는 타이머는 호출자를 인터럽트하지 않는다`() {
        val timer = JoinTimeout(Thread.currentThread())
        try {
            timer.disarm().shouldBeFalse()
            timer.run()
            Thread.currentThread().isInterrupted.shouldBeFalse()
        } finally {
            Thread.interrupted()
        }
    }

    @Test
    fun `한 호출의 만료는 대기 중인 다른 호출에 영향을 주지 않는다`() {
        val waiting = CountDownLatch(1)
        val release = CountDownLatch(1)
        Executors.newVirtualThreadPerTaskExecutor().use { executor ->
            val other = executor.submit {
                interruptJoinUntil(Instant.MAX) {
                    waiting.countDown()
                    release.await(10, TimeUnit.SECONDS).shouldBeTrue()
                }
                Thread.currentThread().isInterrupted.shouldBeFalse()
            }
            try {
                waiting.await(10, TimeUnit.SECONDS).shouldBeTrue()
                assertFailsWith<TimeoutException> {
                    interruptJoinUntil(Instant.now().plusMillis(100)) {
                        CountDownLatch(1).await(5, TimeUnit.SECONDS)
                    }
                }
                Thread.currentThread().isInterrupted.shouldBeFalse()
            } finally {
                release.countDown()
            }
            other.get(10, TimeUnit.SECONDS)
        }
        JoinTimeout.pendingCount.shouldBeZero()
    }
}

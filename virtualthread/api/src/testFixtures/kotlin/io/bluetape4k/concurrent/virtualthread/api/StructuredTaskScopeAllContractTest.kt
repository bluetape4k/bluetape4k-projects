package io.bluetape4k.concurrent.virtualthread.api

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** 두 JDK provider에서 작업 결과 수집과 실패 handler의 예외 우선순위를 동일하게 검증합니다. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class StructuredTaskScopeAllContractTest {
    protected abstract val provider: StructuredTaskScopeProvider

    @Test
    fun `supervised는 동시 완료된 성공과 실패를 중복이나 누락 없이 보존한다`() {
        val indices = 0 until 512
        provider.withSupervised<Int?, Unit> { scope ->
            indices.forEach { index ->
                scope.fork {
                    when {
                        index == 0 -> null
                        index % 4 == 0 -> error(index.toString())
                        else -> index
                    }
                }
            }
            val results = scope.join().results()
            results.size shouldBeEqualTo indices.count()
            results.count { it.isSuccess && it.getOrNull() == null } shouldBeEqualTo 1
            results.mapNotNull { it.getOrNull() }.sorted() shouldBeEqualTo indices.filter { it % 4 != 0 }
            results.mapNotNull { it.exceptionOrNull()?.message?.toInt() }.sorted() shouldBeEqualTo
                indices.filter { it != 0 && it % 4 == 0 }
            scope.results() shouldBeEqualTo results
        }
    }

    @Test
    fun `supervised는 등록 순서대로 완료한 작업의 결과 순서를 유지한다`() {
        val values = listOf(5, 1, 9)
        val thread = AtomicReference<Thread>()
        provider.withSupervised<Int, Unit>(factory = { task ->
            Thread.ofVirtual().unstarted(task).also { thread.set(it) }
        }) { scope ->
            values.forEach { value ->
                scope.fork { value }
                thread.get().join(java.time.Duration.ofSeconds(5)) shouldBeEqualTo true
            }
            scope.join().results().map { it.getOrThrow() } shouldBeEqualTo values
        }
    }

    @Test
    fun `첫 실패가 취소된 작업의 후속 실패보다 우선하고 scope 종료 시 작업이 정리된다`() {
        val failure = IllegalStateException("primary")
        val started = CountDownLatch(1)
        val interrupted = CountDownLatch(1)
        val actual = assertFailsWith<IllegalStateException> {
            provider.withAll { scope ->
                repeat(256) { index -> scope.fork { index } }
                scope.fork<Int> {
                    started.countDown()
                    try {
                        CountDownLatch(1).await(10, TimeUnit.SECONDS)
                        error("취소되지 않음")
                    } catch (_: InterruptedException) {
                        interrupted.countDown()
                        error("취소 후 실패")
                    }
                }
                started.await(5, TimeUnit.SECONDS) shouldBeEqualTo true
                scope.fork<Int> { throw failure }
                scope.join().throwIfFailed()
            }
        }
        actual shouldBeEqualTo failure
        interrupted.count shouldBeEqualTo 0L
    }

    @Test
    fun `실패 handler는 원래 작업 예외를 한 번 전달받는다`() {
        verifyHandler(null)
    }

    @Test
    fun `handler 실패는 원래 작업 예외의 suppressed에 보존된다`() {
        verifyHandler(AssertionError("handler failure"))
    }

    @Test
    fun `handler의 취소 예외도 원래 실패를 가리지 않는다`() {
        verifyHandler(CancellationException("handler cancellation"))
    }

    @Test
    fun `handler가 원래 예외를 재전파해도 self suppression이 발생하지 않는다`() {
        verifyHandler(null, rethrowPrimary = true)
    }

    private fun verifyHandler(handlerFailure: Throwable?, rethrowPrimary: Boolean = false) {
        val primary = IllegalStateException("task failure")
        val received = AtomicReference<Throwable>()
        val calls = AtomicInteger()
        val actual = assertFailsWith<IllegalStateException> {
            provider.withAll { scope ->
                scope.fork<Int> { throw primary }
                scope.join().throwIfFailed {
                    received.set(it)
                    calls.incrementAndGet()
                    if (rethrowPrimary) throw it
                    if (handlerFailure != null) throw handlerFailure
                }
            }
        }
        actual shouldBeEqualTo primary
        received.get() shouldBeEqualTo primary
        calls.get() shouldBeEqualTo 1
        actual.suppressed.toList() shouldBeEqualTo listOfNotNull(handlerFailure)
    }
}

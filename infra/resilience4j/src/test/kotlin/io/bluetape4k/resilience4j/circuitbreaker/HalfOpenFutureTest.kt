package io.bluetape4k.resilience4j.circuitbreaker

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.github.resilience4j.circuitbreaker.CircuitBreaker
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig
import org.junit.jupiter.api.Test
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException

class HalfOpenFutureTest {

    private fun halfOpen(): CircuitBreaker =
        CircuitBreaker.of("probe", CircuitBreakerConfig.custom().permittedNumberOfCallsInHalfOpenState(1).build())
            .apply {
                transitionToOpenState()
                transitionToHalfOpenState()
            }

    @Test
    fun `성공한 단일 탐색 호출은 회로를 닫는다`() {
        val breaker = halfOpen()
        val future = CompletableFuture<Int>()
        val result = breaker.decorateCompletableFuture<Unit, Int> { future }(Unit)
        future.complete(42)
        result.join() shouldBeEqualTo 42
        breaker.state shouldBeEqualTo CircuitBreaker.State.CLOSED
        breaker.tryAcquirePermission().shouldBeTrue()
    }

    @Test
    fun `예외와 Error는 원인을 유지하고 회로를 다시 연다`() {
        listOf(IllegalStateException("failure"), AssertionError("error")).forEach { cause ->
            val breaker = halfOpen()
            val future = CompletableFuture<Int>()
            val result = breaker.decorateCompletableFuture<Unit, Int> { future }(Unit)
            future.completeExceptionally(cause)
            assertFailsWith<CompletionException> { result.join() }.cause shouldBeSameInstanceAs cause
            breaker.metrics.numberOfFailedCalls shouldBeEqualTo 1
            breaker.state shouldBeEqualTo CircuitBreaker.State.OPEN
        }
    }

    @Test
    fun `취소는 결과에 전파되고 기존 실패 집계를 유지한다`() {
        val breaker = halfOpen()
        val future = CompletableFuture<Int>()
        val result = breaker.decorateCompletableFuture<Unit, Int> { future }(Unit)
        future.cancel(false)
        result.isCancelled.shouldBeTrue()
        assertFailsWith<CancellationException> { result.join() }
        breaker.metrics.numberOfFailedCalls shouldBeEqualTo 1
        breaker.state shouldBeEqualTo CircuitBreaker.State.OPEN
    }
}

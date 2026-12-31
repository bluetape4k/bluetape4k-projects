package io.bluetape4k.resilience4j

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.resilience4j.bulkhead.decorateSuspendBiFunction
import io.bluetape4k.resilience4j.bulkhead.decorateSuspendFunction1
import io.bluetape4k.resilience4j.circuitbreaker.decorateSuspendBiFunction
import io.bluetape4k.resilience4j.circuitbreaker.decorateSuspendFunction1
import io.bluetape4k.resilience4j.ratelimiter.decorateSuspendBiFunction
import io.bluetape4k.resilience4j.ratelimiter.decorateSuspendFunction1
import io.bluetape4k.resilience4j.timelimiter.decorateSuspendBiFunction
import io.bluetape4k.resilience4j.timelimiter.decorateSuspendFunction1
import io.github.resilience4j.bulkhead.Bulkhead
import io.github.resilience4j.circuitbreaker.CircuitBreaker
import io.github.resilience4j.ratelimiter.RateLimiter
import io.github.resilience4j.timelimiter.TimeLimiter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Test

class SuspendDecoratorTest {

    @Test
    fun `공유 데코레이터는 중단 후에도 각 호출의 인자와 예외를 유지한다`() = runTest {
        Bulkhead.ofDefaults("probe").run {
            verifyCalls(::decorateSuspendFunction1, ::decorateSuspendBiFunction)
        }
        CircuitBreaker.ofDefaults("probe").run {
            verifyCalls(::decorateSuspendFunction1, ::decorateSuspendBiFunction)
        }
        RateLimiter.ofDefaults("probe").run {
            verifyCalls(::decorateSuspendFunction1, ::decorateSuspendBiFunction)
        }
        TimeLimiter.ofDefaults("probe").run {
            verifyCalls(::decorateSuspendFunction1, ::decorateSuspendBiFunction)
        }
    }

    private suspend fun verifyCalls(
        single: (suspend (Int) -> Int) -> suspend (Int) -> Int,
        double: (suspend (Int, Int) -> Int) -> suspend (Int, Int) -> Int,
    ) = coroutineScope {
        val unary = single { value ->
            yield()
            value * 2
        }
        val binary = double { left, right ->
            yield()
            left - right
        }
        val inputs = (1..4).toList()
        inputs.map { i ->
            async { binary(unary(i), i) }
        }.awaitAll() shouldBeEqualTo inputs

        val failed = single { error("failure") }
        assertFailsWith<IllegalStateException> { failed(1) }.message shouldBeEqualTo "failure"
        val cancelled = double { _, _ -> throw CancellationException("cancel") }
        assertFailsWith<CancellationException> { cancelled(1, 2) }.message shouldBeEqualTo "cancel"
    }
}

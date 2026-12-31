package io.bluetape4k.resilience4j.retry

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.github.resilience4j.retry.Retry
import io.github.resilience4j.retry.RetryConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.Duration

class RetryCancellationTest {

    private class Stop(val reason: String): CancellationException(reason)

    private fun retry(wait: Long) = Retry.of("probe", RetryConfig.custom<Int>()
        .maxAttempts(3)
        .waitDuration(Duration.ofMillis(wait))
        .retryOnResult { it == 0 }
        .build())

    @ParameterizedTest
    @ValueSource(longs = [0, 20])
    fun `취소된 작업은 최초 실행과 결과 및 예외 재시도를 막는다`(wait: Long) = runTest {
        for (before in listOf(true, false)) {
            for (throws in listOf(true, false)) {
                var calls = 0
                val cause = Stop("stop")
                launch {
                    if (before) cancel(cause)
                    val failure = assertFailsWith<CancellationException> {
                        withRetry<Int>(retry(wait)) {
                            calls++
                            cancel(cause)
                            if (throws) error("retry")
                            0
                        }
                    }
                    failure shouldBeSameInstanceAs cause
                }.join()
                calls shouldBeEqualTo (if (before) 0 else 1)
            }
        }
    }

    @ParameterizedTest
    @ValueSource(longs = [0, 20])
    fun `활성 작업은 결과와 예외에 따라 정상 재시도한다`(wait: Long) = runTest {
        var calls = 0
        val result = withRetry<Int>(retry(wait)) {
            when (++calls) {
                1 -> 0
                2 -> error("retry")
                else -> 42
            }
        }
        result shouldBeEqualTo 42
        calls shouldBeEqualTo 3
    }
}

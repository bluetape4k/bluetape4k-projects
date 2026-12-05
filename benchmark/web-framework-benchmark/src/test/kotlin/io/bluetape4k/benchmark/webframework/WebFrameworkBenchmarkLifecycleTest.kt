package io.bluetape4k.benchmark.webframework

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import org.junit.jupiter.api.Test

class WebFrameworkBenchmarkLifecycleTest {

    @Test
    fun `partial startup closes the first resource and preserves cleanup failure`() {
        val first = FakeCloseable(closeFailure = IllegalStateException("first close"))
        val startupFailure = IllegalArgumentException("second startup")

        val thrown = runCatching {
            BenchmarkServerLifecycle.start(
                firstFactory = { first },
                secondFactory = { throw startupFailure },
                combine = { _, _ -> Unit },
            )
        }.exceptionOrNull()

        thrown shouldBeSameInstanceAs startupFailure
        startupFailure.suppressed.size shouldBeEqualTo 1
        startupFailure.suppressed.single() shouldBeSameInstanceAs first.closeFailure
        first.closeCalls shouldBeEqualTo 1
    }

    @Test
    fun `dual close attempts both resources and reports the first failure with the second suppressed`() {
        val firstFailure = IllegalStateException("first close")
        val secondFailure = IllegalArgumentException("second close")
        val first = FakeCloseable(closeFailure = firstFailure)
        val second = FakeCloseable(closeFailure = secondFailure)

        val thrown = runCatching {
            BenchmarkServerLifecycle.closeAll(first, second)
        }.exceptionOrNull()

        thrown shouldBeSameInstanceAs firstFailure
        first.closeCalls shouldBeEqualTo 1
        second.closeCalls shouldBeEqualTo 1
        firstFailure.suppressed.size shouldBeEqualTo 1
        firstFailure.suppressed.single() shouldBeSameInstanceAs secondFailure
    }

    private class FakeCloseable(
        val closeFailure: Throwable? = null,
    ): AutoCloseable {
        var closeCalls: Int = 0

        override fun close() {
            closeCalls++
            closeFailure?.let { throw it }
        }
    }
}

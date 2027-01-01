package io.bluetape4k.concurrent.virtualthread.jdk25

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldContentEqual
import org.junit.jupiter.api.Test
import java.time.Instant

class JoinUntilDeadlineTest {

    private val provider = Jdk25StructuredTaskScopeProvider()

    @Test
    fun `failFast는 Instant MAX까지 대기할 수 있다`() {
        provider.withAll { scope ->
            val task = scope.fork { 42 }
            scope.joinUntil(Instant.MAX).throwIfFailed()
            task.get() shouldBeEqualTo 42
        }
    }

    @Test
    fun `firstSuccess는 Instant MAX까지 대기할 수 있다`() {
        provider.withAny<Int> { scope ->
            scope.fork { 42 }
            scope.joinUntil(Instant.MAX).result { IllegalStateException(it) } shouldBeEqualTo 42
        }
    }

    @Test
    fun `supervised는 Instant MAX까지 대기할 수 있다`() {
        provider.withSupervised<Int, Unit> { scope ->
            scope.fork { 42 }
            scope.joinUntil(Instant.MAX).successfulResults() shouldContentEqual listOf(42)
        }
    }
}

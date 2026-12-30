package io.bluetape4k.assertions.coroutines

import io.bluetape4k.assertions.assertFailsWith
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import org.opentest4j.AssertionFailedError

class FlowEmptyTerminationTest {
    private val checks = listOf<suspend Flow<Int?>.() -> Unit>({ assertEmpty() }, { shouldBeEmpty() })

    @Test
    fun `첫 null 방출에서 무한 스트림 수집을 종료하고 자원을 해제한다`() = runTest {
        for (verify in checks) {
            var released = false
            val values = flow<Int?> {
                try {
                    emit(null)
                    awaitCancellation()
                } finally {
                    released = true
                }
            }
            val failure = assertFailsWith<AssertionFailedError> { withTimeout(150) { values.verify() } }
            check(released)
            check(failure.message.orEmpty().contains("null"))
        }
    }

    @Test
    fun `빈 스트림은 통과하고 방출 전 상위 취소를 전파한다`() = runTest {
        for (verify in checks) {
            emptyFlow<Int?>().verify()
            assertFailsWith<TimeoutCancellationException> {
                withTimeout(150) { flow<Int?> { awaitCancellation() }.verify() }
            }
        }
    }
}

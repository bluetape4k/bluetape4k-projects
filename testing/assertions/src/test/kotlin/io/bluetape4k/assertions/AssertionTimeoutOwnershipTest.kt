package io.bluetape4k.assertions

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import org.opentest4j.AssertionFailedError
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class AssertionTimeoutOwnershipTest {
    @Test
    fun `바깥 기한 만료를 검증 실패로 바꾸지 않는다`() = runTest {
        assertFailsWith<TimeoutCancellationException> {
            withTimeout(30) { assertTimeout<Unit>(5.seconds) { awaitCancellation() } }
        }
    }

    @Test
    fun `블록 안에서 발생한 시간 초과를 그대로 전달한다`() = runTest {
        var original: TimeoutCancellationException? = null
        val thrown = assertFailsWith<TimeoutCancellationException> {
            assertTimeout<Unit>(5.seconds) {
                try {
                    withTimeout(30) { awaitCancellation() }
                } catch (e: TimeoutCancellationException) {
                    original = e
                    throw e
                }
            }
        }
        // 코루틴 스택 복구가 예외를 복제하면 원본은 원인 체인에 남는다.
        val inner = checkNotNull(original)
        check(thrown.message == inner.message)
        check(generateSequence<Throwable>(thrown) { it.cause }.last() ===
                generateSequence<Throwable>(inner) { it.cause }.last())
    }

    @Test
    fun `자체 만료만 실패하고 정상 반환과 null을 구분한다`() = runTest {
        val failure = assertFailsWith<AssertionFailedError> {
            assertTimeout<Unit>(30.milliseconds, "작업") { awaitCancellation() }
        }
        check(failure.message.orEmpty().contains("작업"))
        check(assertTimeout(1.seconds) { 42 } == 42)
        check(assertTimeout<String?>(1.seconds) { null } == null)
    }
}

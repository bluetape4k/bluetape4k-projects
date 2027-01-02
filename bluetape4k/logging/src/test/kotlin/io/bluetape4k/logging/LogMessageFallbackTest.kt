package io.bluetape4k.logging

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CancellationException

class LogMessageFallbackTest {

    private class BrokenDescription(private val failure: Throwable): RuntimeException() {
        // 예외 설명 자체가 실패하는 경로를 재현한다.
        @Suppress("ExceptionRaisedInUnexpectedLocation")
        override fun toString(): String = throw failure
    }

    @Test
    fun `예외 설명을 만들 수 없으면 지정한 문구만 반환한다`() {
        val failure = BrokenDescription(IllegalStateException("broken"))
        val message = { throw failure }
        logMessageSafe(msg = message) shouldBeEqualTo LOG_FALLBACK_MSG
        logMessageSafe("대체 문구", message) shouldBeEqualTo "대체 문구"
        logMessageSafe("", message) shouldBeEqualTo ""
    }

    @Test
    fun `예외 설명 생성 중에도 취소와 치명적 오류를 전파한다`() {
        val cancellation = CancellationException("cancel")
        val linkage = LinkageError()
        val cancelled = assertFailsWith<CancellationException> {
            logMessageSafe { throw BrokenDescription(cancellation) }
        }
        cancelled shouldBeSameInstanceAs cancellation
        val failed = assertFailsWith<LinkageError> { logMessageSafe { throw BrokenDescription(linkage) } }
        failed shouldBeSameInstanceAs linkage
    }

    @Test
    fun `예외 설명 생성 중에도 인터럽트 상태를 복원한다`() {
        val interrupted = InterruptedException("stop")
        try {
            val actual = assertFailsWith<InterruptedException> {
                logMessageSafe { throw BrokenDescription(interrupted) }
            }
            actual shouldBeSameInstanceAs interrupted
            Thread.currentThread().isInterrupted.shouldBeTrue()
        } finally {
            Thread.interrupted()
        }
    }
}

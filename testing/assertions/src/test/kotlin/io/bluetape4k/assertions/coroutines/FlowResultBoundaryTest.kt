package io.bluetape4k.assertions.coroutines

import io.bluetape4k.assertions.assertFailsWith
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import org.opentest4j.AssertionFailedError

class FlowResultBoundaryTest {
    @Test
    fun `첫 불일치에서 수집을 종료하고 null과 위치를 보고한다`() = runTest {
        var released = false
        val source = flow<Int?> {
            try {
                emit(1)
                emit(null)
                awaitCancellation()
            } finally {
                released = true
            }
        }
        val failure = assertFailsWith<AssertionFailedError> {
            withTimeout(150) { source.assertResult(1, 2) }
        }
        check(released)
        check(failure.message.orEmpty().contains("index 1"))
        check(failure.expected.value == 2)
        check(failure.actual.value == null)
    }

    @Test
    fun `첫 초과 값에서 완료를 기다리지 않는다`() = runTest {
        val failure = assertFailsWith<AssertionFailedError> {
            withTimeout(150) {
                flow<Int?> { emit(null); awaitCancellation() }.assertResult()
            }
        }
        check(failure.message.orEmpty().contains("index 0"))
    }

    @Test
    fun `입력 종료 시 첫 누락 위치를 보고한다`() = runTest {
        val failure = assertFailsWith<AssertionFailedError> {
            flowOf<Int?>(null).assertResult(null, 2)
        }
        check(failure.message.orEmpty().contains("index 1"))
        check(failure.expected.value == 2)
    }

    @Test
    fun `빈 입력과 null 중복의 순서가 일치하면 통과한다`() = runTest {
        emptyFlow<String>().assertResult()
        flowOf(null, 1, null).assertResult(null, 1, null)
    }

    @Test
    fun `기대값을 모두 받아도 종료 전까지 취소와 원본 실패를 전파한다`() = runTest {
        assertFailsWith<TimeoutCancellationException> {
            withTimeout(150) { flow { emit(1); awaitCancellation() }.assertResult(1) }
        }
        val failure = assertFailsWith<IllegalStateException> {
            flow { emit(1); error("원본 실패") }.assertResult(1)
        }
        check(failure.message == "원본 실패")
    }
}

package io.bluetape4k.concurrent.virtualthread.jdk25

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import org.junit.jupiter.api.Test

class FirstSuccessResultTest {

    private val provider = Jdk25StructuredTaskScopeProvider()

    @Test
    fun `직접 조회한 성공 결과를 다시 반환한다`() {
        provider.withAny<Int> { scope ->
            scope.fork { 42 }
            scope.result { IllegalStateException(it) } shouldBeEqualTo 42
            scope.result { IllegalStateException(it) }
        } shouldBeEqualTo 42
    }

    @Test
    fun `null 성공도 미조회 상태와 구분한다`() {
        provider.withAny<String?> { scope ->
            scope.fork { null }
            scope.result { IllegalStateException(it) }.shouldBeNull()
            scope.result { IllegalStateException(it) }
        }.shouldBeNull()
    }

    @Test
    fun `원본 실패를 보존하고 조회마다 다른 예외로 매핑한다`() {
        val failure = IllegalArgumentException("작업 실패")
        provider.withAny<Unit> { scope ->
            scope.fork<Unit> { throw failure }
            val first = assertFailsWith<IllegalArgumentException> {
                scope.result { IllegalArgumentException(it) }
            }
            first.cause shouldBeSameInstanceAs failure
            val second = assertFailsWith<UnsupportedOperationException> {
                scope.result { UnsupportedOperationException(it) }
            }
            second.cause shouldBeSameInstanceAs failure
        }
    }
}

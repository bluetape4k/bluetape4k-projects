package io.bluetape4k.coroutines.flow.extensions.subject

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class UnicastTerminalTest {

    private fun subjects() = listOf<SubjectApi<Int>>(UnicastSubject(), UnicastWorkSubject())

    @Test
    fun `대기 값을 전달한 뒤 최초 오류를 그대로 전파한다`() = runTest {
        for (subject in subjects()) {
            val first = IllegalArgumentException("첫 오류")
            subject.emit(1)
            subject.emit(2)
            subject.emitError(first)
            subject.emitError(IllegalStateException("두 번째 오류"))
            subject.complete()
            val received = mutableListOf<Int>()
            assertFailsWith<IllegalArgumentException> {
                subject.toList(received)
            } shouldBeSameInstanceAs first
            received shouldBeEqualTo listOf(1, 2)
        }
    }

    @Test
    fun `complete와 null 오류로 확정한 정상 종료는 이후 오류가 바꾸지 못한다`() = runTest {
        for (nullError in listOf(false, true)) {
            for (subject in subjects()) {
                subject.emit(1)
                if (nullError) subject.emitError(null) else subject.complete()
                subject.complete()
                subject.emitError(IllegalStateException("늦은 오류"))
                subject.toList() shouldBeEqualTo listOf(1)
            }
        }
    }

    @Test
    fun `동시에 보낸 두 오류 중 하나가 종료를 확정한다`() = runTest {
        repeat(20) {
            for (subject in subjects()) {
                val errors = listOf(IllegalStateException("A"), IllegalStateException("B"))
                val start = CompletableDeferred<Unit>()
                coroutineScope {
                    errors.forEach { failure ->
                        launch(Dispatchers.Default) {
                            start.await()
                            subject.emitError(failure)
                        }
                    }
                    start.complete(Unit)
                }
                subject.complete()
                val caught = assertFailsWith<IllegalStateException> { subject.toList() }
                assertTrue(errors.any { it === caught })
            }
        }
    }
}

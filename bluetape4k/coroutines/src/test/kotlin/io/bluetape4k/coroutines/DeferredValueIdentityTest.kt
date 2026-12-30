package io.bluetape4k.coroutines

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldNotBeEqualTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout

@Timeout(10)
class DeferredValueIdentityTest {

    @Test
    fun `같은 결과를 내는 두 작업은 완료 후에도 서로 다른 키다`() = runTest {
        val gate = CompletableDeferred<Int>()
        deferredValueOf { gate.await() }.use { first ->
            deferredValueOf { gate.await() }.use { second ->
                val keys = hashSetOf(first, second)
                val values = hashMapOf(first to "first", second to "second")
                val hash = first.hashCode()
                first shouldNotBeEqualTo second
                keys.contains(first).shouldBeTrue()
                values[first] shouldBeEqualTo "first"
                first.isCompleted.shouldBeFalse()
                gate.complete(42)
                first.await() shouldBeEqualTo second.await()

                first shouldNotBeEqualTo second
                first.hashCode() shouldBeEqualTo hash
                keys.contains(first).shouldBeTrue()
                keys.contains(second).shouldBeTrue()
                values[first] shouldBeEqualTo "first"
                values[second] shouldBeEqualTo "second"
                hashSetOf(first, second).size shouldBeEqualTo 2
            }
        }
    }

    @Test
    fun `실패하거나 취소된 작업도 같은 키로 조회할 수 있다`() = runTest {
        for (cancel in listOf(false, true)) {
            val gate = CompletableDeferred<Int>()
            deferredValueOf { gate.await() }.use { task ->
                val hash = task.hashCode()
                val keys = hashSetOf(task)
                val values = hashMapOf(task to "pending")
                task.isCompleted.shouldBeFalse()
                if (cancel) {
                    task.close()
                    assertFailsWith<CancellationException> { task.await() }
                } else {
                    gate.completeExceptionally(IllegalStateException("failure"))
                    assertFailsWith<IllegalStateException> { task.await() }
                }
                task.hashCode() shouldBeEqualTo hash
                keys.contains(task).shouldBeTrue()
                values[task] shouldBeEqualTo "pending"
            }
        }
    }
}

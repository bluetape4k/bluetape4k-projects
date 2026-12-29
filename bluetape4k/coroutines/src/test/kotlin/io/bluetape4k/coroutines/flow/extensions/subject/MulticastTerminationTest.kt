package io.bluetape4k.coroutines.flow.extensions.subject

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import kotlin.test.assertFailsWith

class MulticastTerminationTest {

    @Test
    fun `구독자 대기 중 완료하면 생산자가 종료되고 늦은 구독자는 빈 결과를 받는다`() = runTest {
        val subject = MulticastSubject<Int>(2)
        val producer = async(start = CoroutineStart.UNDISPATCHED) { subject.emit(1) }
        producer.isCompleted shouldBeEqualTo false
        subject.complete()
        withTimeout(200) {
            producer.await()
            subject.emit(2)
            subject.toList() shouldBeEqualTo emptyList()
        }
    }

    @Test
    fun `오류 종료는 대기 생산자를 해제하고 늦은 구독자에게 오류를 전달한다`() = runTest {
        val subject = MulticastSubject<Int>(2)
        val producer = async(start = CoroutineStart.UNDISPATCHED) { subject.emit(1) }
        val failure = IllegalStateException("종료")
        subject.emitError(failure)
        withTimeout(200) { producer.await() }
        assertFailsWith<IllegalStateException> { subject.toList() } shouldBeSameInstanceAs failure
    }

    @Test
    fun `구독자 수가 충족되면 대기 중인 모든 생산자가 값을 전달한다`() = runTest {
        val subject = MulticastSubject<Int>(2)
        val producers = (1..3).map { value ->
            async(start = CoroutineStart.UNDISPATCHED) { subject.emit(value) }
        }
        val first = async(start = CoroutineStart.UNDISPATCHED) { subject.toList() }
        producers.any { it.isCompleted } shouldBeEqualTo false
        val second = async(start = CoroutineStart.UNDISPATCHED) { subject.toList() }
        withTimeout(200) { producers.forEach { it.await() } }
        subject.complete()
        first.await().sorted() shouldBeEqualTo listOf(1, 2, 3)
        second.await() shouldBeEqualTo first.await()
    }

    @Test
    fun `완료와 오류가 경쟁해도 모든 대기 생산자가 종료된다`() = runTest {
        val subject = MulticastSubject<Int>(2)
        val producers = List(3) { launch(start = CoroutineStart.UNDISPATCHED) { subject.emit(it) } }
        coroutineScope {
            launch(Dispatchers.Default) { subject.complete() }
            launch(Dispatchers.Default) { subject.emitError(IllegalStateException("종료")) }
        }
        withTimeout(200) { producers.forEach { it.join() } }
    }
}

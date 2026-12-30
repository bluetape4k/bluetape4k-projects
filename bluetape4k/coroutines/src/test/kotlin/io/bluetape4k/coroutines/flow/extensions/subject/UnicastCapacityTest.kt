package io.bluetape4k.coroutines.flow.extensions.subject

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart.UNDISPATCHED
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.ClosedSendChannelException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.test.assertFailsWith

class UnicastCapacityTest {

    private fun subjects() = listOf<SubjectApi<Int>>(UnicastSubject(1), UnicastWorkSubject(1))

    @Test
    fun `용량은 양수여야 한다`() {
        for (capacity in listOf(0, -1)) {
            assertFailsWith<IllegalArgumentException> { UnicastSubject<Int>(capacity) }
            assertFailsWith<IllegalArgumentException> { UnicastWorkSubject<Int>(capacity) }
        }
    }

    @Test
    fun `구독 전과 소비 중에 빈 자리를 기다리고 취소한 값은 남지 않는다`() = runTest {
        for (subject in subjects()) {
            subject.emit(1)
            val cancelled = launch(start = UNDISPATCHED) { subject.emit(99) }
            cancelled.isCompleted shouldBeEqualTo false
            cancelled.cancelAndJoin()
            val second = launch(start = UNDISPATCHED) { subject.emit(2) }
            second.isCompleted shouldBeEqualTo false
            val gate = CompletableDeferred<Unit>()
            val result = mutableListOf<Int>()
            val reader = launch(start = UNDISPATCHED) {
                subject.collect {
                    result.add(it)
                    gate.await()
                }
            }
            second.join()
            val third = launch(start = UNDISPATCHED) { subject.emit(3) }
            third.isCompleted shouldBeEqualTo false
            gate.complete(Unit)
            third.join()
            subject.complete()
            reader.join()
            result shouldBeEqualTo listOf(1, 2, 3)
        }
    }

    @Test
    fun `최초 종료는 대기 생산자 전원을 거부하고 수락한 값만 전달한다`() = runTest {
        for (failure in listOf(null, IllegalStateException("종료"))) {
            for (subject in subjects()) {
                subject.emit(1)
                val writers = List(3) {
                    launch(start = UNDISPATCHED) {
                        assertFailsWith<ClosedSendChannelException> { subject.emit(2) }
                    }
                }
                writers.all { it.isActive } shouldBeEqualTo true
                subject.emitError(failure)
                subject.complete()
                writers.forEach { it.join() }
                assertFailsWith<ClosedSendChannelException> { subject.emit(3) }
                val result = mutableListOf<Int>()
                if (failure == null) subject.toList(result)
                else assertFailsWith<IllegalStateException> { subject.toList(result) } shouldBeSameInstanceAs failure
                result shouldBeEqualTo listOf(1)
            }
        }
    }

    @Test
    fun `구독 취소 시 일반형은 대기자를 해제하고 작업형은 다음 구독자가 이어받는다`() = runTest {
        for (subject in subjects()) {
            subject.emit(1)
            val reader = launch(start = UNDISPATCHED) { subject.collect { awaitCancellation() } }
            subject.emit(2)
            val writer = async(start = UNDISPATCHED) { runCatching { subject.emit(3) } }
            writer.isCompleted shouldBeEqualTo false
            reader.cancelAndJoin()
            if (subject is UnicastWorkSubject) {
                val next = async { subject.toList() }
                writer.await().getOrThrow()
                subject.complete()
                next.await() shouldBeEqualTo listOf(2, 3)
            } else {
                assertFailsWith<ClosedSendChannelException> { writer.await().getOrThrow() }
            }
        }
    }

    @Test
    fun `동시 생산자별 순서를 보존하며 누락과 중복 없이 전달한다`() = runTest {
        for (subject in subjects()) {
            val reader = async(Dispatchers.Default) { subject.toList() }
            List(4) { id ->
                launch(Dispatchers.Default) { repeat(100) { subject.emit(id * 100 + it) } }
            }.forEach { it.join() }
            subject.complete()
            val values = reader.await()
            repeat(4) { id ->
                values.filter { it / 100 == id } shouldBeEqualTo List(100) { id * 100 + it }
            }
        }
    }
}

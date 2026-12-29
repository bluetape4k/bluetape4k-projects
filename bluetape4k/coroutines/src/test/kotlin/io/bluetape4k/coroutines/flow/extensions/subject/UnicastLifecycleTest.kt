package io.bluetape4k.coroutines.flow.extensions.subject

import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.test.assertFailsWith

class UnicastLifecycleTest {

    @Test
    fun `대기 중 취소된 일반 구독자는 해제되며 재구독할 수 없다`() = runTest {
        val subject = UnicastSubject<Int>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { subject.collect {} }
        subject.collectorCount shouldBeEqualTo 1
        job.cancelAndJoin()
        subject.collectorCount shouldBeEqualTo 0
        subject.collectorCancelled shouldBeEqualTo true
        subject.emit(1)
        assertFailsWith<IllegalStateException> { subject.toList() }
    }

    @Test
    fun `대기 중 취소된 작업 구독자 대신 다음 구독자가 값을 받는다`() = runTest {
        val subject = UnicastWorkSubject<Int>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { subject.collect {} }
        job.cancelAndJoin()
        subject.collectorCount shouldBeEqualTo 0
        subject.emit(1)
        subject.complete()
        subject.toList() shouldBeEqualTo listOf(1)
    }

    @Test
    fun `전달 중 취소하면 작업 구독자만 남은 큐를 인계한다`() = runTest {
        val single = UnicastSubject<Int>()
        val work = UnicastWorkSubject<Int>()
        for (subject in listOf<SubjectApi<Int>>(single, work)) {
            subject.emit(1)
            subject.emit(2)
            val job = launch(start = CoroutineStart.UNDISPATCHED) {
                subject.collect { awaitCancellation() }
            }
            job.cancelAndJoin()
            subject.collectorCount shouldBeEqualTo 0
            subject.complete()
        }
        assertFailsWith<IllegalStateException> { single.toList() }
        work.toList() shouldBeEqualTo listOf(2)
    }
}

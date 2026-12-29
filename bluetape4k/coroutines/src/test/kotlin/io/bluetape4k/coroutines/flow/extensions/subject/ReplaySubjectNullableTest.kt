package io.bluetape4k.coroutines.flow.extensions.subject

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit
import kotlin.test.assertFailsWith

class ReplaySubjectNullableTest {

    @Test
    fun `모든 버퍼는 null 한 개와 빈 버퍼를 구별한다`() = runTest {
        listOf(ReplaySubject<Int?>(), ReplaySubject<Int?>(1), ReplaySubject<Int?>(1, 10L, TimeUnit.MILLISECONDS) { 0L })
            .forEach { subject ->
                subject.emit(null)
                subject.complete()
                subject.toList() shouldBeEqualTo listOf<Int?>(null)
            }
    }

    @Test
    fun `모든 버퍼는 연속된 null을 전달한 뒤 원래 오류를 전파한다`() = runTest {
        val subjects = listOf(
            ReplaySubject<Int?>(),
            ReplaySubject<Int?>(3),
            ReplaySubject<Int?>(3, 10L, TimeUnit.MILLISECONDS) { 0L },
        )
        subjects.forEach { subject ->
            subject.emit(null)
            subject.emit(null)
            subject.emit(2)
            val failure = IllegalStateException("종료")
            subject.emitError(failure)
            val values = mutableListOf<Int?>()
            val caught = assertFailsWith<IllegalStateException> { subject.toList(values) }
            values shouldBeEqualTo listOf(null, null, 2)
            generateSequence<Throwable>(caught) { it.cause }.last() shouldBeSameInstanceAs failure
        }
    }

    @Test
    fun `크기 제한은 연속된 null도 각각 한 원소로 계산한다`() = runTest {
        val subject = ReplaySubject<Int?>(2)
        subject.emit(1)
        subject.emit(null)
        subject.emit(null)
        subject.complete()
        subject.toList() shouldBeEqualTo listOf<Int?>(null, null)
    }

    @Test
    fun `만료된 null만 제거하고 남은 null과 값을 순서대로 전달한 뒤 오류를 전파한다`() = runTest {
        var now = 0L
        val subject = ReplaySubject<Int?>(3, 10L, TimeUnit.MILLISECONDS) { now }
        subject.emit(null)
        now = 5L
        subject.emit(null)
        subject.emit(2)
        val failure = IllegalStateException("종료")
        subject.emitError(failure)
        now = 10L
        val values = mutableListOf<Int?>()
        val caught = assertFailsWith<IllegalStateException> { subject.toList(values) }
        values shouldBeEqualTo listOf(null, 2)
        generateSequence<Throwable>(caught) { it.cause }.last() shouldBeSameInstanceAs failure
    }
}

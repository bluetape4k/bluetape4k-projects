package io.bluetape4k.coroutines.flow

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.coroutines.ContinuationInterceptor

class AsyncFlowOwnershipTest {

    @Test
    fun `외부 Job은 계산을 시작하기 전에 거부한다`() = runTest {
        val external = Job()
        try {
            assertFailsWith<IllegalArgumentException> {
                flowOf(1).async(external + CoroutineName("external")) { it }
            }
            external.isActive shouldBeEqualTo true
            external.children.none() shouldBeEqualTo true
        } finally {
            external.cancel()
        }
    }

    @Test
    fun `계산과 map이 디스패처와 이름을 유지하고 실패를 전달한다`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val context = dispatcher + CoroutineName("owned")
        suspend fun checkContext() {
            currentCoroutineContext()[ContinuationInterceptor] shouldBeEqualTo dispatcher
            currentCoroutineContext()[CoroutineName] shouldBeEqualTo context[CoroutineName]
        }
        val flow = flowOf(1).async(context) { checkContext(); it }.map {
            checkContext()
            error("map failure")
        }
        assertFailsWith<IllegalStateException> { flow.toList() }.message shouldBeEqualTo "map failure"
    }

    @Test
    fun `수집 취소는 map 내부에서 대기하는 계산의 정리까지 기다린다`() = runTest {
        val started = CompletableDeferred<Unit>()
        val cleaned = CompletableDeferred<Unit>()
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            flowOf(1).async<Int, Int> {
                try {
                    started.complete(Unit)
                    awaitCancellation()
                } finally {
                    cleaned.complete(Unit)
                }
            }.map { it + 1 }.toList()
        }
        started.await()
        collector.cancelAndJoin()
        cleaned.isCompleted shouldBeEqualTo true
    }
}

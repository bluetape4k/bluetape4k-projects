package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class OnFirstSubscriptionTest {

    @Test
    fun `값 조회는 초기화하지 않고 반환 인스턴스마다 한 번 성공한다`() = runTest {
        val source = MutableStateFlow(0)
        var calls = 0
        fun wrapped(): StateFlow<Int> = source.onFirstSubscription {
            source.subscriptionCount.value shouldBeEqualTo 1
            source.value = ++calls
        }
        val state = wrapped()
        state.value shouldBeEqualTo 0
        calls shouldBeEqualTo 0
        state.first() shouldBeEqualTo 1
        state.first() shouldBeEqualTo 1
        wrapped().first() shouldBeEqualTo 2
        state.value shouldBeEqualTo 2
    }

    @Test
    fun `동시 구독자는 초기화가 끝난 후 최신 값을 받는다`() = runTest {
        val source = MutableStateFlow(0)
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val state = source.onFirstSubscription {
            calls++
            source.value = 1
            release.await()
            source.value = 2
        }
        val subscribers = List(8) { async(start = CoroutineStart.UNDISPATCHED) { state.first() } }
        source.subscriptionCount.value shouldBeEqualTo 8
        subscribers.forEach { it.isCompleted.shouldBeFalse() }
        release.complete(Unit)
        subscribers.forEach { it.await() shouldBeEqualTo 2 }
        calls shouldBeEqualTo 1
    }

    @Test
    fun `초기화 실패를 전파하고 다음 구독이 재시도한다`() = runTest {
        var calls = 0
        val state = MutableStateFlow(42).onFirstSubscription {
            if (++calls == 1) error("refresh")
        }
        val failure = assertFailsWith<IllegalStateException> { state.first() }
        failure.message shouldBeEqualTo "refresh"
        state.first() shouldBeEqualTo 42
        calls shouldBeEqualTo 2
    }

    @Test
    fun `초기화 중 취소하면 대기 중인 구독자가 재시도한다`() = runTest {
        var calls = 0
        val state = MutableStateFlow(42).onFirstSubscription {
            if (++calls == 1) awaitCancellation()
        }
        val owner = async(start = CoroutineStart.UNDISPATCHED) { state.first() }
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { state.first() }
        waiting.isCompleted.shouldBeFalse()
        owner.cancelAndJoin()
        waiting.await() shouldBeEqualTo 42
        state.first() shouldBeEqualTo 42
        calls shouldBeEqualTo 2
    }

    @Test
    fun `대기자만 취소하면 진행 중인 초기화는 유지된다`() = runTest {
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val state = MutableStateFlow(42).onFirstSubscription {
            calls++
            release.await()
        }
        val owner = async(start = CoroutineStart.UNDISPATCHED) { state.first() }
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { state.first() }
        waiting.cancelAndJoin()
        release.complete(Unit)
        owner.await() shouldBeEqualTo 42
        state.first() shouldBeEqualTo 42
        calls shouldBeEqualTo 1
    }
}

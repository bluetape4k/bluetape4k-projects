package io.bluetape4k.coroutines.support

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class ConsumeToListBoundedTest {

    @Test
    fun `음수 상한을 거부해도 채널은 계속 사용할 수 있다`() = runTest {
        val channel = Channel<Int>(1)
        channel.send(1)
        assertFailsWith<IllegalArgumentException> { channel.consumeToListBounded(-1) }
        channel.close()
        channel.receive() shouldBeEqualTo 1
    }

    @Test
    fun `상한이 0이면 비어 있는 채널만 허용한다`() = runTest {
        val empty = Channel<Int>()
        empty.close()
        empty.consumeToListBounded(0) shouldBeEqualTo emptyList<Int>()
        val nonEmpty = Channel<Int>(1)
        nonEmpty.send(1)
        assertFailsWith<IllegalStateException> { nonEmpty.consumeToListBounded(0) }
        nonEmpty.trySend(2).isClosed.shouldBeTrue()
    }

    @Test
    fun `상한에서 종료를 기다린 뒤 null을 포함한 수신 순서를 보존한다`() = runTest {
        val channel = Channel<Int?>(2)
        channel.send(null)
        channel.send(1)
        val result = async(start = CoroutineStart.UNDISPATCHED) { channel.consumeToListBounded(2) }
        result.isCompleted.shouldBeFalse()
        channel.close()
        result.await() shouldBeEqualTo listOf(null, 1)
    }

    @Test
    fun `초과 원소 하나만 더 받고 이후 송신자를 해제한다`() = runTest {
        val channel = Channel<Int>()
        val sent = mutableListOf<Int>()
        val sender = launch(start = CoroutineStart.UNDISPATCHED) {
            for (i in 1..3) {
                channel.send(i)
                sent.add(i)
            }
        }
        assertFailsWith<IllegalStateException> { channel.consumeToListBounded(1) }
        sender.join()
        sender.isCancelled.shouldBeTrue()
        sent shouldBeEqualTo listOf(1, 2)
    }

    @Test
    fun `수신 중 실패 원인을 보존한다`() = runTest {
        val channel = Channel<Int>(1)
        channel.send(1)
        channel.close(IllegalArgumentException("upstream"))
        val failure = assertFailsWith<IllegalArgumentException> { channel.consumeToListBounded(2) }
        failure.message shouldBeEqualTo "upstream"
    }

    @Test
    fun `수신자 취소는 이후 송신을 막는다`() = runTest {
        val channel = Channel<Int>()
        val receiver = async(start = CoroutineStart.UNDISPATCHED) { channel.consumeToListBounded(1) }
        receiver.cancelAndJoin()
        assertFailsWith<CancellationException> { receiver.await() }
        channel.trySend(1).isClosed.shouldBeTrue()
    }

    @Test
    fun `버퍼에 값이 있어도 호출자 취소를 상한 초과로 바꾸지 않는다`() = runTest {
        val channel = Channel<Int>(2)
        channel.send(1)
        channel.send(2)
        val receiver = async {
            cancel()
            channel.consumeToListBounded(0)
        }
        assertFailsWith<CancellationException> { receiver.await() }
        channel.trySend(3).isClosed.shouldBeTrue()
    }
}

package io.bluetape4k.spring.core.io.buffer

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeZero
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldNotBeEmpty
import io.bluetape4k.junit5.coroutines.runSuspendIO
import io.netty.buffer.PooledByteBufAllocator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.core.io.buffer.DataBuffer
import org.springframework.core.io.buffer.DataBufferFactory
import org.springframework.core.io.buffer.NettyDataBuffer
import org.springframework.core.io.buffer.NettyDataBufferFactory
import reactor.core.publisher.Flux
import java.io.ByteArrayOutputStream

@TestInstance(TestInstance.Lifecycle.PER_METHOD)
class DataBufferOwnershipTest {

    private val netty = NettyDataBufferFactory(PooledByteBufAllocator.DEFAULT)
    private val allocated = mutableListOf<NettyDataBuffer>()
    private val factory = object: DataBufferFactory by netty {
        override fun allocateBuffer(initialCapacity: Int): DataBuffer =
            netty.allocateBuffer(initialCapacity).also { allocated.add(it) }
    }

    private fun buffers() = ByteArray(4096).inputStream().readAsDataBuffers(factory, 32)

    private fun verifyReleased() {
        allocated.shouldNotBeEmpty()
        allocated.forEach { it.nativeBuffer.refCnt().shouldBeZero() }
    }

    @Test
    fun `정상 완료하면 모든 버퍼를 소비자가 해제한다`() = runSuspendIO {
        buffers().collect { it.release() }
        verifyReleased()
    }

    @Test
    fun `첫 버퍼에서 중단해도 전달한 버퍼는 소비자가 소유한다`() = runSuspendIO {
        buffers().take(1).collect { }
        allocated.first().nativeBuffer.refCnt() shouldBeEqualTo 1
        allocated.first().release()
        verifyReleased()
    }

    @Test
    fun `수집 실패 시 미전달 버퍼가 남지 않는다`() = runSuspendIO {
        assertFailsWith<IllegalStateException> {
            buffers().collect {
                it.release()
                error("수집 실패")
            }
        }
        verifyReleased()
    }

    @Test
    fun `수집 취소 시 미전달 버퍼가 남지 않는다`() = runSuspendIO {
        val received = CompletableDeferred<Unit>()
        val job = launch {
            buffers().collect {
                it.release()
                received.complete(Unit)
                awaitCancellation()
            }
        }
        received.await()
        job.cancelAndJoin()
        verifyReleased()
    }

    @Test
    fun `쓰기 결과를 하나만 수집해도 미전달 버퍼가 남지 않는다`() = runSuspendIO {
        val source = Flux.range(0, 8).map { factory.allocateBuffer(1).write(it.toByte()) }
        source.write(ByteArrayOutputStream()).take(1).collect { it.release() }
        verifyReleased()
    }

    @Test
    fun `요청 처리 중 수집이 취소되면 전달 직전 버퍼도 반환한다`() = runSuspendIO {
        val job = launch {
            val source = Flux.just(factory.allocateBuffer(1).write(1.toByte())).doOnNext { cancel() }
            source.takeUntilByteCount(2).collect { error("취소 후 전달") }
        }
        job.join()
        job.isCancelled.shouldBeTrue()
        verifyReleased()
    }
}

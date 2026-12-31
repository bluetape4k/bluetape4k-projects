package io.bluetape4k.spring.core.io.buffer

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeZero
import io.bluetape4k.junit5.coroutines.runSuspendIO
import io.netty.buffer.PooledByteBufAllocator
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.reactivestreams.Publisher
import org.springframework.core.io.buffer.DataBuffer
import org.springframework.core.io.buffer.DataBufferLimitException
import org.springframework.core.io.buffer.NettyDataBufferFactory
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono

class DataBufferJoinTest {

    private val factory = NettyDataBufferFactory(PooledByteBufAllocator.DEFAULT)

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `Mono와 Flux는 한도 미만과 동일 크기 및 무제한을 허용한다`(mono: Boolean) = runSuspendIO {
        for (limit in listOf(5, 4, -1)) {
            val buffer = factory.allocateBuffer(4).apply { write(ByteArray(4)) }
            val source: Publisher<DataBuffer> = if (mono) Mono.just(buffer) else Flux.just(buffer)
            val joined = source.join(limit)
            try {
                joined.readableByteCount() shouldBeEqualTo 4
            } finally {
                joined.release()
            }
            buffer.nativeBuffer.refCnt().shouldBeZero()
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `Mono와 Flux는 한도 초과 시 입력을 해제한다`(mono: Boolean) = runSuspendIO {
        val buffer = factory.allocateBuffer(5).apply { write(ByteArray(5)) }
        val source: Publisher<DataBuffer> = if (mono) Mono.just(buffer) else Flux.just(buffer)
        assertFailsWith<DataBufferLimitException> { source.join(4).release() }
        buffer.nativeBuffer.refCnt().shouldBeZero()
    }

    @Test
    fun `빈 입력은 기존 예외를 유지한다`() = runSuspendIO {
        assertFailsWith<NoSuchElementException> { Mono.empty<DataBuffer>().join(4) }
        assertFailsWith<NoSuchElementException> { Flux.empty<DataBuffer>().join(4) }
    }
}

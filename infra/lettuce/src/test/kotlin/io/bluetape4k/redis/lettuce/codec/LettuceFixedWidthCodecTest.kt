package io.bluetape4k.redis.lettuce.codec

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.lettuce.core.codec.RedisCodec
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer

class LettuceFixedWidthCodecTest {

    @Test
    fun `Int와 Long은 남은 바이트 수가 정확할 때만 버퍼 상태를 보존하며 읽는다`() {
        verifyWidth(LettuceIntCodec, 42, Int.SIZE_BYTES)
        verifyWidth(LettuceLongCodec, 42L, Long.SIZE_BYTES)
    }

    private fun <T: Any> verifyWidth(codec: RedisCodec<String, T>, value: T, width: Int) {
        val capacity = width + 3
        val buffers = listOf(
            ByteBuffer.allocate(capacity),
            ByteBuffer.allocateDirect(capacity),
            ByteBuffer.allocate(capacity + 1).position(1).slice(),
        )
        buffers.forEach { buffer ->
            buffer.position(1).put(codec.encodeValue(value))
            for (remaining in (width - 1)..(width + 1)) {
                buffer.position(1).limit(1 + remaining)
                if (remaining == width) {
                    codec.decodeValue(buffer) shouldBeEqualTo value
                } else {
                    assertFailsWith<IllegalArgumentException> { codec.decodeValue(buffer) }
                }
                buffer.position() shouldBeEqualTo 1
                buffer.limit() shouldBeEqualTo 1 + remaining
            }
        }
    }
}

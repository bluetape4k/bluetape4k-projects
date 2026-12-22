package io.bluetape4k.okio

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.junit5.coroutines.runSuspendIO
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.junit.jupiter.api.Test
import java.io.IOException

class BoundedUtf8LinesTest {

    @Test
    fun `LF와 CRLF는 제외하고 마지막 개행 없는 줄과 단독 CR은 보존한다`() = runSuspendIO {
        val text = "가\r\nabc\n\nx\r"
        val expected = listOf("가", "abc", "", "x\r")
        for (limit in listOf(3L, Long.MAX_VALUE - 1, Long.MAX_VALUE)) {
            Buffer().writeUtf8(text).readUtf8Lines(limit).toList() shouldBeEqualTo expected
            Buffer().writeUtf8(text).readUtf8LinesAsFlow(limit).toList() shouldBeEqualTo expected
        }
    }

    @Test
    fun `0은 빈 줄만 허용하고 빈 입력에서는 아무것도 반환하지 않는다`() = runSuspendIO {
        for (text in listOf("", "\n\r\n")) {
            val expected = if (text.isEmpty()) emptyList() else listOf("", "")
            Buffer().writeUtf8(text).readUtf8Lines(0).toList() shouldBeEqualTo expected
            Buffer().writeUtf8(text).readUtf8LinesAsFlow(0).toList() shouldBeEqualTo expected
        }
        assertFailsWith<IOException> { Buffer().writeUtf8("\r").readUtf8Lines(0).toList() }
        assertFailsWith<IOException> { Buffer().writeUtf8("x").readUtf8LinesAsFlow(0).toList() }
    }

    @Test
    fun `음수 한도는 읽기 전에 거부한다`() {
        val source = Buffer().writeUtf8("abc")
        assertFailsWith<IllegalArgumentException> { source.readUtf8Lines(-1) }
        assertFailsWith<IllegalArgumentException> { source.readUtf8LinesAsFlow(-1) }
        source.readUtf8() shouldBeEqualTo "abc"
    }

    @Test
    fun `초과한 줄은 일부도 반환하거나 소비하지 않는다`() = runSuspendIO {
        for (tail in listOf("가a\n", "가a", "가\r", "가\rX\n", "가a\r\n")) {
            val sequence = Buffer().writeUtf8("ok\n$tail").asBufferedSource()
            val iterator = sequence.readUtf8Lines(3).iterator()
            iterator.next() shouldBeEqualTo "ok"
            assertFailsWith<IOException> { iterator.hasNext() }
            sequence.readUtf8() shouldBeEqualTo tail

            val source = Buffer().writeUtf8("ok\n$tail").asBufferedSource()
            val seen = mutableListOf<String>()
            assertFailsWith<IOException> { source.readUtf8LinesAsFlow(3).toList(seen) }
            seen shouldBeEqualTo listOf("ok")
            source.readUtf8() shouldBeEqualTo tail
        }
    }

    @Test
    fun `한 바이트씩 읽을 때 상한 초과를 확인한 뒤 추가로 읽지 않는다`() = runSuspendIO {
        for (asFlow in listOf(false, true)) {
            val input = Buffer().writeUtf8("x".repeat(1_000_000))
            val source = input.oneByteSource()
            assertFailsWith<IOException> {
                if (asFlow) source.readUtf8LinesAsFlow(3).first() else source.readUtf8Lines(3).first()
            }
            input.size shouldBeEqualTo 999_996L
            source.readUtf8(4) shouldBeEqualTo "xxxx"
        }
    }

    @Test
    fun `CRLF가 나뉘어 도착해도 구분자까지만 읽고 소스를 열어 둔다`() = runSuspendIO {
        for (asFlow in listOf(false, true)) {
            val input = Buffer().writeUtf8("가\r\nnext")
            val source = input.oneByteSource()
            val first = if (asFlow) source.readUtf8LinesAsFlow(3).first() else source.readUtf8Lines(3).first()
            first shouldBeEqualTo "가"
            input.size shouldBeEqualTo 4L
            source.readUtf8() shouldBeEqualTo "next"
        }
    }

    private fun Buffer.oneByteSource() = object: ForwardingSource(this) {
        override fun read(sink: Buffer, byteCount: Long): Long = super.read(sink, minOf(1L, byteCount))
    }.buffer()
}

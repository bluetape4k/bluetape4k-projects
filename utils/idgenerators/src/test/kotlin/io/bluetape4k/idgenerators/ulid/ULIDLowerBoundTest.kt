package io.bluetape4k.idgenerators.ulid

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import org.junit.jupiter.api.Test

class ULIDLowerBoundTest {

    @Test
    fun `같은 밀리초의 모든 키를 포함하고 다음 밀리초부터 제외한다`() {
        val start = ULID.lowerBound(1L)
        val end = ULID.lowerBound(2L)
        val first = ULID.parseULID("00000000010000000000000000")
        val last = ULID.parseULID("0000000001ZZZZZZZZZZZZZZZZ")
        val keys = listOf(ULID.parseULID("0000000000ZZZZZZZZZZZZZZZZ"), first, last, end)

        fun select(from: ULID, until: ULID) = keys.filter { it >= from && it < until }

        select(start, end) shouldBeEqualTo listOf(first, last)
        select(start, ULID.lowerBound(1L)) shouldBeEqualTo emptyList<ULID>()
    }

    @Test
    fun `48비트 양 끝과 부호 경계에서도 파싱과 정렬 순서를 유지한다`() {
        val times = listOf(0L, 1L, (1L shl 47) - 1, 1L shl 47, (1L shl 48) - 1)
        val keys = times.map { ULID.lowerBound(it) }
        keys.first().toString() shouldBeEqualTo "00000000000000000000000000"
        keys.last().toString() shouldBeEqualTo "7ZZZZZZZZZ0000000000000000"

        times.zip(keys).forEach { (time, key) ->
            ULID.lowerBound(time) shouldBeEqualTo key
            key.toString().takeLast(16) shouldBeEqualTo "0000000000000000"
            val parsed = ULID.parseULID(key.toString())
            parsed.timestamp shouldBeEqualTo time
            parsed shouldBeEqualTo key
        }
        keys.reversed().sorted() shouldBeEqualTo keys
        val strings = keys.map { it.toString() }
        strings.reversed().sorted() shouldBeEqualTo strings
    }

    @Test
    fun `48비트 범위 밖의 밀리초는 거부한다`() {
        listOf(Long.MIN_VALUE, -1L, 1L shl 48, Long.MAX_VALUE).forEach { time ->
            assertFailsWith<IllegalArgumentException> { ULID.lowerBound(time) }
        }
    }
}

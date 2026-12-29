package io.bluetape4k.coroutines.support

import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds

class DebounceNullableTest {

    @Test
    fun `연속 입력의 마지막 null을 전달한다`() = runTest {
        val input = Channel<Int?>(3)
        listOf(1, 2, null).forEach { input.send(it) }
        input.close()
        input.debounce(50.milliseconds).toList() shouldBeEqualTo listOf(1, null)
    }

    @Test
    fun `연속 null도 하나의 최신 값으로 보존한다`() = runTest {
        val input = Channel<Int?>(4)
        listOf(null, 1, null, null).forEach { input.send(it) }
        input.close()
        input.debounce(50.milliseconds).toList() shouldBeEqualTo listOf<Int?>(null, null)
    }

    @Test
    fun `빈 채널과 오류 종료를 구분한다`() = runTest {
        val empty = Channel<Int?>()
        empty.close()
        empty.debounce(50.milliseconds).toList() shouldBeEqualTo emptyList()
        val failed = Channel<Int?>(2)
        failed.send(1)
        failed.send(null)
        failed.close(IllegalStateException("source"))
        val result = failed.debounce(50.milliseconds)
        result.receive() shouldBeEqualTo 1
        result.receiveCatching().exceptionOrNull()?.message shouldBeEqualTo "source"
    }
}

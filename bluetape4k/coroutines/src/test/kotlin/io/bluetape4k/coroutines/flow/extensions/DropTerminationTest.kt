package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Test

class DropTerminationTest {

    @Test
    fun `수락 직후 정상 종료해도 마지막 값을 전달한다`() = runTest {
        flow { yield(); emit(1) }.onBackpressureDrop().toList() shouldBeEqualTo listOf(1)
    }

    @Test
    fun `마지막 null과 빈 입력을 구분한다`() = runTest {
        emptyFlow<Int?>().onBackpressureDrop().toList() shouldBeEqualTo emptyList()
        flow<Int?> { yield(); emit(null) }.onBackpressureDrop().toList() shouldBeEqualTo listOf<Int?>(null)
    }

    @Test
    fun `소비자가 바쁜 동안 보낸 값은 폐기하고 이후 수락한 값을 보존한다`() = runTest {
        val values = flow {
            yield()
            emit(1)
            delay(1)
            emit(2)
            delay(20)
            emit(3)
        }.onBackpressureDrop().onEach { delay(10) }.toList()
        values shouldBeEqualTo listOf(1, 3)
    }

    @Test
    fun `원본 오류는 정상 종료로 처리하지 않는다`() = runTest {
        val error = assertFailsWith<IllegalArgumentException> {
            flow<Int> { yield(); throw IllegalArgumentException("source") }.onBackpressureDrop().toList()
        }
        error.message shouldBeEqualTo "source"
    }
}

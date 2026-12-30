package io.bluetape4k.coroutines.support

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.logging.coroutines.KLoggingChannel
import io.bluetape4k.logging.debug
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds

class TimeoutSupportTest {

    companion object: KLoggingChannel()

    /**
     * 재시도 패턴: 타임아웃 시 재시도하는 실용적인 예제입니다.
     */
    @Test
    fun `withTimeoutOrNull을 이용한 재시도 패턴`() = runTest {
        var attempt = 0

        val result = retryWithTimeoutOrNull(3, 200.milliseconds) {
            attempt++
            if (attempt < 3) {
                delay(500.milliseconds) // 처음 2번은 타임아웃
                "실패"
            } else {
                delay(50.milliseconds) // 3번째는 성공
                "성공"
            }
        }

        result shouldBeEqualTo "성공"
        attempt shouldBeEqualTo 3
        log.debug { "$attempt 번째 시도에서 성공" }
    }

    @Test
    fun `정상 null은 재시도하지 않는다`() = runTest {
        var calls = 0
        retryWithTimeoutOrNull<String?>(3, 100.milliseconds) {
            if (++calls == 1) null else "repeated"
        }.shouldBeNull()
        calls shouldBeEqualTo 1
    }

    @Test
    fun `모든 시도가 만료되면 지정한 횟수에서 멈춘다`() = runTest {
        var calls = 0
        retryWithTimeoutOrNull<Int>(3, 100.milliseconds) {
            calls++
            awaitCancellation()
        }.shouldBeNull()
        calls shouldBeEqualTo 3
        testScheduler.currentTime shouldBeEqualTo 300L
    }

    @Test
    fun `외부 취소 후 다시 실행하지 않는다`() = runTest {
        var calls = 0
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            retryWithTimeoutOrNull<Int>(3, 100.milliseconds) {
                calls++
                awaitCancellation()
            }
        }
        job.cancelAndJoin()
        calls shouldBeEqualTo 1
    }
}

package io.bluetape4k.coroutines.support

import io.bluetape4k.logging.coroutines.KLoggingChannel
import io.bluetape4k.logging.debug
import io.bluetape4k.support.requirePositiveNumber
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

private object TimeoutLog: KLoggingChannel()

/**
 * 각 시도의 제한 시간이 만료된 경우에만 최대 [maxRetries]회까지 실행합니다.
 * 정상 반환된 null도 성공이며, 외부 취소와 블록의 예외는 호출자에게 전파합니다.
 */
suspend fun <T> retryWithTimeoutOrNull(
    maxRetries: Int,
    timeout: Duration,
    block: suspend CoroutineScope.() -> T,
): T? {
    maxRetries.requirePositiveNumber("maxRetries")

    repeat(maxRetries) { attempt ->
        val result = withTimeoutOrNull(timeout) { Result.success(block()) }
        if (result != null) return result.getOrThrow()
        TimeoutLog.log.debug { "시도 ${attempt + 1}/$maxRetries 타임아웃" }
    }
    return null
}

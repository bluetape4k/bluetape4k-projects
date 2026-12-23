package io.bluetape4k.http.hc5.http

import io.bluetape4k.http.RETRY_AFTER_HEADER
import io.bluetape4k.http.parseRetryAfterOrNull
import org.apache.hc.core5.http.HttpResponse
import java.time.Clock
import java.time.Duration

/**
 * 응답 본문을 읽거나 닫지 않고 Retry-After 헤더 하나를 [clock] 기준 대기 시간으로 변환합니다.
 * 상태 코드와 무관하며 헤더가 없거나 여러 개이거나 해석할 수 없으면 null을 반환합니다.
 */
fun HttpResponse.retryAfterOrNull(clock: Clock = Clock.systemUTC()): Duration? =
    parseRetryAfterOrNull(getHeaders(RETRY_AFTER_HEADER).singleOrNull()?.value, clock)

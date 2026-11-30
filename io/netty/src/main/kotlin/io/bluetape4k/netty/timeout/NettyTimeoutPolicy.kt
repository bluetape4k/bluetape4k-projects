package io.bluetape4k.netty.timeout

import java.time.Duration

/**
 * Netty adapter가 사용할 양방향 timeout 값입니다.
 *
 * 양수 값은 nanosecond 정밀도로 handler에 전달됩니다. Netty는 sub-millisecond timeout을 최소 1ms로
 * 보정하며, nanosecond 범위를 초과하는 값은 `Long.MAX_VALUE` nanoseconds로 포화됩니다.
 */
data class NettyTimeoutPolicy(
    val readTimeout: Duration,
    val writeTimeout: Duration,
) {
    init {
        require(!readTimeout.isZero && !readTimeout.isNegative) { "readTimeout must be positive" }
        require(!writeTimeout.isZero && !writeTimeout.isNegative) { "writeTimeout must be positive" }
    }

    companion object {
        val DEFAULT: NettyTimeoutPolicy = NettyTimeoutPolicy(
            readTimeout = Duration.ofSeconds(10),
            writeTimeout = Duration.ofSeconds(10),
        )
    }
}

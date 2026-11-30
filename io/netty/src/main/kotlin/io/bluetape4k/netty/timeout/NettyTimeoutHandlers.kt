package io.bluetape4k.netty.timeout

import io.netty.handler.timeout.ReadTimeoutHandler
import io.netty.handler.timeout.WriteTimeoutHandler
import reactor.netty.Connection
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * Reactor Netty adapter. 양수 timeout은 nanosecond 정밀도로 Netty에 전달하며, sub-millisecond 값은
 * Netty가 최소 1ms로 보정합니다. loop/pool/SO_LINGER 같은 모듈별 튜닝은 소비자가 소유합니다.
 */
object NettyTimeoutHandlers {

    /** connection에 양방향 timeout handler를 설치합니다. */
    fun install(connection: Connection, policy: NettyTimeoutPolicy) {
        connection.addHandlerLast(
            ReadTimeoutHandler(policy.readTimeout.toNettyTimeoutNanos(), TimeUnit.NANOSECONDS),
        )
        connection.addHandlerLast(
            WriteTimeoutHandler(policy.writeTimeout.toNettyTimeoutNanos(), TimeUnit.NANOSECONDS),
        )
    }

    private fun Duration.toNettyTimeoutNanos(): Long =
        try {
            toNanos()
        } catch (_: ArithmeticException) {
            Long.MAX_VALUE
        }
}

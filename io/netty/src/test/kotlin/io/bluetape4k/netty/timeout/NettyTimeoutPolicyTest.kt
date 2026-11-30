package io.bluetape4k.netty.timeout

import io.bluetape4k.assertions.shouldBeEqualTo
import io.netty.channel.ChannelHandler
import io.netty.handler.timeout.ReadTimeoutHandler
import io.netty.handler.timeout.WriteTimeoutHandler
import org.junit.jupiter.api.Test
import reactor.netty.Connection
import java.lang.reflect.Proxy
import java.time.Duration
import java.util.concurrent.TimeUnit

class NettyTimeoutPolicyTest {

    @Test
    fun `default policy is ten seconds for both directions`() {
        NettyTimeoutPolicy.DEFAULT.readTimeout shouldBeEqualTo Duration.ofSeconds(10)
        NettyTimeoutPolicy.DEFAULT.writeTimeout shouldBeEqualTo Duration.ofSeconds(10)
    }

    @Test
    fun `websocket policy can preserve a thirty second timeout`() {
        NettyTimeoutPolicy(Duration.ofSeconds(30), Duration.ofSeconds(30))
            .readTimeout shouldBeEqualTo Duration.ofSeconds(30)
    }

    @Test
    fun `handler adapter installs read and write timeout handlers`() {
        val handlers = installHandlers(Duration.ofSeconds(2), Duration.ofSeconds(3))

        handlers.map { it::class.java } shouldBeEqualTo listOf(
            ReadTimeoutHandler::class.java,
            WriteTimeoutHandler::class.java,
        )
    }

    @Test
    fun `one nanosecond timeout remains enabled at the handler boundary`() {
        val handlers = installHandlers(Duration.ofNanos(1), Duration.ofNanos(1))

        (handlers[0] as ReadTimeoutHandler).getReaderIdleTimeInMillis() shouldBeEqualTo 1L
        (handlers[1] as WriteTimeoutHandler).timeoutNanos() shouldBeEqualTo TimeUnit.MILLISECONDS.toNanos(1)
    }

    @Test
    fun `999999 nanosecond timeout remains enabled at the handler boundary`() {
        val handlers = installHandlers(Duration.ofNanos(999_999), Duration.ofNanos(999_999))

        (handlers[0] as ReadTimeoutHandler).getReaderIdleTimeInMillis() shouldBeEqualTo 1L
        (handlers[1] as WriteTimeoutHandler).timeoutNanos() shouldBeEqualTo TimeUnit.MILLISECONDS.toNanos(1)
    }

    @Test
    fun `millisecond timeout is preserved at the handler boundary`() {
        val handlers = installHandlers(Duration.ofMillis(1_234), Duration.ofMillis(2_345))

        (handlers[0] as ReadTimeoutHandler).getReaderIdleTimeInMillis() shouldBeEqualTo 1_234L
        (handlers[1] as WriteTimeoutHandler).timeoutNanos() shouldBeEqualTo TimeUnit.MILLISECONDS.toNanos(2_345)
    }

    @Test
    fun `duration larger than netty nanosecond range saturates without disabling timeout`() {
        val handlers = installHandlers(Duration.ofSeconds(Long.MAX_VALUE), Duration.ofSeconds(Long.MAX_VALUE))

        (handlers[0] as ReadTimeoutHandler).getReaderIdleTimeInMillis() shouldBeEqualTo
            TimeUnit.NANOSECONDS.toMillis(Long.MAX_VALUE)
        (handlers[1] as WriteTimeoutHandler).timeoutNanos() shouldBeEqualTo Long.MAX_VALUE
    }

    @Test
    fun `zero and negative timeout are rejected`() {
        assertIllegalArgument { NettyTimeoutPolicy(Duration.ZERO, Duration.ofSeconds(1)) }
        assertIllegalArgument { NettyTimeoutPolicy(Duration.ofSeconds(1), Duration.ofSeconds(-1)) }
    }

    private fun assertIllegalArgument(block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
        }
    }

    private fun installHandlers(readTimeout: Duration, writeTimeout: Duration): List<ChannelHandler> {
        val handlers = mutableListOf<ChannelHandler>()
        lateinit var connection: Connection
        connection = Proxy.newProxyInstance(
            Connection::class.java.classLoader,
            arrayOf(Connection::class.java),
        ) { _, method, args ->
            when (method.name) {
                "addHandlerLast" -> {
                    handlers += requireNotNull(args).first() as ChannelHandler
                    connection
                }

                else -> error("unexpected Connection method: ${method.name}")
            }
        } as Connection

        NettyTimeoutHandlers.install(connection, NettyTimeoutPolicy(readTimeout, writeTimeout))
        return handlers
    }

    private fun WriteTimeoutHandler.timeoutNanos(): Long {
        val field = javaClass.getDeclaredField("timeoutNanos")
        field.trySetAccessible()
        return field.getLong(this)
    }
}

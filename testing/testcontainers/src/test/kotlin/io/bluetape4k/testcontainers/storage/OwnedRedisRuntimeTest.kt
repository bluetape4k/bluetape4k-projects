package io.bluetape4k.testcontainers.storage

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.jupiter.api.Test

class OwnedRedisRuntimeTest {

    @Test
    fun `start is idempotent and close stops a started handle only once`() {
        val handle = RecordingHandle()
        val runtime = OwnedRedisRuntime { handle }

        runtime.start() shouldBeEqualTo handle.endpoint
        runtime.start() shouldBeEqualTo handle.endpoint
        handle.starts shouldBeEqualTo 1
        runtime.isRunning.shouldBeTrue()

        runtime.close()
        runtime.close()

        handle.stops shouldBeEqualTo 1
        runtime.isClosed.shouldBeTrue()
    }

    @Test
    fun `failed start rolls back a partially started handle`() {
        val handle = RecordingHandle(startFailure = IllegalStateException("readiness failed"))
        val runtime = OwnedRedisRuntime { handle }

        assertFailsWith<IllegalStateException> { runtime.start() }

        handle.starts shouldBeEqualTo 1
        handle.stops shouldBeEqualTo 1
        runtime.isClosed.shouldBeTrue()
    }

    @Test
    fun `endpoint failure also rolls back a started handle`() {
        val handle = RecordingHandle(endpointFailure = IllegalStateException("endpoint unavailable"))
        val runtime = OwnedRedisRuntime { handle }

        assertFailsWith<IllegalStateException> { runtime.start() }

        handle.starts shouldBeEqualTo 1
        handle.stops shouldBeEqualTo 1
        runtime.isClosed.shouldBeTrue()
    }

    @Test
    fun `close restores interrupt status when a handle stop is interrupted`() {
        val failure = InterruptedException("interrupted")
        val handle = RecordingHandle(stopFailures = listOf(failure))
        val runtime = OwnedRedisRuntime { handle }
        runtime.start()

        try {
            val thrown = assertFailsWith<InterruptedException> { runtime.close() }
            thrown shouldBeSameInstanceAs failure
            Thread.currentThread().isInterrupted.shouldBeTrue()
            runtime.isClosed.shouldBeFalse()
            handle.stops shouldBeEqualTo 1
        } finally {
            Thread.interrupted()
        }

        runtime.close()
        handle.stops shouldBeEqualTo 2
        runtime.isClosed.shouldBeTrue()
    }

    @Test
    fun `non-interrupt close failure retains the handle for a successful retry`() {
        val failure = IllegalStateException("stop failed")
        val handle = RecordingHandle(stopFailures = listOf(failure))
        val runtime = OwnedRedisRuntime { handle }
        runtime.start()

        val thrown = assertFailsWith<IllegalStateException> { runtime.close() }

        thrown shouldBeSameInstanceAs failure
        runtime.isClosed.shouldBeFalse()
        runtime.isRunning.shouldBeTrue()
        runtime.start() shouldBeEqualTo handle.endpoint
        handle.stops shouldBeEqualTo 1

        runtime.close()

        handle.stops shouldBeEqualTo 2
        runtime.isClosed.shouldBeTrue()
        runtime.isRunning.shouldBeFalse()
    }

    @Test
    fun `concurrent close calls stop once and join the successful close`() {
        val stopEntered = CountDownLatch(1)
        val releaseStop = CountDownLatch(1)
        val handle = RecordingHandle(
            onStop = {
                stopEntered.countDown()
                releaseStop.await(1, TimeUnit.SECONDS).shouldBeTrue()
            },
        )
        val runtime = OwnedRedisRuntime { handle }
        runtime.start()
        val executor = Executors.newFixedThreadPool(2)

        try {
            val first = executor.submit { runtime.close() }
            stopEntered.await(1, TimeUnit.SECONDS).shouldBeTrue()
            runtime.isClosed.shouldBeFalse()
            val second = executor.submit { runtime.close() }
            releaseStop.countDown()

            first.get(1, TimeUnit.SECONDS)
            second.get(1, TimeUnit.SECONDS)
            handle.stops shouldBeEqualTo 1
            runtime.isClosed.shouldBeTrue()
        } finally {
            releaseStop.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun `endpoint properties restore the previous values`() {
        val hostKey = "testcontainers.redis.host"
        val portKey = "testcontainers.redis.port"
        val urlKey = "testcontainers.redis.url"
        System.setProperty(hostKey, "previous-host")
        System.clearProperty(portKey)
        System.setProperty(urlKey, "redis://previous-host:6379")

        val runtime = OwnedRedisRuntime { RecordingHandle() }
        val registration = runtime.registerSystemProperties()
        try {
            System.getProperty(hostKey) shouldBeEqualTo "localhost"
            System.getProperty(portKey) shouldBeEqualTo "6379"
            System.getProperty(urlKey) shouldBeEqualTo "redis://localhost:6379"
        } finally {
            registration.close()
            runtime.close()
        }

        System.getProperty(hostKey) shouldBeEqualTo "previous-host"
        System.getProperty(portKey).shouldBeNull()
        System.getProperty(urlKey) shouldBeEqualTo "redis://previous-host:6379"
        System.clearProperty(hostKey)
        System.clearProperty(urlKey)
    }

    private class RecordingHandle(
        private val startFailure: Throwable? = null,
        private val endpointFailure: Throwable? = null,
        private val stopFailures: List<Throwable> = emptyList(),
        private val onStop: (() -> Unit)? = null,
    ): RedisContainerHandle {

        val endpoint = RedisEndpoint("localhost", 6379, "redis://localhost:6379")
        var starts: Int = 0
        var stops: Int = 0
        private var nextStopFailure: Int = 0

        override fun start() {
            starts++
            startFailure?.let { throw it }
        }

        override fun stop() {
            stops++
            onStop?.invoke()
            stopFailures.getOrNull(nextStopFailure++)?.let { throw it }
        }

        override fun endpoint(): RedisEndpoint {
            endpointFailure?.let { throw it }
            return endpoint
        }
    }
}

package io.bluetape4k.logging.coroutines

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.AppenderBase
import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEmpty
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldBeZero
import io.bluetape4k.assertions.shouldHaveSize
import io.bluetape4k.junit5.awaitility.untilSuspending
import io.bluetape4k.junit5.coroutines.runSuspendIO
import io.bluetape4k.logging.withMdcSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.slf4j.MDCContext
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.awaitility.kotlin.await
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.slf4j.MDC
import org.slf4j.event.Level
import java.time.Instant
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.time.Duration.Companion.milliseconds

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class KLoggingChannelTest {

    private val error get() = RuntimeException("Boom!")

    @Test
    fun `logging events are delivered asynchronously`() = runSuspendIO {
        val channel = TestLoggingChannel()
        val appender = channel.attachCapturingAppender()

        try {
            channel.trace { "trace at ${Instant.now()}" }
            channel.debug { "debug at ${Instant.now()}" }
            channel.info { "info at ${Instant.now()}" }
            channel.warn(error) { "warn at ${Instant.now()}" }
            channel.error(error) { "error at ${Instant.now()}" }

            val events = appender.awaitEvents(5)

            events.map { it.level } shouldBeEqualTo listOf(
                ch.qos.logback.classic.Level.TRACE,
                ch.qos.logback.classic.Level.DEBUG,
                ch.qos.logback.classic.Level.INFO,
                ch.qos.logback.classic.Level.WARN,
                ch.qos.logback.classic.Level.ERROR
            )
            events.map { it.formattedMessage.substringBefore(" at ") } shouldBeEqualTo listOf(
                "trace",
                "debug",
                "info",
                "🔥warn",
                "🔥error"
            )
            events.count { it.throwableProxy != null } shouldBeEqualTo 2
        } finally {
            channel.detachCapturingAppender(appender)
            channel.closeAndJoin()
        }
    }

    @Test
    fun `logging in coroutines`() = runSuspendIO {
        val channel = TestLoggingChannel()
        val appender = channel.attachCapturingAppender()

        try {
            val jobs = List(10) {
                launch(Dispatchers.IO) {
                    channel.debug { "Message at $it" }
                }
            }
            jobs.joinAll()

            appender.awaitEvents(10) shouldHaveSize 10
        } finally {
            channel.detachCapturingAppender(appender)
            channel.closeAndJoin()
        }
    }

    @Test
    fun `log message with suspend function`() = runSuspendIO {
        val channel = TestLoggingChannel()
        val appender = channel.attachCapturingAppender()

        try {
            channel.debug { "delay=${runSuspending(100)}" }

            appender.awaitEvents(1).single().formattedMessage shouldBeEqualTo "delay=100"
        } finally {
            channel.detachCapturingAppender(appender)
            channel.closeAndJoin()
        }
    }

    @Test
    fun `closeAndJoin stops collector job`() = runSuspendIO {
        val channel = TestLoggingChannel()

        channel.isClosed.shouldBeFalse()
        channel.collectorActive.shouldBeTrue()

        channel.closeAndJoin()

        channel.isClosed.shouldBeTrue()
        channel.collectorActive.shouldBeFalse()
    }

    @Test
    fun `close is idempotent and drops later events`() = runSuspendIO {
        val channel = TestLoggingChannel()
        val appender = channel.attachCapturingAppender()

        try {
            channel.close()
            channel.close()
            channel.closeAndJoin()

            channel.isClosed.shouldBeTrue()
            channel.collectorActive.shouldBeFalse()

            channel.info { "after-close" }

            appender.events.shouldBeEmpty()
        } finally {
            channel.detachCapturingAppender(appender)
            channel.closeAndJoin()
        }
    }

    @Test
    fun `같은 이벤트를 다시 보내도 발행 시점의 MDC를 각각 기록하고 수집자 상태를 복원한다`() = runTest {
        val channel = ScopedChannel(this)
        val appender = channel.attachCapturingAppender()
        val event = KLoggingChannel.LogEvent(Level.INFO, "same")
        val previous = MDC.getCopyOfContextMap()
        try {
            MDC.setContextMap(mapOf("traceId" to "request"))
            channel.send(event)
            MDC.clear()
            channel.send(event)
            MDC.put("traceId", "worker")
            yield()

            appender.events.map { it.mdcPropertyMap } shouldBeEqualTo listOf(
                mapOf("traceId" to "request"), emptyMap(),
            )
            MDC.get("traceId") shouldBeEqualTo "worker"
        } finally {
            channel.closeAndJoin()
            channel.detachCapturingAppender(appender)
            if (previous == null) MDC.clear() else MDC.setContextMap(previous)
        }
    }

    @Test
    fun `동시에 보낸 메시지마다 요청 MDC를 격리한다`() = runSuspendIO {
        val channel = TestLoggingChannel()
        val appender = channel.attachCapturingAppender()
        try {
            val ids = List(32) { "request-$it" }
            ids.map { id ->
                launch(Dispatchers.Default + MDCContext(mapOf("traceId" to id))) {
                    channel.info { id }
                }
            }.joinAll()

            val events = appender.awaitEvents(ids.size)
            events shouldHaveSize ids.size
            events.associate { it.message to it.mdcPropertyMap["traceId"] } shouldBeEqualTo ids.associateWith { it }
        } finally {
            channel.closeAndJoin()
            channel.detachCapturingAppender(appender)
        }
    }

    @Test
    fun `기록 중 예외가 발생해도 수집자의 전체 MDC를 복원한다`() {
        withMdcSnapshot(mapOf("worker" to "original")) {
            assertFailsWith<IllegalStateException> {
                withMdcSnapshot(mapOf("traceId" to "request")) {
                    MDC.put("extra", "value")
                    error("write failed")
                }
            }
            MDC.getCopyOfContextMap() shouldBeEqualTo mapOf("worker" to "original")
        }
    }

    @Test
    fun `수락한 로그를 모두 기록하고 반복 종료해도 외부 스코프는 유지한다`() = runTest {
        val channel = ScopedChannel(this)
        val appender = channel.attachCapturingAppender()
        try {
            repeat(10) { channel.info { "pending-$it" } }
            channel.drainAndClose()
            channel.drainAndClose()
            channel.send(KLoggingChannel.LogEvent(Level.INFO, "late"))

            appender.events.map { it.message } shouldBeEqualTo List(10) { "pending-$it" }
            channel.isClosed.shouldBeTrue()
            channel.collectorActive.shouldBeFalse()
            isActive.shouldBeTrue()
        } finally {
            channel.closeAndJoin()
            channel.detachCapturingAppender(appender)
        }
    }

    @Test
    fun `버퍼가 가득 찬 상태로 종료해도 먼저 대기 중인 전송까지 처리한다`() = runTest {
        val channel = ScopedChannel(this)
        val appender = channel.attachCapturingAppender()
        try {
            val sends = List(80) { id ->
                launch(start = CoroutineStart.UNDISPATCHED) { channel.info { "event-$id" } }
            }
            sends.last().isCompleted.shouldBeFalse()
            val drains = List(2) { launch(start = CoroutineStart.UNDISPATCHED) { channel.drainAndClose() } }
            channel.send(KLoggingChannel.LogEvent(Level.INFO, "too late"))
            sends.joinAll()
            drains.joinAll()
            appender.events.map { it.message } shouldBeEqualTo List(80) { "event-$it" }
        } finally {
            channel.closeAndJoin()
            channel.detachCapturingAppender(appender)
        }
    }

    @Test
    fun `대기 시간 제한 뒤에도 수집은 계속되고 다시 종료를 기다릴 수 있다`() = runTest {
        val scheduler = TestCoroutineScheduler()
        val scope = CoroutineScope(StandardTestDispatcher(scheduler))
        val channel = ScopedChannel(scope)
        val appender = channel.attachCapturingAppender()
        try {
            channel.info { "pending" }
            withTimeoutOrNull(10.milliseconds) { channel.drainAndClose() }.shouldBeNull()
            channel.isClosed.shouldBeTrue()
            channel.collectorActive.shouldBeTrue()
            scheduler.runCurrent()
            channel.drainAndClose()
            appender.events.single().message shouldBeEqualTo "pending"
            scope.isActive.shouldBeTrue()
        } finally {
            channel.close()
            scheduler.runCurrent()
            scope.cancel()
            channel.detachCapturingAppender(appender)
        }
    }

    @Test
    fun `즉시 종료는 대기 중인 로그를 버리고 전송자를 깨운다`() = runTest {
        val channel = ScopedChannel(this)
        val appender = channel.attachCapturingAppender()
        try {
            val sender = launch(start = CoroutineStart.UNDISPATCHED) {
                repeat(80) { channel.info { "pending-$it" } }
            }
            sender.isCompleted.shouldBeFalse()
            channel.closeAndJoin()
            sender.join()
            sender.isCancelled.shouldBeFalse()
            appender.events.shouldBeEmpty()
        } finally {
            channel.closeAndJoin()
            channel.detachCapturingAppender(appender)
        }
    }

    @Test
    fun `종료 전에는 활성 레벨을 한 번씩 평가하고 종료 후에는 모두 생략한다`() = runTest {
        val channel = ScopedChannel(this)
        val evaluated = mutableListOf<String>()
        suspend fun logAll() {
            channel.trace { evaluated.add("trace") }
            channel.debug { evaluated.add("debug") }
            channel.info { evaluated.add("info") }
            channel.warn { evaluated.add("warn") }
            channel.error { evaluated.add("error") }
        }

        logAll()
        evaluated shouldBeEqualTo listOf("trace", "debug", "info", "warn", "error")
        channel.closeAndJoin()
        evaluated.clear()
        logAll()
        evaluated.shouldBeEmpty()
    }

    @Test
    fun `외부 스코프 취소 즉시 메시지 평가를 멈추고 대기 중인 발행자를 해제한다`() = runTest {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val channel = ScopedChannel(scope)
        try {
            val sender = launch(start = CoroutineStart.UNDISPATCHED) {
                repeat(80) { channel.info { "pending-$it" } }
            }
            sender.isCompleted.shouldBeFalse()

            scope.cancel()
            channel.isClosed.shouldBeTrue()
            var calls = 0
            channel.info { ++calls }
            calls.shouldBeZero()
            sender.join()
            sender.isCancelled.shouldBeFalse()
        } finally {
            scope.cancel()
            channel.closeAndJoin()
        }
    }

    @Test
    fun `처리 후 종료가 시작되면 수집 중에도 메시지 생성을 생략한다`() = runTest {
        val channel = ScopedChannel(this)
        channel.info { "pending" }
        val drain = launch(start = CoroutineStart.UNDISPATCHED) { channel.drainAndClose() }

        var calls = 0
        channel.info { ++calls }
        calls.shouldBeZero()
        drain.join()
    }

    @Test
    fun `버퍼 대기 중 발행자 자체가 취소되면 취소 예외를 삼키지 않는다`() = runTest {
        val channel = ScopedChannel(this)
        try {
            var propagated = false
            val sender = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    repeat(80) { channel.info { "pending-$it" } }
                } catch (cancelled: CancellationException) {
                    propagated = true
                    throw cancelled
                }
            }
            sender.isCompleted.shouldBeFalse()
            sender.cancel()
            channel.closeAndJoin()
            sender.join()
            propagated.shouldBeTrue()
        } finally {
            channel.closeAndJoin()
        }
    }

    @Test
    fun `closeAndJoin은 하위 클래스가 close를 재정의해도 직접 수집기를 종료한다`() = runTest {
        val channel = object: KLoggingChannel(this@runTest) {
            override fun close() = Unit
        }
        try {
            withTimeout(100.milliseconds) { channel.closeAndJoin() }
            channel.collectorActive.shouldBeFalse()
        } finally {
            channel.drainAndClose()
        }
    }

    private class ScopedChannel(scope: CoroutineScope): KLoggingChannel(scope)

    private suspend fun runSuspending(delayMillis: Long = 100): Long {
        kotlinx.coroutines.delay(delayMillis.milliseconds)
        return delayMillis
    }

    private class TestLoggingChannel: KLoggingChannel()

    private class CapturingAppender: AppenderBase<ILoggingEvent>() {
        val events = ConcurrentLinkedQueue<ILoggingEvent>()

        override fun append(eventObject: ILoggingEvent) {
            eventObject.prepareForDeferredProcessing()
            events.add(eventObject)
        }
    }

    private fun KLoggingChannel.attachCapturingAppender(): CapturingAppender {
        val logger = log as Logger
        return CapturingAppender().also { appender ->
            appender.context = logger.loggerContext
            appender.start()
            logger.addAppender(appender)
        }
    }

    private fun KLoggingChannel.detachCapturingAppender(appender: CapturingAppender) {
        val logger = log as Logger
        logger.detachAppender(appender)
        appender.stop()
    }

    private suspend fun CapturingAppender.awaitEvents(expectedCount: Int): List<ILoggingEvent> {
        await.atMost(java.time.Duration.ofSeconds(2)) untilSuspending { events.size >= expectedCount }
        return events.toList()
    }
}

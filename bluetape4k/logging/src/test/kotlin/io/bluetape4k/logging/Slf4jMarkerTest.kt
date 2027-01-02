package io.bluetape4k.logging

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.classic.spi.ThrowableProxy
import ch.qos.logback.classic.turbo.TurboFilter
import ch.qos.logback.core.read.ListAppender
import ch.qos.logback.core.spi.FilterReply
import io.bluetape4k.assertions.shouldBeEmpty
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldContentEqual
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.slf4j.Logger
import org.slf4j.Marker
import org.slf4j.MarkerFactory
import ch.qos.logback.classic.Logger as LogbackLogger

@TestInstance(TestInstance.Lifecycle.PER_METHOD)
class Slf4jMarkerTest {

    private val logContext = LoggerContext().apply {
        setMDCAdapter(ch.qos.logback.classic.util.LogbackMDCAdapter())
        start()
    }
    private val appender = ListAppender<ILoggingEvent>().apply {
        context = logContext
        start()
    }
    private val backend = logContext.getLogger("marker-test").apply { addAppender(appender) }
    private val logger: Logger = backend
    private val marker = MarkerFactory.getDetachedMarker("audit")
    private val failure = IllegalStateException("cause")
    private val levels = listOf(Level.TRACE, Level.DEBUG, Level.INFO, Level.WARN, Level.ERROR)

    @AfterEach
    fun tearDown() {
        logContext.stop()
        appender.stop()
    }

    private fun filterMarkers(reply: FilterReply) {
        logContext.addTurboFilter(object: TurboFilter() {
            override fun decide(
                marker: Marker?,
                logger: LogbackLogger,
                level: Level,
                format: String?,
                params: Array<out Any?>?,
                t: Throwable?,
            ): FilterReply = if (marker == this@Slf4jMarkerTest.marker) reply else FilterReply.NEUTRAL
        }.apply {
            context = logContext
            start()
        })
    }

    private fun logAll(marker: Marker?): List<Level> {
        val evaluated = mutableListOf<Level>()
        logger.trace(marker, failure) { "trace".also { evaluated.add(Level.TRACE) } }
        logger.debug(marker, failure) { "debug".also { evaluated.add(Level.DEBUG) } }
        logger.info(marker, failure) { "info".also { evaluated.add(Level.INFO) } }
        logger.warn(marker, failure) { "warn".also { evaluated.add(Level.WARN) } }
        logger.error(marker, failure) { "error".also { evaluated.add(Level.ERROR) } }
        return evaluated
    }

    @Test
    fun `일반 로그가 꺼져도 허용한 Marker는 한 번씩 평가하고 원인을 전달한다`() {
        backend.level = Level.OFF
        filterMarkers(FilterReply.ACCEPT)

        logAll(marker) shouldContentEqual levels
        appender.list.map { it.level } shouldContentEqual levels
        appender.list.forEach {
            it.markerList.single() shouldBeSameInstanceAs marker
            (it.throwableProxy as ThrowableProxy).throwable shouldBeSameInstanceAs failure
        }
        appender.list.map { it.message } shouldContentEqual listOf(
            "trace", "debug", "info", WARN_ERROR_PREFIX + "warn", WARN_ERROR_PREFIX + "error",
        )
    }

    @Test
    fun `일반 로그가 켜져도 거부한 Marker는 평가하지 않는다`() {
        backend.level = Level.TRACE
        filterMarkers(FilterReply.DENY)

        logAll(marker).shouldBeEmpty()
        appender.list.shouldBeEmpty()
    }

    @Test
    fun `null Marker는 일반 레벨을 따른다`() {
        backend.level = Level.ERROR
        filterMarkers(FilterReply.ACCEPT)

        logAll(null).single() shouldBeEqualTo Level.ERROR
        appender.list.single().level shouldBeEqualTo Level.ERROR
    }
}

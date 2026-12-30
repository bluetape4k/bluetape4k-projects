package io.bluetape4k.kafka.logback

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.classic.spi.LoggingEvent
import ch.qos.logback.core.BasicStatusManager
import ch.qos.logback.core.encoder.Encoder
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldContain
import io.bluetape4k.assertions.shouldHaveSize
import io.bluetape4k.assertions.shouldNotContain
import io.bluetape4k.kafka.logback.exporter.KafkaExporter
import io.bluetape4k.kafka.logback.keyprovider.KafkaKeyProvider
import io.mockk.Called
import io.mockk.CapturingSlot
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifySequence
import org.apache.kafka.clients.producer.Producer
import org.apache.kafka.clients.producer.ProducerRecord
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

@TestInstance(TestInstance.Lifecycle.PER_METHOD)
class KafkaAppenderTest {

    private val producer = mockk<Producer<ByteArray, ByteArray>>(relaxed = true)
    private var producerCreations = 0
    private val appender = KafkaAppender<ILoggingEvent> {
        producerCreations++
        producer
    }
    private val ctx = LoggerContext()
    private val encoder = mockk<Encoder<ILoggingEvent>>(relaxed = true)
    private val keyProvider = mockk<KafkaKeyProvider<ILoggingEvent>>(relaxed = true)
    private val exporter = mockk<KafkaExporter>(relaxed = true)

    private val sampleEvent = LoggingEvent(
        "fqcn",
        ctx.getLogger("logger"),
        Level.TRACE,
        "msg",
        null,
        null
    )

    @BeforeEach
    fun beforeEach() {
        ctx.name = "test-ctx"
        ctx.statusManager = BasicStatusManager()

        appender.context = ctx
        appender.name = "KafkaAppenderBase"
        appender.encoder = encoder

        appender.bootstrapServers = "localhost:9093"
        appender.topic = "log.topic.test.1"
        appender.keyProvider = keyProvider
        appender.exporter = exporter

        ctx.start()
    }

    @AfterEach
    fun afterEach() {
        ctx.stop()
        appender.stop()
    }

    @Test
    fun `start and stop appender`() {
        appender.isStarted.shouldBeFalse()
        appender.start()
        appender.isStarted.shouldBeTrue()

        appender.stop()
        appender.isStarted.shouldBeFalse()

        producerCreations shouldBeEqualTo 0
        confirmVerified(encoder, keyProvider, exporter)
    }

    @Test
    fun `dont start without bootstrap servers`() {
        appender.bootstrapServers = null
        appender.start()
        appender.isStarted.shouldBeFalse()
        ctx.statusManager.copyOfStatusList shouldHaveSize 1
        ctx.statusManager.copyOfStatusList.first().message shouldBeEqualTo "bootstrap.servers is not set"
    }

    @Test
    fun `dont start without topic`() {
        appender.topic = null
        appender.start()
        appender.isStarted.shouldBeFalse()
        ctx.statusManager.copyOfStatusList shouldHaveSize 1
        ctx.statusManager.copyOfStatusList.first().message shouldBeEqualTo "topic is not set"
    }

    @Test
    fun `dont start without encoder`() {
        appender.encoder = null
        appender.start()
        appender.isStarted.shouldBeFalse()
        ctx.statusManager.copyOfStatusList shouldHaveSize 1
        ctx.statusManager.copyOfStatusList.first().message shouldBeEqualTo "encoder is not set"
    }

    @Test
    fun `producer config status messages redact sensitive values`() {
        val jaasSecret = "kafka-jaas-secret"
        val truststoreSecret = "truststore-secret"

        appender.addProducerConfigValue(
            "sasl.jaas.config",
            "org.apache.kafka.common.security.plain.PlainLoginModule required password=\"$jaasSecret\";"
        )
        appender.addProducerConfigValue("ssl.truststore.password", truststoreSecret)
        appender.addProducerConfigValue("client.id", "visible-client-id")

        val statusMessages = statusMessages()

        statusMessages shouldNotContain jaasSecret
        statusMessages shouldNotContain truststoreSecret
        statusMessages shouldContain "key=sasl.jaas.config, value=[REDACTED]"
        statusMessages shouldContain "key=ssl.truststore.password, value=[REDACTED]"
        statusMessages shouldContain "key=client.id, value=visible-client-id"
    }

    @Test
    fun `malformed producer config status message does not expose raw payload`() {
        val secret = "malformed-secret"

        appender.addProducerConfigValue("sasl.jaas.config password=$secret")

        val statusMessages = statusMessages()

        statusMessages shouldNotContain secret
        statusMessages shouldNotContain "sasl.jaas.config password=$secret"
        statusMessages shouldContain "Fail to add producer config value"
        statusMessages shouldContain "payloadLength="
    }

    @Test
    fun `producer creation failure status message redacts sensitive config values`() {
        val secret = "creation-secret"

        appender.acks = "invalid-acks"
        appender.addProducerConfigValue("sasl.jaas.config", "password=\"$secret\"")
        appender.addProducerConfigValue("client.id", "visible-client-id")

        appender.createProducer()

        val statusMessages = statusMessages()

        statusMessages shouldNotContain secret
        statusMessages shouldContain "Fail to create Kafka Producer for Logging with config:"
        statusMessages shouldContain "sasl.jaas.config=[REDACTED]"
        statusMessages shouldContain "client.id=visible-client-id"
    }

    @Test
    fun `로그 발송 시 keyProvider로부터 key 값을 얻는다`() {
        every { encoder.encode(any<ILoggingEvent>()) } returns ByteArray(2)

        appender.start()
        appender.doAppend(sampleEvent)

        verify { keyProvider.get(sampleEvent) }
        verify { exporter.export(any<Producer<ByteArray, ByteArray>>(), any(), sampleEvent, any()) }
    }

    @Test
    fun `로그 발송 시 이미 지정된 partition이 있다면 그 값을 사용한다`() {
        every { encoder.encode(any<ILoggingEvent>()) } returns ByteArray(2)

        // 참고: https://notwoods.github.io/mockk-guidebook/docs/mockito-migrate/argument-captor/
        val producerRecordCaptor: CapturingSlot<ProducerRecord<ByteArray, ByteArray>> =
            slot<ProducerRecord<ByteArray, ByteArray>>()

        appender.partition = 3
        appender.start()

        appender.doAppend(sampleEvent)

        verify {
            exporter.export(
                any<Producer<ByteArray, ByteArray>>(),
                capture(producerRecordCaptor),
                sampleEvent,
                any()
            )
        }

        val record = producerRecordCaptor.captured
        record.partition() shouldBeEqualTo appender.partition
    }

    @Test
    fun `check kafka logger prefix`() {
        KafkaAppender.KAFKA_LOGGER_PREFIX shouldBeEqualTo "org.apache.kafka.clients"
    }

    @Test
    fun `Kafka Client 관련 로그는 지연된 발송이 되어야 한다`() {
        every { encoder.encode(any<ILoggingEvent>()) } returns ByteArray(2)
        appender.start()

        val kafkaClientEvent = kafkaEvent()

        // Kafka Client가 발생시킨 로그는 바로 보내지 않고, queue에 담았다가 다음 로그가 발생할 때 drainQueue에서 모아서 보낸다.
        appender.doAppend(kafkaClientEvent)
        verify { exporter wasNot Called }

        appender.doAppend(sampleEvent)

        verifySequence {
            exporter.export(producer, any(), kafkaClientEvent, any())
            producer.flush()
            exporter.export(producer, any(), sampleEvent, any())
        }
    }

    @Test
    fun `flush와 close가 모두 실패해도 최초 원인을 먼저 기록하고 종료한다`() {
        val flushFailure = IllegalStateException("flush")
        val closeFailure = IllegalStateException("close")
        appender.start()
        appender.doAppend(sampleEvent)
        every { producer.flush() } throws flushFailure
        every { producer.close() } throws closeFailure

        appender.stop()

        appender.isStarted.shouldBeFalse()
        verify(exactly = 1) { producer.close() }
        val failures = ctx.statusManager.copyOfStatusList.mapNotNull { it.throwable }
        failures shouldBeEqualTo listOf(flushFailure, closeFailure)
    }

    @Test
    fun `지연 로그 인코딩이 실패해도 기존 전송을 flush하고 닫는다`() {
        val failure = IllegalStateException("encode")
        appender.start()
        appender.doAppend(sampleEvent)
        val deferred = kafkaEvent()
        appender.doAppend(deferred)
        every { encoder.encode(deferred) } throws failure

        appender.stop()

        appender.isStarted.shouldBeFalse()
        verifySequence {
            producer.flush()
            producer.close()
        }
        (ctx.statusManager.copyOfStatusList.first { it.throwable != null }.throwable === failure).shouldBeTrue()
    }

    @Test
    fun `close 실패 후 다시 중지해도 producer를 한 번만 닫는다`() {
        val failure = IllegalStateException("close")
        appender.start()
        appender.doAppend(sampleEvent)
        every { producer.close() } throws failure

        appender.stop()
        appender.stop()

        appender.isStarted.shouldBeFalse()
        verify(exactly = 1) { producer.close() }
        ctx.statusManager.copyOfStatusList.any { it.throwable === failure }.shouldBeTrue()
    }

    @Test
    fun `일반 로그는 flush 없이 발송하고 종료 시에만 한 번 flush한다`() {
        every { encoder.encode(any()) } returns ByteArray(1)
        appender.start()
        repeat(10) { appender.doAppend(sampleEvent) }
        verify(exactly = 10) { exporter.export(producer, any(), sampleEvent, any()) }
        verify(exactly = 0) { producer.flush() }

        appender.stop()
        verifySequence {
            producer.flush()
            producer.close()
        }
    }

    @Test
    fun `지연 큐에만 남은 로그도 종료 시 전송한 뒤 flush한다`() {
        every { encoder.encode(any()) } returns ByteArray(1)
        val deferred = kafkaEvent()
        appender.start()
        appender.doAppend(deferred)
        producerCreations shouldBeEqualTo 0

        appender.stop()
        verifySequence {
            exporter.export(producer, any(), deferred, any())
            producer.flush()
            producer.close()
        }
    }

    @Test
    fun `시작 전과 종료 뒤의 로그는 producer를 만들거나 큐에 남기지 않는다`() {
        appender.doAppend(kafkaEvent())
        appender.start()
        appender.stop()
        appender.doAppend(sampleEvent)

        producerCreations shouldBeEqualTo 0
        verify { exporter wasNot Called }
    }

    @Test
    fun `종료 flush 중 들어온 로그를 닫히는 producer에 보내지 않는다`() {
        every { encoder.encode(any()) } returns ByteArray(1)
        appender.start()
        appender.doAppend(sampleEvent)
        val late = LoggingEvent("fqcn", ctx.getLogger("late"), Level.INFO, "late", null, null)
        var firstFlush = true
        every { producer.flush() } answers {
            if (firstFlush) {
                firstFlush = false
                appender.doAppend(late)
                appender.doAppend(kafkaEvent())
            }
        }

        appender.stop()

        verify(exactly = 0) { encoder.encode(late) }
        verify(exactly = 1) { producer.close() }
    }

    @Test
    fun `전송 중 쌓인 첫 지연 로그가 실패해도 나머지 로그를 종료 전에 전송한다`() {
        val first = kafkaEvent()
        val second = kafkaEvent()
        val failure = IllegalStateException("first")
        every { encoder.encode(first) } throws failure
        every { encoder.encode(second) } returns ByteArray(1)
        every { encoder.encode(sampleEvent) } answers {
            appender.doAppend(first)
            val callback = FutureTask { appender.doAppend(second) }
            Thread.startVirtualThread(callback)
            callback.get(5, TimeUnit.SECONDS)
            ByteArray(1)
        }
        appender.start()
        appender.doAppend(sampleEvent)
        appender.stop()

        ctx.statusManager.copyOfStatusList.any { it.throwable === failure }.shouldBeTrue()
        verifySequence {
            exporter.export(producer, any(), sampleEvent, any())
            exporter.export(producer, any(), second, any())
            producer.flush()
            producer.close()
        }
    }

    @Test
    fun `종료는 이미 시작한 전송이 끝난 뒤에만 producer를 닫는다`() {
        val encoding = CountDownLatch(1)
        val release = CountDownLatch(1)
        val stopping = CountDownLatch(1)
        every { encoder.encode(sampleEvent) } answers {
            encoding.countDown()
            check(release.await(5, TimeUnit.SECONDS))
            ByteArray(1)
        }
        appender.start()
        Executors.newVirtualThreadPerTaskExecutor().use { pool ->
            val append = pool.submit { appender.doAppend(sampleEvent) }
            try {
                encoding.await(5, TimeUnit.SECONDS).shouldBeTrue()
                val stop = pool.submit {
                    stopping.countDown()
                    appender.stop()
                }
                stopping.await(5, TimeUnit.SECONDS).shouldBeTrue()
                release.countDown()
                append.get(5, TimeUnit.SECONDS)
                stop.get(5, TimeUnit.SECONDS)
            } finally {
                release.countDown()
            }
        }
        verifySequence {
            exporter.export(producer, any(), sampleEvent, any())
            producer.flush()
            producer.close()
        }
    }

    private fun kafkaEvent() = LoggingEvent(
        "fqcn", ctx.getLogger(KafkaAppender.KAFKA_LOGGER_PREFIX + ".producer"), Level.TRACE, "kafka", null, null
    )

    private fun statusMessages(): String =
        ctx.statusManager.copyOfStatusList.joinToString(separator = "\n") { it.message }
}

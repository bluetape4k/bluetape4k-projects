package io.bluetape4k.kafka.logback

import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.Appender
import ch.qos.logback.core.spi.AppenderAttachableImpl
import io.bluetape4k.kafka.logback.exporter.ExportExceptionHandler
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.Producer
import org.apache.kafka.clients.producer.ProducerConfig
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.common.serialization.ByteArraySerializer
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Logback 이벤트를 Kafka 토픽으로 전송하는 appender 구현체입니다.
 *
 * ## 동작/계약
 * - Kafka 클라이언트 내부 로그는 [deferQueue]에 지연 적재 후 순차 전송합니다.
 * - 전송 실패는 [exportExceptionHandler]를 통해 경고 및 fallback appender로 전달됩니다.
 * - 일반 로그는 매번 flush하지 않습니다. 종료 시 생성된 producer만 flush하고 닫습니다.
 */
@Suppress("TooManyFunctions")
class KafkaAppender<E: Any> internal constructor(
    producerFactory: KafkaAppender<E>.() -> Producer<ByteArray, ByteArray>?,
): AbstractKafkaAppender<E>() {

    constructor(): this({ createProducer() })

    companion object {
        /**
         * Kafka Client의 로그는 따로 처리하기 위해 (`org.apache.kafka.clients`)
         */
        internal val KAFKA_LOGGER_PREFIX =
            Producer::class.java.packageName.replaceFirst(".producer", "", true)
    }

    private val attacher = AppenderAttachableImpl<E>()

    private val deliveryLock = ReentrantLock()
    private val queueLock = Any()
    private var deferQueue = ArrayDeque<E>()
    private val producer = lazy { producerFactory() }

    private val exportExceptionHandler = ExportExceptionHandler<E> { event, exception ->
        if (exception != null) {
            addWarn("Fail to export log to Kafka: ${exception.message}", exception)
            // KafkaProducer 자체의 문제라면 새롭게 생성하게 한다. (Broker 장애로 Producer를 새롭게 생성해야 하는 경우가 있다)
        }
        // 다른 Appender에게도 로그를 전달한다.
        attacher.appendLoopOnAppenders(event)
    }

    override fun doAppend(event: E) {
        if (!isStarted) return
        if (event is ILoggingEvent && event.loggerName.startsWith(KAFKA_LOGGER_PREFIX)) {
            deferKafkaEvent(event)
        } else {
            deliveryLock.withLock {
                if (!isStarted) return
                flushDeferred()
                super.doAppend(event)
            }
        }
    }

    private fun deferKafkaEvent(event: E) {
        // Kafka 콜백은 flush나 close를 수행하는 스레드를 기다리면 안 된다.
        if (deliveryLock.isHeldByCurrentThread || !deliveryLock.tryLock()) {
            enqueue(event)
            return
        }
        try {
            if (isStarted) flushDeferred()
            enqueue(event)
        } finally {
            deliveryLock.unlock()
        }
    }

    private fun enqueue(event: E) = synchronized(queueLock) {
        if (isStarted) deferQueue.addLast(event)
    }

    private fun flushDeferred() {
        if (drainDeferQueue() && producer.isInitialized()) producer.value?.flush()
    }

    private fun drainDeferQueue(): Boolean {
        // 전송 도중 Kafka가 새로 남기는 로그는 다음 호출에서 처리한다.
        val pending = synchronized(queueLock) {
            if (deferQueue.isEmpty()) return false
            deferQueue.also { deferQueue = ArrayDeque() }
        }
        pending.forEach { event ->
            runCatching { append(event) }
                .onFailure { addWarn("Fail to append deferred Kafka log.", it) }
        }
        return true
    }

    override fun append(event: E) {
        val value = encoder?.encode(event) ?: return
        val key = keyProvider?.get(event)
        val timestamp: Long? = if (appendTimestamp) getTimestamp(event) else null

        val record: ProducerRecord<ByteArray, ByteArray> = ProducerRecord(topic, partition, timestamp, key, value)

        val currentProducer = producer.value
        if (currentProducer != null) {
            checkNotNull(exporter) { "exporter가 초기화되지 않았습니다." }
                .export(currentProducer, record, event, exportExceptionHandler)
        } else {
            exportExceptionHandler.handle(event, null)
        }
    }

    private fun getTimestamp(event: E): Long =
        when (event) {
            is ILoggingEvent -> event.timeStamp
            else             -> System.currentTimeMillis()
        }

    override fun start() = deliveryLock.withLock {
        if (checkOptions()) super.start()
    }

    override fun stop() {
        deliveryLock.withLock {
            if (!isStarted) return
            // 새 입력을 먼저 차단하고, 이미 수락한 로그는 닫기 전에 처리한다.
            synchronized(queueLock) { super.stop() }
            drainDeferQueue()
            if (producer.isInitialized()) closeProducer()
        }
    }

    private fun closeProducer() {
        val current = producer.value ?: return
        runCatching { current.flush() }
            .onFailure { addWarn("Fail to flush Kafka Producer.", it) }
        runCatching { current.close() }
            .onSuccess { addInfo("Kafka Producer closed.") }
            .onFailure { addWarn("Fail to close Kafka Producer.", it) }
    }

    override fun addAppender(newAppender: Appender<E>) {
        attacher.addAppender(newAppender)
    }

    override fun iteratorForAppenders(): MutableIterator<Appender<E>> = attacher.iteratorForAppenders()

    override fun getAppender(name: String): Appender<E> = attacher.getAppender(name)

    override fun detachAndStopAllAppenders() {
        attacher.detachAndStopAllAppenders()
    }

    override fun detachAppender(name: String): Boolean = attacher.detachAppender(name)

    override fun detachAppender(appender: Appender<E>): Boolean = attacher.detachAppender(appender)

    override fun isAttached(appender: Appender<E>): Boolean = attacher.isAttached(appender)

    internal fun createProducer(): Producer<ByteArray, ByteArray>? {
        producerConfig[ProducerConfig.BOOTSTRAP_SERVERS_CONFIG] = bootstrapServers ?: DEFAULT_BOOTSTRAP_SERVERS
        producerConfig[ProducerConfig.ACKS_CONFIG] = acks ?: DEFAULT_ACKS

        return try {
            return KafkaProducer(producerConfig, ByteArraySerializer(), ByteArraySerializer()).apply {
                addInfo(
                    "Create Kafka Producer for Logging with config: " +
                            KafkaProducerConfigDiagnostics.formatConfig(producerConfig)
                )
            }
        } catch (e: Exception) {
            addError(
                "Fail to create Kafka Producer for Logging with config: " +
                        KafkaProducerConfigDiagnostics.formatConfig(producerConfig),
                e
            )
            null
        }
    }
}

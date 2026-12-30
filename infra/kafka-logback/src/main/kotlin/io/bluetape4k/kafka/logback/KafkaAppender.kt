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
import java.util.concurrent.ConcurrentLinkedQueue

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

    // Kafka Client가 출력하는 로그는 따로 처리하기 위해 queue에 담아둔다.
    private val deferQueue = ConcurrentLinkedQueue<E>()

    private val producer = lazy(this) {
        if (isStarted) producerFactory() else null
    }

    private val exportExceptionHandler = ExportExceptionHandler<E> { event, exception ->
        if (exception != null) {
            addWarn("Fail to export log to Kafka: ${exception.message}", exception)
            // KafkaProducer 자체의 문제라면 새롭게 생성하게 한다. (Broker 장애로 Producer를 새롭게 생성해야 하는 경우가 있다)
        }
        // 다른 Appender에게도 로그를 전달한다.
        attacher.appendLoopOnAppenders(event)
    }

    override fun doAppend(event: E) {
        if (!isStarted) return super.doAppend(event)

        // 실제 지연 로그가 있을 때만 다음 이벤트 전에 전송을 마친다.
        if (drainDeferQueue()) producer.value?.flush()

        val isKafkaLog = event is ILoggingEvent && event.loggerName.startsWith(KAFKA_LOGGER_PREFIX)
        if (isKafkaLog) {
            deferQueue.offer(event)
        } else {
            super.doAppend(event)
        }
    }

    private fun drainDeferQueue(): Boolean {
        var drained = false
        while (true) {
            val event = deferQueue.poll() ?: return drained
            append(event)
            drained = true
        }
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

    override fun start() {
        if (!checkOptions()) {
            return
        }
        super.start()
    }

    @Synchronized
    override fun stop() {
        if (!isStarted) return

        try {
            runCatching { drainDeferQueue() }
                .onFailure { addWarn("Fail to drain deferred Kafka logs.", it) }
            if (!producer.isInitialized()) return
            producer.value?.let { current ->
                runCatching { current.flush() }
                    .onFailure { addWarn("Fail to flush Kafka Producer.", it) }
                runCatching { current.close() }
                    .onSuccess { addInfo("Kafka Producer closed.") }
                    .onFailure { addWarn("Fail to close Kafka Producer.", it) }
            }
        } finally {
            deferQueue.clear()
            super.stop()
        }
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

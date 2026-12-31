package io.bluetape4k.kafka.spring.core

import io.bluetape4k.logging.coroutines.KLoggingChannel
import io.bluetape4k.logging.error
import io.bluetape4k.logging.warn
import io.bluetape4k.support.requireNotBlank
import io.bluetape4k.support.requireNotEmpty
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.reactive.asFlow
import kotlinx.coroutines.reactor.awaitSingle
import org.apache.kafka.clients.consumer.Consumer
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.clients.consumer.OffsetAndMetadata
import org.apache.kafka.clients.consumer.OffsetAndTimestamp
import org.apache.kafka.common.Metric
import org.apache.kafka.common.MetricName
import org.apache.kafka.common.PartitionInfo
import org.apache.kafka.common.TopicPartition
import org.springframework.beans.factory.DisposableBean
import reactor.core.publisher.Flux
import reactor.core.publisher.Sinks
import reactor.kafka.receiver.KafkaReceiver
import reactor.kafka.receiver.ReceiverOptions
import reactor.kafka.receiver.ReceiverRecord
import reactor.kafka.sender.TransactionManager
import java.io.Closeable
import java.util.regex.Pattern

/**
 * Coroutine 환경에서 Kafka Consumer 기능을 제공하는 구현체입니다.
 *
 * ```
 * val receiverOptions = ReceiverOptions.create<String, String>(
 *      mapOf(
 *          "bootstrap.servers" to "localhost:9092",
 *          "group.id" to "test-group",
 *          "auto.offset.reset" to "earliest",
 *          "enable.auto.commit" to "false",
 *          "key.deserializer" to StringDeserializer::class.java,
 *          "value.deserializer" to StringDeserializer::class.java,
 *          "topic" to "test-topic",
 *          "max.poll.records" to "1",
 *          "max.poll.interval.ms" to "1000",
 *          "session.timeout.ms" to "15000",
 *          "heartbeat.interval.ms" to "5000",
 *          "auto.commit.interval.ms" to "1000",
 *      )
 * )
 * val consumer = SuspendKafkaConsumerTemplate(receiverOptions)
 * consumer.receive().collect { record ->
 *     println("Received: ${record.value()}")
 *     record.receiver.commit(record.receiver.assignment())
 *     // record.receiver.commit(record.receiver.assignment(), record.offset())
 *     // record.receiver.commit(record.receiver.assignment(), record.offset(), record.partition())
 *     // record.receiver.commit(record.receiver.assignment(), record.offset(), record.partition(), record.topic())
 * }
 * ```
 *
 * @param K 키 타입
 * @param V 값 타입
 * [close] 또는 [destroy]는 외부 코루틴에서 시작한 수신 구독과 트랜잭션 배치 구독도 해제한다.
 * 외부 수집자의 부모 작업은 취소하지 않으며 이미 버퍼에 들어온 레코드는 전달될 수 있다.
 * 종료 후에는 미리 얻은 Flow를 포함해 모든 수신 Flow가 구독 없이 완료된다.
 * 트랜잭션의 커밋과 중단은 호출자가 담당한다.
 *
 * @property receiver [KafkaReceiver] instance.
 *
 * @see [org.springframework.kafka.core.reactive.ReactiveKafkaConsumerTemplate]
 */
class SuspendKafkaConsumerTemplate<K, V> private constructor(
    private val receiver: KafkaReceiver<K, V>,
): CoroutineScope, Closeable, DisposableBean {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val closed = atomic(false)
    private val closeSignal = Sinks.empty<Void>()

    override val coroutineContext = scope.coroutineContext

    companion object: KLoggingChannel() {
        @JvmStatic
        operator fun <K, V> invoke(receiverOptions: ReceiverOptions<K, V>): SuspendKafkaConsumerTemplate<K, V> =
            SuspendKafkaConsumerTemplate(KafkaReceiver.create(receiverOptions))

        @JvmStatic
        operator fun <K, V> invoke(receiver: KafkaReceiver<K, V>): SuspendKafkaConsumerTemplate<K, V> =
            SuspendKafkaConsumerTemplate(receiver)
    }

    /**
     * 레코드를 수동 acknowledgment 방식으로 수신합니다.
     *
     * ```kotlin
     * val consumer = SuspendKafkaConsumerTemplate(receiverOptions)
     * consumer.receive().collect { record ->
     *     println("Received: ${record.value()}")
     *     record.receiverOffset().acknowledge()
     * }
     * ```
     */
    fun receive(): Flow<ReceiverRecord<K, V>> = receiveFlow { receiver.receive() }

    /**
     * 레코드를 자동 acknowledgment 방식으로 수신합니다.
     *
     * ```kotlin
     * val consumer = SuspendKafkaConsumerTemplate(receiverOptions)
     * consumer.receiveAutoAck().collect { record ->
     *     println("Received: ${record.value()}")
     *     // offset은 자동으로 커밋됨
     * }
     * ```
     */
    fun receiveAutoAck(): Flow<ConsumerRecord<K, V>> = receiveFlow { receiver.receiveAutoAck().concatMap { it } }

    /**
     * exactly once 처리에 사용할 수 있는 consumer record batch의 {@link Flux}를 반환합니다
     * delivery semantics. A new transaction is started for each inner Flux and it is the
     * responsibility of the consuming application to commit or abort the transaction
     * using {@link TransactionManager#commit()} or {@link TransactionManager#abort()}
     * after processing the Flux. The next batch of consumer records will be delivered only
     * after the previous flux terminates. Offsets of records dispatched on each inner Flux
     * are committed using the provided <code>transactionManager</code> within the transaction
     * started for that Flux.
     * <p> Example usage:
     * <pre>
     * {@code
     * KafkaSender<Integer, Person> sender = sender(senderOptions());
     * ReceiverOptions<Integer, Person> receiverOptions = receiverOptions(Collections.singleton(sourceTopic));
     * KafkaReceiver<Integer, Person> receiver = KafkaReceiver.create(receiverOptions);
     * receiver.receiveExactlyOnce(sender.transactionManager())
     * 	 .concatMap(f -> sendAndCommit(f))
     *	 .onErrorResume(e -> sender.transactionManager().abort().then(Mono.error(e)))
     *	 .doOnCancel(() -> close());
     *
     * Flux<SenderResult<Integer>> sendAndCommit(Flux<ConsumerRecord<Integer, Person>> flux) {
     * 	return sender.send(flux.map(r -> SenderRecord.<Integer, Person, Integer>create(transform(r.value()), r.key())))
     *			.concatWith(sender.transactionManager().commit());
     * }
     * }
     * </pre>
     * @param transactionManager Transaction manager used to begin new transaction for each
     *        inner Flux and commit offsets within that transaction
     * @return Flux of consumer record batches processed within a transaction
     */
    fun receiveExactlyOnce(transactionManager: TransactionManager): Flow<Flow<ConsumerRecord<K, V>>> =
        receiveFlow {
            receiver.receiveExactlyOnce(transactionManager).map { batch -> receiveFlow { batch } }
        }

    private fun <T: Any> receiveFlow(source: () -> Flux<T>): Flow<T> =
        Flux.defer<T> { if (closed.value) Flux.empty() else source() }
            .takeUntilOther(closeSignal.asMono())
            .asFlow()

    private suspend inline fun <T> doOnConsumer(
        crossinline function: (Consumer<K, V>) -> T,
    ): T = receiver.doOnConsumer { function(it) }.awaitSingle()

    /**
     * 지정한 topic 목록으로 consumer를 구독시킵니다.
     *
     * @param topics 구독할 topic 목록
     */
    suspend fun subscribe(vararg topics: String) {
        topics.requireNotEmpty("topics")
        topics.forEach { it.requireNotBlank("topics") }
        doOnConsumer { it.subscribe(topics.asList()) }
    }

    /**
     * 정규식 패턴과 일치하는 topic을 구독시킵니다.
     *
     * @param pattern 구독할 topic 패턴
     */
    suspend fun subscribe(pattern: Pattern) {
        doOnConsumer { it.subscribe(pattern) }
    }

    /**
     * 지정한 파티션들을 직접 할당합니다.
     *
     * @param partitions 직접 할당할 파티션 목록
     */
    suspend fun assign(vararg partitions: TopicPartition) {
        doOnConsumer { it.assign(partitions.asList()) }
    }

    /**
     * 현재 구독/할당을 모두 해제합니다.
     */
    suspend fun unsubscribe() {
        doOnConsumer { it.unsubscribe() }
    }

    /**
     * 현재 consumer에 할당된 파티션 목록을 반환합니다.
     */
    suspend fun assignment(): Set<TopicPartition> = doOnConsumer { it.assignment() }

    /**
     * 현재 consumer의 구독 topic 목록을 반환합니다.
     */
    suspend fun subscription(): Set<String> = doOnConsumer { it.subscription() }

    /**
     * 지정한 파티션의 offset으로 이동합니다.
     *
     * ```kotlin
     * val partition = TopicPartition("my-topic", 0)
     * consumer.seek(partition, 100L)
     * // 이후 poll은 offset 100부터 시작됩니다
     * ```
     *
     * @param partition 이동할 파티션
     * @param offset 이동할 offset
     */
    suspend fun seek(
        partition: TopicPartition,
        offset: Long,
    ) {
        doOnConsumer { consumer ->
            consumer.seek(partition, offset)
        }
    }

    /**
     * 지정한 timestamp 시점에 가장 가까운 offset으로 이동합니다.
     *
     * @param partition 이동할 대상 파티션
     * @param timestamp 찾을 timestamp(epoch millis)
     * @return seek에 사용한 offset. 해당 timestamp가 없으면 `null`
     */
    suspend fun seekToTimestamp(
        partition: TopicPartition,
        timestamp: Long,
    ): Long? {
        val offset = offsetsForTimes(mapOf(partition to timestamp))[partition]?.offset()
        if (offset != null) {
            seek(partition, offset)
        }
        return offset
    }

    /**
     * 지정한 파티션들의 offset을 처음으로 이동합니다.
     *
     * ```kotlin
     * val partition = TopicPartition("my-topic", 0)
     * consumer.seekToBeginning(partition)
     * // 이후 poll은 파티션의 처음 offset부터 시작됩니다
     * ```
     *
     * @param partitions 처음으로 이동할 파티션 목록
     */
    suspend fun seekToBeginning(vararg partitions: TopicPartition) {
        doOnConsumer { consumer ->
            consumer.seekToBeginning(partitions.asList())
        }
    }

    /**
     * 지정한 파티션들의 offset을 끝으로 이동합니다.
     *
     * ```kotlin
     * val partition = TopicPartition("my-topic", 0)
     * consumer.seekToEnd(partition)
     * // 이후 poll은 파티션의 끝 offset부터 시작됩니다
     * ```
     *
     * @param partitions 끝으로 이동할 파티션 목록
     */
    suspend fun seekToEnd(vararg partitions: TopicPartition) {
        doOnConsumer { consumer ->
            consumer.seekToEnd(partitions.asList())
        }
    }

    /**
     * 지정한 파티션의 현재 fetch position을 반환합니다.
     *
     * ```kotlin
     * val partition = TopicPartition("my-topic", 0)
     * val pos = consumer.partition(partition)
     * // pos는 다음 fetch 할 offset
     * ```
     *
     * @param partition 조회할 파티션
     * @return 현재 position (다음 fetch할 offset)
     */
    suspend fun partition(partition: TopicPartition): Long = doOnConsumer { it.position(partition) }

    /**
     * 지정한 파티션의 현재 position을 반환합니다.
     */
    suspend fun position(partition: TopicPartition): Long = doOnConsumer { it.position(partition) }

    /**
     * 지정한 파티션들의 커밋된 offset 정보를 반환합니다.
     *
     * Kafka Consumer API에서 committed()는 Map 값이 nullable 입니다.
     * 아직 한 번도 커밋된 적 없는 파티션은 null을 반환하며,
     * 이를 non-null 타입으로 선언하면 런타임 NPE가 발생할 수 있습니다.
     *
     * ```kotlin
     * val partition = TopicPartition("my-topic", 0)
     * val committed = consumer.committed(setOf(partition))
     * // committed[partition]?.offset() 이 마지막으로 커밋된 offset
     * // committed[partition] 이 null 이면 해당 파티션은 커밋 이력 없음
     * ```
     *
     * @param partitions 조회할 파티션 집합
     * @return 파티션별 커밋 정보 맵 (커밋 이력 없는 파티션은 null)
     */
    suspend fun committed(partitions: Set<TopicPartition>): Map<TopicPartition, OffsetAndMetadata?> =
        doOnConsumer {
            // Kafka Consumer.committed()의 Java 반환 타입은 Map<TopicPartition, OffsetAndMetadata>이지만,
            // 실제로는 커밋 이력 없는 파티션에 대해 null 값을 포함한다 (플랫폼 타입).
            // non-null로 선언하면 런타임에 NPE가 발생하므로 nullable로 선언한다.
            @Suppress("UNCHECKED_CAST")
            it.committed(partitions) as Map<TopicPartition, OffsetAndMetadata?>
        }

    /**
     * 지정한 offset들을 동기 커밋합니다.
     *
     * @param offsets 커밋할 topic-partition별 offset metadata
     */
    suspend fun commit(offsets: Map<TopicPartition, OffsetAndMetadata>) {
        doOnConsumer { it.commitSync(offsets) }
    }

    /**
     * 지정한 파티션들의 현재 position을 offset으로 계산해 동기 커밋합니다.
     *
     * 파티션을 생략하면 현재 assignment 전체를 커밋합니다.
     *
     * @param partitions 현재 position을 커밋할 파티션 목록
     * @return 실제로 커밋한 offset metadata 맵
     */
    suspend fun commitCurrentOffsets(vararg partitions: TopicPartition): Map<TopicPartition, OffsetAndMetadata> =
        doOnConsumer { consumer ->
            val targets = if (partitions.isNotEmpty()) partitions.toSet() else consumer.assignment()
            if (targets.isEmpty()) {
                return@doOnConsumer emptyMap()
            }
            val currentAssignment = consumer.assignment()
            require(targets.all { it in currentAssignment }) {
                "Cannot commit offsets for unassigned partitions. targets=$targets, assignment=$currentAssignment"
            }
            val offsets = targets.associateWith { topicPartition ->
                OffsetAndMetadata(consumer.position(topicPartition))
            }
            consumer.commitSync(offsets)
            offsets
        }

    /**
     * 지정한 토픽의 파티션 정보를 반환합니다.
     *
     * ```kotlin
     * val partitions = consumer.partitionsFromConsumerFor("my-topic")
     * // partitions.size가 파티션 수
     * ```
     *
     * @param topic 조회할 토픽 이름
     * @return 파티션 정보 목록
     */
    suspend fun partitionsFromConsumerFor(topic: String): List<PartitionInfo> = doOnConsumer { it.partitionsFor(topic) }

    /**
     * 현재 일시 정지된 파티션 집합을 반환합니다.
     *
     * ```kotlin
     * val paused = consumer.paused()
     * // paused에 일시 정지된 파티션이 포함됨
     * ```
     *
     * @return 일시 정지된 파티션 집합
     */
    suspend fun paused(): Set<TopicPartition> = doOnConsumer { it.paused() }

    /**
     * 지정한 파티션들을 일시 정지합니다.
     *
     * ```kotlin
     * val partition = TopicPartition("my-topic", 0)
     * consumer.pause(partition)
     * // 이후 poll에서 해당 파티션은 레코드를 반환하지 않습니다
     * ```
     *
     * @param partitions 일시 정지할 파티션 목록
     */
    suspend fun pause(vararg partitions: TopicPartition) {
        doOnConsumer { it.pause(partitions.asList()) }
    }

    /**
     * 일시 정지된 파티션들을 재개합니다.
     *
     * ```kotlin
     * val partition = TopicPartition("my-topic", 0)
     * consumer.resume(partition)
     * // 이후 poll에서 해당 파티션이 다시 레코드를 반환합니다
     * ```
     *
     * @param partitions 재개할 파티션 목록
     */
    suspend fun resume(vararg partitions: TopicPartition) {
        doOnConsumer { it.resume(partitions.asList()) }
    }

    /**
     * Consumer 의 메트릭 정보를 반환합니다.
     *
     * ```kotlin
     * val metrics = consumer.metricsFromConsumer()
     * val fetchRate = metrics.entries.find { it.key.name() == "fetch-rate" }?.value?.metricValue()
     * ```
     *
     * @return 메트릭 이름과 값의 맵
     */
    suspend fun metricsFromConsumer(): Map<MetricName, Metric> = doOnConsumer { it.metrics() }

    /**
     * Consumer가 접근 가능한 모든 토픽 목록을 반환합니다.
     *
     * ```kotlin
     * val topics = consumer.listTopics()
     * // topics.keys에 토픽 이름 목록이 포함됨
     * ```
     *
     * @return 토픽 이름과 파티션 정보 목록의 맵
     */
    suspend fun listTopics(): Map<String, List<PartitionInfo>> = doOnConsumer { it.listTopics() }

    /**
     * 지정한 timestamp에 해당하는 파티션별 offset 정보를 반환합니다.
     *
     * Kafka Consumer.offsetsForTimes()의 반환 타입은 Map 값이 nullable 입니다.
     * 해당 timestamp 이후의 메시지가 없는 파티션은 null이 반환되며,
     * non-null 타입으로 선언하면 런타임 NPE 위험이 있습니다.
     *
     * ```kotlin
     * val partition = TopicPartition("my-topic", 0)
     * val ts = System.currentTimeMillis() - 60_000
     * val offsets = consumer.offsetsForTimes(mapOf(partition to ts))
     * // offsets[partition]?.offset() 이 ts 시점의 offset
     * // offsets[partition] 이 null 이면 해당 timestamp 이후 메시지 없음
     * ```
     *
     * @param timestampsToSearch 파티션별 timestamp 맵
     * @return 파티션별 offset 정보 맵 (해당 시각 이후 메시지 없으면 null)
     */
    suspend fun offsetsForTimes(
        timestampsToSearch: Map<TopicPartition, Long>,
    ): Map<TopicPartition, OffsetAndTimestamp?> =
        doOnConsumer {
            // Kafka Consumer.offsetsForTimes()의 Java 반환 타입은 Map<TopicPartition, OffsetAndTimestamp>이지만,
            // 해당 timestamp 이후 메시지가 없는 파티션은 null 값을 반환한다 (플랫폼 타입).
            // 이를 non-null 타입으로 받으면 런타임에 NPE가 발생하므로 nullable로 선언한다.
            @Suppress("UNCHECKED_CAST")
            it.offsetsForTimes(timestampsToSearch) as Map<TopicPartition, OffsetAndTimestamp?>
        }

    /**
     * 지정한 파티션들의 처음 offset을 반환합니다.
     *
     * ```kotlin
     * val partition = TopicPartition("my-topic", 0)
     * val offsets = consumer.beginningOffsets(partition)
     * // offsets[partition] 이 처음 offset
     * ```
     *
     * @param partitions 조회할 파티션 목록
     * @return 파티션별 처음 offset 맵
     */
    suspend fun beginningOffsets(vararg partitions: TopicPartition): Map<TopicPartition, Long> =
        doOnConsumer {
            it.beginningOffsets(partitions.asList())
        }

    /**
     * 지정한 파티션들의 끝 offset을 반환합니다.
     *
     * ```kotlin
     * val partition = TopicPartition("my-topic", 0)
     * val offsets = consumer.endOffsets(partition)
     * // offsets[partition] 이 끝 offset (다음에 쓸 위치)
     * ```
     *
     * @param partitions 조회할 파티션 목록
     * @return 파티션별 끝 offset 맵
     */
    suspend fun endOffsets(vararg partitions: TopicPartition): Map<TopicPartition, Long> =
        doOnConsumer {
            it.endOffsets(partitions.asList())
        }

    /**
     * 소비 위치를 이동하거나 커밋하지 않고 그룹의 커밋 기준 지연을 조회합니다.
     * 활성 수신 세션에서 커밋과 끝 오프셋을 순서대로 조회하므로 단일 시점의 값은 아닙니다.
     * 커밋이 끝보다 크면 원본을 유지하고 지연만 0으로 제한합니다.
     *
     * ```kotlin
     * val result = consumer.consumerLag(setOf(TopicPartition("orders", 0)))
     * println(result.totalLag)
     * println(result.uncommittedPartitions)
     * ```
     *
     * @param partitions 조회 대상. 비어 있으면 Kafka를 호출하지 않습니다.
     * @return 미커밋 파티션의 지연을 null로 표시하고 합계에서 제외한 결과
     * @throws IllegalStateException 끝 오프셋이 누락된 경우
     * @throws ArithmeticException 차이 또는 합계가 Long 범위를 벗어난 경우
     */
    suspend fun consumerLag(partitions: Set<TopicPartition>): ConsumerLag {
        val requested = partitions.toSet()
        if (requested.isEmpty()) return ConsumerLag(emptyMap())

        val commits = committed(requested)
        val ends = endOffsets(*requested.toTypedArray())
        return ConsumerLag(requested.associateWith { partition ->
            val end = checkNotNull(ends[partition]) { "Missing end offset for $partition" }
            PartitionLag(end, commits[partition]?.offset())
        })
    }

    override fun close() {
        doClose()
    }

    override fun destroy() {
        doClose()
    }

    private fun doClose() {
        if (closed.compareAndSet(expect = false, update = true)) {
            closeSignal.tryEmitEmpty()
            scope.cancel("SuspendKafkaConsumerTemplate closed")
            val closeable = receiver as? AutoCloseable
            if (closeable == null) {
                // reactor-kafka 의 KafkaReceiver 가 AutoCloseable 을 구현하지 않은 경우 — 자원 누수 가능성을 명시적으로 노출한다.
                log.warn { "KafkaReceiver does not implement AutoCloseable; underlying Kafka consumer connection may leak. receiverClass=${receiver.javaClass.name}" }
            } else {
                runCatching { closeable.close() }
                    .onFailure { e -> log.error(e) { "Failed to close KafkaReceiver. receiverClass=${receiver.javaClass.name}" } }
            }
        }
    }
}

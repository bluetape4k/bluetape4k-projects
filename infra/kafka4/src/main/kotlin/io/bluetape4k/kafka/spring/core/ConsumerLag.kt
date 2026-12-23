package io.bluetape4k.kafka.spring.core

import org.apache.kafka.common.TopicPartition
import java.util.Collections

/**
 * 한 파티션의 끝 오프셋과 그룹이 커밋한 다음 오프셋을 비교합니다.
 *
 * 예를 들어 `PartitionLag(120, 100).lag`는 20이고 `PartitionLag(120, null).lag`는 null입니다.
 *
 * @property endOffset 조회한 끝 오프셋
 * @property committedOffset 커밋한 오프셋. 커밋 이력이 없으면 null입니다.
 */
data class PartitionLag(
    val endOffset: Long,
    val committedOffset: Long?,
) {
    /** 커밋이 끝을 앞서면 0으로 제한한 차이입니다. 미커밋이면 null입니다. */
    val lag: Long? = committedOffset?.let { Math.subtractExact(endOffset, it).coerceAtLeast(0L) }
}

/**
 * [SuspendKafkaConsumerTemplate.consumerLag]가 반환하는 두 차례 조회 결과입니다.
 *
 * `result.totalLag == 0L`이어도 `result.uncommittedPartitions`에 아직 처리량을 알 수 없는
 * 파티션이 있을 수 있습니다.
 */
class ConsumerLag internal constructor(
    offsets: Map<TopicPartition, PartitionLag>,
) {
    /** 요청한 집합의 순회 순서를 유지하는 파티션별 결과입니다. */
    val partitions: Map<TopicPartition, PartitionLag> = Collections.unmodifiableMap(offsets.toMap())

    /** 커밋 이력이 없어 합계에서 제외한 파티션입니다. */
    val uncommittedPartitions: Set<TopicPartition>

    /** 커밋 이력이 있는 파티션의 지연 합계입니다. 대상이 없으면 0입니다. */
    val totalLag: Long

    init {
        val missing = linkedSetOf<TopicPartition>()
        var total = 0L
        partitions.forEach { (partition, observation) ->
            val lag = observation.lag
            if (lag == null) missing.add(partition)
            else total = Math.addExact(total, lag)
        }
        uncommittedPartitions = Collections.unmodifiableSet(missing)
        totalLag = total
    }
}

# Kafka 소비 지연을 커밋 기준으로 조회하기

[이슈 #1973](https://github.com/bluetape4k/bluetape4k-projects/issues/1973)에서 모니터링에 필요한 값은 현재 소비 위치가 아니라 그룹이 커밋한 다음 오프셋이다. 두 모듈의 `SuspendKafkaConsumerTemplate`에 다음 멤버를 추가한다.

```kotlin
suspend fun consumerLag(partitions: Set<TopicPartition>): ConsumerLag
```

입력 집합을 복사하고 기존 `committed`와 `endOffsets`를 순서대로 한 번씩 호출한다. 파티션별 조회보다 호출 수가 적고 기존 취소 전파 경로를 재사용한다. 두 결과는 원자적 스냅샷이 아니다. 템플릿의 활성 수신 세션과 그룹 조회 권한이 필요하다. 소비 위치와 커밋 상태를 변경하지 않는다.

- `ConsumerLag.partitions`는 파티션별 `PartitionLag(endOffset, committedOffset, lag)`를 담는다. 끝이 120이고 커밋이 100이면 지연은 20이다.
- 커밋이 없으면 커밋과 지연은 null이다. 0으로 대체하면 따라잡은 상태와 구분할 수 없다. 커밋이 끝보다 크면 두 원본 값을 유지하고 지연은 0으로 제한한다.
- `totalLag`는 알려진 지연만 더한 Long 값이다. `uncommittedPartitions`로 제외 대상을 확인한다. 빈 입력이면 조회 없이 빈 결과와 합계 0을 반환한다.
- 끝 오프셋 누락과 산술 범위 초과는 실패로 처리한다. 조회 오류와 취소를 그대로 전파하고 재시도하거나 부분 합계를 반환하지 않는다.

기존 호출자는 변경할 필요가 없다. 새 의존성이나 자동 계측은 추가하지 않는다. 대시보드는 마지막으로 성공한 조회 결과와 미커밋 수를 함께 표시한다. 도입을 되돌릴 때는 호출부와 계측을 먼저 제거한다.

## 완료 기준

Kafka 3과 4에서 동일한 계약 테스트로 위 동작을 검증하고 모듈별 빌드와 정적 검사를 실행한다. 한영 README에서 Micrometer 예제를 제공하고 독립 리뷰 및 PR 검사를 통과해야 한다.

## 공개 타입과 실패 계약

두 아티팩트 모두 io.bluetape4k.kafka.spring.core에 다음 타입을 제공한다.

```kotlin
data class PartitionLag(val endOffset: Long, val committedOffset: Long?) {
    val lag: Long? = committedOffset?.let { Math.subtractExact(endOffset, it).coerceAtLeast(0L) }
}
```

ConsumerLag는 내부 생성자로 만드는 일반 클래스다. 스냅샷 자체는 참조로 비교하고 PartitionLag는 원본 두 값으로 비교한다. partitions는 Map<TopicPartition, PartitionLag>, uncommittedPartitions는 Set<TopicPartition>, totalLag는 Long이다. 두 컬렉션은 입력 순회 순서를 보존하며 Java에서도 수정할 수 없게 감싼다. Java에서 nullable Long은 boxed Long이다. 차이는 Math.subtractExact, 합계는 Math.addExact로 계산하고 범위를 벗어나면 ArithmeticException을 전파한다. 끝 값이 없으면 IllegalStateException으로 실패한다.

서비스별로 kafka.consumer.lag와 kafka.consumer.uncommitted를 한 번 등록하고 조회가 성공했을 때만 두 지표의 원본을 교체한다. 실패 시 마지막 값이 오래될 수 있으므로 갱신 시각도 확인한다. 단일 관측값을 경보의 절대 기준으로 사용하지 않는다.

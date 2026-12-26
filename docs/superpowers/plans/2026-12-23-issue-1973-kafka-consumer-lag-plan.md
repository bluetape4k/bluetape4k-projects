# Kafka 소비 지연 구현 계획

[설계](../specs/2026-12-23-issue-1973-kafka-consumer-lag-design.md)에 따라 기존 Reactor Kafka 조회를 조합한다. 두 모듈의 작업 경로는 각각 infra/kafka와 infra/kafka4이며 패키지는 io.bluetape4k.kafka.spring.core다.

1. 두 모듈의 ConsumerLagTest.kt에 혼합 상태, 빈 입력, 초과 커밋, 합계 초과, 끝 누락, 조회 오류와 취소를 작성한다. 아래 첫 명령에서 미구현 API로 인한 실패를 확인한다.
2. ConsumerLag.kt에 결과 모델을 두고 SuspendKafkaConsumerTemplate.kt에 조회를 구현한다. 호출 수와 부수 효과를 검증해 입력 크기에 비례하는 계산과 두 번의 일괄 조회를 확인한다.
3. 두 모듈의 README.md와 README.ko.md에 비원자성, 합계의 한계, Micrometer 게이지 등록과 갱신 예제를 추가한다.
4. 아래 명령을 순서대로 실행한다. 실패 시 해당 모듈부터 원인을 교정하고 다시 검증한다. 두 구현과 테스트의 파일 차이를 대조하고 독립 리뷰 후 develop 대상 PR의 실제 커밋에서 CI와 리뷰를 확인한다. 머지는 별도 승인을 받는다.

```sh
./gradlew :bluetape4k-kafka:test --tests '*ConsumerLagTest'
./gradlew :bluetape4k-kafka4:test --tests '*ConsumerLagTest'
./gradlew :bluetape4k-kafka:build :bluetape4k-kafka:detekt
./gradlew :bluetape4k-kafka4:build :bluetape4k-kafka4:detekt
git diff --check
```

## 위험과 확인 방법

- 조회 도중 호출자가 집합을 변경해도 같은 파티션을 사용한다. 첫 조회에서 취소되면 두 번째 조회를 시작하지 않고, 두 번째에서 수신이 중단되면 오류를 전달한다. 종료된 수신기의 동작은 기존 템플릿에 위임한다.
- 콜백을 합치면 경계를 한 번 줄일 수 있지만 두 조회 사이의 취소를 확인하도록 기존 함수를 유지한다. 파티션마다 네트워크를 호출하지 않고 합산은 별도 목록 없이 진행한다.
- 게이지에 토픽이나 파티션을 태그로 넣지 않는다. 한국어 KDoc과 두 언어 예제에서 미커밋을 확인하는 방법과 조회 실패 시 이전 값의 한계를 검토한다.
- Kafka 3과 4는 별도 배포되므로 공통 모듈을 만들지 않는다. 동일한 파일과 회귀 테스트로 차이를 검출한다. 새 API 호출을 제거하면 이전 버전으로 복귀할 수 있다.
- 설계의 PartitionLag(Long, Long?)와 ConsumerLag의 Map, Set, Long 타입을 동일 패키지에서 제공한다. 차이와 합계가 각각 넘칠 때 ArithmeticException을 검증한다. Java 컬렉션 수정 거부와 입력 순서도 확인한다.
- 두 모듈을 빌드한 후 javap -public으로 ConsumerLag와 PartitionLag, 템플릿의 consumerLag 시그니처를 대조하고 Micrometer 예제를 컴파일한다.
- 혼합 상태에서 각 TopicPartition 키로 조회한 결과를 개별 검증하고 게이지 예제에 마지막 성공 시각을 포함한다.

# bluetape4k-kafka-logback

[English](README.md)

로그 이벤트를 Apache Kafka 토픽으로 전송하는 Logback Appender입니다. 기본 전송은 Kafka의 비동기 `send()`를 사용하고, 키 선택, 전송 전략, 예외 fallback 처리는 교체할 수 있게 분리했습니다.

일반 로그는 매번 `flush()`를 호출하지 않고 비동기로 전송합니다. Kafka 클라이언트 로그는 재귀 호출을 피하도록 큐에 넣고, 다음 로그를 처리하기 전에 먼저 전송하고 `flush()`합니다. 종료 시에는 남은 큐를 처리하고 앞 단계가 실패해도 producer의 `flush()`와 `close()`를 각각 시도합니다. 실패 원인은 Logback 상태 메시지에서 확인할 수 있습니다. 전송할 로그가 없으면 producer를 만들지 않습니다.

## 아키텍처

![Kafka Logback 클래스 구조](../../docs/images/readme-diagrams/infra-kafka-logback-diagram-01.png)

### Append Sequence

![Kafka Logback Append Flow](../../docs/images/readme-diagrams/infra-kafka-logback-sequence-01.png)

## 기능

- **KafkaAppender** — Logback `AppenderBase` 구현체. 로그 이벤트를 Kafka로 전송
- **키 제공자** — 호스트명, 로거명, 스레드명, 컨텍스트명, null 등 플러그어블 전략
- **KafkaExporter** — 전송 로직 분리 및 예외 처리 커스터마이징 가능
- **기본 비동기** — `KafkaProducer.send()` fire-and-forget 방식

## 사용법

### logback.xml

```xml
<appender name="KAFKA" class="io.bluetape4k.kafka.logback.KafkaAppender">
    <topic>application-logs</topic>
    <bootstrapServers>localhost:9092</bootstrapServers>
    <keyProvider class="io.bluetape4k.kafka.logback.keyprovider.HostnameKafkaKeyProvider"/>
    <encoder class="ch.qos.logback.classic.encoder.PatternLayoutEncoder">
        <pattern>%d{ISO8601} %-5level [%thread] %logger{36} - %msg%n</pattern>
    </encoder>
</appender>

<root level="INFO">
    <appender-ref ref="KAFKA"/>
</root>
```

### 커스텀 키 제공자

```kotlin
class ServiceNameKeyProvider : AbstractKafkaKeyProvider<ILoggingEvent>() {
    override fun getKey(event: ILoggingEvent): ByteArray? =
        System.getenv("SERVICE_NAME")?.toByteArray()
}
```

## 의존성

- `logback-classic` — Appender 베이스 클래스 및 `ILoggingEvent`
- `kafka-clients` — `KafkaProducer` 메시지 전송
- `bluetape4k-core` — Kotlin 유틸리티

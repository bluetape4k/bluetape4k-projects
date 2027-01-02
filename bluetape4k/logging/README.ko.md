# Module bluetape4k-logging

[English](./README.md) | 한국어

Kotlin에서 SLF4J 로깅을 더 쉽고 효율적으로 사용하기 위한 라이브러리입니다.

## 아키텍처

### 클래스 계층 다이어그램

`KLoggingChannel`은 `KLogging`을 상속하고 `AutoCloseable`을 구현합니다. 공개 `LogEvent`의 세 필드는 그대로 두고 내부 큐에서만 이벤트와 MDC를 함께 보관합니다.

<details>
<summary>이전 SharedFlow 구현 참고</summary>

![KLogging, KotlinLogging, MDC 도우미, 비동기 채널 로깅의 클래스 구조](../../docs/images/readme-diagrams/bluetape4k-logging-diagram-01.png)

</details>

---

### 로깅 처리 흐름

![레벨 가드, 지연 메시지 supplier, MDC 컨텍스트, SLF4J 출력으로 이어지는 로깅 처리 흐름](../../docs/images/readme-diagrams/bluetape4k-logging-diagram-02.png)

---

### KLoggingChannel 비동기 로깅 시퀀스

발행자가 로그 레벨을 확인한 뒤 메시지를 만들고 현재 MDC와 함께 전송합니다. 수집자는 이벤트마다 해당 MDC를 적용하고 SLF4J 호출이 끝나면 원래 MDC를 복원합니다.

<details>
<summary>이전 SharedFlow 구현 참고</summary>

![SharedFlow 버퍼와 백그라운드 collector로 로그 이벤트를 출력하는 KLoggingChannel 시퀀스](../../docs/images/readme-diagrams/bluetape4k-logging-sequence-01.png)

</details>

## 주요 기능

- **Lambda 기반 Lazy Logging**: 로그 레벨이 활성화되지 않으면 메시지를 생성하지 않아 성능 향상
- **클래스 기반 로깅**: `KLogging`을 사용한 간편한 클래스 로거 정의
- **함수 레벨 로깅**: Package 함수에서도 쉽게 사용 가능
- **MDC 지원**: Slf4j MDC를 Kotlin 스타일로 간편하게 사용하며, 재사용 worker를 위한 불변 MDC 복사본 제공
- **Coroutines 지원**: Coroutines 환경에서 MDC 컨텍스트 전파
- **KLoggingChannel**: Coroutines Channel 기반 비동기 로깅 (고성능)
- **에러 강조**: warn/error 로그에 자동으로 🔥 이모지 추가

## 의존성 추가

### Gradle (Kotlin DSL)

```kotlin
dependencies {
    implementation("io.github.bluetape4k:bluetape4k-logging:${version}")

    // SLF4J 구현체 (Logback 사용 예시)
    implementation("ch.qos.logback:logback-classic:1.4.14")

    // KLoggingChannel 사용 시 필요 (Coroutines)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    // MDC 사용 시
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-slf4j:1.10.2")
}
```

## 사용법

### 1. 클래스에서 로깅하기

Companion object를 `KLogging()`으로 상속받으면 static 로거를 사용할 수 있습니다.

```kotlin
import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.debug
import io.bluetape4k.logging.error

class UserService {
    companion object: KLogging()

    fun createUser(username: String, email: String) {
        log.debug { "Creating user: username=$username, email=$email" }

        try {
            // User creation logic
            log.info { "User created successfully: $username" }
        } catch (e: Exception) {
            log.error(e) { "Failed to create user: $username" }
            throw e
        }
    }
}
```

**특징:**

- `log` 프로퍼티가 자동으로 제공됨
- Lambda 표현식으로 메시지 작성 (로그 레벨이 비활성화되면 실행되지 않음)
- Exception과 함께 로깅 가능

### 2. Package 함수에서 로깅하기

Top-level 함수나 package 함수에서는 다음과 같이 로거를 선언합니다.

```kotlin
import io.bluetape4k.logging.KotlinLogging
import io.bluetape4k.logging.debug
import io.bluetape4k.logging.trace

private val log = KotlinLogging.logger {}
private val namedLogger = KotlinLogging.logger("MyCustomLogger")

fun processData(data: String) {
    log.trace { "Processing data: ${data.take(50)}..." }

    val result = data.uppercase()

    log.debug { "Data processed: length=${result.length}" }
    return result
}
```

**이름 있는 로거:**

- `KotlinLogging.logger {}`: 호출된 위치 기반 자동 이름 지정
- `KotlinLogging.logger("name")`: 명시적 이름 지정

### 3. Lambda 기반 Lazy Logging

메시지 평가나 문자열 변환 중 발생한 `CancellationException`, `VirtualMachineError`, `ThreadDeath`, `LinkageError`는 `logMessageSafe`가 그대로 전파합니다. `InterruptedException`은 인터럽트 상태를 복원한 뒤 전파합니다. 변경된 인라인 코드를 적용하려면 호출 코드를 다시 컴파일하세요.

일반 예외가 발생하면 대체 문구와 예외 설명을 반환합니다. 예외 설명을 만드는 중에도 같은 전파 규칙을 적용하고, 일반 예외로 설명을 만들 수 없으면 대체 문구만 반환합니다. 메시지 결과가 null이면 문자열 `"null"`을 반환합니다.

로그 메시지가 복잡하거나 계산 비용이 높을 때 유용합니다.

```kotlin
// ❌ 나쁜 예: 로그 레벨이 비활성화되어도 문자열 연산 수행
log.debug("User details: " + user.toString() + ", Orders: " + orders.size)

// ✅ 좋은 예: 로그 레벨이 활성화될 때만 실행
log.debug { "User details: $user, Orders: ${orders.size}" }
```

**성능 비교:**

```kotlin
// DEBUG 레벨이 비활성화된 경우
log.debug("Heavy computation: " + expensiveCalculation())  // 항상 실행됨
log.debug { "Heavy computation: ${expensiveCalculation()}" }  // 실행되지 않음!
```

#### Marker와 원인 예외

`log.info(null) { ... }`과 `log.debug(marker, null) { ... }`은 SLF4J의 Java 멤버 함수를 호출할 수 있습니다. 이 경우 람다가 메시지로 평가되지 않습니다. 원인이 없으면 인자를 생략하고, 명시해야 한다면 `cause = null` 또는 `Throwable?` 타입의 변수를 사용하세요.

TRACE부터 ERROR까지 Marker가 있으면 해당 Marker의 활성화 조건을 확인합니다. Marker가 null이면 일반 레벨 설정을 따릅니다. 기존 호출부에 인라인된 코드에 변경을 반영하려면 다시 컴파일하세요.

```kotlin
import io.bluetape4k.logging.debug
import io.bluetape4k.logging.info
import org.slf4j.Logger
import org.slf4j.Marker

fun audit(log: Logger, marker: Marker, cause: Throwable?) {
    log.info { "ready" }
    log.info(cause = null) { "started" }
    log.debug(marker) { "accepted" }
    log.debug(marker = marker, cause = null) { "pending" }
    log.debug(marker, cause) { "finished" }
}
```

### 4. MDC (Mapped Diagnostic Context) 사용하기

분산 추적, 요청 ID, 사용자 ID 등을 로그에 포함시킬 수 있습니다.

```kotlin
import io.bluetape4k.logging.withLoggingContext

fun handleRequest(requestId: String, userId: String) {
    withLoggingContext("requestId" to requestId, "userId" to userId) {
        log.info { "Processing request" }
        // 로그: ... [requestId=abc-123][userId=user-456] Processing request

        processBusinessLogic()

        log.info { "Request completed" }
    }
}
```

**중첩된 MDC 컨텍스트:**

```kotlin
withLoggingContext("traceId" to "trace-100", "spanId" to "span-200") {
    log.debug { "Outer context" }
    // MDC: traceId=trace-100, spanId=span-200

    withLoggingContext("spanId" to "span-300", "operation" to "database") {
        log.debug { "Inner context" }
        // MDC: traceId=trace-100, spanId=span-300, operation=database
    }

    log.debug { "Back to outer context" }
    // MDC: traceId=trace-100, spanId=span-200
}
// MDC 자동으로 제거됨
```

**단일 Pair 사용:**

```kotlin
withLoggingContext("userId" to userId) {
    log.info { "User action logged" }
}
```

#### 재사용 worker에서 MDC 복사본 사용하기

작업을 제출할 때 `captureMdcContext`를 호출하고 worker 경계에서
`withMdcContext`를 사용합니다. MDC 복사본은 캡처 시점에 고정되며, 빈 MDC 복사본은 task 실행 중 worker MDC를 비웁니다. 정상 종료와 예외 종료 모두 worker가 실행 전에 가지고 있던 전체 map을 복원합니다. MDC 값은 이 API가 검증하거나 가리지 않으므로 정제된 비밀이 아닌 식별자만 사용하고, raw token, header, payload는 MDC에 넣지 마세요. 복사 비용은 MDC 항목 수에 비례하고 queued task는 실행될 때까지 복사본을 보유하므로, MDC를 작은 low-cardinality 식별자 집합으로 유지하세요.

`captureMdcContext`는 SLF4J가 반환한 복사본을 읽기 전용으로 감쌉니다. 적용할 때는 `MDC.setContextMap`이 입력을 복사합니다. `withLoggingContext`의 Map·vararg 오버로드는 인라인 함수이므로 할당량 개선을 적용하려면 호출 코드를 다시 컴파일하고 런타임에도 같은 버전의 Logging을 사용하세요.

```kotlin
import io.bluetape4k.logging.captureMdcContext
import io.bluetape4k.logging.withMdcContext
import org.slf4j.MDC

MDC.put("requestId", requestId)
val submittedContext = captureMdcContext()
MDC.put("requestId", "a-later-value") // submittedContext에는 반영되지 않음

executor.execute {
    withMdcContext(submittedContext) {
        log.info { "제출 시점의 request context가 활성화됨" }
    }
}
```

`withMdcContext`는 scope 동안 MDC 전체를 대체하고 `finally`에서 worker의 이전 전체 map을 복원하므로 task가 추가한 key가 다음 task로 새지 않습니다. 이는 기존 key별 병합과 빈 map no-op semantics를 유지하는
`withLoggingContext`와 의도적으로 다른 동작입니다.

### 5. Coroutines에서 MDC 사용하기

Coroutines 환경에서 MDC 컨텍스트를 자동으로 전파합니다.

```kotlin
import io.bluetape4k.logging.coroutines.withCoroutineLoggingContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

suspend fun processOrder(orderId: String) = coroutineScope {
    withCoroutineLoggingContext("orderId" to orderId, "operation" to "process") {
        log.info { "Starting order processing" }

        val payment = async {
            log.debug { "Processing payment" }
            // MDC가 async 블록에도 자동 전파됨
            processPayment()
        }

        val shipping = async {
            log.debug { "Preparing shipping" }
            prepareShipping()
        }

        payment.await()
        shipping.await()

        log.info { "Order processing completed" }
    }
}
```

**주요 차이점:**

- `withLoggingContext`: 일반 블로킹 코드용
- `withCoroutineLoggingContext`: Suspend 함수용, Coroutines 간 MDC 전파

중복 키는 null을 무시하고 마지막 유효 값을 사용합니다. 문자열 변환에 실패하면 기존 MDC를 유지합니다. 코루틴은 기존 MDC와 새 값을 합친 스냅샷을 재개 시점과 자식 실행에 사용합니다. `restorePrevious = false`이면 종료 시 현재 스레드에서 적용한 키를 제거합니다. 상위 `MDCContext`는 이후 재개 시 자체 스냅샷을 다시 적용합니다.

### 6. KLoggingChannel - 비동기 로깅 (Coroutines Channel)

Coroutines 환경에서 로깅을 비동기적으로 처리하기 위한 채널 기반 로거입니다. `Channel`를 버퍼로 사용하여 로깅 성능을 최적화합니다.

#### 기본 사용법

```kotlin
import io.bluetape4k.logging.coroutines.KLoggingChannel

class EventProcessor {
    companion object: KLoggingChannel()  // KLogging 대신 KLoggingChannel 사용

    suspend fun processEvent(event: Event) {
        log.debug { "Processing event: ${event.id}" }

        try {
            val result = processLogic(event)
            log.info { "Event processed successfully: ${event.id}" }
            return result
        } catch (e: Exception) {
            log.error(e) { "Failed to process event: ${event.id}" }
            throw e
        }
    }

    suspend fun processBatch(events: List<Event>) {
        log.info { "Processing ${events.size} events" }

        events.forEach { event ->
            log.trace { "Processing event: $event" }
            processEvent(event)
        }

        log.info { "Batch processing completed" }
    }
}
```

#### KLogging vs KLoggingChannel

```kotlin
// ❌ 일반 KLogging: suspend 함수에서 사용 가능하지만 동기식
class SyncService {
    companion object: KLogging()

    suspend fun process() {
        log.debug { "Processing..." }  // 동기적으로 로그 출력
        delay(100)
    }
}

// ✅ KLoggingChannel: suspend 함수에 최적화, 비동기 로깅
class AsyncService {
    companion object: KLoggingChannel()

    suspend fun process() {
        log.debug { "Processing..." }  // 비동기로 로그 전송
        delay(100)
    }
}
```

#### 주요 특징

**1. 버퍼링**

- `Channel`를 사용하여 64개의 로그 이벤트 버퍼링
- 버퍼가 가득 차면 suspend (BackPressure 제어)

**2. 비동기 처리**

- 로깅 작업이 별도의 Coroutine에서 처리됨
- 메인 로직의 성능에 영향 최소화

**3. 수명주기 관리**

- 기본 채널들은 JVM shutdown hook 하나를 공유
- `close()`는 해당 채널의 백그라운드 collector를 취소
- `closeAndJoin()`은 suspend 종료 경계나 테스트에서 collector 취소 완료까지 대기
- `drainAndClose()`는 새 전송을 막고 버퍼에 있거나 이미 전송을 기다리던 로그까지 처리합니다. 여러 호출자가 같은 수집기의 종료를 기다릴 수 있습니다.
- 종료가 시작되거나 수집자가 취소되면 다섯 레벨 모두 메시지 생성을 생략합니다. 이미 실행 중이던 람다는 끝까지 실행될 수 있습니다.
- `withTimeout`으로 대기를 제한할 수 있습니다. 대기 시간 초과 후에도 수집은 계속됩니다. `close()`, `closeAndJoin()` 또는 외부 스코프 취소는 수집을 중단하고 남은 이벤트를 버릴 수 있습니다.
- 발행 시점의 MDC는 이벤트마다 복사합니다. 토큰이나 개인정보를 넣지 말고 작은 식별자 집합만 유지하세요.
- 직접 주입한 `CoroutineScope`는 호출자가 계속 소유하며, 채널 close가 그 scope를 취소하지 않음

#### 실전 예시

```kotlin
import io.bluetape4k.logging.coroutines.KLoggingChannel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class OrderProcessor {
    companion object: KLoggingChannel()

    suspend fun processOrders(orders: Flow<Order>) = coroutineScope {
        log.info { "Starting order processing" }

        orders
            .onEach { order ->
                log.debug { "Processing order: ${order.id}" }
            }
            .map { order ->
                async {
                    try {
                        processOrder(order)
                        log.info { "Order completed: ${order.id}" }
                    } catch (e: Exception) {
                        log.error(e) { "Order failed: ${order.id}" }
                        throw e
                    }
                }
            }
            .buffer(10)
            .collect { deferred ->
                deferred.await()
            }

        log.info { "All orders processed" }
    }

    private suspend fun processOrder(order: Order) {
        log.trace { "Validating order: ${order.id}" }
        validateOrder(order)

        log.trace { "Saving order: ${order.id}" }
        saveOrder(order)

        log.trace { "Notifying customer: ${order.customerId}" }
        notifyCustomer(order)
    }
}
```

#### 대용량 로깅 시나리오

```kotlin
class DataImporter {
    companion object: KLoggingChannel()

    suspend fun importData(items: Flow<DataItem>) {
        var count = 0

        items.collect { item ->
            log.trace { "Importing item ${item.id}" }
            importItem(item)

            count++
            if (count % 1000 == 0) {
                log.info { "Imported $count items" }
            }
        }

        log.info { "Data import completed: $count items" }
    }
}
```

**성능 이점:**

- 로그 메시지가 채널로 전송되어 비동기 처리
- 대량의 로그를 생성해도 메인 로직이 블록되지 않음
- 버퍼링으로 로깅 I/O 최적화

#### 언제 사용할까?

**✅ KLoggingChannel 사용:**

- Coroutines 기반 서비스
- 대량의 로그를 생성하는 경우
- 로깅 성능이 중요한 경우
- Flow 처리 등 스트림 데이터 처리

**✅ 일반 KLogging 사용:**

- 일반 동기 코드
- 로그 양이 적은 경우
- 즉시 로그 출력이 필요한 경우
- companion object 로거가 장수 객체이고 비동기 전달이 꼭 필요하지 않은 경우

#### 수명주기

```kotlin
class ManagedProcessor: KLoggingChannel() {
    suspend fun process() {
        info { "processing" }
    }
}

suspend fun runProcessor() {
    val processor = ManagedProcessor()
    try {
        processor.process()
    } finally {
        processor.drainAndClose()
    }
}
```

일반 companion object 로거는 coroutine 중심 또는 대량 비동기 로깅이 실제로 필요할 때만
`KLoggingChannel()`을 사용하고, 그 외에는 `KLogging()`을 우선 사용하세요.

### 7. Logback 설정

MDC 값을 로그에 출력하려면 Logback 패턴에 추가해야 합니다.

#### logback.xml 예시

```xml
<?xml version="1.0" encoding="UTF-8"?>
<configuration>
    <appender name="Console" class="ch.qos.logback.core.ConsoleAppender">
        <encoder>
            <!-- MDC 항목을 %X{키} 형태로 추가 -->
            <pattern>%d{HH:mm:ss.SSS} %highlight(%-5level) [requestId=%X{requestId}][userId=%X{userId}][%.24thread]
                %logger{36}:%line: %msg%n%throwable
            </pattern>
            <charset>UTF-8</charset>
        </encoder>
    </appender>

    <!-- 특정 패키지의 로그 레벨 설정 -->
    <logger name="io.bluetape4k" level="DEBUG"/>
    <logger name="com.myapp" level="INFO"/>

    <root level="INFO">
        <appender-ref ref="Console"/>
    </root>
</configuration>
```

**패턴 설명:**

- `%X{requestId}`: MDC의 `requestId` 값 출력
- `%highlight(%-5level)`: 로그 레벨을 색상으로 강조
- `%.24thread`: 스레드 이름 (최대 24자)
- `%logger{36}`: 로거 이름 (최대 36자)

### 8. 에러 로깅 (자동 이모지 추가)

warn과 error 레벨 로그에는 자동으로 🔥 이모지가 추가됩니다.

```kotlin
log.warn { "Connection timeout detected" }
// 출력: 🔥Connection timeout detected

log.error(exception) { "Failed to process request" }
// 출력: 🔥Failed to process request
// + exception stack trace
```

이모지 덕분에 로그에서 에러를 시각적으로 빠르게 찾을 수 있습니다.

## 전체 예시

```kotlin
import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.debug
import io.bluetape4k.logging.error
import io.bluetape4k.logging.info
import io.bluetape4k.logging.withLoggingContext
import io.bluetape4k.logging.coroutines.withCoroutineLoggingContext

class OrderService {
    companion object: KLogging()

    suspend fun createOrder(userId: String, items: List<Item>): Order {
        withCoroutineLoggingContext("userId" to userId, "itemCount" to items.size) {
            log.info { "Creating order" }

            try {
                val order = Order(userId, items)
                validateOrder(order)

                val savedOrder = saveOrder(order)

                log.debug { "Order saved with ID: ${savedOrder.id}" }

                notifyUser(userId, savedOrder)

                log.info { "Order created successfully" }
                return savedOrder

            } catch (e: ValidationException) {
                log.warn(e) { "Order validation failed" }
                throw e
            } catch (e: Exception) {
                log.error(e) { "Unexpected error during order creation" }
                throw OrderCreationException("Failed to create order", e)
            }
        }
    }

    private fun validateOrder(order: Order) {
        withLoggingContext("orderId" to order.id, "operation" to "validation") {
            log.debug { "Validating order" }
            // Validation logic
        }
    }
}
```

### KLoggingChannel 전체 예시

```kotlin
import io.bluetape4k.logging.coroutines.KLoggingChannel
import kotlinx.coroutines.flow.*

class EventStreamService {
    companion object: KLoggingChannel()

    suspend fun processEventStream(events: Flow<Event>) {
        log.info { "Starting event stream processing" }

        events
            .onEach { event ->
                log.trace { "Received event: ${event.id}, type=${event.type}" }
            }
            .filter { event ->
                val valid = event.isValid()
                if (!valid) {
                    log.warn { "Invalid event filtered: ${event.id}" }
                }
                valid
            }
            .chunked(100)
            .collect { batch ->
                log.debug { "Processing batch of ${batch.size} events" }

                try {
                    processBatch(batch)
                    log.info { "Batch processed successfully: ${batch.size} events" }
                } catch (e: Exception) {
                    log.error(e) { "Batch processing failed: ${batch.size} events" }
                    handleBatchError(batch, e)
                }
            }

        log.info { "Event stream processing completed" }
    }

    private suspend fun processBatch(events: List<Event>) {
        events.forEach { event ->
            log.trace { "Processing individual event: ${event.id}" }
            processEvent(event)
        }
    }

    private suspend fun processEvent(event: Event) {
        // Event processing logic
    }
}
```

## 모범 사례

### 1. 로그 레벨 선택

```kotlin
// TRACE: 매우 상세한 디버깅 정보
log.trace { "Entering method with params: $params" }

// DEBUG: 개발/디버깅 시 유용한 정보
log.debug { "Processing ${items.size} items" }

// INFO: 일반적인 정보성 메시지
log.info { "Service started successfully" }

// WARN: 경고 - 잠재적 문제
log.warn { "Connection pool running low: ${pool.available}/${pool.total}" }

// ERROR: 에러 - 처리 실패
log.error(exception) { "Failed to process transaction" }
```

### 2. 민감 정보 로깅 주의

```kotlin
// ❌ 나쁜 예: 비밀번호 등 민감 정보 노출
log.debug { "User login: username=$username, password=$password" }

// ✅ 좋은 예: 민감 정보 마스킹
log.debug { "User login: username=$username, password=***" }
```

### 3. 구조화된 로깅

```kotlin
// 일관된 형식으로 로깅
log.info { "action=user_login, userId=$userId, ip=$ipAddress, status=success" }
log.error { "action=payment_failed, orderId=$orderId, amount=$amount, reason=${e.message}" }
```

### 4. MDC 활용

```kotlin
// API 요청마다 고유 ID 부여
fun handleApiRequest(request: Request): Response {
    val requestId = UUID.randomUUID().toString()

    withLoggingContext("requestId" to requestId) {
        log.info { "API request received: ${request.path}" }
        // 모든 하위 로그에 requestId가 자동 포함됨
        return processRequest(request)
    }
}
```

### 5. KLogging vs KLoggingChannel 선택

```kotlin
// ✅ 일반 서비스: KLogging
class UserService {
    companion object: KLogging()

    fun createUser(user: User) {
        log.debug { "Creating user: ${user.id}" }
        // 적은 양의 로그, 동기 처리
    }
}

// ✅ Coroutines 고성능 서비스: KLoggingChannel
class EventStreamProcessor {
    companion object: KLoggingChannel()

    suspend fun processStream(events: Flow<Event>) {
        events.collect { event ->
            log.trace { "Processing: ${event.id}" }
            // 대량의 로그, 비동기 처리
        }
    }
}

// ❌ 피해야 할 패턴: Coroutines에서 과도한 동기 로깅
class BadService {
    companion object: KLogging()

    suspend fun processMany(items: Flow<Item>) {
        items.collect { item ->
            log.debug { "Item $item" }  // 수천 개의 로그 = 성능 저하
        }
    }
}
```

## 성능 고려사항

### Lambda vs String 비교

```kotlin
// 10,000번 호출 시 (DEBUG 레벨 비활성화)
// String 연산: ~50ms (항상 실행)
log.debug("Message: " + createExpensiveString())

// Lambda: ~0ms (실행되지 않음)
log.debug { "Message: ${createExpensiveString()}" }
```

### MDC 오버헤드

MDC는 ThreadLocal을 사용하므로 약간의 오버헤드가 있습니다:

- 필요한 경우에만 사용
- 너무 많은 MDC 항목은 피하기 (5-10개 이하 권장)

### KLoggingChannel 성능

**버퍼링 효과:**

```kotlin
// 대량 로그 생성 시 (10,000개)
// KLogging: ~200ms (동기 I/O)
// KLoggingChannel: ~50ms (비동기 버퍼링)
```

**메모리 사용:**

- 버퍼 크기: 최대 64개 로그 이벤트
- 각 이벤트: ~100-500 bytes
- 총 메모리: ~6-32 KB (무시할 수준)

**권장 사용:**

- ✅ Flow 처리에서 대량 로그 (초당 100+ 로그)
- ✅ 실시간 이벤트 처리
- ✅ 스트림 데이터 처리
- ❌ 일반 REST API (오버헤드 불필요)
- ❌ 배치 작업 (로그 양이 적음)

## 참고 자료

- [SLF4J 공식 문서](http://www.slf4j.org/)
- [Logback 공식 문서](https://logback.qos.ch/)
- [Kotlin Logging](https://github.com/oshai/kotlin-logging)
- [Kotlin Coroutines + SLF4J MDC](https://github.com/Kotlin/kotlinx.coroutines/tree/master/integration/kotlinx-coroutines-slf4j)

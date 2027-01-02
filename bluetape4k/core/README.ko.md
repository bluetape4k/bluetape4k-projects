# Module bluetape4k-core

[English](./README.md) | 한국어

Kotlin Backend 개발을 위한 핵심 유틸리티 라이브러리입니다. Bluetape4k 프로젝트의 모든 모듈이 의존하는 기본 기능들을 제공합니다.

## 아키텍처

### 모듈 구성 개요

![bluetape4k-core 모듈 구성 개요 다이어그램](../../docs/images/readme-diagrams/bluetape4k-core-diagram-01.png)

---

### 클래스 다이어그램

![bluetape4k-core 핵심 클래스 구조 다이어그램](../../docs/images/readme-diagrams/bluetape4k-core-diagram-02.png)

---

### Validation 체이닝 흐름

![RequireSupport Validation 체이닝 흐름 다이어그램](../../docs/images/readme-diagrams/bluetape4k-core-sequence-01.png)

## 주요 기능

- **Validation (RequireSupport / CheckSupport)**: 호출자 검증과 상태 불변식 검증을 위한 Contract 기반 함수들
- **Encoding/Decoding (Codec)**: Base58, Base62, Hex, URL62 등 다양한 인코딩
- **String Support**: UTF-8 바이트 변환과 바이트 경계 안전 `truncateUtf8(maxBytes)`
- **Type Extensions**: 모든 기본 타입에 대한 Kotlin 스타일 확장 함수
- **Ranges**: 다양한 Range 타입 (OpenOpen, ClosedOpen, OpenClosed, ClosedClosed)
- **Collections**: 컬렉션 유틸리티 (BoundedStack, RingBuffer, PaginatedList, Permutation 지연 평가 순열)
- **Concurrent**: 동시성 처리 유틸리티. `ConcurrentReducer.close()`는 대기 작업을 취소하고 종료 이후 새 작업을 거부합니다.
- **Utils**: Wildcard 패턴 매칭, XXHasher 고속 해시
- **Functional**: 함수형 프로그래밍 지원
- **Java Time DSL**: `java.time` 기초 확장 함수 (Duration/Period DSL, Temporal 유틸리티, Quarter 등)

## 의존성 추가

### Gradle (Kotlin DSL)

```kotlin
dependencies {
    implementation("io.github.bluetape4k:bluetape4k-core:${version}")
}
```

## CompletableFuture와 Executor timeout

`futureWithTimeout`은 가상 스레드에서 작업을 실행하며 최소 제한 시간은 10ms입니다. 시간이 지나면 반환된 Future가 `TimeoutException`으로 실패하고 작업에 인터럽트를 요청합니다. 인터럽트를 무시하면 실행이 계속될 수 있지만 늦게 반환한 값은 반영되지 않습니다.

래치, 세마포어, 잠금, 큐, 실행기와 Future의 Java `Duration` 대기 함수는 나노초로 변환한 값이 `Long` 범위를 넘으면 해당 방향의 경곗값을 사용합니다. `futureWithTimeout`은 밀리초 단위로 같은 규칙을 적용한 뒤 최소 10ms를 보장합니다.

`withLatch`는 작업이 성공하고 래치가 열려야 결과를 반환합니다. 작업이 실패하면 래치가 열리기 전에도 `ExecutionException`으로 원인을 전달합니다. Java와 Kotlin의 `Duration`은 작업 완료와 래치 개방을 합친 전체 대기에 적용됩니다. 시간 초과 시 이미 실행 중인 작업이 계속될 수 있습니다.

`CompletableFuture`는 예외를 던지는 `get`/`join`, 기본값 반환, nullable 반환 형태를 제공합니다. timeout은 future를 취소하지 않습니다. Duration 기반 `get` 계열과 `joinOrNull(Duration)`은 작업 실패를 `ExecutionException`으로 전달하고 원래 예외를 `cause`로 보존합니다. `join(Duration)`과 기본값을 받는 `join` 확장 함수는 원인을 unwrap합니다. `joinOrNull(Duration)`은 대기 timeout만 `null`로 바꾸며, 업무 예외가 `TimeoutException`이어도 예외 완료라면 `ExecutionException`에 담겨 전파됩니다. `get(duration, defaultValue)`는 대기 timeout에만 기본값을 쓰지만, `join(duration, defaultValue)`는 완료 결과가 `null`인 경우에도 기본값을 사용합니다. nullable 형태는 실제 결과가 `null`인 경우와 대기 timeout을 모두 `null`로 반환하므로 결과만으로 둘을 구분할 수 없습니다.

`ExecutorService.invokeAll` 및 `invokeAny` 확장 함수는 작업 람다를 받고 JDK 반환 타입인 `List<Future<T>>`와 `T`를 각각 반환합니다. 각 람다를 `Callable`로 바꾸는 O(n) 변환이 timed JDK 호출 전에 실행되므로 timeout은 확장 함수 전체 호출의 엄격한 wall-clock 상한이 아닙니다. JDK 취소는 요청이며 interrupt에 협력하지 않는 작업은 계속 실행될 수 있습니다. executor 소유자가 종료 처리를 담당해야 합니다.

```kotlin
import io.bluetape4k.concurrent.invokeAll
import io.bluetape4k.concurrent.invokeAny
import io.bluetape4k.concurrent.get
import io.bluetape4k.concurrent.getOrNull
import io.bluetape4k.concurrent.join
import io.bluetape4k.concurrent.joinOrNull
import io.bluetape4k.concurrent.awaitTermination
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

val executor = Executors.newFixedThreadPool(2)
try {
    val results: List<Int> = executor.invokeAll(listOf({ 1 }, { 2 }), 5.seconds).map { it.get() }
    val first: Int = executor.invokeAny(listOf({ 42 }), 5.seconds)

    val completed = CompletableFuture.completedFuture(42)
    val value = completed.get(5.seconds)
    val joined = completed.join(5.seconds)

    val pending = CompletableFuture<Int>()
    val fallback = pending.get(100.milliseconds, -1)
    val nullable = pending.getOrNull(100.milliseconds)
    val joinFallback = pending.join(100.milliseconds, -1)
    val joinNullable = pending.joinOrNull(100.milliseconds)
} finally {
    executor.shutdown()
    executor.awaitTermination(5.seconds)
}
```

## 주요 기능 상세

### 1. Validation (RequireSupport)

Kotlin Contract를 활용하여 타입 안전성을 보장하는 파라미터 검증 함수들입니다.

#### Null 체크

```kotlin
import io.bluetape4k.support.requireNotNull
import io.bluetape4k.support.requireNull

fun processUser(user: User?) {
    val validUser = user.requireNotNull("user")
    // validUser는 non-null로 스마트 캐스팅됨
    println(validUser.name)
}

fun ensureNoValue(value: String?) {
    value.requireNull("value")
    // value가 null이 아니면 IllegalArgumentException 발생
}
```

#### 문자열 검증

```kotlin
import io.bluetape4k.support.requireNotEmpty
import io.bluetape4k.support.requireNotBlank
import io.bluetape4k.support.requireContains
import io.bluetape4k.support.requireStartsWith
import io.bluetape4k.support.requireEndsWith

fun createUser(username: String?, email: String?) {
    val validUsername = username.requireNotEmpty("username")
    // username이 null이거나 empty면 예외 발생

    val validEmail = email
        .requireNotBlank("email")
        .requireContains("@", "email")
        .requireEndsWith(".com", "email")
}
```

#### 숫자 비교 검증

```kotlin
import io.bluetape4k.support.requireGt
import io.bluetape4k.support.requireGe
import io.bluetape4k.support.requireLt
import io.bluetape4k.support.requireLe
import io.bluetape4k.support.requireEquals

fun setAge(age: Int) {
    age.requireGe(0, "age")
        .requireLt(150, "age")
}

fun setQuantity(quantity: Int) {
    quantity.requireGt(0, "quantity")  // 0보다 커야 함
}

fun validateScore(score: Double) {
    score.requireGe(0.0, "score")
        .requireLe(100.0, "score")
}
```

#### 긍정/부정 대칭 검증 helper

`RequireSupport`와 `CheckSupport`는 자주 사용하는 검증 family를 긍정/부정
쌍으로 제공합니다. `requireXxx`는 `IllegalArgumentException`을,
`checkXxx`는 `IllegalStateException`을 던집니다. 두 family 모두 성공하면
원래 receiver를 반환하며, lazy message callback은 검증에 실패할 때만
실행합니다.

| Family | `require` 쌍 | `check` 쌍 | 계약 |
|--------|--------------|------------|------|
| 동등성 | `requireEquals` / `requireNotEquals` | `checkEquals` / `checkNotEquals` | 값 동등 / 비동등 |
| null 또는 empty | `requireNullOrEmpty` / `requireNotEmpty` | `checkNullOrEmpty` / `checkNotEmpty` | `CharSequence?`, `Array<*>?`, `Collection<*>?`, `Map<*, *>?` |
| blank | `requireNullOrBlank` / `requireNotBlank` | `checkNullOrBlank` / `checkNotBlank` | `CharSequence?`; null 또는 blank / non-blank |
| CharSequence | `requireContains` / `requireNotContains`<br>`requireStartsWith` / `requireNotStartsWith`<br>`requireEndsWith` / `requireNotEndsWith` | `checkContains` / `checkNotContains`<br>`checkStartsWith` / `checkNotStartsWith`<br>`checkEndsWith` / `checkNotEndsWith` | 같은 인자와 `ignoreCase` overload |
| Map | `requireContains` / `requireNotContains`<br>`requireHasKey` / `requireNotHasKey`<br>`requireHasValue` / `requireNotHasValue` | `checkContains` / `checkNotContains`<br>`checkHasKey` / `checkNotHasKey`<br>`checkHasValue` / `checkNotHasValue` | key 존재와 nullable value를 별도로 확인 |
| 범위 | `requireInRange` / `requireNotInRange`<br>`requireInOpenRange` / `requireNotInOpenRange` | `checkInRange` / `checkNotInRange`<br>`checkInOpenRange` / `checkNotInOpenRange` | 닫힌 범위와 open-end 경계 |
| 길이와 크기 | `requireLengthInRange` / `requireNotLengthInRange`<br>`requireSizeInRange` / `requireNotSizeInRange` | `checkLengthInRange` / `checkNotLengthInRange`<br>`checkSizeInRange` / `checkNotSizeInRange` | `CharSequence`, `Collection`, `Map`, `Array` overload |
| 부동소수점 유한수 | `requireFinite` / `requireNotFinite` | `checkFinite` / `checkNotFinite` | `Float`, `Double`만 제공 |
| sign-only 숫자 | `requirePositiveNumber` / `requireZeroOrNegativeNumber`<br>`requireZeroOrPositiveNumber` / `requireNegativeNumber` | `checkPositiveNumber` / `checkZeroOrNegativeNumber`<br>`checkZeroOrPositiveNumber` / `checkNegativeNumber` | `Number` 부호 비교; 비유한수는 별도 차단하지 않음 |
| 유한수 부호 | `requireFinitePositiveNumber` / `requireFiniteZeroOrNegativeNumber`<br>`requireFiniteZeroOrPositiveNumber` / `requireFiniteNegativeNumber` | `checkFinitePositiveNumber` / `checkFiniteZeroOrNegativeNumber`<br>`checkFiniteZeroOrPositiveNumber` / `checkFiniteNegativeNumber` | primitive `Float`/`Double`; NaN과 양·음의 무한대는 모두 실패 |
| Java Duration | `requirePositiveDuration` / `requireZeroOrNegativeDuration`<br>`requireZeroOrPositiveDuration` / `requireNegativeDuration` | `checkPositiveDuration` / `checkZeroOrNegativeDuration`<br>`checkZeroOrPositiveDuration` / `checkNegativeDuration` | `java.time.Duration` |
| Kotlin Duration | `requirePositiveDuration` / `requireZeroOrNegativeDuration`<br>`requireZeroOrPositiveDuration` / `requireNegativeDuration` | `checkPositiveDuration` / `checkZeroOrNegativeDuration`<br>`checkZeroOrPositiveDuration` / `checkNegativeDuration` | `kotlin.time.Duration`; `INFINITE`는 부호에 따름 |

sign-only helper는 의도적으로 일반 숫자 비교를 사용합니다. `Float`/`Double`의
`NaN`은 양수, 0 이하, 0 이상, 음수 조건 어디에도 해당하지 않습니다. 양의
무한대와 음의 무한대는 일반 비교 연산에 따라 처리합니다. 이 helper는
`isFinite()` 검사를 하지 않습니다. 무한대와 NaN을 거부해야 하면 finite
family를 사용하세요. finite-sign 쌍은 유한수에서 서로 반대이며 모든
비유한수에서 실패합니다.

Map 쌍은 `containsKey`와 value equality를 함께 확인합니다. 따라서 `null`을
expected value로 사용했을 때 없는 key와 실제로 `null`을 저장한 key를
구분합니다.

```kotlin
import io.bluetape4k.javatimes.checkNegativeDuration as checkJavaNegativeDuration
import io.bluetape4k.javatimes.checkPositiveDuration as checkJavaPositiveDuration
import io.bluetape4k.javatimes.checkZeroOrNegativeDuration as checkJavaZeroOrNegativeDuration
import io.bluetape4k.javatimes.checkZeroOrPositiveDuration as checkJavaZeroOrPositiveDuration
import io.bluetape4k.javatimes.requireNegativeDuration as requireJavaNegativeDuration
import io.bluetape4k.javatimes.requirePositiveDuration as requireJavaPositiveDuration
import io.bluetape4k.javatimes.requireZeroOrNegativeDuration as requireJavaZeroOrNegativeDuration
import io.bluetape4k.javatimes.requireZeroOrPositiveDuration as requireJavaZeroOrPositiveDuration
import io.bluetape4k.support.checkNegativeDuration as checkKotlinNegativeDuration
import io.bluetape4k.support.checkPositiveDuration as checkKotlinPositiveDuration
import io.bluetape4k.support.checkZeroOrNegativeDuration as checkKotlinZeroOrNegativeDuration
import io.bluetape4k.support.checkZeroOrPositiveDuration as checkKotlinZeroOrPositiveDuration
import io.bluetape4k.support.requireNegativeDuration as requireKotlinNegativeDuration
import io.bluetape4k.support.requirePositiveDuration as requireKotlinPositiveDuration
import io.bluetape4k.support.requireZeroOrNegativeDuration as requireKotlinZeroOrNegativeDuration
import io.bluetape4k.support.requireZeroOrPositiveDuration as requireKotlinZeroOrPositiveDuration
import java.time.Duration as JavaDuration
import kotlin.time.Duration as KotlinDuration
import kotlin.time.Duration.Companion.seconds

fun validateFinite(value: Double): Double {
    value.requireFinite("value")
        .requireFinitePositiveNumber("value")
    return value
}

fun validateDurations(): Pair<JavaDuration, KotlinDuration> {
    val javaDuration = JavaDuration.ofSeconds(1)
    javaDuration.requireJavaPositiveDuration("duration")
    javaDuration.requireJavaZeroOrPositiveDuration("duration")
    javaDuration.checkJavaPositiveDuration("duration")
    javaDuration.checkJavaZeroOrPositiveDuration("duration")

    val negativeJavaDuration = JavaDuration.ofSeconds(-1)
    negativeJavaDuration.requireJavaZeroOrNegativeDuration("duration")
    negativeJavaDuration.requireJavaNegativeDuration("duration")
    negativeJavaDuration.checkJavaZeroOrNegativeDuration("duration")
    negativeJavaDuration.checkJavaNegativeDuration("duration")

    val kotlinDuration: KotlinDuration = 1.seconds
    kotlinDuration.requireKotlinPositiveDuration("duration")
    kotlinDuration.requireKotlinZeroOrPositiveDuration("duration")
    kotlinDuration.checkKotlinPositiveDuration("duration")
    kotlinDuration.checkKotlinZeroOrPositiveDuration("duration")

    val negativeKotlinDuration: KotlinDuration = (-1).seconds
    negativeKotlinDuration.requireKotlinZeroOrNegativeDuration("duration")
    negativeKotlinDuration.requireKotlinNegativeDuration("duration")
    negativeKotlinDuration.checkKotlinZeroOrNegativeDuration("duration")
    negativeKotlinDuration.checkKotlinNegativeDuration("duration")
    return javaDuration to kotlinDuration
}
```

#### 상태 불변식 검증

`CheckSupport`는 객체와 컴포넌트의 상태를 검증할 수 있도록 `RequireSupport`와 대칭인 API를 제공합니다. 검증에 실패하면 `IllegalArgumentException` 대신 `IllegalStateException`이 발생합니다.

```kotlin
import io.bluetape4k.support.checkNotNull
import io.bluetape4k.support.checkPositiveNumber

fun nextBatch(currentBatch: Batch?, remaining: Int): Batch {
    remaining.checkPositiveNumber("remaining")
    return currentBatch.checkNotNull("currentBatch")
}
```

**특징:**

- Kotlin Contract 사용으로 스마트 캐스팅 지원
- 체이닝 가능 (fluent API)
- 명확한 에러 메시지 자동 생성

### 2. Encoding/Decoding (Codec)

다양한 인코딩 방식을 통일된 인터페이스로 제공합니다.

#### Base64 인코딩

```kotlin
import io.bluetape4k.codec.encodeBase64String
import io.bluetape4k.codec.decodeBase64

val text = "Hello, World!"
val encoded = text.encodeBase64String()  // "SGVsbG8sIFdvcmxkIQ=="
val decoded = encoded.decodeBase64().decodeToString()  // "Hello, World!"

// URL-safe Base64
val urlSafe = text.encodeBase64UrlSafeString()
```

#### Base58 인코딩 (Bitcoin 스타일)

```kotlin
import io.bluetape4k.codec.Base58

val data = "Hello".toByteArray()
val encoded = Base58.encode(data)  // "9Ajdvzr"
val decoded = Base58.decode(encoded).decodeToString()  // "Hello"
```

**사용 사례:**

- Bitcoin 주소
- 짧은 ID 생성
- URL에 안전한 식별자

#### Base62 인코딩

```kotlin
import io.bluetape4k.codec.Base62

val number = 123456789L
val encoded = Base62.encode(number)  // "8M0kX"
val decoded = Base62.decode(encoded)  // 123456789
```

**사용 사례:**

- 짧은 URL (Short URL)
- ID 난독화
- 파일명 생성

#### Hex 인코딩

```kotlin
import io.bluetape4k.codec.encodeHexString
import io.bluetape4k.codec.decodeHex

val data = byteArrayOf(0x48, 0x65, 0x6C, 0x6C, 0x6F)
val hex = data.encodeHexString()  // "48656c6c6f"
val decoded = hex.decodeHex()  // [72, 101, 108, 108, 111]
```

#### URL62 인코딩

```kotlin
import io.bluetape4k.codec.Url62

val url = "https://example.com/path?query=value"
val encoded = Url62.encode(url)  // URL에 안전한 문자열
val decoded = Url62.decode(encoded)  // 원본 URL
```

### 3. Type Extensions (Support)

모든 기본 타입에 대한 유용한 확장 함수들을 제공합니다.

#### Any Extensions

```kotlin
import io.bluetape4k.support.hashOf
import io.bluetape4k.support.toUtf8Bytes
import io.bluetape4k.support.toUtf8String

// 객체의 hashCode 계산
val hash = hashOf(obj1, obj2, obj3)

// 문자열 <-> ByteArray 변환
val bytes = "Hello".toUtf8Bytes()
val str = bytes.toUtf8String()
```

#### Boolean Extensions

```kotlin
import io.bluetape4k.support.ifTrue
import io.bluetape4k.support.ifFalse
import io.bluetape4k.support.not

val isAdmin = true
isAdmin.ifTrue { println("Admin access granted") }

val isGuest = false
isGuest.ifFalse { println("Not a guest") }
```

#### Number Extensions

```kotlin
import io.bluetape4k.support.coerceIn
import io.bluetape4k.support.isEven
import io.bluetape4k.support.isOdd

val age = 25
age.isOdd()  // true
age.isEven()  // false

val value = 150
val bounded = value.coerceIn(0, 100)  // 100
```

#### String Extensions

```kotlin
import io.bluetape4k.support.between
import io.bluetape4k.support.firstLine
import io.bluetape4k.support.isWhitespace
import io.bluetape4k.support.prefixIfAbsent
import io.bluetape4k.support.trimWhitespace

val text = "  Hello  "
text.isWhitespace()  // false

val trimmed = text.trimWhitespace()  // "Hello"
val heading = "title\nbody".firstLine()  // "title"
val token = "Bearer abc.def".between("Bearer ", ".")  // "abc"
val namespaced = "version".prefixIfAbsent("bluetape4k.")  // "bluetape4k.version"
```

#### Array Extensions

```kotlin
import io.bluetape4k.support.toHexString
import io.bluetape4k.support.isNullOrEmpty

val array = byteArrayOf(1, 2, 3, 4)
val hex = array.toHexString()  // "01020304"

val empty = emptyArray<String>()
empty.isNullOrEmpty()  // true
```

### 4. Ranges

Java/Kotlin의 기본 Range는 ClosedRange만 지원하지만, 다양한 Range 타입을 제공합니다.

```kotlin
import io.bluetape4k.ranges.*

// Closed-Closed Range: [1, 10] (1과 10 포함)
val closedClosed = 1 rangeTo 10
closedClosed.contains(1)   // true
closedClosed.contains(10)  // true

// Open-Open Range: (1, 10) (1과 10 제외)
val openOpen = 1 rangeOpen 10
openOpen.contains(1)   // false
openOpen.contains(10)  // false

// Closed-Open Range: [1, 10) (1 포함, 10 제외)
val closedOpen = 1 rangeUntil 10
closedOpen.contains(1)   // true
closedOpen.contains(10)  // false

// Open-Closed Range: (1, 10] (1 제외, 10 포함)
val openClosed = 1 openRangeTo 10
openClosed.contains(1)   // false
openClosed.contains(10)  // true
```

**사용 사례:**

- 수학적 구간 표현
- 검증 범위 지정
- 날짜/시간 범위

### 5. Collections

컬렉션 처리를 위한 다양한 유틸리티를 제공합니다.

```kotlin
import io.bluetape4k.collections.*

// Immutable Empty Collections
val emptyList = emptyList<String>()
val emptySet = emptySet<Int>()
val emptyMap = emptyMap<String, Int>()

// Safe operations
val list = listOf(1, 2, 3)
val first = list.firstOrNull()  // 1
val last = list.lastOrNull()    // 3

// Chunking
val chunked = (1..10).toList().chunked(3)
// [[1,2,3], [4,5,6], [7,8,9], [10]]

// Partitioning
val (even, odd) = (1..10).toList().partition { it % 2 == 0 }
// even = [2,4,6,8,10], odd = [1,3,5,7,9]
```

#### BoundedStack (크기 제한 스택)

고정 크기 LIFO 스택입니다. 최대 크기 초과 시 가장 오래된 요소가 자동 제거됩니다. Thread-safe (`ReentrantLock`).

```kotlin
import io.bluetape4k.collections.BoundedStack

val stack = BoundedStack<String>(maxSize = 3)
stack.push("a")
stack.push("b")
stack.push("c")
stack.push("d")  // "a"가 자동 제거됨

stack.peek()  // "d"
stack.pop()   // "d"
stack.size    // 2

stack.insert(2, "x")  // maxSize를 지키며 bottom 위치에 삽입
stack.toList()        // ["c", "b", "x"]

stack.insert(3, "z")  // 가득 찬 스택: 현재 bottom 요소 제거
stack.toList()        // ["c", "b", "z"]
```

`insert(index, value)`는 `0..size` 범위를 허용하며, 스택이 가득 찬 경우 top-to-bottom 순서를 유지하고 bottom 요소를 제거합니다.

#### RingBuffer (원형 버퍼)

고정 용량의 원형 버퍼입니다. 용량 초과 시 가장 오래된 요소를 덮어씁니다. Thread-safe (`ReentrantLock`).

```kotlin
import io.bluetape4k.collections.RingBuffer

val buffer = RingBuffer<Int>(capacity = 3)
buffer.add(1)
buffer.add(2)
buffer.add(3)
buffer.add(4)  // 1이 덮어써짐

buffer.next()  // 2 (가장 오래된 요소)
buffer.toList()  // [3, 4]
buffer.removeIf { it > 3 }  // 4 제거
buffer.drop(0)  // no-op
```

`drop(n)`은 `n >= 0`이어야 하며, `drop(size 이상)`은 버퍼를 비웁니다.

#### PaginatedList (페이지네이션)

페이징된 데이터를 표현하는 인터페이스입니다.

```kotlin
import io.bluetape4k.collections.PaginatedList
import io.bluetape4k.collections.SimplePaginatedList

val page = SimplePaginatedList(
    contents = listOf("a", "b", "c"),
    pageNo = 0,
    pageSize = 10,
    totalItemCount = 25L
)
page.totalPageCount  // 3
page.contents        // ["a", "b", "c"]
```

`SimplePaginatedList`는 생성 시 `pageNo >= 0`, `pageSize > 0`, `totalItemCount >= 0`을 검증합니다.

#### Permutation (지연 평가 순열)

함수형 지연 평가 시퀀스입니다. 무한 시퀀스를 메모리 효율적으로 처리하며, `map`, `filter`, `flatMap`, `take`, `drop`, `zip`, `scan`, `distinct`,
`sorted` 등 풍부한 연산자를 제공합니다. Thread-safe (`Cons`의 tail 평가에 `ReentrantLock` + DCL 패턴 적용).

```kotlin
import io.bluetape4k.collections.permutations.*

// 기본 생성
val nums = permutationOf(1, 2, 3, 4, 5)
val mapped = nums.map { it * 2 }  // [2, 4, 6, 8, 10]
val filtered = nums.filter { it % 2 == 0 }  // [2, 4]

// 무한 시퀀스
val naturals = numbers(1)  // 1, 2, 3, 4, ...
val firstTen = naturals.take(10)  // [1..10]

// 지연 평가 cons 셀
val fibonacci = cons(0) {
    cons(1) {
        iterate(0 to 1) { (a, b) -> b to (a + b) }
            .map { it.second }
    }
}

// Java Stream 호환
val stream = nums.toStream()
stream.filter { it > 2 }.count()  // 3
```

### 6. Lazy Initialization

Thread-safe lazy initialization 패턴을 제공합니다.

```kotlin
import io.bluetape4k.support.lazy

// Thread-safe lazy
val expensive by lazy {
    println("Computing expensive value...")
    computeExpensiveValue()
}

// 사용 시에만 계산됨
println(expensive)  // "Computing expensive value..." 출력 후 값 반환
println(expensive)  // 이미 계산된 값 반환 (재계산 안 됨)
```

### 7. Value Objects

불변 객체를 쉽게 만들기 위한 베이스 클래스입니다.

```kotlin
import io.bluetape4k.ValueObject
import io.bluetape4k.AbstractValueObject

data class Money(
    val amount: BigDecimal,
    val currency: String
): AbstractValueObject() {
    override fun equalProperties(other: Any): Boolean {
        return other is Money &&
                amount == other.amount &&
                currency == other.currency
    }
}

val money1 = Money(100.toBigDecimal(), "USD")
val money2 = Money(100.toBigDecimal(), "USD")

money1 == money2  // true
money1.hashCode() == money2.hashCode()  // true
```

### 8. AutoCloseable Support

Java의 `try-with-resources`를 Kotlin 스타일로 사용합니다.

```kotlin
import io.bluetape4k.support.closeSafe
import io.bluetape4k.support.use

// 자동 close (예외 무시)
resource.closeSafe()

// use 블록 (자동 close)
FileInputStream("file.txt").use { stream ->
    stream.read()
}

// 여러 리소스
use(resource1, resource2) { r1, r2 ->
    // 둘 다 자동으로 close됨
}
```

## 전체 예시

```kotlin
import io.bluetape4k.support.*
import io.bluetape4k.codec.*
import io.bluetape4k.ranges.*

class UserService {
    fun createUser(
        username: String?,
        email: String?,
        age: Int,
        bio: String?
    ): User {
        // Validation
        val validUsername = username
            .requireNotBlank("username")
            .requireStartsWith("user_", "username")

        val validEmail = email
            .requireNotBlank("email")
            .requireContains("@", "email")

        age.requireGe(18, "age")
            .requireLt(100, "age")

        bio?.requireLe(500, "bio length") { it.length }

        // ID 생성 (Base62 인코딩)
        val userId = Base62.encode(System.currentTimeMillis())

        return User(
            id = userId,
            username = validUsername,
            email = validEmail,
            age = age,
            bio = bio
        )
    }

    fun validateAge(age: Int): Boolean {
        val adultRange = 18 rangeUntil 65  // [18, 65)
        return age in adultRange
    }
}

// Usage
val service = UserService()
val user = service.createUser(
    username = "user_john",
    email = "john@example.com",
    age = 25,
    bio = "Software developer"
)
```

## 모범 사례

### 1. Validation 일관성

```kotlin
// ✅ 좋은 예: 메서드 시작 부분에서 모든 검증
fun processOrder(orderId: String?, items: List<Item>?) {
    val validOrderId = orderId.requireNotBlank("orderId")
    val validItems = items.requireNotNull("items")
    validItems.requireNotEmpty("items")

    // 비즈니스 로직
}

// ❌ 나쁜 예: 검증이 흩어져 있음
fun processOrder(orderId: String?, items: List<Item>?) {
    val id = orderId!!  // 위험!
    // ... some code
    if (items == null) throw Exception()  // 일관성 없음
}
```

### 2. 인코딩 선택

```kotlin
// Base64: 이진 데이터 전송
val imageData = image.encodeBase64String()

// Base58: Bitcoin 주소, 읽기 쉬운 ID
val shortId = Base58.encode(uuid.toByteArray())

// Base62: URL 단축, 숫자 ID 인코딩
val shortUrl = Base62.encode(urlId)

// Hex: 디버깅, 로그 출력
val debug = data.toHexString()
```

### 3. Range 활용

```kotlin
// 날짜 범위 검증
fun isWithinPeriod(date: LocalDate, start: LocalDate, end: LocalDate): Boolean {
    val period = start rangeTo end
    return date in period
}

// 점수 범위
val passingScore = 60 rangeUntil 100  // [60, 100)
val score = 75
if (score in passingScore) {
    println("Passed!")
}
```

## 성능 고려사항

### Validation 비용

```kotlin
// require 계열 함수는 인라인이므로 오버헤드 최소
val name = username.requireNotBlank("username")  // ✅ 빠름

// 복잡한 검증은 lazy 평가 고려
val valid = data.validate {
    expensiveValidation()
}
```

### 인코딩 성능

- **Base64**: 가장 빠름
- **Hex**: 빠름
- **Base58/Base62**: 중간 (BigInteger 연산)

### 9. Java Time DSL (javatimes)

`java.time` API를 Kotlin 스타일로 사용하기 위한 기초 확장 함수들을 제공합니다. 고급 기능 (Interval, Period Framework, Temporal Range)은
`bluetape4k-javatimes` 모듈을 참조하세요.

#### Duration/Period DSL

숫자 타입 (Int, Long)에 대한 확장 함수로 직관적인 Duration/Period 생성을 지원합니다.

```kotlin
import io.bluetape4k.javatimes.*

// Duration 생성
val duration = 5.days() + 3.hours() + 30.minutes() + 45.seconds()
// 밀리초/나노초 Duration
val shortDuration = 100.millis() + 500.nanos()
// 한 주는 24시간씩 7일이며 Duration 범위를 넘으면 ArithmeticException이 발생합니다.
val weekDuration = 2.weeks()

// Period 생성
val period = 2.yearPeriod() + 6.monthPeriod() + 15.dayPeriod()
val quarterPeriod = 2.quarterPeriod()  // 6개월

// 산술 연산
val doubled = 2 * 3.days()      // 6일
val halved = 6.days() / 2       // 3일
```

#### Duration 유틸리티

```kotlin
// 다양한 단위로 Duration 생성
val d1 = durationOfDay(1, 2, 3, 4, 5)  // 1일 2시간 3분 4초 5나노초
val d2 = durationOfHour(2, 30, 15)     // 2시간 30분 15초
val d3 = durationOfMinute(5, 30)       // 5분 30초
val d4 = durationOfSecond(10, 500)     // 10초 500나노초

// 포맷팅
duration.formatHMS()   // "26:03:04.000"
duration.formatISO()   // "P0Y0M1DT2H3M4.000S"

// 속성
duration.isNotPositive  // 0보다 작거나 같은지
duration.isNotNegative  // 0보다 크거나 같은지
duration.inMillis()     // 밀리초로 변환
duration.inNanos()      // 나노초로 변환
```

#### Temporal 확장

모든 `Temporal` 타입 (Instant, LocalDate, LocalDateTime, ZonedDateTime 등)에 대한 확장 함수를 제공합니다.

```kotlin
val now = nowZonedDateTime()

// 기간 연산
now.add(3.days())       // 3일 후
now.subtract(1.monthPeriod())  // 1달 전

// 시작 시각
now.startOfYear()       // 연초
now.startOfMonth()      // 월초
now.startOfWeek()       // 주 시작 (월요일)
now.startOf(java.time.temporal.ChronoUnit.WEEKS)  // 월요일 하루 시작 시각 (Instant는 UTC 기준)
now.startOfDay()        // 당일 자정
now.startOfHour()       // 정시
now.startOfMinute()     // 분 시작
now.startOfSecond()     // 초 시작

// Temporal Adjusters
now.firstOfMonth        // 월 첫째 날
now.lastOfMonth         // 월 마지막 날
now.firstOfYear         // 연 첫째 날
now.lastOfYear          // 연 마지막 날
now.next(DayOfWeek.FRIDAY)  // 다음 금요일
now.previous(DayOfWeek.MONDAY)  // 지난 월요일

// 비교
val earlier = now.minus(1.days())
val later = now.plus(1.days())
val minTime = earlier min later  // 더 빠른 시각
val maxTime = earlier max later  // 더 늦은 시각

// Epoch 변환
now.toEpochMillis()     // Epoch 밀리초
now.toEpochDay()        // Epoch 일 수
// UTC 기준으로 epoch 이전의 날짜도 내림으로 계산합니다.
val previousDay = java.time.Instant.EPOCH.minusNanos(1).toEpochDay()  // -1
```

비 ISO 달력에서도 `toEpochMillis(zoneId)`는 지역 일시에 지정한 시간대를 적용하고 시간대가 있는 일시의 원래 시점을 유지합니다.

`offsetDateTimeOf`에서 오프셋을 생략하면 대상 일시의 시스템 시간대 규칙을 적용합니다. 중복 시각에는 전환 전 오프셋을 선택하고 존재하지 않는 시각에는 `DateTimeException`을 던집니다. 오프셋을 명시하면 그 값을 그대로 사용합니다. `SystemOffset`은 서머타임을 반영하지 않는 고정 표준 오프셋입니다.

#### 현재 시각 생성

```kotlin
// 현재 시각
val instant = nowInstant()
val localTime = nowLocalTime()
val localDate = nowLocalDate()
val localDateTime = nowLocalDateTime()
val offsetDateTime = nowOffsetDateTime()
val zonedDateTime = nowZonedDateTime()

// UTC 기준
val utcInstant = nowInstantUtc()
val utcDateTime = nowLocalDateTimeUtc()

// 해당 시간대의 하루 시작. 자정이 없으면 첫 유효 시각을 사용합니다.
val todayInstant = todayInstant()
val todayLocalDate = todayLocalDate()
val todayLocalDateTime = todayLocalDateTime()
```

#### 특정 시각 생성

```kotlin
// LocalDate
val date = localDateOf(2024, 10, 14)
val dateDefault = localDateOf(2024)  // 2024-01-01

// LocalDateTime
val dateTime = localDateTimeOf(2024, 10, 14, 15, 30, 45)
val dateTimeDefault = localDateTimeOf(2024, 10)  // 2024-10-01T00:00:00

// LocalTime
val time = localTimeOf(15, 30, 45)  // 15:30:45

// YearMonth, MonthDay
val yearMonth = yearMonthOf(2024, Month.OCTOBER)
val monthDay = monthDayOf(10, 14)
```

#### 시간 관련 상수 (TimeSpec)

```kotlin
// 시간 단위 변환 상수
MillisPerSecond    // 1000
MillisPerMinute    // 60,000
MillisPerHour      // 3,600,000
MillisPerDay       // 86,400,000

NanosPerSecond     // 1,000,000,000
NanosPerMinute     // 60,000,000,000
NanosPerHour       // 3,600,000,000,000
NanosPerDay        // 86,400,000,000,000

// 달력 관련 상수
MonthsPerYear      // 12
QuartersPerYear    // 4
MonthsPerQuarter   // 3
DaysPerWeek        // 7
HoursPerDay        // 24

// 요일
Weekdays           // [MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY]
Weekends           // [SATURDAY, SUNDAY]
FirstDayOfWeek     // MONDAY

// Duration 상수
EmptyDuration      // Duration.ZERO
MinDuration        // 0 nanos
MaxDuration        // Long.MAX_VALUE seconds
```

#### Quarter (분기) 지원

```kotlin
val q1 = Quarter.Q1
val q2 = Quarter.of(2)
val q3 = Quarter.ofMonth(7)  // 7월 -> Q3

// Quarter 연산
q1.increment(2)   // Q1 + 2 = Q3
q1.decrement(1)   // Q1 - 1 = Q4
q1 + q2           // Quarter 합산

// Quarter 정보
q1.months         // [1, 2, 3]
q1.startMonth     // 1
q1.endMonth       // 3

// YearQuarter (연도 + 분기)
val yq = YearQuarter(2024, Quarter.Q1)
yq.addQuarters(2)  // 2024-Q3
yq.quarter         // Q1
yq.year            // 2024
```

### 10. 유틸리티 (Utils)

#### Wildcard (와일드카드 패턴 매칭)

파일 경로 및 문자열에 대한 와일드카드 패턴 매칭을 지원합니다. `?` (단일 문자), `*` (여러 문자), `**` (디렉토리 트리), `\` (이스케이프)를 지원합니다.

```kotlin
import io.bluetape4k.utils.Wildcard

// 단순 패턴 매칭
Wildcard.match("hello.kt", "*.kt")          // true
Wildcard.match("test", "te?t")              // true

// 경로 패턴 매칭 (** 지원)
Wildcard.matchPath("src/main/kotlin/Foo.kt", "**/kotlin/*.kt")  // true

// 여러 패턴 중 하나라도 매칭
Wildcard.matchOne("hello.kt", "*.java", "*.kt")  // true
Wildcard.matchPathOne("src/test/Foo.kt", "**/main/**", "**/test/**")  // true
```

#### XXHasher (고속 해시)

lz4-java의 XXHash 알고리즘을 사용한 고속 해시 계산기입니다. Thread-safe (`ThreadLocal` 적용).

```kotlin
import io.bluetape4k.utils.XXHasher

// 다양한 타입의 해시값 계산
val hash1 = XXHasher.hash("hello", 42, 3.14)
val hash2 = XXHasher.hash(listOf(1, 2, 3))

// null 안전
val hash3 = XXHasher.hash(null, "world")

// 같은 입력 → 같은 해시값 (결정적)
XXHasher.hash("test") == XXHasher.hash("test")  // true
```

## KDoc 예제 커버리지

> 기준일: 2026-04-04

| 상태      | 파일 수         |
|-----------|-----------------|
| 예제 있음 | 119 / 157 (76%) |
| 예제 없음 | 38              |

**파일럿 적용 완료 (2026-04-04)**: `RingBuffer`, `BoundedStack`, `StringEncoder`, `PaginatedList`, `KotlinDelegates`,
`Wildcard`, `Range` — 총 7개 파일, 56개 `kotlin` 코드 블록 추가.

### KDoc 예제 작성 가이드라인

- 코드 블록: ` ```kotlin ` 언어 태그 필수
- import 생략 (사용법에 집중)
- 결과는 주석으로 표시: `// "result"`, `// [a, b, c]`
- 클래스/인터페이스: 생성 + 핵심 메서드 조합 종합 예제
- 메서드: 단일 호출 + 반환값 주석

## virtualFutureAll 취소와 제출 실패

두 오버로드 모두 반환된 집계 Future를 취소하면 미완료 작업에 인터럽트를 요청합니다.
제한 시간이 지나면 같은 방식으로 작업을 취소하며 `await()`는 `TimeoutException`을 원인으로 한 `ExecutionException`을 던집니다.
작업 제출이 도중에 거부되면 이미 수락된 작업을 취소하고 원래 제출 예외를 전파합니다.
호출자가 전달한 실행기는 계속 사용할 수 있습니다. 인터럽트를 무시하는 작업은 취소 요청 후에도 실행될 수 있습니다.

## 프로세스 출력 수집

`Runtimex.run(process)`는 표준 출력과 오류를 동시에 읽습니다. 행마다 접두사(`out>` 또는 `err>`)와 시스템 개행을 붙이며 각 스트림 내부의 순서를 유지합니다. 읽기에 실패하면 양쪽 스트림을 닫고 원래 예외를 전달합니다. 대기 중 인터럽트가 발생하면 상태를 복구하고 `InterruptedException`을 던집니다. 프로세스 종료 책임은 호출자에게 있습니다.

## Future 변환

`asCompletableFuture()`와 `asCompletionStage()`는 원본이 요청한 타입이면 같은 객체를 반환합니다. 그 외에는 이미 완료된 입력의 결과를 호출 스레드에서 읽습니다. 미완료 입력만 가상 스레드에서 기다립니다.

`get()`이 런타임 예외를 던지면 변환 결과도 예외로 완료됩니다. `ExecutionException`의 원인과 취소 상태를 보존하며, 인터럽트가 발생하면 결과를 읽던 스레드의 인터럽트 상태를 복구합니다. 어댑터를 취소하면 원본에 취소를 요청하고 대기 작업이 있으면 함께 취소합니다.

## 참고 자료

- [Kotlin Contracts](https://kotlinlang.org/docs/whatsnew13.html#contracts)
- [Kotlin Ranges](https://kotlinlang.org/docs/ranges.html)
- [Apache Commons Codec](https://commons.apache.org/proper/commons-codec/)
- [Java Time API](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/time/package-summary.html)

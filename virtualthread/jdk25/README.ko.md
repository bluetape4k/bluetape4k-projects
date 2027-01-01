# Module bluetape4k-virtualthread-jdk25

[English](./README.md) | 한국어

Java 25 Virtual Thread 구현체 모듈입니다.

## 개요

이 모듈은
`bluetape4k-virtualthread-api`가 정의한 인터페이스를 Java 25 기준으로 구현합니다. ServiceLoader를 통해 런타임에 자동으로 로드되며, JDK 25 이상 환경에서 활성화됩니다.

JDK 21 구현체보다 높은 우선순위 (`priority = 25`)를 가지므로, JDK 25 환경에서는 이 구현체가 자동으로 선택됩니다.

## 구현 구조

![JDK 25 Virtual Thread Runtime 및 StructuredTaskScope Joiner Provider 구조](../../docs/images/readme-diagrams/virtualthread-jdk25-diagram-01.png)

## 주요 구현체

### Jdk25VirtualThreadRuntime

Java 25의 Virtual Thread API를 사용하여 `VirtualThreadRuntime` 인터페이스를 구현합니다.

```java
public final class Jdk25VirtualThreadRuntime implements VirtualThreadRuntime {
    @Override
    public String getRuntimeName() {
        return "jdk25";
    }

    @Override
    public int getPriority() {
        return 25;  // JDK 21 구현체보다 높은 우선순위
    }

    @Override
    public boolean isSupported() {
        return Runtime.version().feature() >= 25;
    }

    @Override
    public ThreadFactory threadFactory(String prefix) {
        return Thread.ofVirtual().name(prefix, 0).factory();
    }

    @Override
    public ExecutorService executorService() {
        return Executors.newThreadPerTaskExecutor(threadFactory("vt25-"));
    }
}
```

### Jdk25StructuredTaskScopeProvider

Java 25의 `StructuredTaskScope` API를 사용하여 구조화된 동시성을 지원합니다.

```kotlin
class Jdk25StructuredTaskScopeProvider: StructuredTaskScopeProvider {
    override val providerName = "jdk25"
    override val priority = 25

    override fun isSupported(): Boolean {
        return Runtime.version().feature() >= 25
    }

    override fun <T> withAll(
        name: String?,
        factory: ThreadFactory,
        block: (scope: StructuredTaskScopeAll) -> T
    ): T {
        // Joiner.awaitAllSuccessfulOrThrow()를 사용하는 fail-fast scope
    }

    override fun <T> withAny(
        name: String?,
        factory: ThreadFactory,
        block: (scope: StructuredTaskScopeAny<T>) -> T
    ): T {
        // Joiner.anySuccessfulResultOrThrow()를 사용하는 첫 성공 결과 scope
    }
}
```

## ServiceLoader 설정

이 모듈은 다음 ServiceLoader 설정 파일을 포함합니다:

*src/main/resources/META-INF/services/io.bluetape4k.concurrent.virtualthread.api.VirtualThreadRuntime*

```
io.bluetape4k.concurrent.virtualthread.jdk25.Jdk25VirtualThreadRuntime
```

*src/main/resources/META-INF/services/io.bluetape4k.concurrent.virtualthread.api.StructuredTaskScopeProvider*

```
io.bluetape4k.concurrent.virtualthread.jdk25.Jdk25StructuredTaskScopeProvider
```

## 빌드 설정

이 모듈은 Java 25 Toolchain을 사용하여 빌드됩니다.

```kotlin
java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

kotlin {
    jvmToolchain(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
}
```

## 의존성

### Gradle 의존성

```kotlin
dependencies {
    api("io.github.bluetape4k:bluetape4k-virtualthread-api:${bluetape4kVersion}")
    implementation("io.github.bluetape4k:bluetape4k-logging:${bluetape4kVersion}")
    implementation(Libs.kotlinx_coroutines_core)

    testImplementation("io.github.bluetape4k:bluetape4k-junit5:${bluetape4kVersion}")
    testImplementation(Libs.kotlinx_coroutines_test)
}
```

### Gradle 사용 예시

```kotlin
dependencies {
    // API 모듈
    implementation("io.github.bluetape4k:bluetape4k-virtualthread-api:$version")

    // JDK 25 구현체 (JDK 25 환경에서 사용)
    runtimeOnly("io.github.bluetape4k:bluetape4k-virtualthread-jdk25:$version")
}
```

## 사용 예시

이 모듈은 런타임에 자동으로 로드되므로, API 모듈만 사용하면 됩니다.

```kotlin
import io.bluetape4k.concurrent.virtualthread.api.VirtualThreads
import io.bluetape4k.concurrent.virtualthread.api.StructuredTaskScopes

fun main() {
    // JDK 25 환경에서 실행 시 자동으로 Jdk25VirtualThreadRuntime 사용
    println("Runtime: ${VirtualThreads.runtimeName()}") // "jdk25"

    // Virtual Thread Executor 생성
    val executor = VirtualThreads.executorService()
    executor.submit {
        println("Running on: ${Thread.currentThread()}")
    }

    // Structured Concurrency 사용
    val results = StructuredTaskScopes.failFast(
        name = "parallel-tasks",
        factory = VirtualThreads.threadFactory()
    ) { scope ->
        val task1 = scope.fork { fetchDataFromApi1() }
        val task2 = scope.fork { fetchDataFromApi2() }
        val task3 = scope.fork { fetchDataFromApi3() }

        scope.join().throwIfFailed { error ->
            logger.error { "Task failed: ${error.message}" }
        }

        Triple(task1.get(), task2.get(), task3.get())
    }
}
```

## JDK 25 Provider 동작

- `priority = 25`이므로 JDK 25 이상에서는 JDK 21 구현체보다 먼저 선택됩니다.
- `withAll`은 `Joiner.awaitAllSuccessfulOrThrow()`로 fail-fast scope를 엽니다.
- `withAny`는 `Joiner.anySuccessfulResultOrThrow()`로 첫 성공 결과를 반환하는 scope를 엽니다.
- `withSupervised`는 `Joiner.awaitAll()`로 성공/실패 subtask 결과를 함께 보존합니다.
- `joinUntil`은 이 모듈의 `interruptJoinUntil` bridge를 사용합니다. 여기서 사용하는 JDK 25 scope API에는 `joinUntil(Instant)`가 없기 때문입니다.
- 호출 간에 데몬 타이머 스레드를 공유하며 완료된 호출의 예약은 즉시 제거합니다. 외부 인터럽트는 인터럽트 상태를 보존하고 `InterruptedException`으로 전파합니다.
- `Instant.MAX`처럼 나노초 범위를 넘는 기한은 표현 가능한 최대 지연 시간으로 제한합니다.

## 테스트

```kotlin
class Jdk25VirtualThreadRuntimeTest {
    private val runtime = Jdk25VirtualThreadRuntime()

    @Test
    fun `should be supported on JDK 25+`() {
        runtime.isSupported() shouldBe true
        runtime.runtimeName shouldBe "jdk25"
        runtime.priority shouldBe 25
    }

    @Test
    fun `should have higher priority than JDK 21`() {
        val jdk21Priority = 21
        runtime.priority shouldBeGreaterThan jdk21Priority
    }

    @Test
    fun `should create virtual thread factory`() {
        val factory = runtime.threadFactory("test-")
        val thread = factory.newThread { }

        thread.isVirtual shouldBe true
        thread.name shouldStartWith "test-"
    }

    @Test
    fun `should create executor service`() {
        val executor = runtime.executorService()
        val future = executor.submit {
            Thread.currentThread().isVirtual
        }

        future.get() shouldBe true
    }
}
```

## JDK 버전 호환성

| JDK 버전    | 지원 여부 | 활성화 조건                           |
|-------------|-----------|---------------------------------------|
| JDK 17 이하 | ❌        | `isSupported()` returns `false`       |
| JDK 21      | ⚠️        | 클래스 버전 충돌 가능 (권장하지 않음) |
| JDK 25      | ✅        | 자동 활성화 (최우선 선택)             |

## 우선순위 기반 선택

ServiceLoader는 여러 구현체가 있을 경우, 우선순위가 높은 것을 선택합니다:

```kotlin
// JDK 25 환경에서 두 구현체가 모두 classpath에 있을 경우
VirtualThreads.runtimeName() // "jdk25" (priority 25 > 21)

// 우선순위 비교
Jdk25VirtualThreadRuntime.priority = 25  // ← 선택됨
Jdk21VirtualThreadRuntime.priority = 21
```

## 주의사항

### JDK 버전과 구현체 매칭

JDK 25 환경이 아닌 곳에서 이 모듈을 포함하면 불필요한 의존성이 추가됩니다.

```kotlin
// ✅ 올바른 사용 (JDK 25 환경)
dependencies {
    runtimeOnly("io.github.bluetape4k:bluetape4k-virtualthread-jdk25:$version")
}

// ⚠️ 권장하지 않음 (JDK 21 환경에서 JDK 25 모듈 포함)
// JDK 21에서는 isSupported()가 false를 반환하여 사용되지 않음
dependencies {
    runtimeOnly("io.github.bluetape4k:bluetape4k-virtualthread-jdk25:$version")
}
```

### 배포 전략

프로덕션 배포 시 런타임 JDK 버전에 맞는 구현체만 포함하세요:

```kotlin
// Gradle 조건부 의존성
dependencies {
    implementation("io.github.bluetape4k:bluetape4k-virtualthread-api:$version")

    if (JavaVersion.current() >= JavaVersion.VERSION_25) {
        runtimeOnly("io.github.bluetape4k:bluetape4k-virtualthread-jdk25:$version")
    } else {
        runtimeOnly("io.github.bluetape4k:bluetape4k-virtualthread-jdk21:$version")
    }
}
```

## 마이그레이션 가이드

### JDK 21에서 JDK 25로 업그레이드

```kotlin
// 1. build.gradle.kts 의존성 변경
dependencies {
    // runtimeOnly("io.github.bluetape4k:bluetape4k-virtualthread-jdk21:$version")
    runtimeOnly("io.github.bluetape4k:bluetape4k-virtualthread-jdk25:$version")
}

// 2. JDK 25 설치 및 JAVA_HOME 변경

// 3. 애플리케이션 재빌드 및 테스트
    // ./gradlew clean build

// 4. 런타임 확인
        VirtualThreads.runtimeName() // "jdk25"
```

코드 변경은 필요 없습니다! API 모듈을 사용하는 모든 코드는 그대로 동작합니다.

## 참고 자료

- [JEP 444: Virtual Threads](https://openjdk.org/jeps/444)
- [JEP 462: Structured Concurrency (Second Preview)](https://openjdk.org/jeps/462)
- [Java 25 Release Notes](https://www.oracle.com/java/technologies/javase/25-relnote-issues.html)
- [Project Loom](https://openjdk.org/projects/loom/)

## 실패와 생명주기 계약

throwIfFailed는 handler를 한 번 호출하고 원래 작업 실패를 전파합니다. handler의 별도 실패는 suppressed에 보존하며 원래 예외 자체를 다시 던진 경우 self-suppression을 추가하지 않습니다. JDK21과 JDK25에서 같은 계약 테스트를 실행합니다.

작업을 등록한 소유자는 `join()` 또는 `joinUntil(deadline)`이 정상 반환한 뒤 `throwIfFailed()`와 `result(mapper)`를 호출하세요.
JDK 25에서 `throwIfFailed()`는 기다리지 않으므로 작업이 진행 중이면 실패를 놓칠 수 있고, 이미 실패해도 원인 조회가 거부될 수 있습니다. `result(mapper)`는 직접 대기해 성공값(`null` 포함)이나 작업 실패를 저장합니다. 실패는 조회마다 다시 매핑하며 소유자 인터럽트는 즉시 전파합니다.

JDK 25에서 실제 대기는 한 번만 가능합니다. 정상 완료 또는 대기 중 시간 초과 후 다시 `join()`하면 `IllegalStateException`이 발생합니다.
공통 코드에서는 한 번만 대기하고, 성공적으로 대기를 마친 뒤 필요한 결과를 블록 안에서 읽으세요. 스코프가 닫히면 `fork`와 `join`은 허용되지 않습니다.

호출 시점에 기한이 지났어도 `joinUntil`은 결과가 결정됐거나 작업이 없으면 `join`과 같이 처리합니다. 실패 원인도 유지됩니다. 대기가 더 필요하면 즉시 `TimeoutException`을 던지며 이 경우에는 다시 대기할 수 있습니다.

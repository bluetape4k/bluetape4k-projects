# Module bluetape4k-virtualthread-api

[English](./README.md) | 한국어

Virtual Thread 기능을 JDK 버전에 독립적으로 사용할 수 있도록 추상화한 API 모듈입니다.

### 패키지 소유권

Java 21 호환 API 타입은
`io.bluetape4k.concurrent.virtualthread.api` 패키지에 배치합니다. Core 유틸리티는 `io.bluetape4k.concurrent.virtualthread`에 남겨 published
`core`와 `virtualthread-api` artifact가 같은 패키지를 공유하지 않도록 했습니다. `VirtualThreads`, `StructuredTaskScopes`, `TaskContext` 또는 scope 계약을 import하는 소비자는 import를 갱신하고 재컴파일해야 합니다. JDK runtime provider는 동일한 `.api` ServiceLoader 계약에 등록됩니다.

## 개요

Java 21부터 정식 도입된 Virtual Thread는 기존 Platform Thread에 비해 훨씬 가벼운 경량 스레드입니다. 이 모듈은 JDK 21과 JDK 25의 Virtual Thread 구현체를 ServiceLoader 패턴을 통해 런타임에 자동으로 선택하여 사용할 수 있도록 지원합니다.

## 주요 기능

### 1. VirtualThreads - 런타임 선택 및 Executor 생성

현재 JVM 런타임에 맞는 Virtual Thread 구현체를 자동으로 선택하여 사용합니다.

```kotlin
import io.bluetape4k.concurrent.virtualthread.api.VirtualThreads

// 현재 런타임 확인
val runtimeName = VirtualThreads.runtimeName() // "jdk21" 또는 "jdk25"

// Virtual Thread Factory 생성
val factory = VirtualThreads.threadFactory(prefix = "my-vt-")

// Virtual Thread ExecutorService 생성
val executor = VirtualThreads.executorService()
executor.submit {
    println("Running on virtual thread: ${Thread.currentThread()}")
}
```

### 2. VirtualThreadRuntime - 구현체 인터페이스

JDK별 Virtual Thread 구현체가 구현해야 하는 인터페이스입니다.

```kotlin
interface VirtualThreadRuntime {
    val runtimeName: String        // 구현체 이름 (예: "jdk21")
    val priority: Int               // 우선순위 (높을수록 우선 선택)

    fun isSupported(): Boolean      // 현재 런타임에서 사용 가능한지 확인
    fun threadFactory(prefix: String): ThreadFactory
    fun executorService(): ExecutorService
}
```

### 3. StructuredTaskScopes - 구조화된 동시성 (Structured Concurrency)

Java의 StructuredTaskScope API를 추상화하여 JDK 버전에 관계없이 사용할 수 있습니다.

#### API 선택 가이드

```
모든 서브태스크가 성공해야 하는가?
  └─ Yes → failFast { }       (첫 번째 실패 시 나머지를 즉시 취소)
첫 번째 성공 결과만 필요한가?
  └─ Yes → firstSuccess { }   (첫 번째 성공 시 나머지를 취소)
부분 실패를 허용하고 성공/실패를 나누어 수집해야 하는가?
  └─ Yes → supervised { }     (모든 태스크 완료까지 기다린 후 결과를 분리)
```

#### `failFast` — 전체 성공 보장

모든 서브태스크가 성공해야 하며, 하나라도 실패하면 나머지를 즉시 취소합니다.

```kotlin
import io.bluetape4k.concurrent.virtualthread.api.StructuredTaskScopes

val results = StructuredTaskScopes.failFast { scope ->
    val task1 = scope.fork { fetchUserData() }
    val task2 = scope.fork { fetchOrderData() }
    val task3 = scope.fork { fetchInventoryData() }

    scope.join().throwIfFailed()
    Triple(task1.get(), task2.get(), task3.get())
}
```

#### `firstSuccess` — 첫 번째 성공 반환

가장 먼저 성공한 서브태스크 결과를 반환하고, 나머지는 취소합니다.

```kotlin
val fastestResult = StructuredTaskScopes.firstSuccess<String> { scope ->
    scope.fork { fetchFromApi1() }
    scope.fork { fetchFromApi2() }
    scope.fork { fetchFromApi3() }

    scope.join().result { error -> RuntimeException("All APIs failed", error) }
}
```

#### `supervised` — 부분 실패 허용

모든 서브태스크를 완료까지 실행하며, 성공 결과와 실패 예외를 별도로 수집합니다.

```kotlin
val (successes, errors) = StructuredTaskScopes.supervised<String, Pair<List<String>, List<Throwable>>> { scope ->
    scope.fork { fetchFromPrimaryDb() }   // 성공 가능
    scope.fork { fetchFromReplicaDb() }   // 실패 가능
    scope.fork { fetchFromCacheDb() }     // 성공 가능
    scope.join()
    scope.successfulResults() to scope.failedExceptions()
}
// successes: 정상 완료된 태스크 결과 목록
// errors: 실패한 태스크 예외 목록
println("결과 ${successes.size}개 수집, 실패 ${errors.size}건")
```

`joinUntil` 데드라인 지정 — 모든 scope 타입 (`All`, `Any`, `Supervised`) 지원:

```kotlin
// Supervised scope — joinUntil로 데드라인 지정
StructuredTaskScopes.supervised<String, Unit> { scope ->
    scope.fork { longRunningTask() }
    scope.joinUntil(Instant.now().plusSeconds(5))  // 초과 시 TimeoutException
    val results = scope.successfulResults()
    val failures = scope.failedExceptions()
}

// failFast (all-scope) — 데드라인 + 실패 전파
StructuredTaskScopes.failFast { scope ->
    scope.fork { processA() }
    scope.fork { processB() }
    scope.joinUntil(Instant.now().plusSeconds(10))
        .throwIfFailed()
}

// firstSuccess (any-scope) — 가장 빠른 성공 + 데드라인
StructuredTaskScopes.firstSuccess<String> { scope ->
    scope.fork { slowTask() }
    scope.fork { fastTask() }
    scope.joinUntil(Instant.now().plusMillis(500))
        .result { RuntimeException("모든 작업 실패 또는 타임아웃", it) }
}
```

#### `getOrNull()` — 안전한 결과 접근

`StructuredSubtask.getOrNull()`은 `join()` 이전 호출 또는 실패/취소 상태에서 예외 대신 `null`을 반환합니다.

```kotlin
StructuredTaskScopes.failFast { scope ->
    val task = scope.fork { 42 }
    scope.join().throwIfFailed()
    task.getOrNull()   // 42 (SUCCESS 상태)
    // FAILED / UNAVAILABLE 상태에서는 null 반환
}
```

#### Deprecated API 마이그레이션

`all()`과 `any()`는 deprecated되었습니다. 다음과 같이 마이그레이션하세요:

| 기존                                | 신규                                    |
|-------------------------------------|-----------------------------------------|
| `StructuredTaskScopes.all(...) { }` | `StructuredTaskScopes.failFast { }`     |
| `StructuredTaskScopes.any(...) { }` | `StructuredTaskScopes.firstSuccess { }` |

## ServiceLoader 메커니즘

이 API 모듈은 `java.util.ServiceLoader`를 사용하여 JDK별 구현체를 동적으로 로드합니다.

### 구현체 등록

각 JDK 구현 모듈 (`jdk21`, `jdk25`)은 다음 파일들을 제공해야 합니다:

*META-INF/services/io.bluetape4k.concurrent.virtualthread.api.VirtualThreadRuntime*

```
io.bluetape4k.concurrent.virtualthread.jdk21.Jdk21VirtualThreadRuntime
```

*META-INF/services/io.bluetape4k.concurrent.virtualthread.api.StructuredTaskScopeProvider*

```
io.bluetape4k.concurrent.virtualthread.jdk21.Jdk21StructuredTaskScopeProvider
```

### 우선순위 기반 선택

- JDK 25 구현체: `priority = 25`
- JDK 21 구현체: `priority = 21`
- Platform Thread Fallback: `priority = Int.MIN_VALUE`

런타임에서 `isSupported()`가 `true`를 반환하는 구현체 중 우선순위가 가장 높은 것이 선택됩니다.

## 의존성

```kotlin
dependencies {
    implementation("io.github.bluetape4k:bluetape4k-virtualthread-api")

    // 런타임에 맞는 구현체 선택
    runtimeOnly("io.github.bluetape4k:bluetape4k-virtualthread-jdk21")  // JDK 21 사용 시
    // 또는
    runtimeOnly("io.github.bluetape4k:bluetape4k-virtualthread-jdk25")  // JDK 25 사용 시
}
```

## Fallback 메커니즘

적합한 Virtual Thread 구현체가 없는 경우 (예: JDK 17), 자동으로 Platform Thread 기반의 Fallback 구현체가 사용됩니다.

```kotlin
// JDK 17 환경에서 실행 시
VirtualThreads.runtimeName() // "platform-fallback"
VirtualThreads.executorService() // Executors.newCachedThreadPool() 반환
```

## 테스트

```kotlin
class VirtualThreadsTest {
    @Test
    fun `should select appropriate runtime`() {
        val runtime = VirtualThreads.runtime()
        println("Runtime: ${runtime.runtimeName}")

        runtime.isSupported() shouldBe true
    }

    @Test
    fun `should create virtual thread executor`() {
        val executor = VirtualThreads.executorService()
        val latch = CountDownLatch(10)

        repeat(10) {
            executor.submit {
                println("Task $it on ${Thread.currentThread()}")
                latch.countDown()
            }
        }

        latch.await(5, TimeUnit.SECONDS) shouldBe true
    }
}
```

## 클래스 다이어그램

![런타임 파사드, SPI 계약, StructuredTaskScope 계약, TaskContext 도우미를 보여주는 virtualthread-api 클래스 구조](../../docs/images/readme-diagrams/virtualthread-api-diagram-01.png)

## ServiceLoader 기반 런타임 선택 흐름

![lazy provider 발견, 지원 provider 필터링, 우선순위 정렬, fallback 위임을 보여주는 ServiceLoader 기반 런타임 선택 흐름](../../docs/images/readme-diagrams/virtualthread-api-diagram-02.png)

## 참고 자료

- [JEP 444: Virtual Threads (Java 21)](https://openjdk.org/jeps/444)
- [JEP 462: Structured Concurrency (Second Preview, Java 21)](https://openjdk.org/jeps/462)
- [Java ServiceLoader Documentation](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/ServiceLoader.html)

## 실패와 생명주기 계약

throwIfFailed는 handler를 한 번 호출하고 원래 작업 실패를 전파합니다. handler의 별도 실패는 suppressed에 보존하며 원래 예외 자체를 다시 던진 경우 self-suppression을 추가하지 않습니다. JDK21과 JDK25에서 같은 계약 테스트를 실행합니다.

작업을 등록한 소유자는 `join()` 또는 `joinUntil(deadline)`이 정상 반환한 뒤 `throwIfFailed()`와 `result(mapper)`를 호출하세요.
JDK 21에서는 두 메서드 모두 선행 대기 없이 호출하면 `IllegalStateException`이 발생합니다.
JDK 25에서 `throwIfFailed()`는 기다리지 않으므로 작업이 진행 중이면 실패를 놓칠 수 있고, 이미 실패해도 원인 조회가 거부될 수 있습니다. `result(mapper)`는 직접 대기해 성공값(`null` 포함)이나 작업 실패를 저장합니다. 실패는 조회마다 다시 매핑하며 소유자 인터럽트는 즉시 전파합니다.

JDK 21은 정상 완료 후나 대기 중 시간 초과 후에도 같은 스코프에서 다시 `join()`할 수 있습니다.
JDK 25에서 실제 대기는 한 번만 가능합니다. 정상 완료 또는 대기 중 시간 초과 후 다시 `join()`하면 `IllegalStateException`이 발생합니다.
공통 코드에서는 한 번만 대기하고, 성공적으로 대기를 마친 뒤 필요한 결과를 블록 안에서 읽으세요. 스코프가 닫히면 `fork`와 `join`은 허용되지 않습니다.

두 SPI 모두 지원되는 구현의 우선순위를 한 번씩 읽습니다. 조회에 실패한 구현만 제외하며 동점이면 발견 순서를 유지합니다. 남은 구현이 없으면 런타임은 `platform-fallback`을 사용하고 스코프 제공자 조회는 `IllegalStateException`을 던집니다.

호출 시점에 기한이 지났어도 `joinUntil`은 결과가 결정됐거나 작업이 없으면 `join`과 같이 처리합니다. 실패 원인도 유지됩니다. 대기가 더 필요하면 즉시 `TimeoutException`을 던지며 이 경우에는 다시 대기할 수 있습니다.

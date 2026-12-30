# Module `bluetape4k-coroutines`

[English](./README.md) | 한국어

`bluetape4k-coroutines`는 Bluetape4k 전체 모듈에서 사용되는 고수준 코루틴 유틸리티를 제공합니다.

주요 기능:

- `DeferredValue` 등 비동기 값 래퍼
- `Deferred` 조합 헬퍼
- `Flow` 확장 연산자
- 재사용 가능한 `CoroutineScope` 구현체
- 선택적 Reactor 컨텍스트 조회 헬퍼

## 아키텍처

### 모듈 구성 개요

![coroutines 모듈 구성 개요 다이어그램](../../docs/images/readme-diagrams/bluetape4k-coroutines-diagram-01.png)

---

### 클래스 다이어그램

![Coroutines 클래스 구조 다이어그램](../../docs/images/readme-diagrams/bluetape4k-coroutines-diagram-02.png)

---

### DeferredValue 사용 흐름

![DeferredValue eager async 사용 흐름 다이어그램](../../docs/images/readme-diagrams/bluetape4k-coroutines-sequence-01.png)

---

## 주요 기능

- **DeferredValue**: Eager 비동기 연산 래퍼, suspend (`await()`)와 블로킹 (`value`) 접근 모두 지원
- **Deferred 헬퍼**: `zip`, `awaitAny`, `awaitAnyAndCancelOthers`로 여러 `Deferred` 값 조합
- **Flow 확장**: 배치 처리, 윈도잉, 병렬 매핑, 스로틀링, 게이트 제어, 병합 등 풍부한 연산자
- **AsyncFlow**: `Deferred`를 내부적으로 활용한 순서 보장 비동기 변환
- **CoroutineScope 구현체**: Default, IO, ThreadPool, VirtualThread 디스패처용 즉시 사용 가능한 스코프
- **Reactor 컨텍스트 헬퍼**: 코루틴 내부에서 Reactor `Context` 값 읽기

## 사용 예시

### DeferredValue

하나의 eager 비동기 연산에 블로킹/suspend 양쪽 접근 경로가 필요할 때 `DeferredValue`를 사용합니다.

```kotlin
import io.bluetape4k.coroutines.deferredValueOf
import io.bluetape4k.coroutines.flatMap
import io.bluetape4k.coroutines.map
import kotlinx.coroutines.delay

val source = deferredValueOf {
    delay(100)
    21
}

val doubled = source.map { it * 2 }
val tripled = source.flatMap { deferredValueOf { it * 3 } }
```

동작 특성:

- `await()`는 코루틴 내부에서 권장되는 API
- `value`는 완료될 때까지 호출 스레드를 블록
- `map` / `flatMap`은 새 `DeferredValue` 인스턴스를 생성하며 소스를 변경하지 않음
- 같은 결과를 내는 작업도 서로 다른 인스턴스라면 동등하지 않습니다. 결과를 비교할 때는 `first.await() == second.await()`를 사용합니다.

### Deferred 헬퍼

일반 `Deferred`용 헬퍼는 `io.bluetape4k.coroutines.support`에 있습니다.

```kotlin
import io.bluetape4k.coroutines.support.awaitAny
import io.bluetape4k.coroutines.support.awaitAnyAndCancelOthers
import io.bluetape4k.coroutines.support.zip
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

suspend fun deferredExample() = coroutineScope {
    val user = async { delay(20); "john" }
    val age = async { delay(10); 30 }

    val combined = zip(user, age) { name, years -> "$name:$years" }.await()
    val firstFinished = awaitAny(user, age)
    val winner = listOf(user, age).awaitAnyAndCancelOthers()

    Triple(combined, firstFinished, winner)
}
```

동작 특성:

- `awaitAny(...)`는 가장 먼저 완료된 결과를 반환하거나 예외를 다시 던짐
- `awaitAnyAndCancelOthers()`는 승자가 실패 또는 취소될 때 나머지도 취소
- 부모 coroutine 취소는 즉시 다시 던지며, child `Deferred` 자체 취소만 승자 결과로 취급
- `map`, `mapAll`, `concatMap`은 기존 `Deferred`로부터 새로운 `Deferred` 값을 파생

### Flow 확장

Flow 연산자는 `io.bluetape4k.coroutines.flow.extensions`에 있습니다.

업스트림 순서를 유지하면서 비동기 처리가 필요한 경우 `io.bluetape4k.coroutines.flow.async`를 사용합니다.

```kotlin
import io.bluetape4k.coroutines.flow.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.toList

suspend fun orderedAsync() =
    (1..4).asFlow()
        .async(Dispatchers.IO) { it * 100 }
        .toList()
```

```kotlin
import io.bluetape4k.coroutines.flow.extensions.chunked
import io.bluetape4k.coroutines.flow.extensions.mapParallel
import io.bluetape4k.coroutines.flow.extensions.windowed
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.toList

suspend fun flowExample() {
    val chunks = (1..9).asFlow().chunked(3).toList()
    val windows = (1..5).asFlow().windowed(size = 3, step = 1).toList()
    val mapped = (1..4).asFlow().mapParallel(parallelism = 2) { it * 10 }.toList()
}
```

주요 진입점:

- `chunked`, `windowed`, `sliding`
- `mapParallel`
- `bufferUntilChanged`
- `takeUntil`, `skipUntil`
- `amb`, `race`, `withLatestFrom`
- `groupBy`, `publish`, `replay`

#### 단일 구독자의 대기열 제한

`UnicastSubject<Int>(capacity = 64)`와 `UnicastWorkSubject<Int>(capacity = 64)`는
처리 중인 값을 제외하고 최대 64개를 보관합니다. 용량을 생략하면 기존처럼 무제한입니다.
구독 전에도 큐가 차면 `emit`이 대기하므로 큐가 차기 전에 별도 코루틴에서 수집을 시작하세요.
수락한 순서대로 전달하며 동시 생산자 간 수락 순서는 보장하지 않습니다.

용량을 지정하면 완료나 오류가 발생했을 때 대기 중인 발행과 이후 발행은
`ClosedSendChannelException`으로 실패합니다. 이미 수락한 값은 종료 전에 전달합니다.
일반 구독자를 취소하면 큐를 비우고 발행을 거부합니다. 작업형은 큐를 유지하고
다음 구독자가 소비하거나 종료 신호가 올 때까지 기다립니다.

#### Flow를 Map으로 수집하기

키가 유일해야 하면 `associateByUnique`를 사용합니다. 중복 키를 만나면 즉시 실패합니다.
같은 키의 값을 누적하려면 `associateByMerging`을 사용합니다. `toMapBounded`는 고유 키 개수만 제한하고 기존 키의 값은 계속 갱신합니다. 세 연산자는 상류가 정상 종료될 때 결과를 반환합니다.

```kotlin
import io.bluetape4k.coroutines.flow.extensions.associateByMerging
import io.bluetape4k.coroutines.flow.extensions.associateByUnique
import io.bluetape4k.coroutines.flow.extensions.toMapBounded
import kotlinx.coroutines.flow.flowOf

suspend fun collectSales() {
    val byId = flowOf("A", "BB").associateByUnique { it.length }
    val sales = flowOf("A" to 2, "B" to 4, "A" to 3)
    val totals = sales.associateByMerging({ it.first }, { it.second }) { sum, amount -> sum + amount }
    val latest = sales.toMapBounded(maxKeys = 2)
    check(byId[1] == "A" && totals["A"] == 5 && latest["A"] == 3)
}
```

#### 채널 수집 상한과 첫 구독 초기화

`consumeToListBounded`는 상한에 도달하면 종료 또는 초과 원소 한 건을 기다립니다. 초과하면 실패하고 채널을 취소하므로 다른 수신자와 공유하지 마세요.

`onFirstSubscription`은 구독자가 등록된 뒤 초기화합니다. 동시 구독자는 초기화가 끝난 후 최신 상태를 받습니다. 실패하거나 취소되면 대기 중인 구독자나 다음 구독자가 재시도합니다. 성공한 초기화는 반환된 인스턴스마다 한 번만 실행됩니다.

```kotlin
import io.bluetape4k.coroutines.flow.extensions.onFirstSubscription
import io.bluetape4k.coroutines.support.consumeToListBounded
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

suspend fun loadEvents(channel: ReceiveChannel<String>) {
    val events = channel.consumeToListBounded(maxSize = 100)
    val count = MutableStateFlow(0)
    val state = count.onFirstSubscription { count.value = events.size }
    check(state.first() == events.size)
}
```

#### Rx/Reactor 스타일 대응 (선택한 계약)

표준 Flow 연산자가 이미 제공하는 기능은 중복 wrapper를 만들지 않고, 호출자에게 필요한 경계·취소 계약만 추가합니다.

```kotlin
import io.bluetape4k.coroutines.flow.extensions.bufferTimeout
import io.bluetape4k.coroutines.flow.extensions.concatMapEager
import io.bluetape4k.coroutines.flow.extensions.timeoutOrFallback
import io.bluetape4k.coroutines.flow.extensions.windowTimeout
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

suspend fun parityExample(source: kotlinx.coroutines.flow.Flow<Int>) {
    val batches = source.bufferTimeout(maxSize = 100, timeout = 1.seconds).toList()
    val windows = source.windowTimeout(maxSize = 100, timeout = 1.seconds).toList()
    val cached = flowOf(0)
    val recovered = source.timeoutOrFallback(500.milliseconds, fallback = cached).toList()
    val ordered = source.concatMapEager(maxConcurrency = 4, bufferCapacity = 8) { value ->
        flowOf(value * 2)
    }.toList()
    check(batches.isNotEmpty() || windows.isNotEmpty() || recovered.isNotEmpty() || ordered.isNotEmpty())
}
```

정상 완료 시 비어 있지 않은 마지막 batch/window를 한 번 방출하며, upstream 실패 시 진행 중인 부분 값은 버립니다. `windowTimeout`은 반복 수집 가능한 cold snapshot을 방출하고, `timeoutOrFallback`은 upstream cleanup 완료 후에만 fallback을 한 번 수집합니다. `CancellationException`은 계속 취소로 전달되며, bounded `concatMapEager`는 source 순서를 유지하면서
`bufferCapacity`에서 inner producer를 suspend합니다. `switchMap`, `buffer`,
`conflate`, `combine`, `zip`, `retryWhen`은 표준 Flow 연산자를 사용합니다. delay-error와 명시적 overflow 정책은 [후속 이슈 #1300](https://github.com/bluetape4k/bluetape4k-projects/issues/1300)에서 다루며, 현재 계약·호출자 근거·재개 조건은 [Flow 연산자 정책 매트릭스](../../docs/flow-operator-policy-matrix.md)에 기록합니다.

#### 마지막 N개 선택과 제외

`takeLast(count)`는 마지막 `count`개를 보관하고 정상 완료 뒤 원래 순서로 방출합니다. `dropLast(count)`는 RxJava/Reactor `skipLast`에 대응하는 Kotlin식 이름이며, `count`개만큼 지연해서 앞부분을 순차 방출합니다. 최근 이벤트 요약을 제한된 메모리로 만들거나 개수가 정해진 후행 데이터를 제외할 때 사용합니다.

```kotlin
import io.bluetape4k.coroutines.flow.extensions.takeLast
import io.bluetape4k.coroutines.flow.extensions.dropLast
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList

suspend fun suffixExample() {
    check(flowOf(1, 2, 3, 4).takeLast(2).toList() == listOf(3, 4))
    check(flowOf(1, 2, 3, 4).dropLast(2).toList() == listOf(1, 2))
}
```

두 연산자는 null을 지원하고 음수 count를 호출 즉시 거부합니다. 수집마다 최대 `count`개를 보관하며 해당 크기의 배열을 미리 할당하지 않습니다. 실패와 취소는 보관 중인 마지막 요소를 방출하지 않고 그대로 전파합니다.
`takeLast(0)`도 upstream을 수집하여 완료와 오류를 관찰하며,
`dropLast(0)`은 원본 Flow를 반환합니다. 무한 upstream에서 `takeLast`는 방출하지 않습니다. 순차 처리와 suspension 기반 backpressure를 유지하며 Reactive Streams demand나 overflow 정책을 추가하지 않습니다.

### Subject

Subject 구현체는 producer와 collector를 연결하는 hot `Flow` 브릿지입니다.

```kotlin
import io.bluetape4k.coroutines.flow.extensions.subject.BehaviorSubject
import io.bluetape4k.coroutines.flow.extensions.subject.PublishSubject
import io.bluetape4k.coroutines.flow.extensions.subject.awaitCollector
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch

suspend fun subjectExample() = coroutineScope {
    val latest = BehaviorSubject(0)
    latest.emit(1)
    latest.complete()

    val events = PublishSubject<Int>()
    val collected = mutableListOf<Int>()
    val job = launch { events.take(2).toList(collected) }
    events.awaitCollector()
    events.emit(10)
    events.emit(20)
    job.join()
}
```

동작 특성:

- `BehaviorSubject`는 최신 값을 저장하고 새 collector에게 재생
- `PublishSubject`는 과거 값을 재생하지 않고 현재 collector에게만 전달
- `emit`, `emitError`, `complete`는 이미 제거된 collector의 취소는 무시하되 caller coroutine 취소는 보존

### CoroutineScope 구현체

```kotlin
import io.bluetape4k.coroutines.DefaultCoroutineScope
import io.bluetape4k.coroutines.IoCoroutineScope
import io.bluetape4k.coroutines.ThreadPoolCoroutineScope
import io.bluetape4k.coroutines.VirtualThreadCoroutineScope

val defaultScope = DefaultCoroutineScope()
val ioScope = IoCoroutineScope()
val poolScope = ThreadPoolCoroutineScope(poolSize = 4, name = "worker")
val vtScope = VirtualThreadCoroutineScope()
```

- `DefaultCoroutineScope`: `Dispatchers.Default + SupervisorJob`
- `IoCoroutineScope`: `Dispatchers.IO + SupervisorJob`
- `ThreadPoolCoroutineScope`: 고정 크기 풀, 명시적 `close()` 필요
- `VirtualThreadCoroutineScope`: 가상 스레드 디스패처 기반 스코프

### 상대 시간 기반 코루틴 timeout

`SuspendLazy.getUntil` / `getUntilOrNull`, `Deferred.awaitUntil` / `awaitUntilOrNull`, `Job.joinUntil`은 상대 `kotlin.time.Duration`을 받습니다. `Deferred` 헬퍼의 기본 제한 시간은 5초입니다. 예외형 함수는 코루틴 timeout을 `TimeoutCancellationException`으로 전달하고, nullable 함수는 `null`을 반환합니다. 실제 nullable 결과와 timeout은 반환값만으로 구분할 수 없습니다. timeout은 waiter를 종료하며 `SuspendLazy.cancel()`을 호출하지 않습니다. waiter 취소가 초기화 작업까지 전파되는지는 각 `SuspendLazy` 구현의 `invoke()` 실행 방식에 따릅니다. `Deferred`와 `Job` 헬퍼는 원본 작업을 소유자에게 맡깁니다.

`SuspendLazy.cancel()`은 해당 지연 값이 생성해 소유하는 timeout 초기화 작업의 취소를 요청합니다. 작업이 아직 없거나 구현체가 기본 메서드를 사용하면 아무 동작도 하지 않습니다. `suspendBlockingLazy`의 일반 `invoke()`는 설정한 context에서 initializer를 실행하고, timeout getter는 시도별 worker를 `Dispatchers.IO`에서 실행합니다. 따라서 설정 dispatcher가 waiter와 같은 단일 스레드를 공유해도 timeout 반환이 막히지 않습니다. waiter의 timeout이나 취소는 worker를 취소하지 않으며, `SuspendLazy.cancel()`은 생성된 worker를 취소하고 thread interrupt를 보냅니다. interrupt에 응답하지 않는 코드는 계속 실행될 수 있습니다.

설정 context에 `Job`이 있으면 시도별 `SupervisorJob`이 그 작업에 연결되고 initializer가 끝나면 정리됩니다. 일반 `invoke()`는 설정 context를 적용합니다. 설정 context에 `Job`이 없으면 호출자 coroutine의 취소를 따르고, `Job`이 있으면 `withContext`가 설정한 `Job`을 사용합니다. 다른 initializer가 끝나기를 기다리는 direct `invoke()`는 대기 coroutine을 취소하면 바로 취소됩니다.

timeout worker는 `suspendBlockingLazy` 생성 시 전달한 `CoroutineContext`에서 `Job`을 제외한 요소를 사용하며, 첫 waiter와 이후 waiter의 요소는 받지 않습니다. dispatcher는 `Dispatchers.IO`로 바꾸고, 설정한 `Job`은 lazy 소유 `SupervisorJob`의 parent로 둡니다. 설정 context의 `ThreadContextElement`는 공유 worker context에 포함됩니다. 초기화가 waiter의 timeout 뒤에도 계속될 수 있으므로, lazy 값의 전체 초기화 수명에 맞는 요소만 설정해야 합니다. `suspendBlockingLazyIO`의 timeout worker에는 추가 context 요소가 없으며 호출자의 context 요소를 상속하지 않습니다.

```kotlin
import io.bluetape4k.coroutines.suspendBlockingLazy
import io.bluetape4k.coroutines.support.awaitUntil
import io.bluetape4k.coroutines.support.awaitUntilOrNull
import io.bluetape4k.coroutines.support.joinUntil
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlin.time.Duration.Companion.seconds

suspend fun boundedWaitExample() {
    val lazyValue = suspendBlockingLazy { 42 }
    val lazyResult: Int = lazyValue.getUntil(5.seconds)

    val deferred = CompletableDeferred(42)
    val result: Int = deferred.awaitUntil() // 기본 제한 시간은 5초
    val optional: Int? = deferred.awaitUntilOrNull(5.seconds)

    val completedJob = Job().apply { complete() }
    completedJob.joinUntil(5.seconds)
}
```

기존 `Future.awaitUntil` 계열은 timeout 또는 호출자 취소 뒤에도 완료되지 않은 future에 `cancel(false)`를 최선 노력으로 요청합니다. 신규 `Deferred` 및 `Job` 헬퍼는 waiter만 종료하며, 원본 작업의 취소 여부는 소유자가 결정합니다.

### 구조화된 동시성 — StructuredTaskScope 브릿지

`StructuredConcurrency.kt`는 JDK `StructuredTaskScope`(가상 스레드 구조화된 동시성)와 Kotlin Coroutines를 연결하며, `Dispatchers.VT`에서 실행되는 DSL 스타일 suspend 함수를 제공합니다.

#### suspend 진입점

| 함수                            | 동작                                                 | 내부 구현                           |
|---------------------------------|------------------------------------------------------|-------------------------------------|
| `taskScope { }`                 | Fail-fast: 첫 실패 시 나머지 subtask 즉시 중단       | `StructuredTaskScopes.failFast`     |
| `failFastTaskScope { }`         | `taskScope`의 의도 명확 별칭                         | `StructuredTaskScopes.failFast`     |
| `firstSuccessTaskScope<T> { }`  | First-success: 가장 빠른 성공 결과 반환, 나머지 취소 | `StructuredTaskScopes.firstSuccess` |
| `supervisedTaskScope<T, R> { }` | Supervised: 모든 subtask 실행, 부분 실패 허용        | `StructuredTaskScopes.supervised`   |

#### async (비동기) 진입점

| 함수                                                | 반환값        | 용도                               |
|-----------------------------------------------------|---------------|------------------------------------|
| `CoroutineScope.asyncTaskScope { }`                 | `Deferred<T>` | `awaitAll`로 병렬 fail-fast scope  |
| `CoroutineScope.asyncSupervisedTaskScope<T, R> { }` | `Deferred<R>` | `awaitAll`로 병렬 supervised scope |

블록 내부에서 `this`가 scope이므로 `fork { }`, `join()`, `throwIfFailed()`, `results()` 등을 직접 호출합니다.

```kotlin
import io.bluetape4k.coroutines.taskScope
import io.bluetape4k.coroutines.firstSuccessTaskScope
import io.bluetape4k.coroutines.supervisedTaskScope
import io.bluetape4k.coroutines.asyncTaskScope

// Fail-fast: 모든 subtask 성공 필요
val sum = taskScope {
    val a = fork { fetchA() }
    val b = fork { fetchB() }
    join().throwIfFailed()
    a.get() + b.get()
}

// First-success: 가장 빠른 소스 선택
val result = firstSuccessTaskScope<String> {
    fork { fetchFromPrimary() }
    fork { fetchFromFallback() }
    join().result { IllegalStateException("모든 소스 실패") }
}

// Supervised: 부분 실패 허용
val allResults = supervisedTaskScope<Int, List<Result<Int>>> {
    fork { 1 }
    fork { throw RuntimeException("subtask 실패") }
    fork { 3 }
    join()
    results()
}
// allResults.filter { it.isSuccess }.map { it.getOrThrow() } == [1, 3]

// Async: 병렬 fail-fast scope
val d1 = asyncTaskScope { val t = fork { fetchA() }; join().throwIfFailed(); t.get() }
val d2 = asyncTaskScope { val t = fork { fetchB() }; join().throwIfFailed(); t.get() }
val (r1, r2) = awaitAll(d1, d2)
```

동작 특성:

- 모든 suspend 변형은 `withContext(Dispatchers.VT)` 내에서 실행 — blocking `join()`이 가상 스레드로 오프로드됨
- `async` 변형은 즉시 `Deferred<T>`를 반환하며 백그라운드에서 실행; 실패를 테스트할 때는 `supervisorScope { }`로 격리 필요
- `joinUntil(deadline)`은 절대 시각인 `Instant` deadline을 받고 초과 시 `TimeoutException`을 던집니다. 상대 시간인 `Job.joinUntil(Duration)`과는 다른 API이며, 후자는 timeout을 코루틴 취소로 전달합니다.

### Reactor 컨텍스트 헬퍼

Reactor 전용 헬퍼는 `io.bluetape4k.coroutines.reactor`에 있습니다.

```kotlin
import io.bluetape4k.coroutines.reactor.currentReactiveContext
import io.bluetape4k.coroutines.reactor.getOrNull

suspend fun traceId(): String? =
    currentReactiveContext()?.getOrNull("traceId")
```

이 API들은 Reactor `Context`를 읽습니다. Reactor 퍼블리셔를 생성하거나 `Flow`/`Mono`/`Flux`를 브릿지하지 않습니다.

## Flow 연산자 다이어그램

### 1. Flow 확장 함수 카테고리 개요

![1. Flow 확장 함수 카테고리 개요 다이어그램](../../docs/images/readme-diagrams/bluetape4k-coroutines-diagram-03.png)

---

### 2. `chunked(n)` — 고정 크기 청크

입력 요소를 `n`개씩 묶어 `List`로 방출합니다. 마지막 불완전 청크도 방출 (`partialWindow=true` 기본값).

![2. chunked (n) 고정 크기 청크 생성 흐름 다이어그램](../../docs/images/readme-diagrams/bluetape4k-coroutines-sequence-02.png)

---

### 3. `windowed(size, step)` — 슬라이딩 윈도우

`size` 크기 윈도우를 `step`씩 이동하며 방출합니다.

![3. windowed (size, step) 슬라이딩 윈도우 흐름 다이어그램](../../docs/images/readme-diagrams/bluetape4k-coroutines-sequence-03.png)

---

### 4. `sliding(n)` / `bufferedSliding(n)` — 1칸씩 이동하는 윈도우

`sliding`은 `windowed(size, step=1)`과 동일합니다. `bufferedSliding`은 버퍼를 유지하며 매 요소마다 스냅샷을 방출합니다.

![4. sliding (n) 및 bufferedSliding (n) 1칸 이동 윈도우 다이어그램](../../docs/images/readme-diagrams/bluetape4k-coroutines-sequence-04.png)

---

### 5. `mapParallel(parallelism)` — 병렬 변환

`parallelism` 수만큼 동시에 변환 함수를 실행합니다. 결과 순서는 보장되지 않습니다.

> **성능 개선 (
2026-04-21)**: `FlowParallel`과 `FlowSequential`을 레일별 `Channel` 버퍼와 `select` 기반 fan-in으로 재설계했습니다. 벤치마크 결과 전체 병렬 연산자 처리량이
> **geomean +32.7%** 향상되었으며, `mapParallel`은 최대 **+506%** 성능이 개선되었습니다. `AsyncFlow`도 `LazyDeferred` 원자 래퍼 제거로 성능이 향상되었습니다.

![5. mapParallel (parallelism) 병렬 변환 흐름 다이어그램](../../docs/images/readme-diagrams/bluetape4k-coroutines-sequence-05.png)

---

### 6. `concatMapEager { }` — 순서 보장 eager 병렬 수집

inner Flow를 즉시 (eager) 동시 실행하되, **출력은 source 순서**를 유지합니다.

기본 `concatMapEager`와 `concatArrayEager`는 모든 내부 Flow를 미리 시작하고 각각 최대 64개 값을 버퍼링합니다. 작업 수도 제한하려면 `concatMapEager(maxConcurrency = 4, bufferCapacity = 8)`을 사용하세요. 앞선 결과를 기다리는 채널도 4개 한도에 포함됩니다.

![6. concatMapEager eager 병렬 수집과 순서 보장 방출 다이어그램](../../docs/images/readme-diagrams/bluetape4k-coroutines-sequence-06.png)

---

### 7. `bufferingDebounce(timeout)` — 디바운스 배치

`timeout` 동안 들어온 값을 버퍼링해 한 번에 `List`로 방출합니다. 연속 입력이 오면 타임아웃을 갱신합니다.

![7. bufferingDebounce (timeout) 디바운스 배치 흐름 다이어그램](../../docs/images/readme-diagrams/bluetape4k-coroutines-sequence-07.png)

---

### 8. `throttleLeading` / `throttleTrailing` / `throttleBoth` — Throttle

고정 윈도우 내에서 첫 요소 (leading), 마지막 요소 (trailing), 또는 둘 다 (both)를 방출합니다.

![8. throttleLeading, throttleTrailing, throttleBoth 윈도우 방출 정책 다이어그램](../../docs/images/readme-diagrams/bluetape4k-coroutines-sequence-08.png)

---

### 9. `takeUntil(notifier)` / `skipUntil(notifier)` — 게이트 제어

`takeUntil`은 notifier가 값을 내기 전까지만 source 값을 통과시키고, `skipUntil`은 notifier가 값을 낸 뒤부터 source 값을 통과시킵니다.

![9. takeUntil (notifier) 및 skipUntil (notifier) 게이트 제어 다이어그램](../../docs/images/readme-diagrams/bluetape4k-coroutines-sequence-09.png)

---

### 10. `merge(flows)` — 비순서 병합

여러 Flow를 동시 수집해 도착 순서대로 방출합니다.

기본 공유 버퍼는 64개입니다. 가득 차면 생산자가 대기합니다. 내부 Flow의 자체 취소는 eager concat과 merge 모두 형제 작업을 취소하고 원인을 전달합니다.

![10. merge (flows) 동시 수집과 도착 순서 병합 다이어그램](../../docs/images/readme-diagrams/bluetape4k-coroutines-sequence-10.png)

---

### 11. `pairwise()` / `zipWithNext()` — 인접 쌍

인접한 두 요소를 `Pair`로 묶거나 변환 함수를 적용합니다. `zipWithNext`는 `pairwise`의 별칭입니다.

![11. pairwise () 및 zipWithNext () 인접 쌍 생성 다이어그램](../../docs/images/readme-diagrams/bluetape4k-coroutines-sequence-11.png)

---

### 12. `scanWith(initial) { }` — 지연 scan seed

collect 시점에 `initialSupplier`를 호출해 초기값을 생성한 뒤 누적 결과를 방출합니다.

![12. scanWith (initial) collect 시점 seed 생성과 누적 방출 다이어그램](../../docs/images/readme-diagrams/bluetape4k-coroutines-sequence-12.png)

---

### 13. `AsyncFlow` — 순서 보장 비동기 결과

각 요소를 `Deferred`로 비동기 시작하지만, **결과 방출 순서는 입력 순서를 유지**합니다. `mapParallel`과 달리 순서가 보장됩니다.

![13. AsyncFlow LazyDeferred 시작과 입력 순서 방출 다이어그램](../../docs/images/readme-diagrams/bluetape4k-coroutines-sequence-13.png)

---

## 대표 테스트

- `src/test/kotlin/io/bluetape4k/coroutines/DeferredValueTest.kt`
- `src/test/kotlin/io/bluetape4k/coroutines/support/DeferredSupportTest.kt`
- `src/test/kotlin/io/bluetape4k/coroutines/flow/extensions/MapParallelTest.kt`

모듈 테스트 실행:

```bash
./gradlew :bluetape4k-coroutines:test
```

## 설치

```kotlin
dependencies {
    implementation("io.github.bluetape4k:bluetape4k-coroutines:${version}")
}
```

선택적 통합:

- Reactor 헬퍼는 `reactor-core`와 `kotlinx-coroutines-reactor` 필요
- 가상 스레드 스코프는 가상 스레드를 지원하는 런타임 필요

# R2DBC 동적 tenant connection pool registry 설계

## 문제와 목표

`TenantConnectionPoolRegistry`는 생성 시점의 map 복사본만 보관하므로,
실행 중 tenant database를 추가하거나 교체하려면 애플리케이션을 재시작해야
합니다. 현재 API는 raw `ConnectionPool`을 반환하고 `close()`가 lifecycle을
소유하지만, 동적 route를 추가하면서 기존 pool 사용과 retire 시점을 함께
관리할 계약은 없습니다.

이 설계는 [Issue #1954](https://github.com/bluetape4k/bluetape4k-projects/issues/1954)의
동적 registry를 기존 static API와 분리해 추가합니다. 목표는 다음과 같습니다.

- 실행 중 `register`·`replace`·`unregister`를 원자적으로 수행한다.
- 새 lookup을 차단한 뒤에도 기존 사용이 끝날 때까지 소유 pool을 유지한다.
- pool identity가 여러 tenant route에 공유되어도 `dispose`를 정확히 한 번만
  호출한다.
- `close()`와 route 갱신의 경합을 fail-closed로 처리한다.
- 기존 `TenantConnectionFactoryRegistry`와 `TenantConnectionPoolRegistry`의
  public API, ABI, unknown-key 예외 동작을 변경하지 않는다.

## 현재 근거와 경계

- static pool registry는
  [`TenantConnectionRegistry.kt`](../../../data/r2dbc/src/main/kotlin/io/bluetape4k/r2dbc/pool/TenantConnectionRegistry.kt)의
  `TenantConnectionPoolRegistry`에 구현되어 있다.
- static registry는 생성 시점 `Map` 복사본, identity 기반 중복 pool 제거, close 후
  `IllegalStateException`, 실패 집계와 `closeSuspending()` 계약을 이미 제공한다.
- `r2dbc-pool 1.0.2.RELEASE`의 `ConnectionPool.disposeLater()`는 pool shutdown을
  비동기 signal로 제공하지만, registry가 raw pool 사용 범위를 추적하지는 않는다.
- tenant parsing, request context, 인증·인가, pool 생성, transaction과
  framework lifecycle callback은 caller 책임이다.
- mutation caller는 canonical tenant key를 만든 뒤 인증·인가와 route ownership을
  먼저 검증해야 한다. 동일 pool alias는 같은 isolation domain임을 caller가
  명시적으로 보장한 경우에만 허용한다.
- 이 변경은 새 dependency, module 이동, Spring adapter, routing framework
  타입을 추가하지 않는다.

## 선택지와 결정

### 선택지 A — 기존 static registry를 mutable하게 확장

기존 `get(key): ConnectionPool`을 유지한 채 내부 map만 변경한다. 호출자는
lookup 뒤 pool을 계속 사용할 수 있으므로 `unregister`가 언제 dispose해도
안전한 in-flight 경계를 만들 수 없다. 기존 ABI의 의미도 바뀌므로 거부한다.

### 선택지 B — callback-only scoped API

`withPool(key) { pool -> ... }`만 노출해 callback 반환 시 lease를 닫는다. 동기
사용에는 간단하지만 Reactor `Publisher`나 callback 밖으로 이어지는 coroutine
작업의 수명을 표현하기 어렵고, 호출자가 lease를 직접 관리할 수 없다.

### 선택지 C — 별도 dynamic registry와 explicit lease (채택)

`DynamicTenantConnectionPoolRegistry`를 새 public API로 추가하고,
`acquire(key)`가 `TenantConnectionPoolLease`를 반환한다. lease가 살아 있는
동안 route 교체·해제된 pool을 dispose하지 않으며, `withPool`은 suspend
callback에서 lease를 자동으로 닫는 convenience API로 제공한다. Reactor나
복합 비동기 작업은 lease를 직접 보유하고 완료 후 `close()`할 수 있다.

이 선택지는 기존 static API의 의미를 보존하면서 in-flight 경계를 호출자에게
명시하고, route 수명과 pool 수명을 분리한다.

## 공개 계약

### 정확한 Kotlin API

구현은 다음 public signature를 기준으로 한다. 모든 public generic key는
`K : Any`이며, `null` key는 허용하지 않는다.
예시의 `Duration`과 `30.seconds`는 `kotlin.time` 타입·확장이다.

```kotlin
public enum class TenantConnectionPoolOwnership { OWNED, BORROWED }

public interface TenantConnectionPoolEntry {
  public val ownership: TenantConnectionPoolOwnership
  public companion object {
    public fun owned(pool: ConnectionPool): TenantConnectionPoolEntry
    public fun borrowed(pool: ConnectionPool): TenantConnectionPoolEntry
  }
}

public interface TenantConnectionPoolLease : AutoCloseable {
  public val connectionFactory: ConnectionFactory
  public override fun close()
  public suspend fun closeSuspending()
}

public enum class TenantConnectionPoolRetirementState {
  DRAINING, DISPOSAL_SCHEDULED, COMPLETED, FAILED,
}

public enum class TenantConnectionPoolRetirementFailureKind {
  NONE, DISPOSE, RESERVATION, TIMEOUT, FATAL,
}

public enum class DynamicTenantConnectionPoolRegistryState { OPEN, CLOSING, CLOSED }

public class TenantConnectionPoolRetirement {
  public val id: Long
  public val generation: Long
  public fun diagnostics(): TenantConnectionPoolRetirementDiagnostics
  public fun awaitBlocking()
  public fun awaitBlocking(timeout: Duration)
  public suspend fun await()
  public suspend fun await(timeout: Duration)
}

public data class TenantConnectionPoolRetirementDiagnostics(
  public val id: Long,
  public val generation: Long,
  public val state: TenantConnectionPoolRetirementState,
  public val failureKind: TenantConnectionPoolRetirementFailureKind,
  public val activeLeases: Int,
  public val age: Duration,
)

public class DynamicTenantConnectionPoolRegistry<K : Any> : AutoCloseable {
  public constructor()
  public constructor(initialEntries: Map<K, TenantConnectionPoolEntry>)
  public constructor(
    initialEntries: Map<K, TenantConnectionPoolEntry>,
    limits: DynamicTenantConnectionPoolRegistryLimits,
  )
  public val keys: Set<K>
  public fun diagnostics(): DynamicTenantConnectionPoolRegistryDiagnostics
  public fun generation(key: K): Long
  public fun register(key: K, entry: TenantConnectionPoolEntry)
  public fun replace(key: K, entry: TenantConnectionPoolEntry): TenantConnectionPoolRetirement
  public fun replace(
    key: K,
    expectedGeneration: Long,
    entry: TenantConnectionPoolEntry,
  ): TenantConnectionPoolRetirement
  public fun unregister(key: K): TenantConnectionPoolRetirement?
  public fun acquire(key: K): TenantConnectionPoolLease
  public suspend fun <R> withPool(
    key: K,
    block: suspend (ConnectionFactory) -> R,
  ): R
  public override fun close()
  public suspend fun closeSuspending()
}

public data class DynamicTenantConnectionPoolRegistryDiagnostics(
  public val id: Long,
  public val state: DynamicTenantConnectionPoolRegistryState,
  public val activeRetirements: Int,
  public val failedRetirements: Int,
)

public data class DynamicTenantConnectionPoolRegistryLimits(
  public val maxRoutes: Int = 1024,
  public val maxRetiredGenerations: Int = 1024,
  public val allowSharedPool: Boolean = false,
  public val closeTimeout: Duration = 30.seconds,
)
```

`TenantConnectionPoolEntry`의 구현체와 pool 보관 필드는 private로
컴파일하며 public/JVM getter를 제공하지 않는다. entry는 등록 후 raw
`ConnectionPool`을 다시 노출하지 않는다. lease와 `withPool`은 pool을 감싼 delegating `ConnectionFactory`
wrapper만 노출하므로 downcast로 `dispose()` 권한을 우회할 수 없다. wrapper는
`create()`만 위임하고 `ConnectionPool` 타입을 구현하지 않는다. registry와 pool을 만드는 trusted
control plane만 `owned`/`borrowed` entry factory와 mutation API를 사용해야 하며,
요청 경로·플러그인·tenant 입력에 직접 노출하지 않는다.

retirement 진단은 opaque `id`·generation·상태·active lease 수·경과 시간만
제공한다. raw key, pool URL, credential, pool `toString()`은 로그·메트릭·진단
구조체에 넣지 않는다. 운영자는 이 진단과 registry 식별자를 사용해 lease 누수,
예약 실패, timeout, disposal 실패를 관찰한다. registry의
`diagnostics()`는 handle을 보관하지 않은 caller도 low-cardinality 상태와 실패
수를 조회할 수 있게 한다.

생성자는 initial map을 side-effect 없이 모두 검증한 뒤에만 ownership을
이전한다. duplicate, ownership 충돌, limit, disposed pool, 잘못된 duration 중
하나라도 실패하면 registry를 만들지 않고 모든 entry pool cleanup 책임은
caller에게 남는다.

`DynamicTenantConnectionPoolRegistryLimits`의 route/generation 한도는 1 이상이고
`closeTimeout`은 finite 양수여야 하며,
`allowSharedPool`이 false이면 동일 pool identity의 alias route를 거부한다.
true인 경우에도 caller가 동일 isolation domain을 증명하는 trusted control-plane
검증을 먼저 수행해야 한다. 초기 map도 같은 한도와 duplicate/ownership 검사를
통과해야 생성된다. 한도는
자원 고갈을 막는 admission guard이지 lease를 강제로 닫거나 pool을 조기 dispose하는
정책이 아니다.

pool의 blocking `dispose()` 실행은 registry가 내부적으로 사용하는
`Dispatchers.IO`에 한 번만 예약하고, lease release는 예약만 수행해
caller/event-loop를 block하지 않는다. 외부 dispatcher를 public 계약에
노출하지 않으므로 dispatcher 수명·거부·single-thread 교착은 registry 경계
밖으로 전파되지 않는다. 테스트는 internal disposal-executor seam으로 거부와
지연을 주입한다.
`await()`와 lease의 `closeSuspending()`은 completion signal을 비차단 suspend 방식으로
기다리고, `awaitBlocking()`과 `close()`만 호출 thread를 block한다. blocking
disposal executor는 registry 내부 `Dispatchers.IO`로 고정한다.

### Entry와 ownership

`TenantConnectionPoolEntry`는 `owned(pool)`과 `borrowed(pool)` factory를
제공한다. dynamic registry는 생성 시 `Map<K, TenantConnectionPoolEntry>`를
선택적으로 받고 기본값은 빈 registry다. 동일 pool identity가 서로 다른
ownership으로 등록되면 즉시 `IllegalArgumentException`으로 거부한다.

- `owned`: route와 마지막 lease가 사라지면 registry가 pool을 dispose한다.
- `borrowed`: route가 사라져도 registry는 pool을 종료하지 않는다.

### Route와 lease

- `keys: Set<K>`는 현재 route의 불변 복사본이다.
- `generation(key)`은 현재 route generation을 반환하며 unknown key에는
  `NoSuchElementException`을 던진다.
- `register(key, entry)`는 없는 key만 추가한다. 이미 존재하면
  `IllegalArgumentException`으로 실패한다.
- `maxRoutes`를 초과하는 register는 `IllegalStateException`으로 실패한다.
- `allowSharedPool == false`이면 이미 다른 route가 보유한 pool identity를
  등록할 수 없다. shared alias를 허용한 경우에도 caller가 같은 isolation
  domain임을 검증했다는 전제와 negative test를 문서화한다.
- register/replace는 `entry.pool.isDisposed == false`를 확인한다. 실제 database
  readiness와 tenant isolation 검증은 mutation caller의 trusted control plane
  책임이며, 검증되지 않은 pool을 traffic에 노출하지 않는다.
- `replace(key, entry)`는 현재 route를 원자적으로 새 entry로 바꾸고 이전
  route의 `TenantConnectionPoolRetirement`을 반환한다. 새 acquire는 즉시 새
  pool을 사용하고, 이전 lease는 이전 pool을 계속 사용한다.
- 보류 중인 retired generation 수가 `maxRetiredGenerations`에 도달하면
  replace/unregister를 `IllegalStateException`으로 거부한다. 거부된 entry의
  ownership은 registry로 이전하지 않는다.
- 등록되지 않은 key를 `replace`하면 `NoSuchElementException`으로 실패한다.
  entry 검증과 ownership 충돌 검사는 route를 변경하기 전에 완료하며, 실패한
  mutation은 entry의 ownership을 registry로 이전하지 않는다. 따라서 caller가
  실패한 등록 시도의 pool 정리를 계속 책임진다.
- `generation(key)`은 현재 route generation을 반환한다. 동시 operator는
  `replace(key, expectedGeneration, entry)`의 CAS overload를 사용하며,
  generation이 다르면 `ConcurrentModificationException`으로 실패한다.
  무조건 replace overload는 단일 trusted writer가 소유한 control plane에서만
  사용한다.
- 첫 route generation은 `1`이며 replace/unregister 후 다시 등록하면 이전
  값보다 strictly 큰 generation을 사용한다. generation overflow는
  `IllegalStateException`으로 fail-closed한다.
- registry는 이전 owned pool을 자동으로 되살리는 rollback token을 제공하지
  않는다. rollback이 필요하면 old retirement가 terminal 되기 전에 trusted
  writer가 새 pool entry로 CAS replace를 수행해야 하며, 이미 disposed된 old
  pool은 재등록하지 않고 static fallback 또는 새 pool을 사용한다.
- `unregister(key)`는 route를 제거하고 retirement을 반환한다. 없는 key는
  `null`을 반환하며 registry 상태를 변경하지 않는다.
- `acquire(key)`는 열린 route에서 `TenantConnectionPoolLease`를 반환한다.
  구성되지 않은 key는 `NoSuchElementException`, registry가 closing/closed이면
  `IllegalStateException`으로 fail-closed한다.
- lease의 `connectionFactory`는 dispose 권한이 없는 wrapper이며 `close()`는
  idempotent하다. `closeSuspending()`은 release completion까지 기다려
  예약 실패·dispose 실패를 caller에게 전달한다. lease는
  route generation별로 계수한다. lease가 닫히면 해당 generation의 in-flight
  count를 감소시키고, 더 이상 route와 lease가 없는 owned pool만
  내부 disposal executor에 dispose를 예약한다.
- `suspend fun <R> withPool(key, block: suspend (ConnectionFactory) -> R): R`는
  acquire와 release를 `try/finally`로 묶고 `closeSuspending()`까지 기다린다.
  따라서 block이 성공해도 release 예약·dispose 실패가 있으면 그 실패가
  caller에게 전달된다. 비동기 publisher를 callback 밖으로 반환할 때는 이 API를
  사용하지 않고 lease를 직접 관리한다.

### Retirement와 종료

`TenantConnectionPoolRetirement`은 route가 retire된 pool의 drain 결과를
표현한다.

- `awaitBlocking()`은 in-flight lease가 모두 닫히고 dispose가 완료될 때까지
  호출 thread를 기다린다. 인자 없는 overload는 registry의 `closeTimeout`을
  사용하고, timeout overload는 지정 시간이 지나면 조기 dispose 없이 timeout
  failure를 반환한다.
- `await()`는 blocking wait를 실행하지 않고 completion signal을 suspend하는
  API다. 성공 시 `COMPLETED`, dispose/예약 실패 시 원래 예외,
  timeout 시 timeout 예외를 전달한다. timeout overload도 같은 bounded
  semantics를 사용하며, cancellation은 cleanup signal을 훼손하지 않고
  caller에게 재전파한다.
- retirement은 제거된 route generation의 lease drain 완료를 뜻한다. borrowed
  pool도 해당 generation의 lease가 남아 있으면 즉시 완료되지 않는다. 같은
  pool을 여러 route가 공유할 때 한 route의 retirement은 다른 route의 lease를
  기다리지 않으며, 마지막 route가 제거된 경우에만 owned pool disposal 완료까지
  함께 기다린다.
- owned pool의 dispose 실패는 retirement future에 원래 예외를 보존하고,
  registry `close()`는 첫 실패를 다시 던지며 이후 실패를 suppressed 예외로
  연결한다.
- JVM `Error`는 recoverable cleanup failure로 집계하지 않고 즉시 전파한다.
- 모든 disposal task는 일반 예외·`Error`·예약 실패를 구분해도 반드시
  terminal completion signal을 기록한다. cleanup failure가 여러 개면 일반
  예외의 첫 항목을 primary로 하고 뒤의 일반 예외를 suppressed로 연결한다.
  `Error`가 있으면 모든 task 예약과 signal 기록을 끝낸 뒤 `Error`를 primary로
  전파하며, `closeSuspending()`에서 caller cancellation과 겹치면 cancellation을
  primary로 하고 cleanup failure를 suppressed로 연결한다.
- `close()`는 registry 상태를 먼저 `CLOSING`으로 전환해 새
  acquire/register/replace/unregister를 차단하고, 모든 route를 retire한 뒤
  각 retirement을 기다린다. 첫 호출이 shared close completion을 만들고,
  concurrent/repeated `close()` 호출자는 같은 completion과 cached failure를
  관찰한다. 모든 holder cleanup 시도가 끝나면 성공·실패와 관계없이 상태를
  `CLOSED`로 고정하고, 실패를 shared completion에 캐시해 반복 호출에서 같은
  primary/suppressed 구성을 재관찰한다. `closeTimeout`이 먼저 만료되면
  timeout만 호출자에게 반환하고 shared cleanup은 계속한다. 이미 반환된 retirement의 failure도
  registry close에서 반드시 다시 집계한다.
  상태 규칙은 다음과 같다: `OPEN`에서 첫 close가 `CLOSING`을 선형화하고,
  timeout 동안 shared completion을 기다린다. timeout은 caller에만 반환하며
  registry는 `CLOSING`을 유지한다. 모든 retirement가 `COMPLETED` 또는
  terminal `FAILED`가 되면 한 번만 `CLOSED`로 전이한다. 반복 close는 진행 중인
  shared completion을 기다린 뒤 같은 결과를 재관찰한다. 각 호출의
  `closeTimeout`은 해당 호출의 wait bound일 뿐 shared completion의 상태나
  timeout failure를 캐시하지 않는다. 따라서 timeout으로 돌아온 caller도
  이후 close를 재호출해 최종 성공/실패를 관찰할 수 있다.
  `closeSuspending()`은 `NonCancellable`에서 completion signal을 기다리고,
  내부 disposal executor에 예약된 disposal이 끝난 뒤 caller cancellation을 다시
  전파한다. `closeTimeout` 안에 lease가 drain되지 않으면 timeout failure를
  반환하되 조기 dispose하지 않고 상태를 `CLOSING`으로 유지한다. 이후 lease
  release가 completion을 끝내면 registry는 `CLOSED`로 전환된다.
- active lease가 영원히 닫히지 않으면 close 호출은 `closeTimeout` 뒤 실패할 수
  있지만 registry는 조기 dispose하지 않는다. 운영자는 retirement별 대기 상태와
  timeout을 로깅/메트릭으로 관찰해야 하며, caller가 lease를 닫은 뒤 cleanup이
  재개된다.

## 상태와 동시성

registry는 `OPEN -> CLOSING -> CLOSED` 상태를 사용하며, immutable route
표와 route generation별 lease state를 사용한다. route 표 교체와
holder의 route reference 변경은 하나의 `ReentrantLock`으로 보호하되, lookup은
현재 route 표를 읽기만 하며 lock을 기다리지 않는다. `register`, `replace`,
`unregister`, `acquire`, `close`의 선형화 지점은 lock 안에서 결정한다.

`keys`는 route mutation 때만 새 변경 불가 표로 교체하고 lookup마다
전체 route를 복사하지 않는다. 구현은 8/64/256 concurrent lookup threads,
1/64/1024 routes, mutation 0/1/10% 조합을 대상으로 lock 대기와 p99를
기록하는 재현 가능한 stress/JMH 계획을 남긴다. 합격 기준은 같은 JVM/하드웨어
조건의 static registry baseline 대비 lookup/acquire p99 2배 이내, mutation
p99 100ms 이내, retirement backlog가 설정한 generation 한도 이내이며, 기준을
넘으면 release gate를 닫고 원인을 기록한다. `lock-free`라는 표현은 쓰지 않고
"lookup은 route 표를 읽고 lease 선형화만 lock으로 보호한다"고 기술한다.

pool holder는 pool identity별로 하나만 존재한다. holder에는
`ACTIVE`/`DRAINING`/`DISPOSAL_SCHEDULED`/`DISPOSING`/`DISPOSED` 상태와 route별
generation, active lease 수를 함께 보관하므로 alias route의 retirement가
서로의 in-flight lease를 잘못 기다리지 않는다. `DISPOSAL_SCHEDULED` 이후에는
`isDisposed`가 아직 false여도 같은 pool identity를 새 route에 연결할 수 없다.

1. route가 추가되면 holder의 route reference를 증가시킨다.
2. route가 retire되면 reference를 감소시키고 해당 generation을 drain 상태로
   표시한다.
3. route reference와 모든 generation의 active lease가 모두 0이고 ownership이
   `owned`이면 dispose를 한 번 예약한다. 같은 pool을 alias로 replace할 때는
   새 route를 먼저 검증·연결한 뒤 이전 generation만 retire해 중간 dispose를
   막는다.
4. disposal 완료 후 holder는 registry의 live holder map에서 제거한다. 새
   등록은 `pool.isDisposed()`를 먼저 확인하므로 이미 종료된 instance를 다시
   등록할 수 없다. disposal 실패 holder는 cached failure와 함께 registry close
   때까지 격리해 반복 close에서 같은 실패를 보존한다. borrowed holder는
   route와 lease가 모두 사라지면 제거하며 외부 owner의 pool 재등록은 허용한다.

dispose 자체는 lock 밖에서 내부 disposal executor에 예약하고 completion future에
결과를 기록한다. 따라서 pool shutdown 중에도 다른 key의 lookup과 lease
release가 lock을 독점하거나 blocking하지 않는다. 모든 holder가 terminal
completion에 도달한 뒤에만 registry를 `CLOSED`로 만든다.
`close()`는 holder insertion 순서의 completion을 모두 수집한 뒤 첫 일반 예외를
primary로, 뒤의 일반 예외를 suppressed로 연결한다. `Error`는 모든 signal 기록
후 primary 호출자에게 전파하되, 이미 예약된 다른 holder cleanup은 best effort로
계속한다.

## 주요 실패 모드와 대응

| 상황 | 보장된 결과 |
|---|---|
| lease를 보유한 pool을 `unregister` | route는 즉시 사라지고, 마지막 lease close 뒤 dispose |
| `replace` 직후 신규 acquire | 새 pool만 획득하며 이전 lease는 이전 pool 유지 |
| 같은 pool을 여러 key에 등록 | holder를 공유하고 route가 모두 사라진 뒤 한 번만 dispose |
| `close`와 `register/replace/unregister` 경합 | lock에서 먼저 `CLOSING`을 확정한 쪽이 승리하고 이후 갱신은 `IllegalStateException` |
| dispose 중 여러 예외 | 첫 예외를 primary로 반환하고 뒤의 예외를 suppressed로 보존 |
| caller cancellation 중 `closeSuspending` | NonCancellable cleanup 완료 후 원래 cancellation을 primary로 재전파 |
| unknown key `acquire`/unknown `replace` | 다른 route로 fallback하지 않고 즉시 `NoSuchElementException` |
| route/generation 한도 초과 | mutation을 원자적으로 거부하고 entry ownership을 caller에게 유지 |
| lease가 timeout까지 남음 | 조기 dispose 없이 timeout만 반환하고 `CLOSING` cleanup을 계속 |

## 호환성과 문서

- 기존 static class와 interface는 수정하지 않는다. 새 class/file facade와
  entry/lease/retirement 타입만 추가한다.
- 새 public API의 KDoc은 한국어로 작성하고 `data/r2dbc/README.md`와
  `README.ko.md`에 동일한 예제와 ownership/lease 경계를 기록한다.
- README 예제는 다음 순서를 컴파일 가능한 코드로 고정한다: trusted control
  plane에서 `owned(pool)` 생성 → `register` → 인증·canonicalization 후
  `acquire(key).use { it.connectionFactory.create() }` → `replace`/`unregister`
  retirement `await` → `closeSuspending`. shared alias는
  `allowSharedPool = true`와 동일 isolation domain 검증을 함께 보여 주며,
  static fallback과 downgrade 순서도 같은 예제에 남긴다.
- module registration, dependency catalog, Spring auto-configuration에는
  변경이 없다.
- provider artifact publication 후 POM/API surface와 README/CHANGELOG를
  read-back하고, consumer는 dynamic API를 opt-in한 뒤 static registry fallback을
  유지한다. downgrade 시 dynamic API를 참조하는 consumer를 먼저 되돌린다.
- 현재 저장소에는 `updateKotlinAbi`와 `checkKotlinAbi` task가 없으므로 이를
  완료 기준으로 호출하지 않는다. 대신 `:bluetape4k-r2dbc:jar` 뒤 `javap`
  public signature 기록과 Java compile consumer fixture를 실행하고,
  기존 static consumer test와 publication dependency guard를 함께 실행한다.

## 검증 수용 기준

1. register/acquire/unregister가 route atomicity와 unknown-key fail-closed를
   검증한다.
2. active lease가 남아 있는 동안 owned pool이 dispose되지 않고, 마지막
   lease close 후 정확히 한 번 dispose된다.
3. replace 중 old/new route가 섞이지 않고 old retirement과 new acquire가
   독립적으로 동작한다.
4. route generation별 lease drain, 동일 pool alias 교체, borrowed entry,
   중복 등록/ownership 충돌을 검증한다.
5. concurrent route lookup/register/replace/unregister/close와 close 경합을
   재현 가능한 latch/test helper로 검증하고, concurrent close 호출이 shared
   completion을 관찰하는지 검증한다.
6. dispatcher rejection, delayed disposal, stuck lease 관측, disposal 예외
   집계, 내부 cleanup 재시도, `Error`, `closeTimeout` 후 안전한 재개, 취소된
   `closeSuspending`, idempotent lease close를 검증한다.
7. 실패한 mutation이 pool ownership을 이전하지 않는지, disposed instance가
   재등록되지 않는지, route/generation admission limit을 초과하면 fail-closed
   하는지 검증한다.
8. opaque retirement diagnostics가 raw key/URL/credential을 노출하지 않고,
   generation CAS와 readiness precondition이 stale rollback을 막고 disposed
   old pool 재등록을 거부하는지 검증한다.
9. exact public signature의 `javap` 결과 기록과 Java consumer compile,
   raw `ConnectionPool` getter/runtime exposure가 없는지 확인하고, 기존 static
   registry test와 Detekt/README locale parity가 통과한다.

## DoD

- 설계·구현·테스트·KDoc·두 README가 이 계약과 일치한다.
- `:bluetape4k-r2dbc:test`, targeted concurrency/lifecycle tests, Detekt,
  public signature `javap`/Java consumer check, publication/dependency guard,
  `git diff --check`가 통과한다.
- exact-head PR CI와 final review에서 P0/P1이 0이다.
- lease를 닫지 않은 caller가 close를 영구 지연시킬 수 있다는 운영 위험을
  README와 lesson에 남긴다.

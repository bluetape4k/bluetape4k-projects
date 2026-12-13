# R2DBC 동적 tenant connection pool registry Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 실행 중 tenant route를 등록·교체·해제하면서도 in-flight connection 사용을 안전하게 drain하고, registry가 소유한 `ConnectionPool`을 정확히 한 번만 비동기 dispose하는 `DynamicTenantConnectionPoolRegistry`를 `data/r2dbc`에 추가한다. 기존 static registry의 public API와 동작은 변경하지 않는다.

**Architecture:** 새 public dynamic API를 `TenantConnectionRegistry.kt`와 분리된 파일에 둔다. 불변 route 표와 `ReentrantLock`으로 route/generation/lease 선형화만 보호하고, pool identity별 private holder가 route reference와 generation별 lease 수를 관리한다. pool disposal은 lock 밖의 내부 `Dispatchers.IO` executor에서 한 번만 예약하며, retirement와 registry close는 shared completion을 통해 non-blocking suspend wait와 bounded blocking wait를 모두 제공한다. raw `ConnectionPool`은 private entry에만 보관하고 public lease에는 delegating `ConnectionFactory`만 노출한다.

**Tech Stack:** Kotlin 2.4/JVM 25, `io.r2dbc.pool.ConnectionPool`, `io.r2dbc.spi.ConnectionFactory`, kotlinx.coroutines, `kotlin.time.Duration`, JUnit 5, MockK, Bluetape assertions/concurrency helpers, Gradle `:bluetape4k-r2dbc`.

**Primary files:** `data/r2dbc/src/main/kotlin/io/bluetape4k/r2dbc/pool/DynamicTenantConnectionPoolRegistry.kt`, `data/r2dbc/src/test/kotlin/io/bluetape4k/r2dbc/pool/DynamicTenantConnectionPoolRegistryTest.kt`, `data/r2dbc/src/test/kotlin/io/bluetape4k/r2dbc/pool/DynamicTenantConnectionPoolRegistryPerformanceTest.kt`, `data/r2dbc/src/test/java/io/bluetape4k/r2dbc/pool/DynamicTenantConnectionPoolRegistryJavaCompatibilityTest.java`, `data/r2dbc/README.md`, `data/r2dbc/README.ko.md`, `CHANGELOG.md`, and the minimal `data/r2dbc/build.gradle.kts` test-property wiring for the extended matrix. `TenantConnectionRegistry.kt`, settings, catalogs, dependencies, and module registration remain unchanged.

---

## 0. 실행 경계와 선행 확인

- [ ] **작업 worktree와 기준 커밋 고정**
  - 승인된 설계와 이 계획이 있는 `feat/r2dbc-dynamic-tenant-registry` worktree의 삭제 변경은 복구하거나 정리하지 않는다.
  - `git worktree add .worktrees/feat/r2dbc-dynamic-tenant-registry-impl -b feat/r2dbc-dynamic-tenant-registry-impl feat/r2dbc-dynamic-tenant-registry`로 깨끗한 구현 worktree를 만든다.
  - 구현 worktree에서 `git status --short --branch`, `git log -1 --format='%H %s'`, `git diff --check`를 실행해 기준이 `9750661e7068436f42abf463b7de86b08fe4eefe`이고 오염되지 않았음을 기록한다.
  - 기존 static API 파일 `data/r2dbc/src/main/kotlin/io/bluetape4k/r2dbc/pool/TenantConnectionRegistry.kt`는 구현 중 수정하지 않는다.

- [ ] **현재 계약과 빌드 경로 재확인**
  - 승인된 설계 `docs/superpowers/specs/2026-12-13-r2dbc-dynamic-tenant-registry-design.md`와 spec review를 읽고 아래 작업의 API/예외/ownership 용어를 그대로 사용한다.
  - `data/r2dbc/build.gradle.kts`의 기존 coroutine, R2DBC pool, MockK, Bluetape test helper 의존성만 사용한다. 새 dependency, module registration, catalog 변경은 하지 않는다.
  - 이 저장소에 `updateKotlinAbi`/`checkKotlinAbi` task가 없음을 `./gradlew tasks --all --console=plain | rg 'KotlinAbi|checkKotlinAbi|updateKotlinAbi'`로 확인하고, ABI 검증은 jar `javap`와 Java consumer compile로 수행한다.

## 1. RED — public 계약과 수용 기준을 먼저 고정

**Write scope:** `data/r2dbc/src/test/kotlin/io/bluetape4k/r2dbc/pool/DynamicTenantConnectionPoolRegistryTest.kt`, `data/r2dbc/src/test/java/io/bluetape4k/r2dbc/pool/DynamicTenantConnectionPoolRegistryJavaCompatibilityTest.java`만 추가한다.

- [ ] **1.1 Kotlin public contract RED**
  - `TenantConnectionPoolOwnership`, `TenantConnectionPoolEntry.owned/borrowed`, `TenantConnectionPoolLease`, `TenantConnectionPoolRetirementState`, `TenantConnectionPoolRetirementFailureKind`, `DynamicTenantConnectionPoolRegistryState`, `TenantConnectionPoolRetirementDiagnostics`, `TenantConnectionPoolRetirement`, `DynamicTenantConnectionPoolRegistry<K>`, `DynamicTenantConnectionPoolRegistryDiagnostics`, `DynamicTenantConnectionPoolRegistryLimits`를 import하는 테스트를 추가한다.
  - 테스트 이름과 초기 기대를 고정한다: `register_and_acquire_exposes_a_factory_wrapper`, `unknown_key_and_closed_registry_fail_closed`, `with_pool_releases_the_lease`, `replace_returns_a_generation_retirement`, `unregister_returns_null_for_unknown_key`, `initial_entries_are_validated_before_ownership_transfer`.
  - `ConnectionPool` mock의 `create()`, `getMetadata()`, `isDisposed`, `dispose()`를 필요한 테스트에서만 stubbing하고, wrapper가 `ConnectionPool`로 downcast되지 않는다는 assertion을 포함한다.
  - 구현 파일이 없으므로 `./gradlew :bluetape4k-r2dbc:test --tests 'io.bluetape4k.r2dbc.pool.DynamicTenantConnectionPoolRegistryTest' --console=plain`이 컴파일 실패하는 RED 결과를 기록한다. 실패를 우회하기 위해 테스트를 약화하지 않는다.

- [ ] **1.2 Java consumer RED**
  - `DynamicTenantConnectionPoolRegistryJavaCompatibilityTest.java`에 `ConnectionPool`을 인자로 받아 `DynamicTenantConnectionPoolRegistry<String>`, `TenantConnectionPoolEntry.Companion.owned(pool)`, `register`, `acquire`, `getConnectionFactory`를 참조하는 최소 compile consumer를 작성한다.
  - Java 테스트는 raw pool getter를 요구하지 않는다. `ConnectionFactory`를 받아 반환하는 public lease 경계만 사용한다.
  - `./gradlew :bluetape4k-r2dbc:testClasses --console=plain`이 새 API 부재로 실패하는 것을 확인한 뒤 구현 단계에서 같은 명령이 성공하도록 한다.

## 2. GREEN — entry, wrapper, lease와 route 기본 동작

**Write scope:** `data/r2dbc/src/main/kotlin/io/bluetape4k/r2dbc/pool/DynamicTenantConnectionPoolRegistry.kt`만 수정한다. 테스트 파일의 요구를 바꾸지 않는다.

- [ ] **2.1 Entry와 limits를 최소 구현**
  - `TenantConnectionPoolOwnership`과 `TenantConnectionPoolEntry`의 private 구현체를 만든다. entry는 raw `ConnectionPool`을 public property/getter로 노출하지 않는다.
  - `DynamicTenantConnectionPoolRegistryLimits`의 route/generation 한도와 finite positive `closeTimeout`을 생성 시 검증한다. `initialEntries`는 side-effect 없이 전부 검증한 후에만 ownership을 이전한다.
  - `allowSharedPool=false`에서 identity 중복을 거부하고, 동일 identity의 ownership 충돌을 항상 거부한다.

- [ ] **2.2 ConnectionFactory wrapper와 lease**
  - private delegating wrapper는 `create()`와 `getMetadata()`만 위임하고 `ConnectionPool`을 구현하지 않는다.
  - `TenantConnectionPoolLease`는 wrapper를 반환하고 `close()`를 idempotent하게 만든다. `closeSuspending()`은 release completion을 기다리는 자리만 먼저 구현하며 disposal 예약은 다음 단계의 holder가 담당한다.
  - `acquire(key)`는 현재 route 표를 읽어 generation lease를 선형화하고 unknown key/closing state를 명시된 예외로 거부한다.

- [ ] **2.3 register/keys/generation/withPool**
  - 첫 generation을 `1`로 만들고 `keys`는 변경 불가 route 표에서 만든 집합을 반환한다. `register`는 중복 key와 `maxRoutes` 초과를 원자적으로 거부한다.
  - `withPool`은 `acquire`와 `closeSuspending`을 `try/finally`로 묶어 block 실패와 release 실패를 보존한다.
  - 다음 명령으로 첫 GREEN을 확인한다.
    ```bash
    ./gradlew :bluetape4k-r2dbc:test --tests 'io.bluetape4k.r2dbc.pool.DynamicTenantConnectionPoolRegistryTest.register_and_acquire_exposes_a_factory_wrapper' --console=plain
    ./gradlew :bluetape4k-r2dbc:test --tests 'io.bluetape4k.r2dbc.pool.DynamicTenantConnectionPoolRegistryTest.with_pool_releases_the_lease' --console=plain
    ```
  - 기대 결과는 두 테스트 `PASSED`, `BUILD SUCCESSFUL`이다.

## 3. GREEN — retirement, replace/CAS, ownership과 alias

- [ ] **3.1 generation별 retirement state machine**
  - `TenantConnectionPoolRetirementState`의 `DRAINING -> DISPOSAL_SCHEDULED -> COMPLETED|FAILED` 상태와 `TenantConnectionPoolRetirementDiagnostics`의 opaque retirement id/generation/age/active lease fields를 구현한다. raw key, URL, credential, pool `toString()`은 diagnostics에 저장하지 않는다.
  - route가 retire된 뒤에도 해당 generation lease가 남아 있으면 owned pool을 dispose하지 않는다. 마지막 lease release가 disposal을 한 번만 예약한다.
  - borrowed entry는 마지막 lease drain 뒤 완료하지만 pool을 dispose하지 않는다. retirement `await`, `await(timeout)`, `awaitBlocking`, `awaitBlocking(timeout)`은 동일 completion을 관찰한다.

- [ ] **3.2 replace/unregister와 generation CAS**
  - `replace(key, entry)`는 새 entry 검증과 holder 연결을 먼저 끝낸 뒤 old generation을 retire한다. 새 acquire는 새 pool만 얻고 old lease는 old pool을 유지한다.
  - `replace(key, expectedGeneration, entry)`는 stale generation을 `ConcurrentModificationException`으로 거부한다. generation overflow와 unknown key도 fail-closed한다.
  - `unregister`는 unknown key에 `null`을 반환하고, route가 없어진 뒤 반환한 retirement를 통해 drain 결과를 관찰하게 한다. `maxRetiredGenerations` 초과는 ownership을 이전하지 않은 채 원자적으로 실패한다.

- [ ] **3.3 same-pool alias와 ownership 경계**
  - `allowSharedPool=true`에서만 동일 identity alias를 허용하고 holder를 공유한다. alias route 하나의 retirement가 다른 route generation lease를 기다리지 않도록 generation별 count를 분리한다.
  - 모든 alias route가 사라지고 모든 generation lease가 닫힌 뒤 owned pool의 `dispose()`가 정확히 한 번 호출되는지 검증한다. `DISPOSAL_SCHEDULED` 이후 동일 pool identity 재등록은 `isDisposed=false`여도 거부한다.
  - `allowSharedPool=false`, ownership 충돌, disposed pool, mutation 검증 실패 각각이 caller에게 cleanup ownership을 남기는지 테스트한다.

- [ ] **3.4 retirement targeted tests**
  - 다음 테스트를 추가하고 순서대로 실행한다: `unregister_drains_before_dispose`, `replace_isolated_from_old_leases`, `stale_generation_replace_is_rejected`, `shared_owned_pool_disposes_once_after_last_alias`, `borrowed_pool_is_never_disposed`, `retired_generation_limit_rejects_without_transfer`.
  - 명령:
    ```bash
    ./gradlew :bluetape4k-r2dbc:test --tests 'io.bluetape4k.r2dbc.pool.DynamicTenantConnectionPoolRegistryTest.*retire*' --console=plain
    ./gradlew :bluetape4k-r2dbc:test --tests 'io.bluetape4k.r2dbc.pool.DynamicTenantConnectionPoolRegistryTest.*replace*' --console=plain
    ```
  - 기대 결과는 targeted tests 전부 `PASSED`이며 MockK `verify(exactly = 1)`가 pool identity별로 통과하는 것이다.

## 4. GREEN — close, timeout, cancellation, failure aggregation

- [ ] **4.1 registry lifecycle**
  - `DynamicTenantConnectionPoolRegistryState`를 `OPEN -> CLOSING -> CLOSED`로 선형화하고 `CLOSING`부터 acquire/register/replace/unregister를 차단한다. 첫 close 호출은 모든 live route를 retire하고 shared close completion을 생성한다.
  - 반복·동시 `close()` 호출은 같은 completion과 cached failure를 관찰한다. `closeTimeout`은 호출자 wait bound일 뿐 cleanup을 취소하거나 timeout failure를 shared state에 저장하지 않는다.
  - 모든 retirement가 terminal state가 된 뒤 한 번만 `CLOSED`로 전이하고, timeout 중에는 `CLOSING`을 유지한다. lease가 나중에 닫히면 cleanup이 재개된다.

- [ ] **4.2 non-blocking disposal과 internal test seam**
  - blocking `ConnectionPool.dispose()`는 내부 `Dispatchers.IO` disposal executor에서 lock 밖으로 실행한다. public constructor에는 dispatcher를 노출하지 않는다.
  - 테스트 전용 internal seam으로 executor rejection과 delayed disposal을 주입해 reservation failure가 terminal signal을 남기는지 검증한다. seam은 raw pool capability나 stable public API를 추가하지 않는다.
  - 일반 예외는 첫 failure를 primary로 하고 후속 예외를 suppressed로 연결한다. 모든 disposal task가 signal을 남긴 뒤 `Error`를 primary로 전파한다.

- [ ] **4.3 suspending/blocking wait와 cancellation**
  - `await()`/`closeSuspending()`은 blocking wait 없이 completion signal을 suspend한다. `awaitBlocking()`/`close()`만 호출 thread를 block한다.
  - `closeSuspending()`은 `NonCancellable` cleanup 후 caller cancellation을 primary로 재전파하고 cleanup failure를 suppressed로 보존한다. timeout은 조기 dispose 없이 timeout exception만 반환한다.
  - 다음 테스트를 추가한다: `close_blocks_new_mutations`, `concurrent_close_shares_completion`, `close_timeout_keeps_registry_closing`, `close_suspending_preserves_cancellation`, `disposal_failures_are_aggregated`, `error_is_rethrown_after_all_signals`, `executor_rejection_completes_retirement`.

- [ ] **4.4 lifecycle/stability 검증**
  - 기존 `TenantConnectionRegistryTest`의 helper 관례(`runSuspendIO`, `MultithreadingTester`, `CountDownLatch`, Bluetape assertions)를 사용한다. Testcontainers/실제 DB를 사용하지 않고 MockK pool로 lifecycle만 검증한다.
  - 명령:
    ```bash
    ./gradlew :bluetape4k-r2dbc:test --tests 'io.bluetape4k.r2dbc.pool.DynamicTenantConnectionPoolRegistryTest' --console=plain
    ```
  - 기대 결과는 새 테스트 class 전체 `PASSED`, `BUILD SUCCESSFUL`, timeout 시 background cleanup이 테스트 종료 전에 terminal signal을 남기는 것이다.

## 5. GREEN — concurrency, admission, diagnostics, performance evidence

- [ ] **5.1 concurrent mutation/lookup stress**
  - `data/r2dbc/src/test/kotlin/io/bluetape4k/r2dbc/pool/DynamicTenantConnectionPoolRegistryPerformanceTest.kt`에 deterministic smoke test와 measured p99 helper를 둔다. CI smoke는 8 lookup threads, 64 routes, mutation 0/1/10%를 순차 실행하고, local extended run은 8/64/256 threads와 1/64/1024 routes를 같은 helper로 반복한다.
  - route table read, lease acquisition, register/replace/unregister, close 경합을 재현 가능한 latch와 `MultithreadingTester`로 검증한다. 테스트는 route가 old/new pool을 섞어 반환하지 않고, 실패한 mutation이 ownership을 이전하지 않는지 확인한다.
  - 1/64/1024 routes와 8/64/256 lookup threads, mutation 0/1/10% 조합을 benchmark/stress 계획에 기록하되, CI에서는 bounded smoke matrix만 실행한다. `lock-free`라는 표현은 사용하지 않는다.
  - 각 조합에서 warmup 후 최소 1,000개 operation sample을 `System.nanoTime()`으로 수집하고, 같은 pool map을 사용하는 `TenantConnectionPoolRegistry`의 lookup p99를 static baseline으로 기록한다. dynamic 측정은 borrowed entry로 `acquire` 직후 idempotent `close`까지 수행해 disposal 비용을 섞지 않으며, dynamic acquire p99와 static lookup p99를 같은 run에서 비교하고 mutation p99와 active retirement backlog도 함께 출력한다.
  - p99 lookup/acquire가 동일 JVM의 static baseline 대비 2배 이내, mutation p99가 100ms 이내, retirement backlog가 configured limit 이내인지 측정한다. 기준을 만족하지 못하면 release gate를 열지 않고 원인을 기록한다.
  - 명령:
    ```bash
    ./gradlew :bluetape4k-r2dbc:test --tests 'io.bluetape4k.r2dbc.pool.DynamicTenantConnectionPoolRegistryPerformanceTest' --console=plain
    ```
    기대 결과는 smoke matrix의 p99/백로그 표가 출력되고 모든 assertion이 `PASSED`인 것이다. extended matrix는 `-Pr2dbcDynamicRegistryExtended=true`를 받은 동일 테스트에서만 실행하고 CI 기본 경로에 넣지 않는다.
  - extended 명령은 `./gradlew :bluetape4k-r2dbc:test -Pr2dbcDynamicRegistryExtended=true --tests 'io.bluetape4k.r2dbc.pool.DynamicTenantConnectionPoolRegistryPerformanceTest' --console=plain`으로 고정한다. property가 없거나 `false`이면 smoke matrix만 실행한다.

- [ ] **5.2 admission and diagnostics**
  - `maxRoutes`, `maxRetiredGenerations`, finite positive timeout, disposed pool, duplicate key/identity, generation overflow를 constructor와 mutation 경계에서 검증한다.
  - `DynamicTenantConnectionPoolRegistryDiagnostics`의 registry id/state/active retirements/failed retirements와 retirement diagnostics의 opaque fields를 테스트하고, raw key/URL/credential이 로그·문자열·data class에 들어가지 않는지 확인한다.
  - 테스트 이름: `limits_are_validated`, `diagnostics_are_low_cardinality_and_opaque`, `disposed_pool_cannot_be_registered`, `failed_mutation_keeps_caller_ownership`.

## 6. README/KDoc와 Java/ABI 호환성

**Write scope:** `DynamicTenantConnectionPoolRegistry.kt`, `data/r2dbc/README.md`, `data/r2dbc/README.ko.md`, `data/r2dbc/src/test/java/io/bluetape4k/r2dbc/pool/DynamicTenantConnectionPoolRegistryJavaCompatibilityTest.java`, `CHANGELOG.md`.

- [ ] **6.1 public KDoc**
  - 새 public enum/interface/class/data class와 public method/property에 한국어 KDoc을 작성한다. KDoc은 application caller 책임(tenant canonicalization, authentication/authorization, pool readiness), ownership, lease close, timeout, alias trust boundary, static fallback을 구분한다.
  - raw pool, URL, credential, pool `toString()`을 diagnostics/KDoc 예제에 넣지 않는다. `ConnectionFactory` wrapper와 `withPool` callback 밖에서 publisher를 반환할 때 explicit lease가 필요하다는 경계를 명시한다.

- [ ] **6.2 bilingual README parity**
  - 기존 static tenant registry 절 뒤에 dynamic subsection을 추가한다. English `README.md`와 Korean `README.ko.md`는 같은 순서·API·예외·ownership·lifecycle 계약을 유지한다.
  - compile-checked example의 순서는 `trusted control plane`에서 `owned(pool)` 생성 → `register` → 인증·canonicalization 이후 `acquire(key).use { it.connectionFactory.create() }` → `replace`/`unregister` retirement `await` → `closeSuspending`이다.
  - `allowSharedPool=true`와 동일 isolation domain 검증, static fallback/downgrade 순서를 별도 예제로 기록한다. 문서에서 dynamic mutation이 static registry API에 추가됐다고 표현하지 않는다.

- [ ] **6.3 Unreleased change record**
  - `CHANGELOG.md`의 현재 `Unreleased`/`추가` 영역에 Issue #1954를 연결한 한글 항목을 추가한다. 항목은 dynamic route mutation, explicit lease, ownership-aware retirement, static API 비변경을 요약하고 raw pool/dispatcher 노출이 없다는 사실을 과장 없이 기록한다.
  - Keep a Changelog category는 저장소 계약에 따라 `추가`를 사용하고, 코드/API 이름·Issue URL·정확한 제한/예외 토큰은 그대로 보존한다. release version이나 publish 결과를 이 구현 커밋에서 주장하지 않는다.

- [ ] **6.4 Java compile and public signature**
  - Java consumer class를 실제 test source set에 두어 `testClasses`가 Kotlin public surface를 compile하는지 확인한다.
  - jar를 만든 뒤 다음 명령으로 public signature를 저장하고 새 API만 기대한다.
    ```bash
    ./gradlew :bluetape4k-r2dbc:jar :bluetape4k-r2dbc:testClasses --console=plain
    javap -classpath data/r2dbc/build/libs/bluetape4k-r2dbc-*.jar -public -s \
      io.bluetape4k.r2dbc.pool.DynamicTenantConnectionPoolRegistry \
      io.bluetape4k.r2dbc.pool.TenantConnectionPoolEntry \
      io.bluetape4k.r2dbc.pool.TenantConnectionPoolLease \
      io.bluetape4k.r2dbc.pool.TenantConnectionPoolRetirement \
      io.bluetape4k.r2dbc.pool.DynamicTenantConnectionPoolRegistryLimits
    ```
  - `javap` 결과에 public raw `ConnectionPool` getter, caller dispatcher, test seam이 나타나지 않는지 확인하고, 기존 `TenantConnectionPoolRegistry` signature diff가 없음을 `javap` 비교로 확인한다.

- [ ] **6.5 writer checks**
  - 계획·KDoc·README의 SPW-01~SPW-05를 각각 기록한다. Korean files에 대해 facts/code tokens를 고정한 뒤 `node /Users/debop/.codex/skills/bluetape-writer/scripts/audit-korean-terms.mjs data/r2dbc/README.ko.md`를 실행하고 findings를 0으로 만든다.
  - `git diff --check`와 README locale parity를 실행한다. README 예제의 API 이름과 실제 compile consumer의 API 이름이 일치하지 않으면 문서를 먼저 수정한 뒤 테스트를 다시 실행한다.

## 7. 통합 검증과 리스크 예측

- [ ] **7.1 risk register와 rollback point**
  - concurrency/lifecycle 위험: holder state와 generation count가 어긋나 조기 dispose될 수 있음. 신호는 latch drain test, identity dispose count, concurrent close 실패이며, 해당 테스트가 실패하면 state transition 구현으로 돌아간다.
  - cancellation/timeout 위험: caller가 timeout 후 registry를 재사용하거나 cleanup을 중복 예약할 수 있음. 신호는 `CLOSING` 상태, shared completion, repeated close test이며, timeout semantics 테스트를 먼저 재실행한다.
  - capability/security 위험: public API가 raw pool 또는 dispatcher를 우회 노출할 수 있음. 신호는 `javap`/reflection 결과와 wrapper downcast test이며, 노출 발견 시 public surface를 축소하고 ABI 검사를 다시 한다.
  - admission/ownership 위험: 실패한 mutation이 pool ownership을 가져가거나 identity alias가 isolation 경계를 넘을 수 있음. 신호는 rejected mutation cleanup test와 alias opt-in test이며, entry validation 이전 단계로 rollback한다.
  - 성능 위험: global lock과 disposal scheduling이 lookup p99를 악화할 수 있음. 신호는 bounded stress matrix의 p99와 backlog이며, route 표와 lock 범위를 줄이고 동일 baseline을 재측정한다.

- [ ] **7.2 module and repository hazard checks**
  - `settings.gradle.kts` auto-registration, dependency catalog, publication aggregation, Spring auto-configuration, Kover/benchmark source set에 변경이 없음을 diff와 task listing으로 확인한다.
  - `./gradlew :bluetape4k-r2dbc:test --console=plain`, `./gradlew :bluetape4k-r2dbc:detekt --console=plain`, `./gradlew :bluetape4k-r2dbc:jar --console=plain`을 순서대로 실행한다. 실패하면 해당 단계로 되돌아가 원인을 수정한다.
  - static regression으로 `./gradlew :bluetape4k-r2dbc:test --tests 'io.bluetape4k.r2dbc.pool.TenantConnectionRegistryTest' --console=plain`을 실행해 기존 API 동작이 변하지 않았음을 확인한다.

- [ ] **7.3 spec/plan traceability**
  - spec의 수용 기준 1~9를 plan task 1.1~7.2와 매핑하는 표를 구현 branch의 review artifact에 남긴다. 각 행에는 source/test/command/evidence를 기록한다.
  - 구현 diff에 `TenantConnectionRegistry.kt` 변경, 새 dependency, module 이동, public dispatcher, raw pool getter가 없음을 확인한다.
  - 검증이 끝나면 `docs/review/2026-12-13-r2dbc-dynamic-tenant-registry-plan-review.md`에 6개 관점과 main integration의 P0/P1=0 결과를 기록하고, `docs/lessons/2026-12-13-r2dbc-dynamic-tenant-registry.md`에는 lease 누수와 timeout 운영 주의를 남긴다.

## 8. 커밋, PR, 병합 대기 경계

- [ ] **8.1 Lore 커밋과 diff 검증**
  - plan, implementation, tests, README/KDoc, review, lesson을 서로 추적 가능한 작은 Lore 커밋으로 나눈다. 모든 커밋은 intent line, `Constraint`, `Rejected`, `Confidence`, `Scope-risk`, `Directive`, `Tested`, `Not-tested` trailer를 포함한다.
  - 각 커밋 전 `git diff --check`, `git status --short`, staged path 검사를 실행해 오염된 기존 worktree 삭제 파일이 들어오지 않았음을 확인한다.

- [ ] **8.2 PR delivery**
  - issue #1954를 linked issue로 읽고, Korean title/body, `## DoD Status`, exact head, `debop` assignee, milestone/labels를 live `gh`로 확인한 뒤 `feat/r2dbc-dynamic-tenant-registry-impl`에서 `develop`으로 PR을 만든다.
  - PR 생성 후 exact head의 CI, review/thread, changed-files, body를 다시 읽는다. green CI만으로 merge readiness를 주장하지 않는다.

- [ ] **8.3 merge stop condition**
  - fresh merge-ready DoD를 보고하고 사용자에게 현재 PR head에 대한 별도 병합 승인을 요청한다. 이 계획의 승인이나 PR 생성 승인은 병합 승인으로 간주하지 않는다.
  - 사용자가 별도로 승인하기 전에는 `gh pr merge`, auto-merge, admin bypass, branch/worktree 삭제를 실행하지 않는다. 승인 후에만 exact-head merge, canonical `develop` sync, proven merged worktree cleanup, GNO closeout을 수행한다.

## 완료 기준

- [ ] 승인된 spec의 public API, ownership, generation, retirement, close/timeout/cancellation, diagnostics, alias, admission, capability boundary가 코드와 테스트에 모두 매핑된다.
- [ ] `data/r2dbc/src/main/kotlin/io/bluetape4k/r2dbc/pool/DynamicTenantConnectionPoolRegistry.kt`만 dynamic implementation을 제공하며 static registry API는 변경하지 않는다.
- [ ] targeted/full tests, static regression, Detekt, jar/`javap`, Java consumer compile, README/KDoc writer audit, `git diff --check`가 fresh evidence와 함께 통과한다.
- [ ] plan/spec/review/lesson은 Korean technical register와 SPW-01~SPW-05 결과를 기록하고, plan review 및 final code review에서 P0/P1이 0이다.
- [ ] PR은 exact head에서 CI/review evidence를 갖추고 merge-ready 상태로 보고되며, 최종 `DONE`은 별도 merge approval과 closeout 이후에만 선언한다.

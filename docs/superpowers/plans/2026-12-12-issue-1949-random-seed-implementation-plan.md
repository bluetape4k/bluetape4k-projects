# #1949 JUnit5 random seed 재현 구현 계획

> **For agentic workers:** 승인된 명세와 이 계획을 순서대로 실행한다. 각 단계는 RED 테스트를 먼저 고정하고 최소 구현으로 GREEN을 만든다. 구현 전 계획의 최신 SHA-256과 승인된 명세 SHA-256을 기록한다.

**목표:** `testing/junit5`의 기존 `@RandomizedTest`/`@RandomValue` API와 JVM signature를 유지하면서 `@RandomSeed`를 추가하고, invocation별 random generator·field rollback·실패 seed 기록·병렬 격리를 제공한다. 구현과 검증이 끝난 뒤 `develop` 대상 PR을 생성하되 merge, publish, tag, workflow dispatch는 수행하지 않는다.

**구조:** `RandomExtension`은 JUnit callback 조합만 담당한다. seed policy, generator factory, lifecycle state/store, field/parameter resolver, failure reporter를 같은 `random` package의 internal 구성요소로 분리한다. `TestInstantiationAwareExtension`은 `TEST_METHOD` scope를 반환해 `PER_METHOD` constructor와 초기 field에 method registry가 적용되게 하고, JUnit의 `PER_CLASS` 강제 class scope를 존중한다. 모든 invocation은 별도 `EnhancedRandom`을 사용하며 기존 builder 설정을 그대로 유지한다.

**기술 환경:** Kotlin 2.4, Java/JVM 25 기본 toolchain, JUnit 6.0.3, random-beans 3.9.0, SLF4J 2.x, Gradle 9.9.3 wrapper, bluetape4k assertions. 새 dependency와 published module은 추가하지 않는다.

## 실행 상태

- Task 1–6과 Task 8의 API·lifecycle·rollback·failure·concurrency·Java ABI·문서 변경과 회귀 테스트를 완료했다.
- Task 7의 비공개 benchmark module, task inventory/compile, argv schema·validator와 negative test를 완료했다. strict balanced JMH 비교는 실행 시간이 제한을 넘어 종료되어 verification gap으로 남겼으며 raw aggregate는 만들지 않았다.
- Task 9의 focused test, Detekt, ABI, benchmark policy/compile, `git diff --check`를 완료했다. 전체 모듈 XML은 379 tests/0 failures/0 errors/3 skipped를 보여주었으나 Gradle result collector race로 task exit 1이 발생했다. 직접 JDK 21 Gradle 실행은 저장소의 JVM 25 runtime floor에서 차단되어 classfile major 65로 대체 확인했다.

## 기준·승인·범위

- 작업 이슈: [#1949](https://github.com/bluetape4k/bluetape4k-projects/issues/1949), `OPEN`, assignee `debop`, milestone `backlog`.
- 기준 branch: `origin/develop` (`3fdb04dec28ee4d94a2f4055b1c78d98c2283ddf`)에서 시작한 `feat/issue-1949-random-seed` worktree.
- 승인 명세: `docs/superpowers/specs/2026-12-11-junit5-random-seed-design.md`, 구현 직전 SHA-256을 재계산한다. 현재 명세 후보는 `fad62934623a289773a12cc99a9bd89a5867deb701c7dda1477e5fe63803a4e1` 검토 대상이며, 이후 변경 시 계획과 검토 입력을 함께 갱신한다.
- 명세 검토: 성능·보안·안정성 관점에서 현재 해시 `d3d134a122af5663ddc41e75b0d8a6ef4e8772325a88b4ae761ff248eea19d5b`를 재검토했고 P0/P1을 0으로 확인했다. P2와 verification gap은 구현 경계와 PR에 반영했다.
- 보존 범위: 기존 `RandomizedTest` CLASS/FILE/FUNCTION target, `RandomValue` target/default/signature, public `RandomExtension()` no-argument constructor, 기존 random-beans builder 설정과 collection/type/excludes 규칙.
- 의도적 변경: static `@RandomValue` 거부, `PER_CLASS` concurrent field 거부, `PER_CLASS` method-only constructor/초기 field 미지원, invocation 종료 후 field 복원, 실패 event의 seed 기록.
- 외부 부작용: 문서·코드·테스트·benchmark module은 PR에 포함하지만 버전 bump, publish, merge, tag, workflow dispatch, issue close는 하지 않는다.

## 변경 파일 지도

| 영역 | 파일 | 책임 |
|---|---|---|
| 공개 API | `testing/junit5/src/main/kotlin/io/bluetape4k/junit5/random/RandomSeed.kt` | runtime CLASS/FUNCTION `@RandomSeed(seed: Long)`와 composed extension 등록 |
| generator | `testing/junit5/src/main/kotlin/io/bluetape4k/junit5/random/EnhancedRandomSupport.kt` | 기존 builder 설정을 seed별 generator factory로 보존 |
| seed policy | `testing/junit5/src/main/kotlin/io/bluetape4k/junit5/random/RandomSeedPolicy.kt` | class/method/generated 우선순위, generated logging opt-in/CI truth table |
| state/store | `testing/junit5/src/main/kotlin/io/bluetape4k/junit5/random/RandomInvocationState.kt` | initialization/invocation state machine, Store key, immutable watcher copy |
| field support | `testing/junit5/src/main/kotlin/io/bluetape4k/junit5/random/RandomFieldSupport.kt` | declared field 정렬, 원래 field 값 보관, all-before-write, rollback/restore |
| failure reporter | `testing/junit5/src/main/kotlin/io/bluetape4k/junit5/random/RandomFailureReporter.kt` | allowlist record, identifier sanitizer, SLF4J fluent event |
| extension orchestration | `testing/junit5/src/main/kotlin/io/bluetape4k/junit5/random/RandomExtension.kt` | JUnit callbacks, resolver, scope, duplicate/concurrency guard |
| unit/contract tests | `testing/junit5/src/test/kotlin/io/bluetape4k/junit5/random/*.kt`, `testing/junit5/src/test/java/io/bluetape4k/junit5/random/RandomSeedJavaContractTest.java` | 정책·generator·lifecycle·ABI·로그·동시성 회귀 |
| benchmark | `benchmark/junit5-benchmark/build.gradle.kts`, `src/benchmark/kotlin/io/bluetape4k/junit5/random/RandomExtensionBenchmark.kt`, `benchmark-argv-allowlist.json`, `scripts/*` | 비공개 JMH workload, strict argv/parser/negative tests |
| 사용자 문서 | `testing/junit5/README.md`, `testing/junit5/README.ko.md`, `CHANGELOG.md` | Kotlin/Java 등록·seed·lifecycle·실패 로그·보안·migration |

새 benchmark module은 `settings.gradle.kts`의 기존 auto-registration으로만 등록한다. `gradle/libs.*.toml`, production dependency, CI module row는 수정하지 않는다.

## 실행 순서

### Task 1 — 기준 고정과 RED 계약

**Files:** 계획·명세 read-back, 신규 테스트 파일.

- [ ] 명세와 계획의 SHA-256, `git status`, `origin/develop` head, issue #1949 live metadata를 기록한다.
- [ ] `RandomSeedApiContractTest`에서 annotation retention/target/value와 `RandomExtension()` public no-arg constructor를 먼저 검증한다.
- [ ] `RandomSeedPolicyTest`에서 method > class > generated 우선순위, explicit seed 기본 기록, generated seed의 opt-in + `CI=false|0|no`, missing/unknown CI 생략을 고정한다.
- [ ] `RandomGeneratorFactoryTest`에서 같은 seed·같은 호출 순서의 값 일치, 다른 invocation generator의 상태 격리, 기존 builder 설정(객체 풀·깊이·charset·길이·collection size·classpath scan·override·ignore error)을 검증한다.
- [ ] `RandomExtensionLifecycleTest`에 아직 없는 API를 참조하는 RED fixture를 추가한다: `PER_METHOD` class/method registration constructor·초기 field, `PER_CLASS` class registration, method-only constructor 실패, `@BeforeAll`/`@BeforeEach`/test/`@AfterEach` parameter, repeated/parameterized invocation.
- [ ] `RandomFieldRollbackTest`에 null/lateinit, field 정렬, all-values-before-write, partial write rollback, `@AfterEach` restore, nested outer field, static field 오류 fixture를 작성한다.
- [ ] `RandomFailureReporterTest`와 `InMemoryLogbackAppender` fixture에 allowlist key, Base64 method, denylist/length/non-ASCII/cap, rendered `%kvp`와 sink 경고를 고정한다.
- [ ] RED 실행: `./gradlew :bluetape4k-junit5:test --tests 'io.bluetape4k.junit5.random.*' --no-parallel`.

**완료 증거:** 새 API/내부 타입 부재로 RED가 확인되고 기존 테스트 실패 원인이 새 계약으로 분리된다.

### Task 2 — 공개 API와 generator factory

**Files:** `RandomSeed.kt`, `EnhancedRandomSupport.kt`, `RandomSeedPolicy.kt`.

- [ ] `RandomSeed`를 runtime `CLASS`/`FUNCTION`, `@MustBeDocumented`, `@ExtendWith(RandomExtension::class)`로 추가한다. FILE target은 추가하지 않는다.
- [ ] `EnhancedRandomSupport.kt`의 전역 mutable singleton을 제거하고 `newEnhancedRandom(seed: Long)` factory로 바꾼다. `DefaultEnhancedRandom`의 builder 옵션과 기존 inline `newObject`/`newList` helper source compatibility는 유지한다.
- [ ] generated seed는 `ThreadLocalRandom.current().nextLong()`으로 만들고 값의 유일성을 보장하지 않는다.
- [ ] policy는 현재 class/method에 직접 선언된 annotation만 읽고 superclass/enclosing/provider/lifecycle annotation은 상속하지 않는다.
- [ ] Task 1 정책·factory 테스트를 GREEN으로 만든다.

### Task 3 — initialization/invocation Store state

**Files:** `RandomInvocationState.kt`, 필요 시 `RandomExtension.kt` 보조 호출.

- [ ] initialization state와 invocation state를 서로 다른 Namespace/key로 정의한다. state는 `NOT_STARTED → PREPARED → WRITING → WRITTEN → CLEANED`를 단조롭게 전이하고 중복 cleanup을 무시한다.
- [ ] `TestInstantiationAwareExtension.getTestInstantiationExtensionContextScope()`를 `TEST_METHOD`로 구현한다. JUnit `PER_CLASS`가 제공하는 class scope에서는 method-only constructor/최초 field를 시도하지 않는다.
- [ ] `PER_METHOD` constructor parameter와 post-processor가 같은 method Store의 독립 initialization generator를 공유하되 다른 test instance/Store와 섞이지 않게 한다. 명시 class seed가 있으면 class/instance generator가 같은 seed에서 시작하되 instance는 공유하지 않는다.
- [ ] class scope `@BeforeAll`/`@AfterAll` parameter용 generator와 method invocation generator를 분리한다. method seed는 initialization state를 바꾸지 않는다.
- [ ] disabled/missing holder는 `AfterEachCallback`에서 조용히 no-op하고, state가 필요한데 없을 때만 seed 없는 `RANDOM_STATE_MISSING` event를 만든다.
- [ ] Task 1 lifecycle/state RED를 GREEN으로 만든다.

### Task 4 — field·parameter injection과 lifecycle rollback

**Files:** `RandomFieldSupport.kt`, `RandomExtension.kt`, 기존 random tests.

- [ ] 기존 target type 분기(Set/List/Collection/Stream/Sequence/Iterator/Iterable/String/single object), `size`, `type`, `excludes`를 generator 인자로 옮긴다.
- [ ] 현재 instance의 declared non-static `@RandomValue` field만 이름순(`declaringClass.name + field.name`)으로 처리한다. 상속/outer field는 재주입하지 않는다. raw `Field.get/set`과 접근성 설정을 사용한다.
- [ ] post-process에서 초기 field 값을 보관하고 초기 generator가 만든 값을 all-before-write로 생성한 뒤 기록한다. write 실패 시 보관한 값으로 rollback한다.
- [ ] `BeforeEachCallback`은 invocation state를 준비하고 새 field 값을 모두 만든 뒤 WRITING으로 전환한다. 사용자 `@BeforeEach`/test/`@AfterEach` parameter는 같은 invocation generator를 사용한다.
- [ ] `AfterEachCallback`은 사용자 `@AfterEach` 뒤 원래 field 값을 복원하고 state를 CLEANED로 만든다. existing failure가 있으면 primary를 보존하고 cleanup marker만 suppressed로 붙인다. aborted+cleanup은 JUnit ThrowableCollector가 cleanup을 primary로 승격할 수 있음을 테스트로 기록한다.
- [ ] static field는 쓰기 전 `STATIC_RANDOM_VALUE_FIELD` exact error로 거부한다. `PER_CLASS` concurrent field는 `CONCURRENT_PER_CLASS_RANDOM_VALUE_FIELD`로 거부한다.
- [ ] 기존 `RandomExtensionFieldTest`/`RandomExtensionParameterTest`를 새 deterministic contract와 충돌하지 않게 보강하고 Task 1 회귀를 GREEN으로 만든다.

### Task 5 — duplicate registration과 factory/failure callbacks

**Files:** `RandomExtension.kt`, `RandomFailureReporter.kt`, duplicate/factory tests.

- [ ] 선언형 확장의 `TestInstancePreConstructCallback`에서 class hierarchy와 현재 method의 `@RegisterExtension` field를 검사한다. declared type이 정확히 `RandomExtension`이 아닌 숨김 field는 고정 구성 오류로 거부한다.
- [ ] 선언형 + programmatic 혼합 또는 복수 programmatic field는 `DUPLICATE_RANDOM_EXTENSION` exact code/message로 random 생성·field write 전에 거부한다. 단일 programmatic field는 허용한다.
- [ ] `TestWatcher`는 root Store의 immutable `{effectiveSeed, seedSource, cleanupFailed}` 사본만 읽고 callback `finally`에서 제거한다. raw `UniqueId`, throwable/message, object/value는 logger에 전달하지 않는다.
- [ ] `@TestFactory` 본문은 `InvocationInterceptor.interceptTestFactoryMethod`에서 failure event를 기록하고 원래 throwable을 재전파한다. lazy stream/dynamic child는 replay 범위 밖으로 유지한다.
- [ ] failure reporter는 `random_seed_failure`, `failureCode`, optional `effectiveSeed`, sanitized `testClass`, `testMethodB64`, `invocationIndex`만 기록한다. explicit seed는 기본 기록하고 generated seed는 지정된 opt-in/CI truth table에서만 기록한다.
- [ ] identifier sanitizer에 NFKC/`Locale.ROOT`, 허용 문자·byte cap·denylist·Base64URL 및 전체 1024-byte cap을 적용한다. sanitizer가 완성되기 전 fluent key-value를 호출하지 않는다.
- [ ] 기존/cleanup failure, aborted, disabled, `@BeforeAll` failure, repeated launcher 실행에서 event 중복과 retained Store가 없는지 검증한다.

### Task 6 — parallel/concurrency와 Java ABI

**Files:** `RandomExtensionConcurrencyTest.kt`, `RandomSeedJavaContractTest.java`, 필요 시 `ExtensionTester.kt` 보조 설정.

- [ ] JUnit launcher configuration으로 fixed parallelism 8, concurrent default, same-thread classes를 설정하고 8개 `PER_METHOD` instance의 constructor/초기 field/invocation generator가 서로 섞이지 않는지 검증한다.
- [ ] 병렬 `PER_METHOD` parameter/field test의 checksum과 instance identity를 확인하고 `PER_CLASS` field concurrent 거부를 확인한다.
- [ ] Java fixture에서 `@RandomSeed(seed = 42L)`, `@RandomValue`, public `RandomExtension()` no-arg constructor와 annotation descriptor를 compile/run한다. 기존 `RandomizedTest`/`RandomValue` Java 소비도 보존한다.
- [ ] `javap -public -s`로 기존 public signature와 신규 `RandomSeed` descriptor를 저장하고 비교한다.

### Task 7 — benchmark module과 strict harness

**Files:** `benchmark/junit5-benchmark/build.gradle.kts`, benchmark source, `benchmark-argv-allowlist.json`, parser/validator tests/scripts.

- [ ] Kotlinx Benchmark plugin `0.4.17`, JMH `1.37`, runtime과 `:bluetape4k-junit5` test contract만 사용해 비공개 module을 만든다. `compileBenchmarkKotlin`/`benchmarkBenchmarkJar` task inventory를 확인한다.
- [ ] 명세의 8 selector와 deterministic fixture overlay, input seed/shape/checksum/source fingerprint를 구현한다. baseline/candidate에 같은 overlay를 적용하고 fingerprint가 다르면 fail-closed한다.
- [ ] JMH `-f 1`, `-t 1`, fixed `-wi/-i/-w/-r/-wbs/-bs`, `-jvmArgs`와 canonical JDK 25 identity를 parser가 exact-match하게 한다. 세 fork median 후 네 paired-run median을 계산한다.
- [ ] argv allowlist JSON Schema와 정확히 8개(`task_inventory`, `compile_and_package`, `java_identity`, `host_probe`, `jmh_sample`, `jmh_parallel_throughput`, `gitleaks_raw`, `gitleaks_public`) action의 required/unique/additionalProperties=false 규칙, 외부 trusted digest, 실행 직전 rehash, canonical path/owner/mode, symlink·기존 target·O_EXCL·atomic no-clobber rename negative test를 구현한다. `host_probe`는 검증된 Python interpreter/script/schema의 digest와 `--runner-id` binding, 30초 freshness를 manifest에 남긴다.
- [ ] raw artifact root는 worktree/repository 밖 absolute realpath로 만들고 raw/public aggregate를 pinned gitleaks binary/config으로 각각 검사한다. JMH `-rff`와 stdout/stderr는 예약 전 비존재·symlink 검사를 거친 뒤 `O_EXCL`로 만든 동일 inode의 `.partial` staging에 기록하고, 정상 parse/hash/gitleaks 검증 뒤 같은 filesystem의 no-clobber atomic rename으로 `.json`을 만든다. 오류·중단·orphan staging은 `.incomplete`로만 격리하고 0700/0600 mode와 retention 기록을 남긴다.
- [ ] `scripts/probe-host.py --schema v1`을 각 side/pair 전후 실행해 OS/arch/CPU/power/thermal/`concurrent_heavy_work` schema와 raw source를 기록한다. `powerState=AC`, `thermalState=NOMINAL`, `concurrent_heavy_work=absent`, fresh timestamp/runner id가 아니면 aggregate를 만들지 않는다.
- [ ] benchmark는 제품 test gate와 분리해 실행하되, parser/validator unit test와 argv negative test를 먼저 GREEN으로 만든다. 실제 JMH 비교가 host/JDK/artifact 조건을 충족하지 못하면 raw를 업로드하지 않고 명시적 verification gap으로 남긴다.

### Task 8 — README/KDoc/CHANGELOG

**Files:** `testing/junit5/README.md`, `testing/junit5/README.ko.md`, public KDoc, root `CHANGELOG.md`.

- [ ] Kotlin/Java class-level `@RandomSeed`, method seed 우선순위, `@RandomizedTest`/`@ExtendWith`/`@RegisterExtension` 선택과 `PER_METHOD`/`PER_CLASS` matrix를 양 README에 대칭으로 작성한다.
- [ ] 기존 Kotlin `@file:RandomizedTest` 예제를 class-level annotation으로 옮기는 before/after를 추가하고 FILE target은 compatibility-only임을 설명한다.
- [ ] 실패 event key, `%kvp`/JSON sink, explicit/generated seed logging 조건, external sink 전달 가능성, synthetic-only/security 금지를 문서화한다.
- [ ] field restoration, static/concurrent rejection, cleanup/aborted behavior, factory replay boundary와 deterministic replay 절차를 예제와 함께 설명한다.
- [ ] `CHANGELOG.md`에 한국어 `추가`/`변경` 항목으로 API·field 동작 변경·migration·`-SNAPSHOT` 자동 발행 경계를 기록한다. 새 public API KDoc은 한국어로 작성한다.
- [ ] `audit-korean-terms.mjs`와 `git diff --check`를 문서 변경마다 실행한다.

### Task 9 — 검증·통합·PR

- [ ] targeted compile/test: `./gradlew :bluetape4k-junit5:compileKotlin :bluetape4k-junit5:compileTestKotlin`.
- [ ] random suite: `./gradlew :bluetape4k-junit5:test --tests 'io.bluetape4k.junit5.random.*' --no-parallel`.
- [ ] full module: `./gradlew :bluetape4k-junit5:test :bluetape4k-junit5:detekt --no-parallel`.
- [ ] benchmark task inventory/compile: `./gradlew :junit5-benchmark:tasks --all`, `./gradlew :junit5-benchmark:compileBenchmarkKotlin :junit5-benchmark:benchmarkBenchmarkJar`.
- [ ] public ABI/Java fixture, `git diff --check`, Korean terminology audit, changed-file gitleaks scan, and relevant repository contract scripts.
- [ ] 실패한 검증은 실패 task와 raw output을 먼저 보존하고 원인을 수정한 뒤 같은 명령을 재실행한다. 기존 baseline failure는 정확한 기준 head와 비교해 신규 진단과 분리한다.
- [ ] 모든 로컬 검증 결과와 known gap을 `docs/superpowers/reviews/2026-12-12-issue-1949-random-seed-implementation-review.md`에 한국어로 기록한다. 계획·명세 SHA, 변경 파일, 테스트 수/skip/error, ABI와 benchmark artifact 상태를 포함한다.
- [ ] Lore trailer를 포함한 한국어 commit을 만든다. commit 전 `git status`, diff, test evidence를 재확인하고 unrelated root worktree 변경은 포함하지 않는다.
- [ ] branch를 push하고 `gh pr create --base develop --head feat/issue-1949-random-seed`로 한국어 PR을 만든다. PR body에 `Closes #1949`, 변경 요약, 검증 명령/결과, known gap을 기록한다.
- [ ] PR 생성 직후 live read-back: exact head SHA, base/head, changed files, issue linkage, checks URL/status를 확인한다. CI가 끝나지 않았거나 실패하면 PR 생성 완료만 보고하고 merge는 하지 않는다.

## 위험과 복구

- JUnit method scope를 잘못 선택하면 constructor/field state가 class Store로 섞인다. `TestInstantiationAwareExtension` source와 concurrent launcher fixture를 먼저 확인하고, `PER_CLASS`의 class-scope 강제를 우회하지 않는다.
- random-beans 객체 생성 실패와 field reflection 실패는 생성 전/쓰기 중 두 단계로 분리해 rollback한다. 실패 시 기존 field 값을 버리거나 다른 generator로 대체하지 않는다.
- callback 순서와 ThrowableCollector가 cleanup failure를 승격할 수 있다. primary/suppressed chain을 테스트로 고정하고 reporter는 watcher callback에서 한 번만 실행한다.
- 로그에는 seed·식별자가 외부 sink로 전달될 수 있다. allowlist/sanitizer를 우회하는 fallback logging을 추가하지 않는다.
- benchmark artifact가 path/symlink/digest policy를 위반하면 즉시 중단하고 `.incomplete`만 보존한다. raw data나 full environment를 PR에 올리지 않는다.
- 복구는 파일 단위로 수행하며 `git reset --hard`, 광범위한 삭제, unrelated dirty diff discard를 사용하지 않는다. 구현 변경이 실패하면 해당 단계의 새 파일과 테스트만 되돌리고 기준 명세·사용자 변경은 보존한다.

## 완료 기준

- [ ] Task 1–8의 변경·테스트·문서가 완료되고 Task 9의 targeted/full verification이 fresh evidence로 기록된다.
- [ ] P0/P1 code/spec review finding이 0이고 remaining P2/verification gap이 PR에 명시된다.
- [ ] 기존 public API/ABI와 기존 random-beans builder 동작이 보존된다.
- [ ] `@RandomSeed` explicit replay, generated opt-in logging, state isolation, field restoration, duplicate/concurrency rejection, factory failure boundary가 회귀 테스트로 증명된다.
- [ ] PR이 `develop` 대상 open 상태이며 exact head/read-back evidence가 있다. merge, publish, tag, issue close는 수행하지 않는다.

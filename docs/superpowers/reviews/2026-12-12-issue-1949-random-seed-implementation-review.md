# #1949 JUnit5 random seed 구현 검토

## 범위와 기준

- 이슈: [#1949](https://github.com/bluetape4k/bluetape4k-projects/issues/1949)
- 기준 branch: `origin/develop` `3fdb04dec28ee4d94a2f4055b1c78d98c2283ddf`
- 구현 branch: `feat/issue-1949-random-seed`
- 명세 SHA-256: `d3d134a122af5663ddc41e75b0d8a6ef4e8772325a88b4ae761ff248eea19d5b`
- 계획 SHA-256: `48f87b5e35adcf1519e3aab20a59ec16d5b5b79b0f111525ebccb2a782648dc9`

목표는 기존 `RandomizedTest`/`RandomValue` 계약을 유지하면서 `@RandomSeed`와 invocation 격리, field rollback, 실패 seed 기록을 추가하는 것이다. 구현은 `testing/junit5`와 비공개 `benchmark/junit5-benchmark`에 한정했으며 dependency version, publish, merge, tag, issue close는 수행하지 않았다.

## 구현 결과

- `RandomSeed`, `RandomSeedPolicy`, `RandomInvocationState`, `RandomFieldSupport`, `RandomFailureReporter`를 추가했다.
- `RandomExtension`에 `TestInstantiationAwareExtension` method scope, constructor/field 초기화, invocation별 generator/state, lifecycle cleanup, duplicate/concurrency guard, factory failure 경계를 구현했다.
- 초기 field 값은 보관하고 생성·쓰기 실패와 invocation 종료 시 원래 값으로 복원한다. static field와 `PER_CLASS` concurrent field는 명시 오류로 거부한다.
- 실패 event는 `random_seed_failure`와 제한된 failure code/seed/class/method/index만 기록하고 식별자·길이·denylist 경계를 적용한다. 생성 seed는 문서화된 opt-in과 `CI=false|0|no` 조건에서만 기록한다.
- Kotlin/Java README, Korean `CHANGELOG.md`, API/KDoc, benchmark harness 설명을 보강했다.

## 검증 증거

| 영역 | 결과 |
|---|---|
| focused random + Java 계약 테스트 | `82` tests passed, failures/errors `0` |
| 전체 `:bluetape4k-junit5:test --rerun-tasks` XML | `379` tests, failures `0`, errors `0`, skipped `3`; Gradle result collector의 `in-progress-results-generic.bin` race로 task exit `1` |
| Detekt | `:bluetape4k-junit5:detekt` 성공. unrelated 기존 `TooGenericExceptionThrown` 경고 4건은 수정하지 않음 |
| ABI | `javap -public`에서 `RandomSeed.seed(): long`, `RandomExtension()` no-arg와 기존 public API 확인 |
| classfile | `RandomExtension.class` major `65` |
| benchmark policy | argv validator 성공, Python policy/host probe tests `7`개 성공, task inventory/compile/JMH jar 생성 성공 |
| JMH smoke | one selector, `-f 1`, short warmup/measurement JSON 출력 성공 |
| 변경 무결성 | `git diff --check` 성공 |

## 독립 검토

명세 security/stability 재검토에서 P0/P1 `0`으로 확인했다. JUnit 6.0.3 callback ordering, `.partial` O_EXCL/inode/atomic rename, host probe binding/freshness, sanitizer와 seed logging 경계가 명세와 일치한다.

## 알려진 gap과 위험

1. 저장소 Gradle runtime floor가 JVM 25이므로 `JAVA_HOME`을 JDK 21로 고정한 직접 Gradle 실행은 buildSrc 단계에서 거부됐다. 대신 JVM 21 호환 대상 classfile major `65`와 Gradle의 Java 21 toolchain 관련 compile 결과를 확인했다.
2. strict balanced JMH 3-fork/4-pair 비교는 기본 benchmark task가 장시간 실행되어 안전하게 종료했다. host probe, external artifact root, gitleaks aggregate를 만들지 않았고 raw output도 PR에 포함하지 않았다. 따라서 benchmark 성능 비교는 PR에서 verification gap으로 표시한다.
3. 전체 모듈 test의 product XML은 실패가 없지만 Gradle binary result collector race가 재현되어 task 자체를 녹색으로 주장하지 않는다.
4. Korean terminology audit의 기존 README/CHANGELOG 용어 findings는 baseline이며 이번 변경 줄의 `git diff --check`와 신규 문서는 통과했다.

## 판정

코드·계약 테스트·문서·benchmark harness는 PR로 검토할 수 있는 상태다. 위 세 가지 검증 gap은 PR 본문에 그대로 기록하고, CI와 reviewer 결과가 갱신되기 전에는 merge하지 않는다.

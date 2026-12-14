# #1952 LocalDate 범위 구현 계획 통합 리뷰

## 리뷰 대상과 범위

- 대상 계획: `docs/superpowers/plans/2026-12-13-issue-1952-localdate-range-plan.md`
- 계획 blob: `c8579f00af2a6a24bbe72459657ea3357a3aa6e3`
- 승인 설계: `docs/superpowers/specs/2026-12-13-issue-1952-localdate-range-design.md` (`75d7cc908`에 포함)
- 기준: `origin/develop` = `7f5ca9ec4899906c10e0bc59e4ef3f17f968ad52`
- 현재 HEAD: `75d7cc908`
- lane: Type-A full-feature, Step 3-R plan review
- 구현·모듈 테스트·ABI 실행은 아직 시작하지 않았다.

## 독립 관점 결과

| 관점 | 판정 | 핵심 근거와 처리 |
| --- | --- | --- |
| Developer/API | PASS | 기존 generic descriptor와 `TemporalClosedRange`/`TemporalOpenedRange` 계약을 유지하고, named factory·세 인자 생성자·Kotlin/Java fixture를 분리했다. 이전 API 리뷰의 fixture 순서, fail-fast, opened API P1을 Task 1/3/6에 반영했다. 최신 위임 재검토는 작업 디렉터리 불일치와 시간 초과로 결과를 반환하지 않아 main이 현재 계획을 직접 재검토했다. |
| 운영/재현성 | PASS | baseline/feature `cd`, 절대 fixture 경로, attempt별 빈 output/worktree, expected exit·stdout/stderr·javap·linkage manifest를 Task 6/8에 고정했다. 이전 운영 리뷰의 baseline 경로·cleanup·diagnostics P1을 반영했다. |
| 사용자/호출자 | PASS | 두 README의 동일 예제, indexed 월말 의미, `Duration`/`Period` 선택 기준, interval `contains`, custom amount migration, operator/coroutine 범위를 Task 7에 고정했다. 이전 사용자 리뷰의 loader false-positive와 문서 placeholder P1/P2를 제거했다. 최신 위임 재검토는 작업 디렉터리 불일치로 결과를 반환하지 않아 main이 Task 4/7을 직접 재검토했다. |
| 성능/동시성 | PASS | 지수 확장·이진 탐색·checked arithmetic, synchronized cache, fresh cold contention, `MultithreadingTester.run()` 외부 timeout, MIN/MAX bounded smoke, warm 반복을 고정했다. allocation budget은 public contract가 아니므로 `N/A` 근거를 명시했다. |
| 보안/직렬화 | PASS | 파생 step/cache는 transient, LocalDate는 proxy, direct `readObject`·null/malformed/invariant를 `InvalidObjectException`으로 거부하고 입력 경계의 `ObjectInputFilter`를 명시했다. custom amount의 `toString`·`units`·`get`·`addTo`·`subtractFrom` 미호출 canary를 closed/open 양쪽에 추가했다. |
| 안정성/경계 | PASS | singleton capability-only 검증, LocalDate 전용 양의 step, temporal overflow와 arithmetic overflow 분리, Duration 지점 열거, monthly `isEmpty`/`toString` 회귀, detached ABI matrix를 반영했다. |

## 주요 발견과 수정

| 초기 등급 | 발견 | 계획 반영 |
| --- | --- | --- |
| P1 | 모든 테스트 소스를 한 번에 컴파일하는 Gradle 특성 때문에 red test 순서가 깨질 수 있음 | LocalDate/support 테스트를 Task 2/4로 이동하고 기존 progression red test만 먼저 둠 |
| P1 | 첫 후보 실패가 lazy `last`까지 지연됨 | `validateStepCompatibility` + `validateFirstCandidate`를 constructor 경계에 고정 |
| P1 | singleton에서 unsupported 조합이 통과할 수 있음 | `plus` 없이 capability만 검사하고 singleton candidate만 생략 |
| P1 | custom amount callback/`toString` 호출 위험 | 타입 분류 전용 branch, 타입명 오류 메시지, closed/open canary |
| P1 | Period arithmetic overflow가 boundary로 묵살될 수 있음 | checked index/product overflow는 항상 `IllegalArgumentException(cause=ArithmeticException)` |
| P1 | synchronized lazy와 Serializable 파생 필드 충돌 | transient cache/step, LocalDate serialization proxy, 두 cache 상태 round-trip |
| P1 | baseline ABI 명령이 현재 worktree에서 실행되거나 stale output을 재사용할 수 있음 | attempt별 detached baseline, `cd` 고정, 빈 output 검사, 절대 경로·manifest |
| P1 | 한 classloader가 baseline/feature 동일 FQCN 중 하나만 읽을 수 있음 | baseline-existing를 feature runtime에서 별도 child-first loader로 실행하고 code source를 확인 |
| P2 | allocation benchmark와 계산 횟수 hook 부재 | 생산 코드 hook/benchmark dependency는 추가하지 않고 O(log N) source invariant·bounded/warm smoke를 acceptance에 기록, allocation은 N/A |
| P2 | `MultithreadingTester` 자체 timeout 부재 | 전체 `.run()`을 `assertTimeoutPreemptively`로 감싸고 finally shutdown을 확인 |

## 통합 판정

- P0: `0`
- P1: `0` (위 발견은 모두 계획에 반영됨)
- P2: 성능 allocation은 public contract 밖의 N/A로 명시했고, 표준 `java.time` monotonicity는 indexed candidate invariant와 경계 테스트로 검증한다.
- spec-to-task 추적: LocalDate API `Task 4`, generic Period/indexed `Task 2-3`, edge/failure/performance `Task 1/5`, ABI/consumer `Task 6`, 문서 `Task 7`, 전체 DoD `Task 8`.
- 구현 stop condition: 이 계획 승인 전에는 코드·테스트·문서 구현 mutation을 시작하지 않는다.

## Step 3-R 체크리스트

| 항목 | 결과 |
| --- | --- |
| 요구사항·승인 spec 추적 | PASS |
| 파일·심볼·변경 순서 | PASS |
| red → implementation → green 순서 | PASS |
| 실패 시점·cause·overflow | PASS |
| bounded 성능·동시성 | PASS |
| serialization·untrusted input 경계 | PASS |
| Kotlin/JVM ABI·기존 consumer | PASS |
| baseline/feature 재현성과 cleanup | PASS |
| README/CHANGELOG·migration | PASS |
| rollback·PR 전 CI 경계 | PASS |
| receipt/mutation-check/worktree 규칙 | PASS |
| placeholder·후속 의존성 read-back | PASS |

## Writer gate와 검증 증거

- SPW-01~05: PASS
- KO-01~KO-07: PASS
- `git diff --check`: PASS
- `audit-korean-terms.mjs` 계획 파일: PASS, findings `0`
- 구현·모듈 test/build·ABI/linkage·CI: 아직 실행하지 않음 (Step 4 이후)

## Step 3-R 결론

**PASS — 현재 계획 기준 P0=0, P1=0.** 계획 커밋 후 사용자 승인 대기 상태이며, 승인 전에는 Task 1 구현을 시작하지 않는다.

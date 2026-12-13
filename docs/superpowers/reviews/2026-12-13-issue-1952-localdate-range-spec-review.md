# #1952 설계 spec 통합 리뷰

## 리뷰 대상과 범위

- 대상 spec: `docs/superpowers/specs/2026-12-13-issue-1952-localdate-range-design.md`
- 리뷰 대상 blob: `3ab120330b07efd4e138d62e2931e40d04e45016`
- 기준 브랜치: `origin/develop`
- 리뷰 유형: Type-A Step 2-R
- 구현 변경: 없음. 읽기 전용 리뷰.

## 독립 관점 결과

| 관점 | 결과 | 핵심 확인 |
| --- | --- | --- |
| 성능 | PASS | indexed `Period` 후보의 O(log N) 탐색, checked index arithmetic, thread-safe memoized `last`, 1초 bounded MIN/MAX·`take(1)` 기준 |
| 안정성 | PASS | singleton/empty의 다음 후보 생략, 첫 후보 fail-fast, temporal overflow 종료 규칙, indexed 역방향 월말·윤년 계약 |
| 보안 | PASS | `Duration`/`Period` 외 custom amount 즉시 거부, `units/get/addTo` 미호출, 표준 `java.time` 제한, serialization invariant 재검증 |
| 운영/ABI | PASS | baseline SHA·detached worktree, 양쪽 `javap`, 신규 class baseline exit 1, consumer compile/linkage, rollback owner와 publish 금지 |
| Developer/API | PASS | indexed 월말 semantics, 공개 생성자·named factory·프로퍼티, 기존 descriptor 보존, Gradle runtime linkage 절차 |
| User/caller | PASS | `contains`의 interval 의미, `LocalDate.of` 예제, DST·역방향·월말·operator 비활성화·migration 안내 |

## 주요 발견과 수정

| 최초 우선순위 | 발견 | 반영한 수정 |
| --- | --- | --- |
| P1 | 선형 `plus(step)`로 `last`를 계산하면 큰 날짜 범위가 생성 시 멈출 수 있음 | 단일 단위 `Period`의 indexed 후보와 지수 확장·이진 탐색, checked `Long` arithmetic, memoized `last`로 고정 |
| P1 | `last`와 누적 월말 순회가 O(log N) 계약과 충돌 | 새 `Period` 경로를 시작점 기준 indexed semantics로 고정하고 `last == sequence.last()`를 테스트 |
| P1 | 임의 `TemporalAmount`의 `units/get/addTo`가 비용·방향·DoS 경계를 열어 둠 | `Duration` 또는 단일 단위 `Period`만 허용하고 custom 구현은 메서드 호출 전 거부 |
| P1 | ABI/consumer 검증이 재현 불가능 | baseline/feature CP, exact FQCN/file-facade, Kotlin·Java fixture, baseline expected exit 1, Gradle `testRuntimeClasspath` linkage와 환경변수 전달을 명시 |
| P2 | 혼합 부호·overflow·singleton/empty·DST·`contains` 의미 불명확 | 실패 계약 표, 경계 테스트, interval membership과 indexed calendar 문서 추가 |
| P2/P3 | 공개 생성자·직렬화·README 예제의 세부 계약 부족 | 3인자 생성자/기본 factory, `serialVersionUID`·`readObject` invariant, 실제 `LocalDate.of` 예제와 migration 안내 고정 |

## 통합 판단

- P0: **0건**
- P1: **0건**
- P2: 모두 spec의 실패 계약·테스트·ABI·문서 항목으로 흡수
- P3: 역방향 월말·윤년 예시와 bounded smoke 기준으로 흡수
- 설계 변경은 사용자가 승인한 “LocalDate 전용 API + 명시적 generic `Period` 지원”의
  안전한 세부화이며, operator 자동화·coroutine helper 제외 범위는 유지한다.

### 의도적으로 고정한 호환성 경계

1. 기존 `Duration` 경로와 `TemporalClosedRange`/`TemporalOpenedRange` 생성자,
   `rangeTo`/`until` descriptor는 변경하지 않는다.
2. `Period` 월말 순회는 누적 결과가 아니라 indexed 결과다. 따라서
   `2024-01-31`, `2024-02-29`, `2024-03-31`을 반환한다.
3. custom `TemporalAmount`는 source descriptor는 유지하지만 runtime에서
   명확히 거부한다. 호출자는 `Duration` 또는 단일 단위 `Period`로 전환한다.

## Writer gate

- SPW-01 audience/purpose/evidence: PASS
- SPW-02 artifact contract: PASS
- SPW-03 Korean technical register: PASS
- SPW-04 technical meaning/traceability: PASS
- SPW-05 final read-back: PASS
- KO-01~KO-06 reader-facing review: PASS
- KO-07 `audit-korean-terms.mjs`: PASS

## 검증 증거와 한계

- `git diff --check`: PASS
- `node /Users/debop/.codex/skills/bluetape-writer/scripts/audit-korean-terms.mjs docs/superpowers/specs/2026-12-13-issue-1952-localdate-range-design.md`: PASS
- 구현·단위 테스트·ABI command 실제 실행: 아직 없음. Step 3 plan과 Step 4 구현에서
  spec의 명령과 기대 결과를 실행해야 한다.

## Step 2-R 판정

**PASS — 최신 통합 표에서 P0=0, P1=0.**


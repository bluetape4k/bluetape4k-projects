# R2DBC 동적 tenant connection pool registry 계획 검토

## 검토 범위와 근거

- 검토 대상: `docs/superpowers/plans/2026-12-13-r2dbc-dynamic-tenant-registry-plan.md`
- 기준 설계: `docs/superpowers/specs/2026-12-13-r2dbc-dynamic-tenant-registry-design.md`
- 현재 코드 근거: `data/r2dbc/src/main/kotlin/io/bluetape4k/r2dbc/pool/TenantConnectionRegistry.kt`, `data/r2dbc/src/test/kotlin/io/bluetape4k/r2dbc/pool/TenantConnectionRegistryTest.kt`, `data/r2dbc/build.gradle.kts`, `data/r2dbc/README.md`, `data/r2dbc/README.ko.md`
- 검토 목적: 구현 전에 spec의 수용 기준·public API·lifecycle·성능·보안·문서·호환성 요구가 실행 가능한 순서와 명령으로 계획에 매핑됐는지 확인한다.
- 언어/독자: 구현자, reviewer, maintainer를 위한 Korean technical plan. API 이름, 명령, 경로, 예외와 URL은 원문 토큰을 보존한다.

## 독립 관점 실행 결과

| 관점 | 실행 결과 | 주 세션 보완 |
|---|---|---|
| Performance | bounded wait 내 lane 결과 미수신 | 5.1에 deterministic smoke, `-Pr2dbcDynamicRegistryExtended=true`, 1,000 sample, static registry p99 baseline, borrowed lease 측정 경계를 명시하고 직접 재검토했다 |
| Stability | bounded wait 내 lane 결과 미수신 | 3.1~4.4에서 generation drain, alias holder, reservation failure, cancellation, timeout, `Error`, repeated close와 terminal signal을 직접 대조했다 |
| Security | bounded wait 내 lane 결과 미수신 | 2.1, 3.3, 5.2, 6.4에서 ownership 보존, alias opt-in, raw pool/dispatcher 비노출, diagnostics 비밀값 배제를 직접 대조했다 |
| Developer/API | bounded wait 내 lane 결과 미수신 | 1.1~2.3, 6.4의 정확한 타입 목록·Java getter·`javap` 범위·기존 static 파일 비변경을 직접 대조했다 |
| Operator/Ops | bounded wait 내 lane 결과 미수신 | 4.1~4.3, 5.2, 7.1, 8.2~8.3에서 timeout/rollback/diagnostics/PR exact-head/merge stop을 직접 대조했다 |
| User/caller | bounded wait 내 lane 결과 미수신 | 6.1~6.3에서 README 양 locale, explicit lease, trusted control plane, alias isolation, static fallback/downgrade를 직접 대조했다 |

lane timeout은 PASS를 의미하지 않는다. 각 관점은 아래 main-session integration에서 동일 계획과 설계를 다시 읽어 evidence를 확인했다.

## 통합 findings와 처분

| Priority | 관점 | 근거 | 처분 |
|---|---|---|---|
| P2 | Performance | 초기 초안은 p99 기준을 선언했지만 측정 단위와 static 비교 대상이 짧았다 | 5.1에 `System.nanoTime()`, warmup, 최소 1,000 sample, `TenantConnectionPoolRegistry` baseline, borrowed lease, smoke/extended 명령을 추가했다 |
| P2 | Developer/API | 초기 초안은 diagnostics/state 타입 이름을 묶어 언급했다 | 1.1, 3.1, 4.1, 5.2에 `TenantConnectionPoolRetirementState`, `TenantConnectionPoolRetirementFailureKind`, `DynamicTenantConnectionPoolRegistryState`, 두 diagnostics data class를 명시했다 |
| P2 | Documentation | public feature인데 Unreleased change record가 계획에 없었다 | 6.3에 Korean `CHANGELOG.md` `추가` 항목, Issue #1954 링크, release claim 금지를 추가했다 |
| P3 | Compatibility | Java consumer compile은 source-set compile proof이며 runtime behavior proof는 아니다 | 1.2/6.4에서 compile-only 경계를 명시하고 Kotlin lifecycle tests와 `javap`를 별도 proof로 유지했다 |
| P3 | Stability | performance extended matrix는 CI 기본 경로에서 실행하면 timing flake가 될 수 있다 | 5.1에서 smoke와 extended를 분리하고 extended property 명령을 local-only로 고정했다 |

P0=0, P1=0이다. P2는 계획에 반영했고 P3는 의도와 재실행 경계를 기록했다. 추가 사용자 결정이 필요한 미확정 사항은 없다.

## Spec-to-plan traceability

| Spec 수용 기준 | 계획 task | 구현/검증 evidence |
|---|---|---|
| 1. register/acquire/unregister와 unknown-key fail-closed | 1.1, 2.2~2.3, 3.2, 4.1 | targeted Kotlin tests와 `DynamicTenantConnectionPoolRegistryTest` 전체 |
| 2. active lease drain 후 owned pool 정확히 1회 dispose | 3.1, 3.4 | latch, MockK identity count, retirement await |
| 3. replace old/new 격리 | 3.2, 3.4 | old lease/new acquire isolation test |
| 4. generation lease, alias, borrowed, ownership conflict | 3.1~3.3, 5.2 | alias/borrowed/admission negative tests |
| 5. concurrent route/close와 shared close completion | 4.1, 4.4, 5.1 | latch, `MultithreadingTester`, smoke matrix |
| 6. reservation/disposal/Error/timeout/cancellation | 4.2~4.4, 7.1 | internal seam tests, failure aggregation, NonCancellable test |
| 7. admission과 failed mutation ownership | 2.1, 3.2, 5.2 | constructor/mutation negative tests |
| 8. opaque diagnostics, CAS, readiness, disposed re-register 방지 | 3.1~3.2, 5.2, 6.4 | diagnostics/reflection/`javap`/CAS tests |
| 9. ABI, Java consumer, README, static regression | 6.1~6.5, 7.2 | KDoc/README audit, `testClasses`, `jar`, `javap`, static test |

## Writer gate

| Gate | 결과 | 근거 |
|---|---|---|
| SPW-01 — audience/purpose/evidence | PASS | 위 범위·근거 목록과 exact paths/API/commands를 고정했다 |
| SPW-02 — artifact contract | PASS | ordered TDD tasks, files, commands, failure paths, rollback, PR/merge stop과 traceability를 포함한다 |
| SPW-03 — Korean technical register | PASS | Korean naturalness checklist를 적용했고 code token/identifier/URL/예외를 보존했다. terminology audit 결과는 0 findings이다 |
| SPW-04 — technical traceability | PASS | 승인 spec의 9개 수용 기준을 task와 fresh source anchors에 매핑했다 |
| SPW-05 — read-back | PASS | Markdown 212줄을 최종 read-back하고 `git diff --check`를 통과했다. `TODO`, `TBD`, `placeholder`, `snapshot` loanword finding이 없다 |

## 최종 판정

**Step 3-R: PASS** — 계획은 구현 가능한 순서이며 P0/P1 blocker가 없다. 다음 단계는 계획과 이 검토 artifact를 Lore 형식으로 커밋한 뒤, 깨끗한 `feat/r2dbc-dynamic-tenant-registry-impl` worktree에서 Step 4 TDD를 시작하는 것이다. 기존 `feat/r2dbc-dynamic-tenant-registry` worktree의 unrelated deletion은 보존한다.

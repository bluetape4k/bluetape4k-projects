# Issue #1954 동적 tenant pool registry 설계 통합 검토

## 검토 범위

- 대상 저장소: `bluetape4k-projects`
- 대상 이슈: [#1954](https://github.com/bluetape4k/bluetape4k-projects/issues/1954)
- 검토 기준 HEAD: `108dd13f7bfbf847146acc8404f873214dfe21a6`
- 설계 문서: `docs/superpowers/specs/2026-12-13-r2dbc-dynamic-tenant-registry-design.md`
- 구현·테스트·README 파일: 아직 변경하지 않음
- 기존 worktree의 다른 작업 삭제 변경: 이 검토 범위에서 보존하고 평가하지 않음

## 독립 검토 결과와 통합 조치

| 관점 | 독립 지적 | 현재 설계 조치 | 상태 |
|---|---|---|---|
| API/ABI | public signature, Java overload, unknown-key·CAS 계약이 불명확함 | 정확한 Kotlin API 블록, no-arg/map/limits 생성자, `javap`·Java consumer 기준 추가 | 해결 |
| 성능 | 전역 lock hot path, keys 복사 비용, blocking disposal 위험 | immutable route 표·cached keys, lease 선형화만 lock 보호, 내부 `Dispatchers.IO`, p99 기준 추가 | 해결 |
| 안정성 | alias lease accounting, close 교착, holder retention, Error 집계가 불명확함 | generation별 lease, holder 상태, completion signal, timeout/terminal failure·재관찰 규칙 추가 | 해결 |
| 보안/자원 | raw pool downcast, 무제한 route·retirement, alias 격리 우회 | private entry 구현, delegating `ConnectionFactory`, `maxRoutes`·`maxRetiredGenerations`, `allowSharedPool` 기본 거부 | 해결 |
| 운영 | stuck lease 진단, dispatcher rejection, timeout과 shared completion 충돌 | registry/retirement opaque diagnostics, finite bounded wait, per-call timeout과 shared completion 분리, 내부 executor seam | 해결 |
| 호출자 | `withPool` release 실패 관찰, generation 수명, migration 경로 부족 | `lease.closeSuspending()`, generation 1부터 단조 증가, bounded await overload, README compile-checked 예제 요구 | 해결 |
| rollback | stale operator가 최신 route를 덮거나 disposed old pool을 되살릴 위험 | expected-generation CAS, readiness precondition, disposed old pool 재등록 금지와 static/new-pool fallback 범위 명시 | 해결/범위 제한 |

## 최종 계약 결정

1. 기존 `TenantConnectionFactoryRegistry`와 `TenantConnectionPoolRegistry`는
   수정하지 않는다. 새 dynamic registry만 lease 기반으로 추가한다.
2. public lease와 callback은 실제 `ConnectionPool`이 아닌 dispose 권한 없는
   delegating `ConnectionFactory`를 반환한다.
3. 동일 pool alias는 기본 거부하며, `allowSharedPool = true`인 trusted
   control plane만 같은 isolation domain을 증명한 뒤 사용할 수 있다.
4. `closeTimeout`과 retirement timeout은 wait bound일 뿐 조기 dispose를
   허용하지 않는다. timeout caller는 `CLOSING` 상태와 shared completion을
   다시 관찰할 수 있다.
5. disposal은 registry 내부 `Dispatchers.IO`에서 수행하며, 외부 dispatcher
   수명과 blocking-capable 여부를 public 계약으로 노출하지 않는다.
6. rollback은 disposed pool을 되살리지 않는다. old retirement가 terminal이기
   전에 expected-generation CAS로 새 pool을 활성화하거나 static/new-pool
   fallback을 사용한다.

## 문서 게이트

| 게이트 | 증거 | 결과 |
|---|---|---|
| SPW-01 독자·출처 ledger | Issue #1954, static `TenantConnectionRegistry.kt`, `R2dbcConnectionFactoryRegistry.kt`, cached `r2dbc-pool 1.0.2.RELEASE` source | 통과 |
| SPW-02 구조 완결성 | 문제/근거/대안/정확한 API/ownership/route/retirement/concurrency/failure/compatibility/acceptance/DoD | 통과 |
| SPW-03 한국어 자연성 | `node /Users/debop/.codex/skills/bluetape-writer/scripts/audit-korean-terms.mjs docs/superpowers/specs/2026-12-13-r2dbc-dynamic-tenant-registry-design.md` | 통과, findings=0 |
| SPW-04 traceability | 각 P1/P2 finding을 spec 조항·수용 기준·후속 테스트로 연결 | 통과 |
| SPW-05 readback | spec 전체 재독 및 `git diff --check` | 통과 |

## 남은 구현 검증

현재 문서 검토는 구현 준비 상태를 확인한 것이며 동적 registry가 동작한다는
증거는 아니다. 다음 단계에서 RED 테스트를 먼저 추가하고, route generation,
lease drain, alias, timeout, error aggregation, wrapper capability, Java
consumer, `javap`, Detekt, README parity를 실제 코드로 검증한다.

최종 판정: **설계 문서 검토 완료 — 구현 계획 승인을 기다림**

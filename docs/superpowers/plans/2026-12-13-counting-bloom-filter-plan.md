# #1948 Counting Bloom Filter 구현 계획

## 목표

기존 삭제 불가 `BloomFilter` API를 변경하지 않고, dependency-free 인메모리
Counting Bloom Filter를 별도 계약으로 제공한다. 임시 membership을 다루는
호출자가 Redis나 필터 재생성 없이 `add`/`remove`를 사용할 수 있어야 한다.

## 계약

- `CountingBloomFilter<T>`는 `add`, `remove`, `mightContain`, `clear`와
  active/saturated counter 진단을 제공한다.
- 동일 원소를 여러 번 `add`하면 counter가 누적되고, `remove` 한 번은 한 번의
  삽입만 되돌린다.
- counter는 `maxCounter`에서 포화되며 overflow하지 않는다. 기본값은 4-bit에
  해당하는 15이고, byte counter 범위인 1..255만 허용한다.
- 포화 이후의 삽입 횟수는 저장되지 않으므로 해당 삽입을 모두 정확히 되돌릴 수
  없다는 한계를 계약에 포함한다.
- `remove` 대상이 삽입되지 않았거나 다른 원소와 충돌하면 정확한 membership을
  판별할 수 없다. 모든 대상 counter가 양수이면 감소시키므로 호출자는 성공한
  삽입에 대해서만 remove해야 하며, 그렇지 않으면 false negative가 발생할 수
  있음을 KDoc/README에 명시한다.
- 기존 Bloom Filter와 같은 비 thread-safe 계약을 유지하고 외부 의존성을
  추가하지 않는다.

## 구현 범위

- `CountingBloomFilter.kt`, `InMemoryCountingBloomFilter.kt` 추가
- `BloomFilters.kt`에 `countingBloomFilter` factory 추가
- 중복 삽입, 제거, 충돌 오용, 포화, clear 및 잘못된 설정 테스트 추가
- 영어/한국어 README와 `CHANGELOG.md` 갱신

## 검증

- RED: 새 테스트가 아직 없는 factory/API를 참조해 컴파일 실패함을 확인
- `:bluetape4k-probabilistic:test` 집중 및 기존 Bloom 회귀 테스트
- `:bluetape4k-probabilistic:detekt`, `git diff --check`
- public JVM ABI와 문서 용어 감사

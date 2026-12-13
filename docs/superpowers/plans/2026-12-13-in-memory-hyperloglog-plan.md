# #1950 인메모리 HyperLogLog 구현 계획

## 목표

`utils/probabilistic`에 외부 의존성 없이 JVM 안에서 대략적인 distinct count를
계산하는 HyperLogLog를 추가한다. 기존 Bloom Filter와 Counting Bloom Filter의
API와 동작은 변경하지 않는다.

## 계약

- `HyperLogLog<T>`는 `add`, `count`, `clear`, `merge`를 제공한다.
- 동일 원소를 다시 추가하면 register가 바뀌지 않는 한 `add`는 `false`를 반환한다.
- 기본 precision은 `p=14`이며 register 수는 `2^p`이다. 이론적 상대 표준오차는
  `1.04 / sqrt(registerCount)`로 공개한다.
- `p`는 메모리와 오차의 균형을 조정하는 명시적 설정이며 유효 범위를 검증한다.
- SHA-256과 `BloomHasher` 입력 변환을 사용해 동일 hasher의 입력은 안정적으로
  같은 register/rank를 만든다.
- 작은 cardinality에서는 빈 register 수를 이용한 linear-counting 보정을 적용한다.
- `merge`는 같은 precision, hash semantics, estimator 계약을 가진 인메모리
  구현끼리만 허용하고 호환되지 않으면 예외를 발생시킨다.
- 기본 구현은 thread-safe가 아니며 동시 접근 동기화는 호출자 책임이다.

## 구현 범위

- `HyperLogLog.kt`, `InMemoryHyperLogLog.kt` 추가
- `BloomFilters.kt`에 `hyperLogLog` factory 추가
- 빈 집합, 중복 입력, small/large cardinality, clear, 호환/비호환 merge,
  precision 검증 테스트 추가
- 영어/한국어 README와 `CHANGELOG.md` 갱신

## 검증

- RED: 새 API를 아직 구현하지 않은 상태에서 테스트 컴파일 실패 확인
- `:bluetape4k-probabilistic:test`, `detekt`, `git diff --check`
- public JVM ABI `javap` 확인 및 한국어 문서 용어 감사

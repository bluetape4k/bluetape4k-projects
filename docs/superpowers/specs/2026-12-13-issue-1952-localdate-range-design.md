# #1952 LocalDate 범위와 달력 기반 generic progression 설계

## 상태

- 대상 이슈: `#1952 [utils/javatimes] 달력 연산을 사용하는 LocalDate 범위 지원`
- 대상 모듈: `utils/javatimes`
- 변경 유형: Type-A 기능 추가
- 대상 브랜치: `develop`
- 현재 단계: 승인된 설계 초안

## 사용자 문제

`utils/javatimes`의 temporal range는 현재 `Instant`, `LocalDateTime`,
`OffsetDateTime`, `ZonedDateTime`처럼 밀리초 축으로 계산할 수 있는 타입을
중심으로 동작한다. `LocalDate`는 날짜 단위 순회에 필요한 달력 연산을
사용해야 하지만, 현재 범위 생성자가 `Duration.ofMillis(1)`을 고정으로
사용하고 명시적으로 거부한다.

또한 generic progression의 공개 인자는 이미 `TemporalAmount`이지만, 마지막
요소 계산과 부호 판정이 `TemporalAmount.millis`/`toDurationExact()`에
의존한다. 따라서 `Period.ofMonths(...)`와 `Period.ofYears(...)`처럼
정확한 밀리초로 환산할 수 없는 달력 단계는 실제 `Temporal.plus(step)`가
지원하더라도 사용할 수 없다.

## 목표

1. `LocalDate`에 대해 닫힌 범위와 반개방 범위, 기본 일 단위 순회, 명시적인
   `Period` 단계 순회를 제공한다.
2. 기존 generic progression 함수가 `Period`를 달력 단계로 처리하도록
   확장한다. `LocalDate`뿐 아니라 `LocalDateTime`/`ZonedDateTime` 등에서
   `Period`의 `plus` semantics를 사용할 수 있어야 한다.
3. 기존 `Duration` 기반 progression과 기존 range 생성자의 동작·JVM ABI를
   보존한다.
4. 윤년, 월말 보정, 정방향·역방향, closed/open 경계를 테스트와 문서로
   고정한다.

## 비목표

- 기존 `TemporalClosedRange`의 `Duration.ofMillis(1)` 기본 의미를
  `LocalDate`에 암묵적으로 재사용하지 않는다.
- 이번 변경에서 `LocalDate`의 `..`와 `until` operator를 자동으로
  활성화하지 않는다. operator의 기본 step과 월말 semantics는 별도 설계와
  소비자 ABI 검증이 필요한 후속 범위다.
- coroutine range helper에 LocalDate 전용 API를 추가하지 않는다. 일반
  progression이 확정된 뒤 동일 계약을 재사용할 수 있는지는 후속 이슈로
  판단한다.
- 임의의 사용자 정의 `TemporalAmount`에 대한 최적화나 월말 보정 정책을
  새로 정의하지 않는다. Java `Temporal.plus(Period)`의 기존 semantics를
  따른다.

## 제안 API

### 1. LocalDate 전용 range

전용 range는 기존 `TemporalClosedRange`/`TemporalOpenedRange`의 생성자와
분리하여, 이름으로 기본 달력 단위를 드러낸다.

```kotlin
fun localDateClosedRangeOf(
    start: LocalDate,
    endInclusive: LocalDate,
    step: Period = Period.ofDays(1),
): LocalDateClosedRange

fun localDateOpenedRangeOf(
    start: LocalDate,
    endExclusive: LocalDate,
    step: Period = Period.ofDays(1),
): LocalDateOpenedRange
```

`LocalDateClosedRange`는 `TemporalClosedProgression<LocalDate>`와
`ClosedRange<LocalDate>` 계약을 제공하고, `LocalDateOpenedRange`는
`TemporalOpenedProgression<LocalDate>`의 반개방 경계를 노출한다.

- 전용 range는 정방향(`start <= end`)만 허용한다.
- closed range에서 `start == end`는 한 요소를 포함한다.
- opened range에서 `start == end`는 빈 범위다.
- 역방향 순회는 아래 generic progression API에서 음의 `Period`를 명시한다.
- `endInclusive`는 단계에 맞춰 실제로 도달 가능한 마지막 요소를
  반환한다. 요청한 끝점이 단계에 맞지 않으면 끝점보다 작은 마지막 요소가
  된다.

전용 클래스의 구체적인 생성자 노출 여부와 `EMPTY` 상수는 구현 계획에서
기존 range 클래스의 관례와 ABI 검사 결과를 반영해 확정한다. 사용자가
의존할 주 진입점은 위 named factory로 고정한다.

### 2. generic calendar progression

기존 공개 함수의 이름과 인자 descriptor는 유지한다.

```kotlin
fun <T> temporalClosedProgressionOf(
    start: T,
    endInclusive: T,
    step: TemporalAmount,
): TemporalClosedProgression<T>

fun <T> temporalOpenedProgression(
    start: T,
    endExclusive: T,
    step: TemporalAmount,
): TemporalOpenedProgression<T>
```

추가되는 계약은 다음과 같다.

- `Duration` 단계는 기존 밀리초 기반 마지막 요소 계산을 계속 사용한다.
- `Period` 단계는 `Temporal.plus(step)`를 기준으로 마지막 요소를
  계산한다. `Period.ofDays(1)`도 달력 단계로 취급하여
  `ZonedDateTime`의 DST semantics를 왜곡하지 않는다.
- positive/negative/zero 판정은 `Duration`과 `Period`를 각각의 타입
  semantics로 판단한다. `Period`를 밀리초로 환산하려고 하지 않는다.
- 단계가 temporal 타입에 적용되지 않거나 다음 값이 현재 값보다
  진행하지 않는 경우에는 범위 생성 시 명확한 `IllegalArgumentException`
  (원인 예외 포함)을 반환한다.
- closed progression의 `last`와 `sequence()`는 동일한 `plus(step)` 계약을
  사용하여, 마지막 요소 계산과 실제 순회가 서로 다른 결과를 만들지 않게
  한다.

달력 단계의 마지막 요소는 다음 경계를 넘기 직전의 값을 반환한다. 예를
들어 `LocalDate.of(2024, 1, 31)`에서 `Period.ofMonths(1)`을 적용하면 Java
`LocalDate.plusMonths`의 월말 보정에 따라 `2024-02-29`, 이후
`2024-03-29`가 된다. 별도의 “항상 월말 유지” 정책은 이 변경에 포함하지
않는다.

## 동작 계약

| 경우 | 기대 동작 |
| --- | --- |
| `LocalDate` 기본 closed | 1일씩, 양 끝 포함 |
| `LocalDate` 기본 open | 1일씩, 시작 포함·끝 제외 |
| `Period.ofWeeks(1)` | 7일 달력 간격 |
| `Period.ofMonths(1)` | `LocalDate.plusMonths` 월말 보정 |
| `Period.ofYears(1)` | 윤년·평년을 Java calendar semantics로 처리 |
| 시작 == 끝, closed | 시작 하나를 반환 |
| 시작 == 끝, open | 빈 progression |
| 시작 > 끝, generic + 양의 step | 잘못된 방향으로 거부 |
| 시작 < 끝, generic + 음의 step | 잘못된 방향으로 거부 |
| `Duration` + 기존 시간 타입 | 현재 결과와 동일 |
| `LocalDate` + `Duration` | 달력 단계 API 사용을 유도하는 명확한 오류 |

## 호환성 및 안전성

- 기존 `TemporalClosedRange<T>(start, endInclusive)`와
  `TemporalOpenedRange<T>(start, endExclusive)` 생성자 descriptor를
  변경하지 않는다.
- 기존 `temporalClosedRangeOf`, `rangeTo`, `until`의 LocalDate 거부와
  기존 시간 타입의 기본 1밀리초 semantics를 이번 변경에서 유지한다.
- generic progression의 기존 `TemporalAmount` 인자와 반환 타입은
  그대로 두고 내부 계산만 calendar-aware로 보완한다.
- `Duration` 경로는 기존 `getProgressionLastElement(..., stepMillis)`를
  보존하고, `Period` 경로만 별도 계산기를 사용한다. 이를 통해
  `Instant`와 밀리초 기반 `LocalDateTime` 회귀 범위를 좁힌다.
- Kotlin/JVM ABI 검사와 기존 소비자 컴파일 검증을 구현 후 실행한다.

## 검증 계획

### 단위 테스트

- 기존 `Instant`, `LocalDateTime`, `OffsetDateTime`, `ZonedDateTime`
  closed/open progression 회귀 테스트.
- `LocalDate`의 일·주·월·년 단계 테스트.
- 윤년(`2024-02-29`), 월말(`1월 31일 + 1개월`), 짧은 끝점,
  단계가 끝점에 정확히 맞지 않는 경우.
- closed/open 경계, 동일 시작·끝, 빈 progression, 역방향 음수 단계.
- `LocalDate`에 `Duration`을 전달하거나 `Instant`에 `Period`를 전달하는
  잘못된 조합의 실패 메시지.
- 전용 named factory가 반환하는 `start`, `endInclusive`/
  `endExclusive`, `contains`, `toList()` 결과.

### 모듈 검증

```bash
./gradlew :bluetape4k-javatimes:test --rerun-tasks --no-configuration-cache --console=plain
./gradlew :bluetape4k-javatimes:build --rerun-tasks --no-configuration-cache --console=plain
```

추가된 public API에 대해 저장소에서 제공하는 Kotlin ABI 검사 task를
탐색해 실행하고, task가 없으면 `javap`/소비자 compile smoke test로 기존
생성자와 함수 descriptor를 확인한다.

### 문서

`utils/javatimes/README.md`와 `README.ko.md`에 다음을 추가한다.

- LocalDate 전용 named factory 사용 예제
- `Period` 기반 generic progression 예제
- `Duration`와 `Period`의 선택 기준
- 월말 보정과 operator 비활성화의 의도

## 위험과 대응

1. **달력 단계의 계산 비용**: 월·년 단계의 `last` 계산은 고정 밀리초
   나눗셈으로 계산할 수 없다. 우선 경계를 넘기 전까지 안전하게 `plus`
   하는 계산기를 사용하되, no-progress와 overflow를 즉시 감지한다.
   구현 단계에서 대표적인 장기 범위 smoke test와 필요한 경우 간단한
   성능 측정을 추가한다.
2. **월말 semantics 오해**: Java `plusMonths` 결과를 README와 테스트에
   명시해 “월말 유지” 요구와 혼동하지 않게 한다.
3. **기존 API 회귀**: 기존 Duration 경로를 별도 fast path로 유지하고,
   모든 기존 temporal 타입 테스트를 변경 전후 결과로 비교한다.
4. **범위 확장**: operator 자동화와 coroutine helper는 이번 PR에서
   제외하여, generic 계산기와 LocalDate 전용 API의 계약을 먼저 안정화한다.

## 완료 기준

- [ ] LocalDate closed/open named factory와 기본 일 단위 순회가 제공된다.
- [ ] generic progression이 `Period`의 일·주·월·년 단계와 역방향을
      지원한다.
- [ ] 윤년·월말·경계·빈 범위·잘못된 방향이 테스트로 고정된다.
- [ ] 기존 Duration 기반 동작과 public ABI에 회귀가 없다.
- [ ] 영문/한국어 README에 사용법과 semantics가 반영된다.
- [ ] 모듈 테스트, build, ABI 또는 소비자 compile 검증이 통과한다.


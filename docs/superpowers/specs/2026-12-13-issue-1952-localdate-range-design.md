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
- 임의의 사용자 정의 `TemporalAmount`를 공개 progression 경계에서
  실행하지 않는다. `Duration`과 단일 달력 단위의 `Period`만 허용하고,
  나머지는 `addTo`/`units`를 호출하기 전에 명확히 거부한다. 월말 보정
  정책은 Java `Temporal.plus(Period)`의 기존 semantics를 따른다.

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

두 전용 클래스의 공개 생성자는 `(LocalDate, LocalDate, Period)` 세 인자를
받고, 기본 일 단위는 named factory의 기본 인자로만 제공한다. 따라서
Kotlin `$default` 외에 별도의 JVM 2인자 생성자를 만들거나 `@JvmOverloads`를
추가하지 않는다. `EMPTY` 상수는 제공하지 않으며, closed의 동일 시작·끝과
opened의 동일 시작·끝이 각각 그 역할을 대신한다. 두 클래스는 기존 부모의
`Serializable`을 상속하며 `serialVersionUID = 1L`을 고정한다. 역직렬화
후에도 non-zero step, 방향, 경계 invariant를 `readObject`에서 재검증하고,
신뢰할 수 없는 stream을 입력 경계로 사용하지 않는다.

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
- `contains(value)`는 기존 `ClosedRange` 관례처럼 양 끝 경계 안에 있는지를
  판정하며, 생성된 단계에 정확히 맞는지를 판정하지 않는다. 단계 포함 여부는
  progression을 순회해 확인한다.

사용자가 의존할 주 진입점은 위 named factory이며, 공개 생성자 descriptor와
반환 프로퍼티(`start`, `endInclusive`/`endExclusive`, `step`)를 ABI 검증
대상으로 고정한다.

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
- `Duration` 또는 `Period`가 아닌 `TemporalAmount`는 생성 시 즉시
  `IllegalArgumentException`으로 거부한다. 이 공개 경계에서는 사용자
  구현의 `units`, `get`, `addTo`를 호출하지 않는다.
- `Period` 단계는 시작점 기준 indexed calendar step을 사용한다. 양의 정수
  `n`번째 요소는 `start.plus(n * unitAmount, unit)`으로 계산하며,
  `Period.ofDays(1)`도 달력 단계로 취급하여 `ZonedDateTime`의 DST
  semantics를 왜곡하지 않는다. `sequence()`와 `last` 모두 같은 indexed
  계산기를 사용한다.
- 지원하는 `Period`는 `ofDays`, `ofWeeks`, `ofMonths`, `ofYears`처럼
  하나의 단위만 0이 아닌 값이어야 한다. 여러 단위가 섞이거나 서로 다른
  부호가 섞인 `Period`는 시작 날짜에 따라 방향이 달라질 수 있으므로
  명확한 `IllegalArgumentException`으로 거부한다.
- indexed `Period` 경로는 `Instant`, `LocalDate`, `LocalDateTime`,
  `OffsetDateTime`, `ZonedDateTime`에 한정한다. 그 밖의 사용자 정의
  `Temporal` 구현은 기존 `Duration` 경로만 사용할 수 있다.
- positive/negative/zero 판정은 `Duration`과 `Period`를 각각의 타입
  semantics로 판단한다. `Period`를 밀리초로 환산하려고 하지 않는다.
- 단계가 temporal 타입에 적용되지 않거나 다음 값이 현재 값보다
  진행하지 않는 경우에는 범위 생성 시 명확한 `IllegalArgumentException`
  (원인 예외 포함)을 반환한다.
- closed progression의 `last`와 `sequence()`는 동일한 indexed calendar
  계약을 사용하여, 마지막 요소 계산과 실제 순회가 서로 다른 결과를
  만들지 않게 한다.

달력 단계의 마지막 요소는 다음 경계를 넘기 직전의 값을 반환한다. 구현은
indexed 후보를 지수 확장과 이진 탐색으로 비교하여, 범위 크기에 비례하는
선형 반복을 피한다. `last`는 lazy로 계산하고, `sequence()`는 기존처럼
지연 평가한다. `toList()` 같은 전체 materialization은 호출자 책임이다.

예를 들어 `LocalDate.of(2024, 1, 31)`에서 `Period.ofMonths(1)`을 적용하면
Java `LocalDate.plusMonths`의 월말 보정에 따라 `2024-02-29`, 이후
`2024-03-31`이 된다. 이는 매번 직전 결과에 `plusMonths(1)`을 적용하는
누적 방식과 다르며, 새 `Period` progression의 고정된 indexed semantics다.
별도의 “항상 월말 유지” 정책은 이 변경에 포함하지 않는다.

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
| `Instant` + `Period.ofDays(1)` | 기존 `plus` 가능 동작을 회귀 보존 |
| `Instant` + 월·년 `Period` | temporal 타입 미지원으로 명확한 오류 |
| `LocalDate` + `Duration` | 달력 단계 API 사용을 유도하는 명확한 오류 |
| 혼합 단위·혼합 부호 `Period` | 방향 불명확성으로 명확한 오류 |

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
- `Period` 계산기는 `Duration`으로 환산하지 않고, 단위와 indexed 후보의
  `plus` 결과를 비교한다. 지수 확장·이진 탐색의 후보가 temporal 표현
  범위를 넘으면 경계를 벗어난 후보로 취급하고, 현재 값이 유효한 경우
  마지막 값으로 종료한다. 첫 진행 자체가 표현되지 않으면 원인 포함
  `IllegalArgumentException`으로 실패한다.
- 지수 확장의 index 증가와 `n * unitAmount`는 `Math.addExact`/
  `Math.multiplyExact`에 해당하는 checked 연산으로 수행한다. overflow를
  래핑하지 않으며, 상한을 표현할 수 없으면 즉시 실패한다.
- indexed 후보의 단조성은 위에서 제한한 표준 `java.time` 타입과 단일
  `Period` 단위에 대해 검증한다. 첫 후보가 방향으로 엄격히 진행하지
  않으면 생성 시 실패하고, 이후 후보가 비진행이면 iteration 시 실패한다.
- `last`는 thread-safe lazy memoization으로 한 번만 계산하고, closed
  sequence는 memoized 결과와 indexed 후보를 재사용한다. opened sequence는
  `endExclusive`를 직접 검사하여 `last`를 읽지 않는다. 따라서 `take(1)`은
  전체 범위 크기에 비례하지 않는다.
- `Duration` 또는 `Period`가 아닌 custom `TemporalAmount`는 공개 경계에서
  거부하며, `units`/`get`/`addTo`를 호출하지 않는다. 기존 호출자는
  `Duration` 또는 단일 단위 `Period`로 명시적으로 바꿔야 한다.
- 동일 시작·끝인 closed singleton과 opened empty는 다음 indexed 후보를
  계산하지 않는다. 따라서 `LocalDate.MIN`/`MAX`에서도 각각 한 요소와
  빈 범위가 정상 생성된다.
- Kotlin/JVM ABI 검사와 기존 소비자 컴파일 검증을 구현 후 실행한다.

### 실패 계약

| 상황 | 예외·발생 시점 | 메시지/원인 계약 |
| --- | --- | --- |
| zero, 혼합 단위, 혼합 부호 `Period` | 생성 시 `IllegalArgumentException` | `step`과 지원 단위를 포함하고 원인 없음 |
| temporal 타입에 적용할 수 없는 `Period`/`Duration` | 생성 시 `IllegalArgumentException` | `Unsupported temporal step` 접두사와 원인 `DateTimeException` |
| 방향 불일치 | 생성 시 `IllegalArgumentException` | 기존 방향 오류 메시지 형식을 유지 |
| 동일 시작·끝 closed/open | 생성 성공 | singleton/empty이므로 다음 후보를 계산하지 않음 |
| index 또는 `n * unitAmount` 산술 overflow | 생성 시 `IllegalArgumentException` | `ArithmeticException`을 cause로 보존하고 래핑하지 않음 |
| 첫 temporal 후보의 표현 범위 overflow | 생성 시 `IllegalArgumentException` | `DateTimeException`을 cause로 보존 |
| 유효한 현재 값 뒤 temporal 후보 overflow | 정상 종료 | 현재 값이 마지막 요소이며 예외를 던지지 않음 |
| 첫 후보 이후 비진행 값 | 해당 indexed iteration 시 `IllegalArgumentException` | `step`과 현재 값을 포함 |

## 검증 계획

### 단위 테스트

- 기존 `Instant`, `LocalDateTime`, `OffsetDateTime`, `ZonedDateTime`
  closed/open progression 회귀 테스트.
- `LocalDate`의 일·주·월·년 단계 테스트.
- 윤년(`2024-02-29`), 월말(`1월 31일 + 1개월`), 짧은 끝점,
  단계가 끝점에 정확히 맞지 않는 경우. 월말 사례는 indexed 결과
  `2024-01-31`, `2024-02-29`, `2024-03-31`과 `last == sequence.last()`를
  함께 검증한다.
- 역방향 월말(`2024-03-31`에서 `Period.ofMonths(-1)`)과 윤년
  indexed 결과(`2024-02-29`에서 `Period.ofYears(4)`)를 고정한다.
- closed/open 경계, 동일 시작·끝, 빈 progression, 역방향 음수 단계.
- `LocalDate`에 `Duration`을 전달하거나 `Instant`에 월·년 `Period`를
  전달하는 잘못된 조합의 실패 메시지. 일 단위 `Period`는 성공하는
  회귀 케이스를 함께 둔다.
- 혼합 단위·혼합 부호 `Period`, no-progress, 범위 끝에서의
  `LocalDate.MIN/MAX` overflow 경계.
- 전용 named factory가 반환하는 `start`, `endInclusive`/
  `endExclusive`, interval membership인 `contains`, off-step 값,
  `toList()` 결과.
- DST 전환 구간의 `ZonedDateTime`에서 `Period.ofDays(1)`과
  `Duration.ofDays(1)`이 서로 다른 calendar/elapsed semantics를 보이는지
  검증한다.
- 환산 가능 여부와 무관하게 custom amount가 생성 시점에 거부되고
  `units`/`get`/`addTo`가 호출되지 않는지 검증한다.
- 전용 range의 직렬화 round-trip과 역직렬화 invariant 검증.

### 모듈 검증

```bash
./gradlew :bluetape4k-javatimes:test --rerun-tasks --no-configuration-cache --console=plain
./gradlew :bluetape4k-javatimes:build --rerun-tasks --no-configuration-cache --console=plain
```

추가된 public API의 ABI 검증은 다음 순서와 기준으로 고정한다.

1. `BASE_SHA=$(git rev-parse origin/develop)`를 기록하고,
   `.worktrees/abi-baseline-issue-1952` detached worktree를 그 SHA에
   고정한다. baseline과 feature worktree에서 각각
   `./gradlew :bluetape4k-javatimes:tasks --all --console=plain` 결과를
   저장해 `api`, `abi`, `binary` task 존재 여부를 확인한다.
   이후 `BASE_WT`는 detached baseline 절대 경로, `FEATURE_WT`는 현재
   worktree 절대 경로, `BASE_OUT="$BASE_WT/build/consumer-baseline"`,
   `FEATURE_OUT="$FEATURE_WT/build/consumer-feature"`로 고정한다.
2. 해당 task가 없으면 양쪽 worktree에서
   `./gradlew :bluetape4k-javatimes:jar --rerun-tasks --no-configuration-cache --console=plain`
   을 실행한다. 각 `build/classes/kotlin/main`과
   `bluetape4k/core/build/classes/kotlin/main`을 `CP`로 묶어 다음 정확한
   기존 class/file-facade를 `javap -classpath "$CP" -public`으로 양쪽에서
   덤프한다:
   `io.bluetape4k.javatimes.range.TemporalClosedProgression`,
   `io.bluetape4k.javatimes.range.TemporalOpenedProgression`,
   `io.bluetape4k.javatimes.range.TemporalClosedRange`,
   `io.bluetape4k.javatimes.range.TemporalOpenedRange`,
   `io.bluetape4k.javatimes.range.TemporalClosedProgressionKt`,
   `io.bluetape4k.javatimes.range.TemporalOpenedProgressionKt`,
   `io.bluetape4k.javatimes.range.TemporalClosedRangeSupportKt`,
   `io.bluetape4k.javatimes.range.TemporalOpenedRangeSupportKt`.
   feature worktree에서만 새 `io.bluetape4k.javatimes.range.LocalDateClosedRange`,
   `io.bluetape4k.javatimes.range.LocalDateOpenedRange`,
   `io.bluetape4k.javatimes.range.LocalDateRangeKt`를 덤프하고, baseline에서는
   해당 세 class가 없다는 exit 1을 기대한다. 기존 descriptor가 동일하고
   새 descriptor만 추가되는지 `diff -u`로 확인한다.
3. 다음 변수와 fixture 경로를 고정한다.
   `BASE_CP="$BASE_WT/utils/javatimes/build/classes/kotlin/main:$BASE_WT/bluetape4k/core/build/classes/kotlin/main:$BASE_WT/bluetape4k/logging/build/classes/kotlin/main:$BASE_WT/bluetape4k/virtualthread/api/build/classes/kotlin/main:$BASE_WT/bluetape4k/virtualthread/jdk25/build/classes/kotlin/main:$BASE_WT/bluetape4k/coroutines/build/classes/kotlin/main"`,
   `FEATURE_CP="$FEATURE_WT/utils/javatimes/build/classes/kotlin/main:$FEATURE_WT/bluetape4k/core/build/classes/kotlin/main:$FEATURE_WT/bluetape4k/logging/build/classes/kotlin/main:$FEATURE_WT/bluetape4k/virtualthread/api/build/classes/kotlin/main:$FEATURE_WT/bluetape4k/virtualthread/jdk25/build/classes/kotlin/main:$FEATURE_WT/bluetape4k/coroutines/build/classes/kotlin/main"`,
   `KOTLINC=$(command -v kotlinc)`, `JAVAC=$(command -v javac)`,
   `EXISTING_KOTLIN=utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/ExistingRangeKotlinConsumer.kt`,
   `EXISTING_JAVA=utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/ExistingRangeJavaConsumer.java`,
   `LOCALDATE_KOTLIN=utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/LocalDateRangeKotlinConsumer.kt`,
   `LOCALDATE_JAVA=utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/LocalDateRangeJavaConsumer.java`.
   기존 API만 호출하는 두 fixture를 baseline·feature 각각
   `"$KOTLINC" -classpath "$BASE_CP" -d "$BASE_OUT" "$EXISTING_KOTLIN"`
   및 `"$JAVAC" -proc:none -classpath "$BASE_CP" -d "$BASE_OUT" "$EXISTING_JAVA"`
   (feature에서는 `FEATURE_CP`/`FEATURE_OUT`)로 컴파일해 exit 0을 기대한다.
4. 새 API fixture는 feature CP로
   `"$KOTLINC" -classpath "$FEATURE_CP" -d "$FEATURE_OUT" "$LOCALDATE_KOTLIN"`
   및 `"$JAVAC" -proc:none -classpath "$FEATURE_CP" -d "$FEATURE_OUT" "$LOCALDATE_JAVA"`
   를 실행해 exit 0을 기대한다. 같은 두 명령을 baseline CP로 실행하면
   새 API 부재로 exit 1이어야 하며 오류가 새 API 참조에 한정되는지
   기록한다.
5. baseline에서 생성된 `ExistingRangeJavaConsumer` bytecode와 새
   `LocalDateRangeJavaConsumer` bytecode의 linkage/read-back은 손수 만든
   `java -cp`로 실행하지 않는다. `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/LocalDateRangeConsumerLinkageTest.kt`
   를 추가해 Gradle의 실제 `testRuntimeClasspath`에서 두 consumer main을
   feature classes와 함께 로드하고, 각각 stdout
   `existing-consumer-ok`/`localdate-consumer-ok`와 exit 0을 검증한다.
   테스트는 `System.getenv("ISSUE1952_CONSUMER_OUTPUT")`를 읽어
   `BASE_OUT:FEATURE_OUT` 두 디렉터리를 분리한다. 실행 명령은
   `ISSUE1952_CONSUMER_OUTPUT="$BASE_OUT:$FEATURE_OUT" ./gradlew :bluetape4k-javatimes:test --tests "io.bluetape4k.javatimes.range.LocalDateRangeConsumerLinkageTest" --rerun-tasks --no-configuration-cache --console=plain`
   으로 고정한다. Gradle이 해석한 logging, virtualthread, coroutines,
   Kotlin runtime을 포함한 classpath를 사용하므로 `NoClassDefFoundError`
   없이 linkage를 검증한다. 모든 `javac` 명령은 `EXISTING_JAVA` 또는
   `LOCALDATE_JAVA` source operand를 포함한다.
6. 어느 baseline/feature dump, fixture compile, descriptor 비교가 실패하면
   결과를 기록하고 PR을 만들지 않는다.

ABI 또는 consumer 검증이 실패하면 PR을 만들지 않고 해당 커밋을 되돌린다.
이 변경은 Maven/GitHub Packages publish를 수행하지 않으며, rollback owner와
single-developer maintainer는 `debop`이다.

### 변경 표면과 책임

| 산출물 | 책임 범위 |
| --- | --- |
| `range/TemporalClosedProgression.kt` | indexed `Period` 계산, lazy `last`, 기존 `Duration` fast path |
| `range/TemporalOpenedProgression.kt` | exclusive boundary와 lazy parent `last` 비접근 순회 |
| `range/TemporalProgressionSupport.kt` | 단위 검증, 후보 계산, overflow·방향 오류 변환 |
| `range/LocalDateRange.kt` | `LocalDateClosedRange`/`LocalDateOpenedRange`와 named factory |
| `range/*Test.kt`, `*Consumer.{kt,java}` | 기존 회귀·달력 경계·ABI consumer smoke/linkage fixture |
| `utils/javatimes/README*.md`, `CHANGELOG.md` | 한국어/영문 사용법과 변경 기록 |

모든 구현·문서 산출물의 lane owner는 `debop`이며, 단일 개발자 lane에서도
성능·안정성·보안·운영·API·사용자 관점의 독립 검토와 최종 통합 검토를
유지한다.

### 문서

`utils/javatimes/README.md`와 `README.ko.md`에 다음을 추가한다.

- LocalDate 전용 named factory 사용 예제와 결과:
  `localDateClosedRangeOf(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 3)).toList()`
  → `[2024-01-01, 2024-01-02, 2024-01-03]`
- open factory와 비정렬 끝점 예제:
  `localDateOpenedRangeOf(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 4), Period.ofDays(2))` →
  `[2024-01-01, 2024-01-03]`
- `Period` 기반 generic progression 예제와 월말 indexed 결과
- `Duration`와 `Period`의 선택 기준
- 월말 보정, `contains`의 interval semantics, operator 비활성화의 의도

## 위험과 대응

1. **달력 단계의 계산 비용**: 월·년 단계의 `last` 계산은 고정 밀리초
   나눗셈으로 계산할 수 없다. indexed 단위 기반 지수 확장·이진 탐색으로
   생성 비용을 O(log N)으로 제한하고, no-progress와 overflow를 즉시
   감지한다. `LocalDate.MIN/MAX` 장기 범위 생성과
   `sequence().take(1)`을 각각 1초 이내에 끝내는 bounded smoke test로
   고정한다. 이 검증에서는 `toList()`를 호출하지 않고, `last`, `isEmpty`,
   closed/open `take(1)`만 확인한다. 제한시간을 넘기거나 index overflow가
   누락되면 실패로 판정한다.
2. **월말 semantics 오해**: Java `plusMonths` 결과를 README와 테스트에
   명시해 “월말 유지” 요구와 혼동하지 않게 한다.
3. **기존 API 회귀**: 기존 Duration 경로를 별도 fast path로 유지하고,
   모든 기존 temporal 타입 테스트를 변경 전후 결과로 비교한다.
4. **범위 확장**: operator 자동화와 coroutine helper는 이번 PR에서
   제외하여, generic 계산기와 LocalDate 전용 API의 계약을 먼저 안정화한다.
5. **사용자 정의 TemporalAmount**: 공개 경계에서는 `Duration`과 `Period`만
   허용해 임의 구현의 `units`·`get`·`addTo` 실행을 차단한다. 기존 custom
   amount 호출자는 명시적인 `Duration` 또는 단일 단위 `Period`로
   마이그레이션해야 한다.

## 완료 기준

- [ ] LocalDate closed/open named factory와 기본 일 단위 순회가 제공된다.
- [ ] generic progression이 `Period`의 일·주·월·년 단계와 역방향을
      지원한다.
- [ ] 윤년·월말·경계·빈 범위·잘못된 방향이 테스트로 고정된다.
- [ ] 기존 Duration 기반 동작과 public ABI에 회귀가 없다.
- [ ] 영문/한국어 README에 사용법과 semantics가 반영된다.
- [ ] 모듈 테스트, build, ABI 또는 소비자 compile 검증이 통과한다.


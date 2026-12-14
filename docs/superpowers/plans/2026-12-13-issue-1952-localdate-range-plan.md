# #1952 LocalDate 범위 구현 계획

> **For agentic workers:** REQUIRED SUB-SKILL: Use `superpowers:subagent-driven-development` (권장) 또는 `superpowers:executing-plans`로 이 계획을 작업 단위별로 실행한다. 각 단계는 checkbox(`- [ ]`)로 추적한다.

**Goal:** `utils/javatimes`에 `LocalDate` 전용 closed/open range와 단일 달력 단위 `Period`를 지원하는 generic temporal progression을 추가하고, 기존 `Duration` 경로·JVM ABI·소비자 호환성을 증거로 고정한다.

**Architecture:** 기존 `TemporalClosedProgression`/`TemporalOpenedProgression`의 public descriptor는 유지한다. `TemporalProgressionSupport.kt`에 `Duration` fast path와 검증된 단일 단위 `Period` indexed path를 분리하고, `Period`의 후보를 시작점과 인덱스로 계산해 `last`와 지연 순회가 같은 계산기를 사용하게 한다. `LocalDateRange.kt`는 기존 generic range와 분리된 named factory와 세 인자 public constructor를 제공한다.

**Tech Stack:** Kotlin 2.4, Java 25 `java.time`, Gradle `:bluetape4k-javatimes`, JUnit 5, 기존 `io.bluetape4k.assertions`, Kotlin/JVM `javap`·`kotlinc`·`javac` consumer smoke.

---

## 실행 전 고정 조건

- 작업 디렉터리: `/Users/debop/work/bluetape4k/bluetape4k-projects/.worktrees/feat/localdate-range-support`
- 브랜치: `feat/localdate-range-support`, 기준: `origin/develop`
- 승인된 spec: `docs/superpowers/specs/2026-12-13-issue-1952-localdate-range-design.md`
- 승인된 설계 리뷰: `docs/superpowers/reviews/2026-12-13-issue-1952-localdate-range-spec-review.md`
- 모든 코드·테스트·문서 변경 전 receipt 검증과 대상별 mutation-check를 실행한다.
- 작업 lane owner는 `debop`이다. 독립 리뷰는 유지하되 delegated lane은 파일을 수정하거나 commit하지 않는다.
- `LocalDate`의 `..`/`until` operator와 coroutine helper는 이 계획에 포함하지 않는다.

## 파일 책임과 변경 순서

| 파일 | 책임 | 변경 순서 |
| --- | --- | --- |
| `utils/javatimes/src/main/kotlin/io/bluetape4k/javatimes/range/TemporalProgressionSupport.kt` | `TemporalAmount` 타입·Period 단위 검증, indexed 후보, checked index/곱셈, overflow·방향 오류 변환 | Task 2 |
| `utils/javatimes/src/main/kotlin/io/bluetape4k/javatimes/range/TemporalClosedProgression.kt` | 기존 Duration fast path와 Period indexed `last`/closed sequence, thread-safe lazy memoization | Task 3 |
| `utils/javatimes/src/main/kotlin/io/bluetape4k/javatimes/range/TemporalOpenedProgression.kt` | exclusive boundary 직접 검사, Period indexed open sequence, 기존 equality/hash 계약 | Task 3 |
| `utils/javatimes/src/main/kotlin/io/bluetape4k/javatimes/range/LocalDateRange.kt` | `LocalDateClosedRange`, `LocalDateOpenedRange`, 두 named factory, serialization invariant | Task 4 |
| `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/*Test.kt` | Duration 회귀, Period 달력 경계, 실패·overflow·DST·serialization·bounded smoke | Task 1, Task 5 |
| `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/*Consumer.{kt,java}` | 기존 ABI 보존과 신규 API feature-only compile fixture | Task 6 |
| `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/LocalDateRangeConsumerLinkageTest.kt` | Gradle 실제 `testRuntimeClasspath`에서 consumer linkage read-back | Task 6 |
| `utils/javatimes/README.md`, `utils/javatimes/README.ko.md` | named factory, Period indexed 월말 semantics, 선택 기준·비활성화 경계 | Task 7 |
| `CHANGELOG.md` | 한국어 `추가` 항목과 issue reference | Task 7 |

## Task 1: 실패 테스트와 계약 fixture를 먼저 고정한다

**Files:**
- Modify: `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/TemporalClosedProgressionTest.kt`
- Modify: `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/TemporalOpenedProgressionTest.kt`

- [x] **Step 1: 기존 Duration regression과 Period red test를 추가한다.**

  `TemporalClosedProgressionTest.kt`에 다음 테스트를 추가한다. 기존 Duration 테스트는 그대로 두고, `last`와 실제 순회가 동일한 indexed 후보를 사용하는지 함께 검증한다.

  ```kotlin
  @Test
  fun `period months use indexed month end semantics`() {
      val progression = TemporalClosedProgression.fromClosedRange(
          LocalDate.of(2024, 1, 31),
          LocalDate.of(2024, 4, 30),
          Period.ofMonths(1),
      )

      progression.toList() shouldBeEqualTo listOf(
          LocalDate.of(2024, 1, 31),
          LocalDate.of(2024, 2, 29),
          LocalDate.of(2024, 3, 31),
          LocalDate.of(2024, 4, 30),
      )
      progression.last shouldBeEqualTo progression.sequence().last()
  }

  @Test
  fun `period reverse and leap year use the same indexed calculator`() {
      val reverse = TemporalClosedProgression.fromClosedRange(
          LocalDate.of(2024, 3, 31),
          LocalDate.of(2024, 1, 31),
          Period.ofMonths(-1),
      )
      reverse.toList() shouldBeEqualTo listOf(
          LocalDate.of(2024, 3, 31),
          LocalDate.of(2024, 2, 29),
          LocalDate.of(2024, 1, 31),
      )

      val leap = TemporalClosedProgression.fromClosedRange(
          LocalDate.of(2024, 2, 29),
          LocalDate.of(2028, 2, 29),
          Period.ofYears(4),
      )
      leap.last shouldBeEqualTo LocalDate.of(2028, 2, 29)
      leap.last shouldBeEqualTo leap.sequence().last()
  }

  @Test
  fun `period weeks map to seven day calendar steps`() {
      val progression = TemporalClosedProgression.fromClosedRange(
          LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 22), Period.ofWeeks(1),
      )
      progression.toList() shouldBeEqualTo listOf(
          LocalDate.of(2024, 1, 1),
          LocalDate.of(2024, 1, 8),
          LocalDate.of(2024, 1, 15),
          LocalDate.of(2024, 1, 22),
      )
  }
  ```

  필요한 import는 `io.bluetape4k.assertions.shouldBeEqualTo`, `java.time.LocalDate`, `java.time.Period`로 고정한다.

- [x] **Step 2: open boundary, DST, 실패 계약의 red test를 추가한다.**

  `TemporalOpenedProgressionTest.kt`에 다음 케이스를 추가한다.

  ```kotlin
  @Test
  fun `period open progression never reads the exclusive endpoint`() {
      val progression = TemporalOpenedProgression.fromOpendRange(
          LocalDate.of(2024, 1, 31),
          LocalDate.of(2024, 5, 1),
          Period.ofMonths(1),
      )

      progression.toList() shouldBeEqualTo listOf(
          LocalDate.of(2024, 1, 31),
          LocalDate.of(2024, 2, 29),
          LocalDate.of(2024, 3, 31),
          LocalDate.of(2024, 4, 30),
      )
  }

  @Test
  fun `zoned period and duration retain calendar versus elapsed semantics`() {
      val zone = ZoneId.of("America/New_York")
      val start = ZonedDateTime.of(2024, 3, 9, 12, 0, 0, 0, zone)
      val period = TemporalClosedProgression.fromClosedRange(
          start, start.plusDays(2), Period.ofDays(1),
      ).toList()
      val duration = TemporalClosedProgression.fromClosedRange(
          start, start.plusDays(2), Duration.ofDays(1),
      ).toList()

      period[1].hour shouldBeEqualTo 12
      duration[1].hour shouldBeEqualTo 13
  }

  @Test
  fun `unsupported period and custom amount fail before iteration`() {
      assertFailsWith<IllegalArgumentException> {
          TemporalClosedProgression.fromClosedRange(
              Instant.EPOCH,
              Instant.EPOCH.plusSeconds(1),
              Period.ofMonths(1),
          )
      }
      assertFailsWith<IllegalArgumentException> {
          TemporalClosedProgression.fromClosedRange(
              LocalDate.of(2024, 1, 1),
              LocalDate.of(2024, 1, 3),
              Duration.ofDays(1),
          )
      }
      val amount = ThrowingTemporalAmount()
      assertFailsWith<IllegalArgumentException> {
          TemporalClosedProgression.fromClosedRange(
              LocalDateTime.of(2024, 1, 1, 0, 0),
              LocalDateTime.of(2024, 1, 3, 0, 0),
              amount,
          )
      }
      amount.invocationCount shouldBeEqualTo 0
  }

  @Test
  fun `reverse opened period keeps the exclusive boundary`() {
      val progression = TemporalOpenedProgression.fromOpendRange(
          LocalDate.of(2024, 5, 31), LocalDate.of(2024, 1, 31), Period.ofMonths(-1),
      )
      progression.toList() shouldBeEqualTo listOf(
          LocalDate.of(2024, 5, 31),
          LocalDate.of(2024, 4, 30),
          LocalDate.of(2024, 3, 31),
          LocalDate.of(2024, 2, 29),
      )
  }
  ```

  `ThrowingTemporalAmount`는 같은 테스트 파일에 다음처럼 둔다. `units`, `get`, `addTo`, `subtractFrom`가 호출되면 카운터를 증가시키고 예외를 던지므로 `isZero`, `isPositive`, `millis` 같은 기존 확장 프로퍼티를 새 입력 검증 경로에서 사용하지 않는다는 계약을 직접 검증한다.

  ```kotlin
  private class ThrowingTemporalAmount: TemporalAmount {
      var invocationCount: Int = 0

      private fun fail(): Nothing {
          invocationCount++
          error("TemporalAmount callback must not be invoked")
      }

      override fun get(unit: TemporalUnit): Long = fail()
      override fun getUnits(): List<TemporalUnit> = fail()
      override fun addTo(temporal: Temporal): Temporal = fail()
      override fun subtractFrom(temporal: Temporal): Temporal = fail()
      override fun toString(): String = fail()
  }
  ```

- [x] **Step 3: red test를 실행해 기존 public entry point의 Period 실패를 확인한다.**

  실행:

  ```bash
  ./gradlew :bluetape4k-javatimes:test --tests 'io.bluetape4k.javatimes.range.TemporalClosedProgressionTest' --tests 'io.bluetape4k.javatimes.range.TemporalOpenedProgressionTest' --rerun-tasks --no-configuration-cache --console=plain
  ```

  기대 결과: 기존 구현은 `Period.millis` 변환 또는 `LocalDate.plus(Duration)`에서 실패한다. 테스트 소스 자체는 컴파일되어야 하며, 실패가 구현 부재/계약 불일치임을 확인하고 다음 task로 진행한다.

## Task 2: 검증된 step model과 indexed 후보 계산기를 구현한다

**Files:**
- Modify: `utils/javatimes/src/main/kotlin/io/bluetape4k/javatimes/range/TemporalProgressionSupport.kt`
- Test: `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/TemporalProgressionSupportTest.kt`

- [x] **Step 1: support helper red test를 먼저 작성하고 compile failure를 기록한다.**

  `TemporalProgressionSupportTest.kt`를 새로 만들고 다음처럼 `classifyTemporalProgressionStep`, `checkedUnitIndex`, `candidateOrBoundary`의 zero/mixed-unit, checked multiplication, `DateTimeException` cause 보존을 검증하는 테스트를 작성한다. 이 시점에는 internal helper가 없으므로 다음 명령은 compile FAIL이어야 한다.

  ```kotlin
  @Test
  fun `period classification rejects zero and mixed units`() {
      assertFailsWith<IllegalArgumentException> {
          classifyTemporalProgressionStep(Period.ZERO)
      }
      assertFailsWith<IllegalArgumentException> {
          classifyTemporalProgressionStep(Period.ofMonths(1).plusDays(1))
      }
      (classifyTemporalProgressionStep(Period.ofWeeks(1)) is TemporalProgressionStep.PeriodStep)
          .shouldBeTrue()
  }

  @Test
  fun `checked product preserves arithmetic cause`() {
      val error = assertFailsWith<ArithmeticException> {
          checkedUnitIndex(Long.MAX_VALUE, 2L)
      }
      error::class shouldBeEqualTo ArithmeticException::class
  }
  ```

  ```bash
  ./gradlew :bluetape4k-javatimes:test --tests 'io.bluetape4k.javatimes.range.TemporalProgressionSupportTest' --rerun-tasks --no-configuration-cache --console=plain
  ```

  실패가 `Unresolved reference`로 helper 부재를 가리키는지 확인한 뒤 같은 파일을 유지하고 구현한다.

- [x] **Step 2: `TemporalAmount`을 public 확장 메서드 없이 내부 step model로 분류한다.**

  `TemporalProgressionSupport.kt`에 다음 형태의 내부 계약을 구현한다.

  ```kotlin
  internal sealed interface TemporalProgressionStep {
      val amount: TemporalAmount
      val direction: Int

      data class DurationStep(val duration: Duration): TemporalProgressionStep {
          override val amount: TemporalAmount get() = duration
          override val direction: Int = when {
              duration.isZero -> 0
              duration.isNegative -> -1
              else -> 1
          }
      }

      data class PeriodStep(
          val period: Period,
          val unit: ChronoUnit,
          val unitAmount: Long,
      ): TemporalProgressionStep {
          override val amount: TemporalAmount get() = period
          override val direction: Int = unitAmount.compareTo(0)
      }
  }

  internal fun classifyTemporalProgressionStep(step: TemporalAmount): TemporalProgressionStep = when (step) {
      is Duration -> {
          require(!step.isZero) { "step must be non-zero: type=${step.javaClass.name}" }
          TemporalProgressionStep.DurationStep(step)
      }
      is Period -> classifySingleUnitPeriod(step)
      else -> throw IllegalArgumentException(
          "Only Duration or single-unit Period is supported: type=${step.javaClass.name}"
      )
  }
  ```

  `when (step)`의 `else` branch는 어떤 `TemporalAmount` method도 호출하지 않는다. `Period`는 `years`, `months`, `days` 중 정확히 하나만 0이 아니고, 값이 `0`이면 즉시 `IllegalArgumentException`을 던진다. `days` 값은 `ChronoUnit.DAYS`, `months`는 `MONTHS`, `years`는 `YEARS`로 매핑하며 `Period.ofWeeks(1)`은 Java `Period` representation상 days=7로 같은 계약을 사용한다.

  singleton/empty에서도 `plus`를 호출하지 않고 지원 capability만 판정하는 별도 helper를 둔다. `DurationStep`은 `LocalDate`에서 거부하고, 표준 시간 타입과 기존 custom `Temporal`에서는 기존 Duration 경로를 유지한다. `PeriodStep`은 `Instant`에서는 `ChronoUnit.DAYS`만 허용하고, `LocalDate`, `LocalDateTime`, `OffsetDateTime`, `ZonedDateTime`에서는 days/months/years를 허용하며, 그 밖의 `Temporal`은 거부한다. 이 helper와 `validateFirstCandidate`의 오류 메시지는 `step.javaClass.name`/temporal type만 사용해 custom `toString()`을 호출하지 않는다.

  ```kotlin
  internal fun <T> validateStepCompatibility(
      start: T,
      step: TemporalProgressionStep,
  ) where T: Temporal, T: Comparable<T> {
      when (step) {
          is TemporalProgressionStep.DurationStep ->
              require(start !is LocalDate) {
                  "Unsupported temporal step: temporalType=${start::class.qualifiedName}"
              }
          is TemporalProgressionStep.PeriodStep -> {
              require(start is Instant || start is LocalDate || start is LocalDateTime ||
                      start is OffsetDateTime || start is ZonedDateTime) {
                  "Unsupported temporal step: temporalType=${start::class.qualifiedName}"
              }
              require(start !is Instant || step.unit == ChronoUnit.DAYS) {
                  "Unsupported temporal step: temporalType=${start::class.qualifiedName}"
              }
          }
      }
  }
  ```

- [x] **Step 3: indexed candidate와 checked arithmetic를 추가한다.**

  아래 함수들의 책임을 `TemporalProgressionSupport.kt`에 둔다.

  ```kotlin
  internal fun checkedIndexIncrement(index: Long): Long = Math.addExact(index, 1L)

  internal fun checkedUnitIndex(index: Long, unitAmount: Long): Long =
      Math.multiplyExact(index, unitAmount)

  internal sealed interface CandidateResult<out T> {
      data class Value<T>(val value: T): CandidateResult<T>
      data class TemporalOverflow(val cause: DateTimeException): CandidateResult<Nothing>
  }

  internal fun <T> indexedTemporalCandidate(
      start: T,
      index: Long,
      step: TemporalProgressionStep.PeriodStep,
  ): T where T: Temporal, T: Comparable<T> {
      require(start is Instant || start is LocalDate || start is LocalDateTime ||
              start is OffsetDateTime || start is ZonedDateTime) {
          "Unsupported temporal step: temporalType=${start::class.qualifiedName}, stepType=${step.period.javaClass.name}"
      }
      val amount = checkedUnitIndex(index, step.unitAmount)
      @Suppress("UNCHECKED_CAST")
      return (start.plus(amount, step.unit) as T)
  }

  internal fun <T> candidateOrBoundary(
      start: T,
      index: Long,
      step: TemporalProgressionStep.PeriodStep,
  ): CandidateResult<T> where T: Temporal, T: Comparable<T> = try {
      CandidateResult.Value(indexedTemporalCandidate(start, index, step))
  } catch (e: ArithmeticException) {
      throw IllegalArgumentException(
          "Indexed temporal step arithmetic overflow: temporalType=${start::class.qualifiedName}", e
      )
  } catch (e: DateTimeException) {
      CandidateResult.TemporalOverflow(e)
  }
  ```

  `TemporalProgressionSupportTest`는 `index=0/1`, 양·음수 month/year/day, `Math.multiplyExact` overflow, `DateTimeException` cause 보존을 직접 검증한다. 첫 후보의 `DateTimeException`과 `ArithmeticException`은 constructor에서 `IllegalArgumentException(cause=e)`로 변환하고, 유효한 현재 값 이후의 temporal `DateTimeException`만 범위를 벗어난 후보로 분류한다. checked index/product overflow는 어느 시점에도 `IllegalArgumentException(cause=ArithmeticException)`으로 변환한다. 예외를 문자열로만 검사하지 말고 `cause is ArithmeticException`/`cause is DateTimeException`을 검사한다.

- [x] **Step 4: Duration helper를 격리해 기존 밀리초 계산을 보존한다.**

  기존 `getProgressionLastElement(start, end, stepMillis)` 구현은 그대로 두고, `Period` 전용 계산기만 추가한다. `Duration` 분류에서는 `duration.toMillis()`를 한 번만 사용하며 `TemporalAmount.millis`, `toDurationExact`, `isPositive` 확장 프로퍼티를 호출하지 않는다. 이는 custom amount의 method invocation 방지와 기존 Duration 결과 보존을 동시에 만족한다.

- [x] **Step 5: support test만 실행해 helper를 녹색으로 만든다.**

  ```bash
  ./gradlew :bluetape4k-javatimes:test --tests 'io.bluetape4k.javatimes.range.TemporalProgressionSupportTest' --rerun-tasks --no-configuration-cache --console=plain
  ```

  기대 결과: 새 분류·candidate·overflow 테스트 PASS, 아직 progression/local range 테스트는 다음 task에서 실패할 수 있다.

## Task 3: 기존 progression에 Duration fast path와 Period indexed path를 연결한다

**Files:**
- Modify: `utils/javatimes/src/main/kotlin/io/bluetape4k/javatimes/range/TemporalClosedProgression.kt`
- Modify: `utils/javatimes/src/main/kotlin/io/bluetape4k/javatimes/range/TemporalOpenedProgression.kt`
- Modify: `utils/javatimes/src/main/kotlin/io/bluetape4k/javatimes/range/TemporalProgressionSupport.kt`
- Test: `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/TemporalClosedProgressionTest.kt`
- Test: `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/TemporalOpenedProgressionTest.kt`

- [x] **Step 1: constructor에서 step을 먼저 분류하고 capability와 첫 후보를 fail-fast 검증한다.**

  `TemporalClosedProgression`과 `TemporalOpenedProgression`의 모든 `step.isZero`, `step.isPositive`, `step.isNegative`, `step.millis` 접근을 제거한다. 대상은 현재 `isEmpty`, `sequence`, `toString`, factory/init의 방향 검증 지점이며, `equals`/`hashCode`도 새 `last` getter만 사용하도록 유지한다. 각 constructor/init은 `classifyTemporalProgressionStep(step)` 결과를 저장하고 `direction`으로 기존 방향 검증을 수행한다. `validateStepCompatibility(start, progressionStep)`는 singleton/empty에서도 먼저 실행한다. 이 capability 검증은 `LocalDate + Duration`, `Instant + Period.ofMonths/Years`, 표준 타입이 아닌 `Temporal + Period`를 `plus` 호출 없이 거부하며, 오류 메시지에는 `step.toString()`을 삽입하지 않고 타입명만 사용한다. 그 뒤 `start == end`이면 다음 candidate 계산만 건너뛴다. 범위가 singleton/empty가 아니면 constructor 안에서 index 1 candidate를 한 번 계산해 실제로 적용할 수 없는 조합을 즉시 `IllegalArgumentException("Unsupported temporal step", cause=DateTimeException)`으로 변환한다. index 1의 `ArithmeticException`도 `IllegalArgumentException(cause=ArithmeticException)`으로 변환한다. custom `TemporalAmount`는 이 시점에서 `toString`, `units`, `get`, `addTo`, `subtractFrom` 호출 없이 거부되어야 한다.

  구현 순서는 다음 helper 호출로 고정한다.

  ```kotlin
  internal fun <T> validateFirstCandidate(
      start: T,
      end: T,
      step: TemporalProgressionStep,
  ) where T: Temporal, T: Comparable<T> {
      validateStepCompatibility(start, step)
      if (start == end) return
      try {
          when (step) {
              is TemporalProgressionStep.DurationStep -> start.plus(step.duration)
              is TemporalProgressionStep.PeriodStep -> indexedTemporalCandidate(start, 1L, step)
          }
      } catch (e: ArithmeticException) {
          throw IllegalArgumentException(
              "Unsupported temporal step: temporalType=${start::class.qualifiedName}", e
          )
      } catch (e: DateTimeException) {
          throw IllegalArgumentException(
              "Unsupported temporal step: temporalType=${start::class.qualifiedName}", e
          )
      }
  }
  ```

  `fromClosedRange`/`fromOpendRange`는 방향 검증 뒤 `validateStepCompatibility`와 `validateFirstCandidate`를 호출하고 object를 반환한다. `start == end` closed singleton과 open empty는 capability 검증은 통과하되 다음 candidate 계산만 하지 않으므로 `LocalDate.MIN/MAX` 경계에서 안전하게 생성된다. `LocalDateRange` 전용 wrapper는 별도로 양의 단일 단위 `Period`만 허용한다.

- [x] **Step 2: 파생 step/cache의 직렬화 경계를 정하고 closed `last`를 synchronized lazy로 바꾼다.**

  `TemporalProgressionStep`과 lazy delegate를 serialized field로 남기지 않는다. step model은 `@Transient`로 파생 상태를 두고, `last`도 직렬화 가능한 lazy delegate 대신 `@Transient` cache + synchronized getter를 사용한다. `readObject`는 `defaultReadObject()` 직후 저장된 `step`의 whitelist/type/capability, non-zero, direction, endpoint invariant를 다시 검증하고 파생 cache를 초기화한다. 기존 progression의 eager `last` serialized form은 호환성 경계로 약속하지 않으며, generated UID/field drift가 있는 이전 stream은 migration하지 않고 `InvalidClassException` 또는 `InvalidObjectException`으로 거부한다. 새 LocalDate classes는 `writeReplace` serialization proxy를 사용해 `LocalDate`, endpoint, 단일 `Period`만 저장하고, private `readObject`는 직접 역직렬화를 `InvalidObjectException`으로 거부한다. round-trip은 last cache가 미평가/평가된 두 상태에서 모두 검증한다. 애플리케이션 입력 경계에는 `ObjectInputFilter` whitelist를 설정해야 하며, 테스트가 untrusted stream 수용을 의미하지 않음을 명시한다.

  현재 eager property를 다음 의미의 계약으로 변경한다.

  ```kotlin
  @Transient
  private var progressionStep: TemporalProgressionStep = classifyTemporalProgressionStep(step)

  @Transient
  @Volatile
  private var lastInitialized: Boolean = false
  @Transient
  @Volatile
  private var lastCache: T? = null

  open val last: T
      get() {
          if (lastInitialized) return lastCache as T
          synchronized(this) {
              if (!lastInitialized) {
                  lastCache = getProgressionLastElement(first, endInclusive, progressionStep)
                  lastInitialized = true
              }
              return lastCache as T
          }
      }
  ```

  `getProgressionLastElement`는 `DurationStep`에서 기존 modulo/millisecond 함수로 바로 이동하고, `PeriodStep`에서 `start == end`를 먼저 반환한다. 그 외에는 index 1 후보를 검증한 뒤 지수 확장(`1, 2, 4, ...`)과 이진 탐색으로 endpoint를 넘지 않는 최대 index를 찾는다. index 증가와 `index * unitAmount`는 `Math.addExact`/`Math.multiplyExact`로 감싼다. temporal `DateTimeException`은 유효한 현재 값 이후에만 경계를 벗어난 후보로 처리하지만, index 증가 또는 곱셈의 `ArithmeticException`은 어느 시점이든 `IllegalArgumentException(cause=ArithmeticException)`으로 변환해 산술 오류를 정상 종료로 숨기지 않는다.

  `readObject`의 검증 실패는 `InvalidObjectException`으로 감싸고, null/malformed field도 NPE/CCE로 누출하지 않는다. `serialVersionUID`/field dump와 두 cache 상태의 round-trip 결과를 review evidence에 남긴다. 기존 `TemporalClosedProgression`/`TemporalOpenedProgression`의 generated UID/field drift는 public ABI와 별개의 serialization risk로 기록하며, README/CHANGELOG에 cross-version serialization promise를 만들지 않는다.

- [x] **Step 3: closed sequence가 `last`와 같은 indexed calculator를 사용하게 한다.**

  `DurationStep`은 기존 `current.plus(step)` 루프를 유지하되 `progressionStep.direction`과 Duration 전용 `plus`/formatting만 사용한다. `PeriodStep`은 `index=0`의 `first`를 yield하고 이후 `checkedIndexIncrement`로 index를 증가시켜 `indexedTemporalCandidate(first, index, periodStep)`를 계산한다. 후보가 방향으로 엄격히 진행하지 않으면 `IllegalArgumentException`을 던지고, 유효한 후보가 endpoint를 넘거나 temporal `DateTimeException`이면 정상 종료한다. index 증가 또는 곱셈 `ArithmeticException`은 정상 종료하지 않고 `IllegalArgumentException(cause=ArithmeticException)`으로 변환한다. `last`와 sequence의 마지막 값이 항상 같다는 테스트와 monthly `isEmpty`/`toString` 회귀를 통과시킨다.

- [x] **Step 4: opened sequence는 `exclusiveEnd`만 직접 검사한다.**

  `TemporalOpenedProgression.sequence()`에서는 `last`를 읽지 않는다. `DurationStep`은 기존 `current.plus(step)`와 `<`/`>` 비교를 유지하고, `PeriodStep`은 indexed candidate를 계산해 `exclusiveEnd`를 직접 비교한다. `start == endExclusive`는 빈 sequence이며 다음 candidate를 계산하지 않는다. temporal overflow는 정상 종료하지만 checked index/product overflow는 `IllegalArgumentException(cause=ArithmeticException)`으로 변환한다. equality/hashCode는 기존 `first`·`exclusiveEnd`·`step` 계약을 유지한다.

- [x] **Step 5: progression tests를 녹색으로 만든다.**

  ```bash
  ./gradlew :bluetape4k-javatimes:test --tests 'io.bluetape4k.javatimes.range.TemporalClosedProgressionTest' --tests 'io.bluetape4k.javatimes.range.TemporalOpenedProgressionTest' --rerun-tasks --no-configuration-cache --console=plain
  ```

  기대 결과: 기존 Duration 회귀, Period 일·주·월·년, reverse, leap/month-end, open boundary, DST semantics가 PASS한다. 실패하면 `last` search와 sequence의 candidate 계산이 서로 다른지 먼저 확인하고, Duration 경로를 수정하지 않는다.

## Task 4: LocalDate 전용 range와 named factory를 추가한다

**Files:**
- Create: `utils/javatimes/src/main/kotlin/io/bluetape4k/javatimes/range/LocalDateRange.kt`
- Test: `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/LocalDateRangeTest.kt`

- [x] **Step 1: LocalDate 전용 API의 red test를 먼저 작성한다.**

  `LocalDateRangeTest.kt`에 named factory, explicit step, interval `contains`, off-step membership, singleton/empty의 다음 테스트를 작성한다. 이 시점에는 `LocalDateRange.kt`가 없으므로 다음 명령은 symbol/class 부재로 compile FAIL이어야 한다.

  ```kotlin
  class LocalDateRangeTest {
      @Test
      fun `closed named factory uses one day and interval contains`() {
          val range = localDateClosedRangeOf(
              LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 3),
          )
          range.toList() shouldBeEqualTo listOf(
              LocalDate.of(2024, 1, 1),
              LocalDate.of(2024, 1, 2),
              LocalDate.of(2024, 1, 3),
          )
          range.contains(LocalDate.of(2024, 1, 2)).shouldBeTrue()
      }

      @Test
      fun `opened named factory excludes end and supports off step membership`() {
          val range = localDateOpenedRangeOf(
              LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 4), Period.ofDays(2),
          )
          range.toList() shouldBeEqualTo listOf(
              LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 3),
          )
          range.contains(LocalDate.of(2024, 1, 2)).shouldBeTrue()
          range.contains(LocalDate.of(2024, 1, 4)).shouldBeFalse()
      }

      @Test
      fun `same endpoints produce singleton and empty without next candidate`() {
          val singleton = localDateClosedRangeOf(LocalDate.MIN, LocalDate.MIN)
          val empty = localDateOpenedRangeOf(LocalDate.MAX, LocalDate.MAX)
          singleton.toList() shouldBeEqualTo listOf(LocalDate.MIN)
          empty.toList().shouldBeEmpty()
      }

      @Test
      fun `local date range rejects reverse endpoints and non-positive steps`() {
          assertFailsWith<IllegalArgumentException> {
              localDateClosedRangeOf(LocalDate.of(2024, 1, 2), LocalDate.of(2024, 1, 1))
          }
          assertFailsWith<IllegalArgumentException> {
              localDateClosedRangeOf(
                  LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 1), Period.ofDays(-1),
              )
          }
      }

      @Test
      fun `range operators remain outside this feature`() {
          assertFailsWith<IllegalArgumentException> {
              LocalDate.of(2024, 1, 1)..LocalDate.of(2024, 1, 3)
          }
          assertFailsWith<IllegalArgumentException> {
              LocalDate.of(2024, 1, 1) until LocalDate.of(2024, 1, 3)
          }
      }
  }
  ```

  실행:

  ```bash
  ./gradlew :bluetape4k-javatimes:test --tests 'io.bluetape4k.javatimes.range.LocalDateRangeTest' --rerun-tasks --no-configuration-cache --console=plain
  ```

- [x] **Step 2: named factory와 세 인자 public constructor를 추가한다.**

  `LocalDateRange.kt`에 다음 public API를 정확히 추가한다. 기본 `Period.ofDays(1)`은 top-level named factory에만 두며 `@JvmOverloads`나 `EMPTY`를 추가하지 않는다.

  ```kotlin
  fun localDateClosedRangeOf(
      start: LocalDate,
      endInclusive: LocalDate,
      step: Period = Period.ofDays(1),
  ): LocalDateClosedRange = LocalDateClosedRange(start, endInclusive, step)

  fun localDateOpenedRangeOf(
      start: LocalDate,
      endExclusive: LocalDate,
      step: Period = Period.ofDays(1),
  ): LocalDateOpenedRange = LocalDateOpenedRange(start, endExclusive, step)
  ```

  `LocalDateClosedRange(start, endInclusive, step)`는 `TemporalClosedProgression<LocalDate>`와 `ClosedRange<LocalDate>`를 구현하고 `start <= endInclusive` 및 양의 단일 단위 `Period`만 허용한다. `endInclusive`는 parent `last`를 반환하고 `contains`는 `first <= value && value <= endInclusive`로 interval membership만 판단한다. `LocalDateOpenedRange`는 `TemporalOpenedProgression<LocalDate>`를 구현하고 `start <= endExclusive` 및 양의 단일 단위 `Period`만 허용하며 `contains`는 `first <= value && value < endExclusive`다. 두 클래스의 `step` property는 parent descriptor를 그대로 노출한다. 두 클래스와 top-level factory에는 한국어 KDoc으로 지원 step(단일 양의 `Period`), forward-only boundary, `contains`의 interval semantics, operator를 제공하지 않는 이유를 명시한다.

- [x] **Step 3: serialization invariant와 serialVersionUID를 고정한다.**

  두 클래스 companion에 Kotlin compiler가 outer class의 private serialization field로 내보내는
  `private const val serialVersionUID: Long = 1L`을 두고, feature build 후
  `javap -private`로 outer class에 Java serialization field가 생성됐는지 확인한다.
  `writeReplace` proxy는 `start`, endpoint, positive single-unit `Period`만 저장하고,
  private `readObject(input: ObjectInputStream)`은 직접 stream을
  `InvalidObjectException`으로 거부한다. proxy readResolve가 validated named factory를
  호출해 `defaultReadObject()` 전 임의 `TemporalAmount` graph를 허용하지 않도록 한다.
  null/missing/wrong-type field와 zero/mixed-unit/negative step은
  `InvalidObjectException`으로 변환한다. `LocalDate.MIN`/`MAX` singleton/empty를
  역직렬화할 때는 다음 candidate를 계산하지 않는다. 테스트는 cache 미평가/평가 양쪽
  round-trip과 잘못된 proxy를 검증하며, 호출자는 untrusted stream에
  `ObjectInputFilter` whitelist를 설정한다.

- [x] **Step 4: LocalDate test를 녹색으로 만든다.**

  ```bash
  ./gradlew :bluetape4k-javatimes:test --tests 'io.bluetape4k.javatimes.range.LocalDateRangeTest' --rerun-tasks --no-configuration-cache --console=plain
  ```

  기대 결과: default one-day, explicit step, closed/open boundary, interval `contains`, off-step membership, reverse constructor rejection, singleton/empty, `LocalDate.MIN/MAX` bounded smoke와 serialization round-trip이 PASS한다.

## Task 5: 경계·성능·직렬화 테스트를 보강한다

**Files:**
- Modify: `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/LocalDateRangeTest.kt`
- Modify: `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/TemporalClosedProgressionTest.kt`
- Modify: `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/TemporalOpenedProgressionTest.kt`

- [x] **Step 1: 실패 시점과 원인 예외를 고정한다.**

  다음 케이스를 추가한다: zero/mixed-unit/mixed-sign Period constructor rejection, 방향 불일치, singleton의 capability-only rejection(`LocalDate + Duration`, `Instant + month Period`), custom amount closed/open 양쪽 public entry point의 callback·`toString` 미호출, 첫 temporal candidate overflow의 `DateTimeException` cause, valid current 뒤 temporal overflow의 정상 종료, index/product overflow의 `ArithmeticException` cause, later indexed no-progress의 iteration-time `IllegalArgumentException`, 기존 Duration sub-millisecond/overflow timing 회귀. 각 assertion은 예외 타입·cause·발생 시점을 함께 확인하며 산술 overflow를 정상 종료 경계로 인정하지 않는다.

- [x] **Step 2: bounded MIN/MAX smoke와 cold concurrency를 bounded하게 실행한다.**

  `assertTimeoutPreemptively(Duration.ofSeconds(1))` 안에서 먼저 fresh `localDateClosedRangeOf(LocalDate.MIN, LocalDate.MAX).sequence().take(1).toList()`와 fresh opened progression의 `sequence().take(1).toList()`를 호출한 뒤, 별도의 progression에서 `last`와 `isEmpty`를 호출한다. `..`/`until` operator는 사용하지 않고 전체 `toList()`/`count()`도 호출하지 않는다. 동시성 검증은 이미 모듈이 의존하는 `MultithreadingTester`를 사용하되, fresh progression을 공유하고 4 worker가 동시에 `last`를 읽도록 구성한다. `MultithreadingTester().run()` 전체를 다시 `assertTimeoutPreemptively(Duration.ofSeconds(1))` 안에 넣어 내부 `Future.get()` 무기한 대기를 차단하고, daemon worker 및 `finally` shutdown을 확인한다. 결과는 모두 동일해야 하며, synchronized guard가 cold initialization을 한 번만 수행하도록 구현 코드와 함께 검증한다. 실패 시에는 대량 materialization이나 raw executor를 추가하지 않고 `last` cache/search를 수정한다.

  후보 계산 복잡도는 별도 benchmark 의존성을 추가하지 않고, `LocalDate.MIN/MAX` bounded smoke와 source-level invariant로 O(log N)을 증명한다. warm `last` 100회와 `take(1)` 100회를 같은 timeout 안에서 반복해 선형 materialization/할당 회귀가 없는지 확인하고, allocation budget은 이번 계약의 목표가 아니므로 acceptance matrix에 `N/A (검색 복잡도·경계 응답만 계약)`로 기록한다.

- [x] **Step 3: serialization round-trip과 invariant corruption을 검증한다.**

  `ObjectOutputStream`/`ObjectInputStream`으로 `LocalDateClosedRange`와 `LocalDateOpenedRange`를 cache 미평가/평가 두 상태에서 왕복시켜 `start`, endpoint, `step`, `toList()`가 동일한지 검사한다. proxy에 null, wrong type, zero/mixed-unit/negative step 또는 잘못된 endpoint를 주입한 stream은 `InvalidObjectException`으로 거부되는지 확인한다. direct `readObject`와 `ObjectInputFilter` 미설정 untrusted stream은 모두 거부 경계로 기록하며, 테스트가 일반 애플리케이션 입력 허용을 의미하지 않음을 명시한다.

- [x] **Step 4: affected tests를 순차 실행한다.**

  ```bash
  ./gradlew :bluetape4k-javatimes:test --tests 'io.bluetape4k.javatimes.range.*' --rerun-tasks --no-configuration-cache --console=plain
  ```

  기대 결과: range package 전체 PASS. 실패 시 raw output을 보존하고 root cause를 수정한 뒤 같은 명령을 처음부터 다시 실행한다.

## Task 6: ABI와 기존/신규 JVM consumer linkage를 고정한다

**Files:**
- Create: `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/ExistingRangeKotlinConsumer.kt`
- Create: `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/ExistingRangeJavaConsumer.java`
- Create: `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/LocalDateRangeKotlinConsumer.kt`
- Create: `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/LocalDateRangeJavaConsumer.java`
- Create: `utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/LocalDateRangeConsumerLinkageTest.kt`

- [x] **Step 1: 기존 API fixture를 source-compatible하게 작성한다.**

  `ExistingRangeKotlinConsumer.kt`는 `temporalClosedProgressionOf(LocalDateTime, LocalDateTime, Duration)`와 `temporalOpenedProgression`을 호출하고 `existing-consumer-ok`를 반환한다. `ExistingRangeJavaConsumer.java`는 `TemporalClosedRange`, `TemporalOpenedRange`의 기존 constructor와 `TemporalClosedProgressionKt.temporalClosedProgressionOf`/`TemporalOpenedProgressionKt.temporalOpenedProgression` descriptor를 Java에서 호출하고 같은 문자열을 반환한다. 새 API를 참조하지 않는다.

  ```kotlin
  package io.bluetape4k.javatimes.range

  import java.time.Duration
  import java.time.LocalDateTime

  fun existingKotlinConsumer(): String {
      val start = LocalDateTime.of(2024, 1, 1, 0, 0)
      val end = start.plusDays(2)
      temporalClosedProgressionOf(start, end, Duration.ofDays(1)).last
      temporalOpenedProgression(start, end, Duration.ofDays(1)).first
      return "existing-consumer-ok"
  }
  ```

  ```java
  package io.bluetape4k.javatimes.range;

  import java.time.Duration;
  import java.time.LocalDateTime;

  public final class ExistingRangeJavaConsumer {
      public static String run() {
          LocalDateTime start = LocalDateTime.of(2024, 1, 1, 0, 0);
          LocalDateTime end = start.plusDays(2);
          TemporalClosedProgressionKt.temporalClosedProgressionOf(start, end, Duration.ofDays(1));
          TemporalOpenedProgressionKt.temporalOpenedProgression(start, end, Duration.ofDays(1));
          TemporalClosedProgression.fromClosedRange(start, end, Duration.ofDays(1));
          TemporalOpenedProgression.fromOpendRange(start, end, Duration.ofDays(1));
          new TemporalClosedRange<>(start, end);
          new TemporalOpenedRange<>(start, end);
          return "existing-consumer-ok";
      }
  }
  ```

- [x] **Step 2: 신규 API fixture를 Kotlin/Java 양쪽으로 작성한다.**

  `LocalDateRangeKotlinConsumer.kt`는 `localDateClosedRangeOf(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 3)).toList()`와 `localDateOpenedRangeOf(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 4), Period.ofDays(2))`를 호출하고 `start`, `endExclusive`, `step` getter를 읽어 `localdate-consumer-ok`를 반환한다. `LocalDateRangeJavaConsumer.java`는 `LocalDateRangeKt.localDateClosedRangeOf(...)`, `LocalDateRangeKt.localDateOpenedRangeOf(start, end, Period.ofDays(2))`, `new LocalDateClosedRange(start, end, Period.ofDays(1))`, `new LocalDateOpenedRange(start, end, Period.ofDays(1))`를 호출하고 `getEndExclusive()`/`getStep()`를 읽어 같은 문자열을 반환한다. Java fixture에는 Kotlin default argument overload를 기대하는 호출을 넣지 않는다.

  ```kotlin
  package io.bluetape4k.javatimes.range

  import java.time.LocalDate
  import java.time.Period

  fun localDateKotlinConsumer(): String {
      val start = LocalDate.of(2024, 1, 1)
      val end = LocalDate.of(2024, 1, 4)
      val closed = localDateClosedRangeOf(start, end)
      val opened = localDateOpenedRangeOf(start, end, Period.ofDays(2))
      check(closed.start == start && opened.endExclusive == end && opened.step == Period.ofDays(2))
      return "localdate-consumer-ok"
  }
  ```

  ```java
  package io.bluetape4k.javatimes.range;

  import java.time.LocalDate;
  import java.time.Period;

  public final class LocalDateRangeJavaConsumer {
      public static String run() {
          LocalDate start = LocalDate.of(2024, 1, 1);
          LocalDate end = LocalDate.of(2024, 1, 4);
          LocalDateClosedRange closed = LocalDateRangeKt.localDateClosedRangeOf(start, end, Period.ofDays(1));
          LocalDateOpenedRange opened = LocalDateRangeKt.localDateOpenedRangeOf(start, end, Period.ofDays(2));
          new LocalDateClosedRange(start, end, Period.ofDays(1));
          new LocalDateOpenedRange(start, end, Period.ofDays(1));
          if (!closed.getStart().equals(start) || !opened.getEndExclusive().equals(end)) {
              throw new AssertionError("LocalDate range getter linkage failed");
          }
          return "localdate-consumer-ok";
      }
  }
  ```

- [x] **Step 3: Gradle runtime linkage test를 추가한다.**

  `LocalDateRangeConsumerLinkageTest.kt`는 `System.getenv("ISSUE1952_CONSUMER_OUTPUT")`를 `File.pathSeparator`로 분리하고, Gradle의 실제 `testRuntimeClasspath`를 읽어 다음 child-first loader로 consumer output을 먼저 로드한다. test source set에도 같은 fixture class가 있으므로 parent-first `URLClassLoader`를 그대로 사용하지 않는다.

  ```kotlin
  private class ConsumerClassLoader(
      urls: Array<URL>,
      private val consumerNames: Set<String>,
      parent: ClassLoader,
  ): URLClassLoader(urls, parent) {
      override fun loadClass(name: String, resolve: Boolean): Class<*> =
          if (name in consumerNames) findClass(name).also { if (resolve) resolveClass(it) }
          else super.loadClass(name, resolve)

      override fun getResource(name: String): URL? = findResource(name) ?: super.getResource(name)
  }
  ```

  baseline에서 컴파일한 existing Kotlin/Java consumer를 `BASE_OUT` child-first loader로 읽고 feature runtime classpath에서 실행한다. 이어 feature에서 컴파일한 existing consumer와 신규 Kotlin/Java consumer를 각각 `FEATURE_OUT` child-first loader로 읽고 실행한다. loader는 consumer FQCN만 child-first로 고정하고 라이브러리 클래스는 Gradle test runtime parent에서 읽는다. 각 loader에 대해 `getResource(".../ExistingRangeJavaConsumer.class")`와 `protectionDomain.codeSource.location`이 예상 output directory에서 온 것을 확인한 뒤 Kotlin file-facade 함수와 Java static `run()`을 호출한다. baseline-existing와 feature-existing 모두 `existing-consumer-ok`, 신규 fixture는 `localdate-consumer-ok`이며 exit 0이어야 한다. 단일 loader에 두 output을 합치지 않고, 손수 만든 `java -cp`는 사용하지 않는다.

- [x] **Step 4: fixture compile/linkage 명령을 실행한다.**

  다음처럼 모든 경로를 절대 경로로 고정하고 attempt마다 비어 있는 baseline detached worktree와 output directory를 먼저 만든다. 현재 feature worktree는 삭제하지 않는다. 기존 attempt 경로가 있으면 재사용하지 않고 중단한다.

  ```bash
  REPO_ROOT=$(git rev-parse --show-toplevel)
  BASE_SHA=$(git rev-parse origin/develop)
  ATTEMPT=$(date -u +%Y%m%dT%H%M%SZ)
  ABI_ROOT=$(mktemp -d "$REPO_ROOT/build/issue1952-abi-evidence.XXXXXX")
  BASE_WT="$REPO_ROOT/.worktrees/abi-baseline-issue-1952-$ATTEMPT"
  FEATURE_WT="$REPO_ROOT"
  BASE_OUT="$BASE_WT/build/consumer-baseline"
  FEATURE_OUT="$FEATURE_WT/build/consumer-feature"
  test ! -e "$BASE_WT" || { echo "baseline worktree already exists; preserve it and stop" >&2; exit 1; }
  git worktree add --detach "$BASE_WT" "$BASE_SHA"
  mkdir -p "$BASE_OUT" "$FEATURE_OUT"
  test -z "$(find "$BASE_OUT" -mindepth 1 -print -quit)"
  test -z "$(find "$FEATURE_OUT" -mindepth 1 -print -quit)"
  ```

  baseline/feature 양쪽에서 반드시 해당 worktree로 `cd`한 뒤 `./gradlew :bluetape4k-javatimes:jar --rerun-tasks --no-configuration-cache --console=plain`을 실행하고 stdout/stderr/exit code를 `$ABI_ROOT`에 보존한다. fixture source path와 output path는 각 worktree의 절대 경로를 사용한다. `FEATURE_WT`의 현재 변경은 유지하고 별도 checkout을 만들지 않는다.

  ```bash
  (cd "$BASE_WT" && ./gradlew :bluetape4k-javatimes:jar --rerun-tasks --no-configuration-cache --console=plain) >"$ABI_ROOT/base-gradle.stdout" 2>"$ABI_ROOT/base-gradle.stderr"
  (cd "$FEATURE_WT" && ./gradlew :bluetape4k-javatimes:jar --rerun-tasks --no-configuration-cache --console=plain) >"$ABI_ROOT/feature-gradle.stdout" 2>"$ABI_ROOT/feature-gradle.stderr"
  BASE_CP="$BASE_WT/utils/javatimes/build/classes/kotlin/main:$BASE_WT/bluetape4k/core/build/classes/kotlin/main:$BASE_WT/bluetape4k/logging/build/classes/kotlin/main:$BASE_WT/bluetape4k/virtualthread/api/build/classes/kotlin/main:$BASE_WT/bluetape4k/virtualthread/jdk25/build/classes/kotlin/main:$BASE_WT/bluetape4k/coroutines/build/classes/kotlin/main"
  FEATURE_CP="$FEATURE_WT/utils/javatimes/build/classes/kotlin/main:$FEATURE_WT/bluetape4k/core/build/classes/kotlin/main:$FEATURE_WT/bluetape4k/logging/build/classes/kotlin/main:$FEATURE_WT/bluetape4k/virtualthread/api/build/classes/kotlin/main:$FEATURE_WT/bluetape4k/virtualthread/jdk25/build/classes/kotlin/main:$FEATURE_WT/bluetape4k/coroutines/build/classes/kotlin/main"
  KOTLINC=$(command -v kotlinc)
  JAVAC=$(command -v javac)
  EXISTING_KOTLIN="$FEATURE_WT/utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/ExistingRangeKotlinConsumer.kt"
  EXISTING_JAVA="$FEATURE_WT/utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/ExistingRangeJavaConsumer.java"
  LOCALDATE_KOTLIN="$FEATURE_WT/utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/LocalDateRangeKotlinConsumer.kt"
  LOCALDATE_JAVA="$FEATURE_WT/utils/javatimes/src/test/kotlin/io/bluetape4k/javatimes/range/LocalDateRangeJavaConsumer.java"
  "$KOTLINC" -classpath "$BASE_CP" -d "$BASE_OUT" "$EXISTING_KOTLIN"
  "$JAVAC" -proc:none -classpath "$BASE_CP" -d "$BASE_OUT" "$EXISTING_JAVA"
  "$KOTLINC" -classpath "$FEATURE_CP" -d "$FEATURE_OUT" "$EXISTING_KOTLIN"
  "$JAVAC" -proc:none -classpath "$FEATURE_CP" -d "$FEATURE_OUT" "$EXISTING_JAVA"
  "$KOTLINC" -classpath "$FEATURE_CP" -d "$FEATURE_OUT" "$LOCALDATE_KOTLIN"
  "$JAVAC" -proc:none -classpath "$FEATURE_CP" -d "$FEATURE_OUT" "$LOCALDATE_JAVA"
  ```

  기존 descriptor는 다음 배열을 양쪽에서 `javap -classpath "$CP" -public`으로 dump한다. `diff -u`가 empty여야 한다.

  ```bash
  EXISTING_TYPES=(
    io.bluetape4k.javatimes.range.TemporalClosedProgression
    io.bluetape4k.javatimes.range.TemporalOpenedProgression
    io.bluetape4k.javatimes.range.TemporalClosedRange
    io.bluetape4k.javatimes.range.TemporalOpenedRange
    io.bluetape4k.javatimes.range.TemporalClosedProgressionKt
    io.bluetape4k.javatimes.range.TemporalOpenedProgressionKt
    io.bluetape4k.javatimes.range.TemporalClosedRangeSupportKt
    io.bluetape4k.javatimes.range.TemporalOpenedRangeSupportKt
  )
  for type in "${EXISTING_TYPES[@]}"; do
      javap -classpath "$BASE_CP" -public "$type" > "$ABI_ROOT/base-${type##*.}.txt"
      javap -classpath "$FEATURE_CP" -public "$type" > "$ABI_ROOT/feature-${type##*.}.txt"
      diff -u "$ABI_ROOT/base-${type##*.}.txt" "$ABI_ROOT/feature-${type##*.}.txt"
  done
  for type in io.bluetape4k.javatimes.range.LocalDateClosedRange io.bluetape4k.javatimes.range.LocalDateOpenedRange io.bluetape4k.javatimes.range.LocalDateRangeKt; do
      javap -classpath "$FEATURE_CP" -public "$type" > "$ABI_ROOT/feature-${type##*.}.txt"
      ! javap -classpath "$BASE_CP" -public "$type" > /dev/null 2>&1
  done
  ```

  신규 fixture의 baseline negative compile도 다음 두 명령으로 별도 실행한다. 두 명령은 새 API 참조 부재로 exit 1이어야 하며, error가 새 API symbol에 한정되는지 기록한다.

  ```bash
  set +e
  "$KOTLINC" -classpath "$BASE_CP" -d "$BASE_OUT" "$LOCALDATE_KOTLIN" >"$ABI_ROOT/base-localdate-kotlin.stdout" 2>"$ABI_ROOT/base-localdate-kotlin.stderr"
  BASE_LOCALDATE_KOTLIN_EXIT=$?
  "$JAVAC" -proc:none -classpath "$BASE_CP" -d "$BASE_OUT" "$LOCALDATE_JAVA" >"$ABI_ROOT/base-localdate-java.stdout" 2>"$ABI_ROOT/base-localdate-java.stderr"
  BASE_LOCALDATE_JAVA_EXIT=$?
  set -e
  test "$BASE_LOCALDATE_KOTLIN_EXIT" -eq 1
  test "$BASE_LOCALDATE_JAVA_EXIT" -eq 1
  rg -q 'localDateClosedRangeOf|LocalDateClosedRange|LocalDateRangeKt' "$ABI_ROOT/base-localdate-kotlin.stderr" "$ABI_ROOT/base-localdate-java.stderr"
  ```

  기존 fixture 네 명령과 신규 fixture의 feature 명령은 exit 0이어야 한다. `javap -public`으로 기존 FQCN/file facade descriptor가 양쪽에서 동일하고, feature에만 `LocalDateClosedRange`, `LocalDateOpenedRange`, `LocalDateRangeKt`가 있는지 확인한다. 각 compile exit와 stderr/stdout, descriptor diff를 `$ABI_ROOT/manifest.txt`에 기록한 뒤 마지막으로 다음을 실행한다.

  ```bash
  ISSUE1952_CONSUMER_OUTPUT="$BASE_OUT:$FEATURE_OUT" ./gradlew :bluetape4k-javatimes:test --tests 'io.bluetape4k.javatimes.range.LocalDateRangeConsumerLinkageTest' --rerun-tasks --no-configuration-cache --console=plain
  ```

  ABI dump, expected compile exit, descriptor diff, linkage 중 하나라도 실패하면 PR 생성으로 진행하지 않고 해당 구현 commit을 rollback하거나 수정 후 전체 ABI 절차를 처음부터 재실행한다. Maven/GitHub Packages publish는 실행하지 않는다.

## Task 7: README와 CHANGELOG에 공개 계약을 반영한다

**Files:**
- Modify: `utils/javatimes/README.md`
- Modify: `utils/javatimes/README.ko.md`
- Modify: `CHANGELOG.md`

- [x] **Step 1: 영문/한국어 README에 동일한 예제와 경계를 추가한다.**

  `Temporal Range (range/)` 섹션에 두 locale 모두 다음 의미를 같은 순서로 추가한다: `localDateClosedRangeOf(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 3)).toList()`의 3개 결과, `localDateOpenedRangeOf(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 4), Period.ofDays(2)).toList()`의 `[2024-01-01, 2024-01-03]` 결과, `Period.ofMonths(1)`의 `2024-01-31 -> 2024-02-29 -> 2024-03-31` indexed 결과, `Duration`은 elapsed-time/DST 경로이고 `Period`는 calendar 경로라는 선택 기준, `contains`는 step alignment가 아닌 interval membership이라는 설명, custom `TemporalAmount`는 생성 시 거부되므로 `Duration` 또는 단일 단위 `Period`로 바꿔야 한다는 migration 안내, operator/coroutine helper가 이번 범위가 아니라는 경계를 작성한다. API identifier·commands·dates는 그대로 보존한다.

- [x] **Step 2: CHANGELOG에 한국어 추가 항목을 기록한다.**

  현재 unreleased 영역에 다음 의미의 한 항목을 추가한다: `#1952`에 대해 `LocalDate` closed/open named factory와 단일 단위 `Period` generic progression을 추가했고, 기존 Duration 경로와 ABI를 유지했으며 custom `TemporalAmount`는 런타임에 거부하므로 호출자는 `Duration` 또는 단일 단위 `Period`로 전환해야 한다는 내용. `Added`를 한국어 `추가`로 쓰고, issue URL/identifier는 보존한다.

- [x] **Step 3: writer 검증을 실행한다.**

  ```bash
  git diff --check
  node /Users/debop/.codex/skills/bluetape-writer/scripts/audit-korean-terms.mjs utils/javatimes/README.ko.md CHANGELOG.md
  ```

  기대 결과: diff check와 용어 audit 모두 PASS. 영문/한국어 예제의 함수명·날짜·결과·경계 설명이 서로 다르면 Task 7을 닫지 않는다.

  실행 결과: `git diff --check`와 `README.ko.md` audit, 변경된 `CHANGELOG.md` 줄 audit은 PASS했다. 전체 CHANGELOG audit의 3개 `snapshot` finding은 origin/develop에도 같은 줄에 존재하는 baseline finding으로, 이번 추가 항목에는 없다.

## Task 8: 전체 검증과 spec-to-plan DoD를 닫는다

**Files:**
- Verify: 모든 변경 파일, `docs/superpowers/specs/2026-12-13-issue-1952-localdate-range-design.md`, 이 계획 문서

- [x] **Step 1: 모듈 targeted test와 build를 순차 실행한다.**

  ```bash
  ./gradlew :bluetape4k-javatimes:test --rerun-tasks --no-configuration-cache --console=plain
  ./gradlew :bluetape4k-javatimes:build --rerun-tasks --no-configuration-cache --console=plain
  ```

  test와 build 모두 exit 0이어야 한다. 첫 실패가 있으면 retry-green으로 덮지 말고 raw failure의 원인을 수정한 뒤 해당 명령부터 다시 실행한다. Testcontainers/backend/native 검증은 이 변경에서 트리거되지 않았으므로 `N/A (javatimes range only; no external backend)`로 기록한다.

- [x] **Step 2: public API와 문서 read-back을 수행한다.**

  `git diff --stat`, `git diff --check`, `git status --short`로 범위가 계획된 파일에 한정되는지 확인한다. `javap` descriptor, Kotlin/Java fixture compile, Gradle linkage stdout, serialization proxy/cache 두 상태, bounded smoke, warm `last`/`take(1)` 반복, 기존 Duration regression 결과를 acceptance matrix에 기록한다. `TemporalClosedRange`/`TemporalOpenedRange` constructor, `rangeTo`, `until`의 descriptor가 바뀌지 않았는지 확인한다. 검색 복잡도는 source-level O(log N) invariant와 MIN/MAX bounded result로 판정하고, allocation budget은 `N/A (이번 public contract가 아님)`으로 명시한다.

- [x] **Step 3: diagnostics와 repository workflow 범위를 확인한다.**

  IDE diagnostics를 사용할 수 없으면 다음 Gradle compile output을 diagnostics fallback으로 보존한다.

  ```bash
  ./gradlew :bluetape4k-javatimes:compileKotlin :bluetape4k-javatimes:compileTestKotlin --rerun-tasks --no-configuration-cache --console=plain
  ```

  `git diff --name-only origin/develop...HEAD`로 module registration, BOM/catalog, Kover, nightly workflow가 변경되지 않았음을 확인하고 `N/A (기존 utils/javatimes 모듈 내부 public API 추가, 새 module/dependency 없음)`로 기록한다. PR을 만들기 전에는 live CI 결론이 존재하지 않으므로 `CI: N/A (PR 생성 전)`으로 두며, PR 단계에서 exact head의 required checks를 다시 읽는다.

- [x] **Step 4: ABI evidence bundle과 detached worktree 상태를 read-back한다.**

  ```bash
  git worktree list --porcelain
  test -d "$BASE_OUT" && test -d "$FEATURE_OUT"
  git status --short
  ```

  baseline SHA, attempt id, javap dumps, fixture compiler stdout/stderr, expected exit codes, linkage output을 앞 단계의 고유한 `$ABI_ROOT`에 보존하고 manifest에 canonical path와 class-source provenance를 기록한다. `$BASE_OUT`/`$FEATURE_OUT`은 매 attempt의 빈 디렉터리이며 재사용하지 않는다. detached baseline worktree와 consumer output은 PR pre-review가 끝날 때까지 삭제하지 않는다. closeout에서만 clean detached worktree에 대해 `git worktree remove "$BASE_WT"`를 수행하며, feature worktree의 dirty/unmerged 파일은 건드리지 않는다.

실행 증거: `build/issue1952-abi-evidence.xJScYv/manifest.txt`, detached baseline `./.worktrees/abi-baseline-issue-1952-20261213T171130Z`, baseline/feature fixture output과 linkage stdout/stderr가 보존되어 있다. `ABI_STATUS=PASS`, `LINKAGE_EXIT=0`이다.

- [x] **Step 5: plan self-review와 writer gate를 기록한다.**

  이 계획의 각 spec acceptance criterion을 다음 task에 매핑한다: LocalDate factory/step `Task 4`, generic Period/indexed semantics `Task 2-3`, edge/failure/performance `Task 1/5`, ABI/consumer `Task 6`, README/CHANGELOG `Task 7`, module/build/DoD `Task 8`. placeholder(`TBD`, `TODO`)와 후속 task 의존성을 검색하고, Korean naturalness checklist `KO-01`~`KO-07` 및 writer `SPW-01`~`SPW-05`를 PASS로 기록한다.

- [x] **Step 6: 계획 단계의 stop condition을 확인한다.**

  독립 plan review 6개 관점과 main integration에서 P0=0/P1=0이고, serialization proxy/cache, singleton capability, custom amount canary, arithmetic cause, baseline/feature loader matrix가 모두 계획에 반영됐는지 확인한다. user가 이 plan을 승인하기 전에는 Task 1 이후 implementation mutation을 시작하지 않는다. 계획 승인 뒤에만 TDD 구현과 Step 4-P 성능/안정성 검토를 진행한다.

## Rollback 및 재실행 규칙

- Task 2-4에서 public API·Duration descriptor가 변하면 즉시 해당 변경을 되돌리고 spec/plan review를 다시 연다.
- Period indexed 계산이나 bounded smoke가 실패하면 대량 iteration/materialization을 추가하지 않고 `TemporalProgressionSupport.kt`의 candidate/search만 수정한 뒤 Task 3·5 테스트를 처음부터 재실행한다.
- serialization invariant 또는 custom amount 방어가 실패하면 구현을 PR에 포함하지 않고 Task 2·4·5를 순서대로 재검증한다.
- ABI/consumer failure는 PR 생성 금지 조건이다. `debop`이 원인 수정 또는 rollback을 결정하고, baseline/feature detached worktree와 fixture output을 보존한 뒤 ABI 명령을 재실행한다.
- 이 변경은 publish/release/tag/merge/branch deletion을 수행하지 않는다. PR/merge는 별도 live-head·CI·review gate에서 승인한다.

## 계획 writer DoD

- SPW-01 audience/purpose/evidence: PASS
- SPW-02 plan contract (files, order, tests, rollback, hazards): PASS
- SPW-03 Korean technical register: PASS
- SPW-04 spec-to-plan traceability: PASS
- SPW-05 final Markdown read-back: PASS
- KO-01~KO-07: PASS (audit command는 계획 파일 저장 후 실행)

## Step 7 lesson gate

- lesson: `docs/lessons/2026-12-14-issue-1952-localdate-range.md`
- SPW-01~SPW-05: PASS (Issue #1952, 변경 source, ABI manifest, 검증 명령과
  unresolved independent re-review 상태를 원문과 대조했다.)
- KO-01~KO-07: PASS (`audit-korean-terms.mjs` findings `0`, Markdown
  read-back과 `git diff --check` 통과)
- A-09: PASS 조건을 충족하도록 lesson을 tracked commit으로 PR 전에 기록한다.
- 리뷰 provenance: 초기 독립 리뷰의 P1은 수정·재검증했지만, 수정 후 독립
  재리뷰는 응답을 반환하지 않았다. 최종 판단에는 main-session inline fallback만
  사용하며 독립 최종 attestation은 확보하지 않았다.

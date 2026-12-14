# #1952 LocalDate 달력 progression과 ABI 검증 교훈

## 맥락

Issue [#1952](https://github.com/bluetape4k/bluetape4k-projects/issues/1952)는
`utils/javatimes`에 `LocalDate` 범위와 달력 단위 `Period` 순회를 추가하는
작업이다. 기존 `TemporalClosedProgression`과 `TemporalOpenedProgression`은
`Duration` 경로와 JVM 소비자 호환성을 이미 제공하므로, 새 기능이 기존
descriptor와 순회 계약을 바꾸지 않는 것이 범위의 핵심이었다.

## 결정

- `TemporalProgressionSupport.kt`에서 `TemporalAmount`를 먼저 분류한다.
  `Duration`과 0이 아닌 단일 단위 `Period`만 허용하고, 사용자 정의
  `TemporalAmount`는 callback을 호출하기 전에 거부한다.
- `Period` 경로는 누적 `plus(step)` 대신 `start.plus(index * amount, unit)`로
  후보를 계산한다. 지수 확장과 이진 탐색으로 `last`를 찾고, `sequence()`도
  같은 indexed 계산기를 사용한다. 따라서 `2024-01-31`에
  `Period.ofMonths(1)`을 적용하면 `2024-02-29`, `2024-03-31`을 반환한다.
- `LocalDateClosedRange`와 `LocalDateOpenedRange`는 named factory로만
  노출하고 양의 단일 단위 `Period`만 허용한다. `contains`는 단계 일치가
  아니라 closed/open interval membership을 판정한다. 기본 단계와 월말
  보정을 숨기는 `..`와 `until` operator, 새 coroutine helper는 범위에서
  제외했다.
- 파생 step/cache는 `transient`로 두고, generic progression의
  `readObject`에서 경계·방향·첫 후보의 전진 여부를 다시 검사한다.
  `LocalDate` 범위는 serialization proxy로 생성 시 불변식을 재검증한다.
  기존 public descriptor는 유지하고 `javap`와 독립 Kotlin/Java consumer로
  ABI를 확인한다.

## 놓친 점과 리뷰에서 드러난 문제

- 초기 독립 리뷰에서 `TemporalOpenedProgression.readObject`가 복원된
  `exclusiveEnd`, 방향, 첫 후보의 전진 여부를 모두 재검증해야 한다는 P1을
  확인했다. 검증 로직과 회귀 테스트를 추가한 뒤 해당 경계를 통과시켰다.
- Kotlin/JVM에서 `@JvmField private val serialVersionUID`는 컴파일되지
  않는다. private static serialization field는 `private const val`로
  선언하고 `javap -private` 출력에서 실제 field와 `readObject`를 확인해야
  한다.
- ABI 재현 작업에서 이전 output 디렉터리를 재사용하면 baseline 결과가
  섞일 수 있고, zsh에서 공백으로 연결한 class 목록을 한 번에 `javap`에
  넘기면 잘못된 단일 인자가 된다. 시도마다 새 output을 만들고 class 이름을
  명시적인 반복 항목으로 전달하는 방식으로 고정했다.
- 수정 후 독립 재리뷰는 두 차례 응답을 반환하지 않아, 현재 판단은
  초기 P1 수정과 main-session inline fallback 검토에 근거한다. 독립 최종
  attestation은 아직 확보하지 않았다.

## 결과

`LocalDate` closed/open named factory와 generic `Period` progression을
추가하면서 기존 `Duration` 경로, 범위 descriptor, Kotlin/Java consumer
linkage를 유지했다. README와 `CHANGELOG.md`에는 `Duration`과 `Period`의
선택 기준, 월말 semantics, custom amount 거부, operator 제외 범위를
기록했다.

## 검증

- `./gradlew :bluetape4k-javatimes:test --rerun-tasks --no-configuration-cache --console=plain`
  — 790개 테스트 통과, 37개 skip, `BUILD SUCCESSFUL`.
- `./gradlew :bluetape4k-javatimes:build --rerun-tasks --no-configuration-cache --console=plain`
  — 같은 790개 테스트 통과, `BUILD SUCCESSFUL`.
- detached `origin/develop` baseline과 feature를 비교한
  `build/issue1952-abi-evidence.xJScYv/manifest.txt`에서
  `ABI_STATUS=PASS`, `LINKAGE_EXIT=0`을 확인했다. 기존 public descriptor
  차이는 없고, 신규 LocalDate API는 baseline에서만 compile이 실패했다.
- `javap -private` read-back에서 각 LocalDate 범위/proxy의 private
  `serialVersionUID`와 serialization hook을 확인했다.
- `git diff --check`와 변경된 한국어 문서의 terminology audit을 통과했다.

## 다음 변경자를 위한 guard

새 `TemporalAmount` 구현을 추가할 때는 먼저 step 분류와 callback 미호출
경계를 갱신하고, `last == sequence().last()` 및 역방향·월말·overflow 테스트를
함께 추가한다. Serializable progression을 수정할 때는 직접 역직렬화의
불변식과 proxy 경로를 각각 검증하고, private field의 실제 JVM descriptor를
`javap -private`로 읽어 본다. ABI 비교는 detached baseline, 시도별 빈 output,
명시적 class 목록, exact head manifest를 한 세트로 보존한다.

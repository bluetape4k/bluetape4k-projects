# 변경 기록

모든 주요 변경 사항은 이 파일에 기록됩니다. 형식은 [Keep a Changelog](https://keepachangelog.com/ko/1.0.0/)를 따르며, 이 프로젝트는 [Semantic Versioning](https://semver.org/lang/ko/)을 따릅니다.

---

<!-- issue-1335-java25-semver:start -->
## [Unreleased]

### 추가

- `bluetape4k-coroutines`의 `UnicastSubject`와 `UnicastWorkSubject`에 양수 용량을 지정하면 큐가 찼을 때 생산자가 기다린다. ([#2508](https://github.com/bluetape4k/bluetape4k-projects/issues/2508)).
- `bluetape4k-javatimes`에 `LocalDate` closed/open named factory와 단일 단위
  `Period` generic progression을 추가했다. 기존 `Duration` 경로와 JVM ABI는
  유지하며, 사용자 정의 `TemporalAmount`는 생성 시 거부하므로 호출자는
  `Duration` 또는 단일 단위 `Period`로 전환해야 한다
  ([#1952](https://github.com/bluetape4k/bluetape4k-projects/issues/1952)).
- `bluetape4k-csv`에 `strictRowWidth` reader 옵션을 추가해 헤더가 있는 입력의
  데이터 행 컬럼 수를 선택적으로 검증한다. 기본 lenient 동작과 `maxColumns` 자원
  상한은 유지하며, 불일치 오류에는 논리 레코드 번호와 기대/실제 컬럼 수를 포함한다
  ([#1951](https://github.com/bluetape4k/bluetape4k-projects/issues/1951)).
- `bluetape4k-probabilistic`에 Redis 없이 JVM 안에서 distinct cardinality를 추정하는
  dependency-free `HyperLogLog`를 추가했다. precision별 메모리·오차 조정,
  small-range 보정, 호환 가능한 sketch 병합과 thread-safety 경계를 문서화했다
  ([#1950](https://github.com/bluetape4k/bluetape4k-projects/issues/1950)).
- `bluetape4k-probabilistic`에 중복 삽입·제거와 포화형 counter를 지원하는
  dependency-free `CountingBloomFilter`를 추가했다. 기존 삭제 불가 Bloom Filter
  API는 변경하지 않으며, 삽입하지 않은 충돌 원소를 제거하면 false negative가
  발생할 수 있는 계약과 `maxCounter` 범위를 문서화했다
  ([#1948](https://github.com/bluetape4k/bluetape4k-projects/issues/1948)).
- `bluetape4k-r2dbc`에 실행 중 tenant route를 등록·교체·해제할 수 있는
  `DynamicTenantConnectionPoolRegistry`를 추가했다. explicit lease와
  `owned`/`borrowed` ownership으로 in-flight 사용을 drain한 뒤 pool lifecycle을
  정리하며, 기존 static registry API와 raw pool/dispatcher 노출은 변경하지 않는다
  ([#1954](https://github.com/bluetape4k/bluetape4k-projects/issues/1954)).
- `bluetape4k-spring-boot-core`의 virtual-thread `AsyncTaskExecutor`에 선택적
  `concurrency-limit`과 한도 도달 시 caller block/reject 정책을 추가했다. 설정을
  생략하면 기존 무제한 동작을 유지하고, 사용자가 등록한 executor와 양수 한도
  검증은 그대로 보존한다
  ([#1953](https://github.com/bluetape4k/bluetape4k-projects/issues/1953)).
- `testing/junit5`에 명시 seed, invocation별 generator 격리, 실패 seed 재현을 제공하는 `@RandomSeed`와 strict
  benchmark 계약을 추가했다. 기존 `@RandomizedTest`/`@RandomValue` API와 Java 소비자 signature는 유지한다
  ([#1949](https://github.com/bluetape4k/bluetape4k-projects/issues/1949)).
- `bluetape4k-assertions`에 공개 조건 함수의 긍정/부정 대칭을 확장했다.
  predicate, 문자열, 컬렉션, 배열, 맵, 날짜시간, 숫자, `java.time.Duration`,
  `kotlin.time.Duration`의 대응 함수를 제공하며, `Float`/`Double`에는
  `shouldBeFinite` 계열과 유한수 부호 검증을 추가했다. `NaN`과 양·음의
  무한대는 finite-sign 검증에서 거부하고, 일반 sign-only 검증에서는 기존
  비교 의미를 유지한다
  ([#1824](https://github.com/bluetape4k/bluetape4k-projects/issues/1824)).
- `bluetape4k-core`의 공통 검증 helper에 선택한 `requireXxx`/`checkXxx`
  긍정·부정 쌍을 추가했다. 동등성, null/empty, 문자열, 맵, 범위, 크기,
  유한수, 숫자 부호, 유한수 부호, Java/Kotlin Duration 검증을 포함한다
  ([#1824](https://github.com/bluetape4k/bluetape4k-projects/issues/1824)).

### 변경

- `bluetape4k-logging`에서 `withLoggingContext`의 Map·vararg 처리와 전체 MDC 캡처·적용 시 임시 객체 할당을 줄였다. 인라인 호출부는 다시 컴파일해야 개선이 반영된다. ([#2171](https://github.com/bluetape4k/bluetape4k-projects/issues/2171), [#2172](https://github.com/bluetape4k/bluetape4k-projects/issues/2172))

- Redisson `putAllFlow`의 동시 쓰기를 호출당 64건으로 제한하고 개별 요청의 실패와 취소를 전달한다 (#2003).
- 동기 `RedissonMemoizer`가 서로 다른 키를 병렬 평가하고 `clear()` 이전 계산의 재저장을 막는다 (#2415).

- `bluetape4k-coroutines`의 다중 `select`가 수집마다 배열 두 개를 재사용해 상태가 바뀔 때마다 발생하던 배열 복사를 없앴다. ([#2019](https://github.com/bluetape4k/bluetape4k-projects/issues/2019)).
- `bluetape4k-coroutines`에서 기본 `concatMapEager`와 `concatArrayEager`의 즉시 구독을 유지하고 내부 버퍼를 소스별 64개로 제한한다
  ([#2017](https://github.com/bluetape4k/bluetape4k-projects/issues/2017)).

- `bluetape4k-coroutines`에서 `merge`의 공유 버퍼를 기본 64개로 제한해 느린 소비자에게 맞춰 생산을 조절한다
  ([#2016](https://github.com/bluetape4k/bluetape4k-projects/issues/2016)).

- `bluetape4k-coroutines`에서 제한형 `concatMapEager`가 출력 대기 중인 채널까지 동시성 한도에 포함한다
  ([#2015](https://github.com/bluetape4k/bluetape4k-projects/issues/2015)).

- `bluetape4k-coroutines`에서 `groupBy` 소비자가 준비된 경우 대기 코루틴을 생성하지 않고 준비 신호를 바로 소비한다
  ([#2020](https://github.com/bluetape4k/bluetape4k-projects/issues/2020)).

- `bluetape4k-vertx`에서 RateLimiter와 Bulkhead 완료 콜백이 사용하지 않는 Future를 생성하던 코드를 제거했다
  ([#2353](https://github.com/bluetape4k/bluetape4k-projects/issues/2353)).

- `bluetape4k-vertx`에서 SQL 레코드 프로퍼티를 `ClassValue`로 캐시해 임시 클래스 로더를
  전역 맵에 계속 보관하지 않도록 변경했다 ([#2494](https://github.com/bluetape4k/bluetape4k-projects/issues/2494)).

- `2.1.0` 정식 배포 후 다음 minor 개발선을 `2.2.0-SNAPSHOT`으로 열었다.
- 공통 Jakarta Persistence 관리 버전을 기존 catalog의 `3.2.0`으로 정렬해
  Hibernate가 사용하는 `FindOption`의 클래스 누락을 해소했다.
  QueryDSL 예제의 구현·annotation processing 의존성도 같은 버전으로 맞췄다.
  소비자가 `jakarta.persistence-api:3.1.0`을 강제로 선택한다면 해당 override를
  제거하거나 `3.2.0`으로 정렬해야 한다
  ([#1640](https://github.com/bluetape4k/bluetape4k-projects/issues/1640)).

### 버그 수정

- Logging의 `logMessageSafe`가 예외 설명을 만들 수 없을 때 지정한 대체 문구만 반환한다. ([#2176](https://github.com/bluetape4k/bluetape4k-projects/issues/2176))
- Logging의 `logMessageSafe`가 취소와 치명적 오류를 전파하고 인터럽트 상태를 복원한다. ([#2175](https://github.com/bluetape4k/bluetape4k-projects/issues/2175))
- Core의 `weeks()`와 `durationOfWeek()`에서 정수 오버플로를 방지하고 표현할 수 없는 기간은 `ArithmeticException`으로 거부한다. ([#2101](https://github.com/bluetape4k/bluetape4k-projects/issues/2101))
- Core의 `startOf(WEEKS)`가 월요일의 하루 시작을 반환하고 `Instant`는 UTC를 기준으로 계산한다. ([#2098](https://github.com/bluetape4k/bluetape4k-projects/issues/2098))
- Core의 `offsetDateTimeOf`가 기본 오프셋에 대상 날짜의 서머타임을 반영한다. 중복 시각에는 전환 전 오프셋을 사용하며 존재하지 않는 시각은 거부한다. ([#2100](https://github.com/bluetape4k/bluetape4k-projects/issues/2100))
- Core의 `toEpochMillis`가 비 ISO 달력의 시간대와 오프셋을 반영한다. ([#2099](https://github.com/bluetape4k/bluetape4k-projects/issues/2099))
- Core의 `Instant.toEpochDay()`가 1970년 이전의 UTC 날짜와 `Instant.MIN`·`MAX`를 올바르게 계산한다. ([#2097](https://github.com/bluetape4k/bluetape4k-projects/issues/2097))
- Core의 `todayInstant(zonedId)`가 지정한 시간대에서 오늘의 첫 유효 시각을 반환한다. ([#2096](https://github.com/bluetape4k/bluetape4k-projects/issues/2096))
- Core의 동시성 대기 함수에서 Java `Duration` 변환 시 범위를 벗어난 값은 `Long` 경곗값으로 제한한다. ([#2091](https://github.com/bluetape4k/bluetape4k-projects/issues/2091))
- Core의 `futureWithTimeout`이 시간 초과 시 실행 중인 작업에 인터럽트를 요청한다. 인터럽트를 무시하는 작업은 계속될 수 있다. ([#2085](https://github.com/bluetape4k/bluetape4k-projects/issues/2085))

- `SuspendNearJCache`가 키 지정 일괄 조회에서 전면에 없는 키를 후면에서도 찾도록 했다 (#2407).
- Hazelcast 동기·suspend Near Cache가 쓰기 실패 후 미저장 값을 반환하지 않도록 했다 (#2409).

- Lettuce JCache에서 일괄 키의 중복 인코딩을 제거하고 로더 실행 결과와 항목별 삭제 이벤트를 전달하도록 했다 (#2006, #2411, #2413).
- Lettuce Near Cache의 동기 및 suspend 일괄 조회에서 Redis 적중·실패 통계를 키별로 반영했다 (#2412).

- Cache2k·Caffeine·Ehcache·Lettuce에서 닫힌 공유 매니저를 재사용하지 않도록 했다 (#2522, #2510).
- JCache 생성 잠금을 매니저와 이름별로 분리하고 Lettuce의 두 `getOrCreate` 호출이 같은 이름의 캐시를 중복 생성하지 않도록 했다 (#2537, #2511).

- 인메모리 Memoizer 세 구현에서 `clear()` 이전 계산이 캐시를 다시 채우지 않도록 했다 (#2509).
- `InMemoryAsyncMemoizer`가 호출마다 별도 Future를 반환해 같은 계산을 기다리는 다른 호출자에게 취소가 전파되지 않도록 했다 (#2491).

- Hazelcast와 Lettuce Memoizer에서 같은 인스턴스의 `clear()` 이전 계산이 캐시를 다시 채우지 않도록 했다.
  Redisson 비동기 Memoizer에서 조회 시작 실패 후 같은 키를 재시도할 수 있도록 했다
  ([#2408](https://github.com/bluetape4k/bluetape4k-projects/issues/2408),
  [#2410](https://github.com/bluetape4k/bluetape4k-projects/issues/2410),
  [#2414](https://github.com/bluetape4k/bluetape4k-projects/issues/2414)).
- `bluetape4k-cache-core`의 Cache2k·Caffeine·Ehcache·JCache 비동기 Memoizer에서
  무효화 이전 계산이 새 값을 덮어쓰는 문제를 수정했다. 저장 실패 시 공유 Future에 원인 예외를 전달한다
  ([#2404](https://github.com/bluetape4k/bluetape4k-projects/issues/2404),
  [#2405](https://github.com/bluetape4k/bluetape4k-projects/issues/2405),
  [#2406](https://github.com/bluetape4k/bluetape4k-projects/issues/2406)).
- `bluetape4k-kafka-logback`의 `KafkaAppender`가 지연 로그 처리나 `flush()` 실패 후에도 producer 종료를 시도하고, 일반 로그마다 수행하던 `flush()`를 생략한다 ([#2423](https://github.com/bluetape4k/bluetape4k-projects/issues/2423), [#2427](https://github.com/bluetape4k/bluetape4k-projects/issues/2427)).
- `bluetape4k-elasticsearch`의 `searchAsFlow`가 응답의 최신 PIT ID로 후속 조회와 해제를 수행한다.
  직전 요청과 같은 커서를 받으면 중복 페이지를 발행하기 전에 실패한다
  ([#2425](https://github.com/bluetape4k/bluetape4k-projects/issues/2425),
  [#2426](https://github.com/bluetape4k/bluetape4k-projects/issues/2426)).
- `bluetape4k-assertions`에서 `Iterable.shouldBeEmpty`의 전체 순회와 `shouldContainSame` 실패 시
  재순회를 없앴다. `Flow.assertResult(vararg)`는 첫 불일치나 초과 방출에서 즉시 실패한다
  ([#2452](https://github.com/bluetape4k/bluetape4k-projects/issues/2452),
  [#2453](https://github.com/bluetape4k/bluetape4k-projects/issues/2453),
  [#2454](https://github.com/bluetape4k/bluetape4k-projects/issues/2454)).
- `bluetape4k-assertions`의 `assertTimeout`에서 상위 취소와 내부 시간 초과를 보존한다.
  Flow의 비어 있음 검증은 첫 방출에서 실패하고, 포함 여부 검증은 일회성 Iterable도 지원한다
  ([#2444](https://github.com/bluetape4k/bluetape4k-projects/issues/2444),
  [#2445](https://github.com/bluetape4k/bluetape4k-projects/issues/2445),
  [#2446](https://github.com/bluetape4k/bluetape4k-projects/issues/2446)).
- `bluetape4k-coroutines`의 `Flow.replay`가 밀리초 미만의 양수 보존 시간을 0으로 처리하던 문제를 수정했다. ([#2506](https://github.com/bluetape4k/bluetape4k-projects/issues/2506)).
- `DeferredValue`는 완료 전후에 같은 해시 키를 유지한다. 완료 값이 같은 서로 다른 인스턴스도 이제 별개의 키다. 결과 비교에는 `first.await() == second.await()`를 사용한다 (#2166).
- `PropertyCoroutineContext.properties`를 복사하는 도중 마지막 키가 삭제돼도 `NoSuchElementException`이 발생하지 않도록 수정했다 (#2167).

- `Deferred` 합성 함수가 호출자의 자식 작업을 반환하도록 수정해 `CoroutineStart.LAZY`의 무기한 대기를 해소했다 (#2146).
- `Future.awaitUntil` 계열이 원본 취소 실패에도 타임아웃과 호출자 취소를 보존하고 나머지 작업의 취소를 계속 시도한다 (#2518).
- `retryWithTimeoutOrNull`이 정상적으로 반환된 null을 시간 초과로 오인해 작업을 반복하지 않도록 수정했다 (#2533).

- `bufferTimeout`과 `windowTimeout`이 첫 원소를 받은 시점부터 최대 대기 시간을 계산한다 (#2013).
- `bufferUntilChanged`가 null 키 다음에 다른 키가 오면 새 그룹을 시작한다 (#2014).
- `bufferedSliding`에서 큰 창의 초기 할당과 앞쪽 삭제를 없애고 읽기 전용 스냅샷을 방출한다 (#2004).
- `pairwise`와 `zipWithNext`가 인접 쌍마다 만들던 임시 목록을 제거했다 (#2018).

- `flowRangeOf`와 별칭이 최댓값까지 방출하고 개수가 0 이하이면 빈 Flow를 반환한다.
  마지막 값이 표현 범위를 넘으면 생성 시 `IllegalArgumentException`을 던진다 (#2156).
- `charFlowOf`에서 큰 간격으로 이동할 때 문자가 순환하는 문제를 수정했다 (#2157).
- `delayedFlow`와 별칭이 1밀리초 미만의 양수 지연을 무시하지 않도록 수정했다 (#2158).

- `bluetape4k-coroutines`에서 채널 `debounce`가 첫 값을 즉시 전달하고 마지막 수신을 기준으로 대기 시간을 갱신한다
  ([#2149](https://github.com/bluetape4k/bluetape4k-projects/issues/2149)).

- `bluetape4k-coroutines`에서 채널 `debounce`가 수신 실패와 null을 구분하고 마지막 null을 보존한다
  ([#2148](https://github.com/bluetape4k/bluetape4k-projects/issues/2148)).

- `bluetape4k-coroutines`에서 비교자를 쓰는 `ReceiveChannel.distinctUntilChanged`가 첫 수신 전 실패와 취소를 전파한다
  ([#2147](https://github.com/bluetape4k/bluetape4k-projects/issues/2147)).

- `bluetape4k-coroutines`에서 채널 변환이 출력 버퍼가 차기 전에 결과 채널을 반환하고 소비 중단 시 입력을 정리한다
  ([#2145](https://github.com/bluetape4k/bluetape4k-projects/issues/2145)).

- `bluetape4k-coroutines`에서 유한 `Flow.repeat`가 빈 원본을 반복할 때도 취소 후 다음 수집과 지연 함수 실행을 중단한다
  ([#2159](https://github.com/bluetape4k/bluetape4k-projects/issues/2159)).

- `bluetape4k-coroutines`에서 `flatMapFirst`, `flatMapDrop`, `exhaustMap`이 처리하지 않을 입력의 변환 함수 호출을 생략한다
  ([#2154](https://github.com/bluetape4k/bluetape4k-projects/issues/2154)).

- `bluetape4k-coroutines`에서 `multicast`, `publish`, `replay` 결과가 끝나면 대기 중인 원본 수집을 취소한다
  ([#2153](https://github.com/bluetape4k/bluetape4k-projects/issues/2153)).

- `bluetape4k-coroutines`에서 `startCollectOn`과 `onBackpressureDrop`의 생산자가 자체 취소되면 대기 중인 수집자에게 원인을 전파한다
  ([#2152](https://github.com/bluetape4k/bluetape4k-projects/issues/2152)).

- `bluetape4k-coroutines`에서 `onBackpressureDrop`이 정상 종료 직전에 수락한 마지막 값과 null을 전달한다
  ([#2151](https://github.com/bluetape4k/bluetape4k-projects/issues/2151)).

- `bluetape4k-coroutines`에서 `takeUntil`이 첫 알림을 받으면 다음 원소를 기다리지 않고 원본 수집을 취소한다
  ([#2150](https://github.com/bluetape4k/bluetape4k-projects/issues/2150)).

- `bluetape4k-coroutines`에서 `ParallelFlow`의 한 작업이 자체 취소되면 나머지 작업을 취소하고 수집자에게 원인을 전파한다
  ([#2162](https://github.com/bluetape4k/bluetape4k-projects/issues/2162)).

- `bluetape4k-coroutines`에서 `AsyncFlow.collect(Channel.CONFLATED)`가 현재 계산 외에는 최신 입력 하나만 보관하고 대체된 입력의 계산을 생략한다
  ([#2161](https://github.com/bluetape4k/bluetape4k-projects/issues/2161)).

- `bluetape4k-coroutines`에서 `Flow.async`가 수집자와 계산의 수명을 분리하는 외부 `Job`을 거부한다
  ([#2160](https://github.com/bluetape4k/bluetape4k-projects/issues/2160)).

- `bluetape4k-coroutines`에서 크기 및 시간 제한 `ReplaySubject`가 실제 null 원소를 누락 없이 재생한다
  ([#2504](https://github.com/bluetape4k/bluetape4k-projects/issues/2504)).

- `bluetape4k-coroutines`에서 `MulticastSubject` 종료 시 최초 구독자 등록을 기다리는 모든 생산자의 대기를 해제한다
  ([#2165](https://github.com/bluetape4k/bluetape4k-projects/issues/2165)).

- `bluetape4k-coroutines`에서 두 Unicast 구현이 처음 확정한 완료 또는 오류를 이후 종료 호출이 덮어쓰지 않도록 수정했다
  ([#2164](https://github.com/bluetape4k/bluetape4k-projects/issues/2164)).

- `bluetape4k-coroutines`에서 대기 중 취소된 Unicast 구독을 해제하고 작업 큐는 다음 구독자에게 인계한다
  ([#2163](https://github.com/bluetape4k/bluetape4k-projects/issues/2163)).

- `bluetape4k-coroutines`에서 eager concat과 merge가 내부 Flow의 자체 취소 원인을 전파하고 형제 작업을 정리한다
  ([#2155](https://github.com/bluetape4k/bluetape4k-projects/issues/2155)).

- `bluetape4k-coroutines`에서 그룹 수가 동시 수집 한도를 넘을 때 세 가지 맵 집계 함수가 멈추던 문제를 수정했다
  ([#2012](https://github.com/bluetape4k/bluetape4k-projects/issues/2012)).

- `bluetape4k-coroutines`에서 `groupBy`의 5초 제한을 최초 구독에만 적용해 느린 소비자의 값 누락을 방지했다
  ([#2011](https://github.com/bluetape4k/bluetape4k-projects/issues/2011)).

- `bluetape4k-vertx`에서 Bulkhead 허가 대기 중에도 이벤트 루프를 진행하고 공급자 종료 시 허가를 한 번 반환한다
  ([#2351](https://github.com/bluetape4k/bluetape4k-projects/issues/2351)).

- `bluetape4k-vertx`에서 RateLimiter 허가를 기다리는 동안 이벤트 루프가 다른 작업을 처리할 수 있도록 수정했다
  ([#2350](https://github.com/bluetape4k/bluetape4k-projects/issues/2350)).

- `bluetape4k-vertx`의 단건·일괄 SQL 매핑에서 getter가 던진 예외와 취소를 null로 바꾸지 않고
  그대로 전파한다 ([#2489](https://github.com/bluetape4k/bluetape4k-projects/issues/2489)).

- `bluetape4k-vertx`의 `toParameters()`에서 서로 다른 행과 속성이 같은 SQL 파라미터 키를 만들면
  값을 덮어쓰기 전에 `IllegalArgumentException`을 던진다
  ([#2488](https://github.com/bluetape4k/bluetape4k-projects/issues/2488)).

- `bluetape4k-idgenerators`의 Snowflake 생성기가 시계 역행 시 이전 ID를 다시 발급하지 않도록
  마지막 발급 시각을 유지한다. 조합이 소진되면 논리 시각을 1ms 전진시키므로 ID 시각이
  실제 시각보다 앞설 수 있다 ([#2363](https://github.com/bluetape4k/bluetape4k-projects/issues/2363)).

- `bluetape4k-tink`의 Lettuce·Redisson 저장소가 활성 버전 정보가 손상되거나 누락됐을 때
  기존 Keyset 이력을 덮어쓰지 않도록 수정했다
  ([#2354](https://github.com/bluetape4k/bluetape4k-projects/issues/2354)).

- `bluetape4k-jdbc`의 `Connection.withTransaction`이 수동 커밋 연결에서 외부 작업까지
  확정하지 않도록 Savepoint를 사용한다. 기존 격리 수준과 요청이 다르면 실행 전에 거부한다.
  인라인 함수를 사용하는 Kotlin 호출부는 재컴파일해야 수정이 적용된다
  ([#2395](https://github.com/bluetape4k/bluetape4k-projects/issues/2395)).

- 맵의 `(key, value)` 포함 검증이 `containsKey`와 value equality를 함께
  확인하도록 맞췄다. 이제 없는 key와 `null` 값을 가진 기존 key를 구분한다
  ([#1824](https://github.com/bluetape4k/bluetape4k-projects/issues/1824)).
- `ConcurrentReducer`가 active promise의 caller cancellation을 source stage로
  전달한다. source가 원본 취소를 지원하면 active slot을 즉시 회수하고, 취소를
  지원하지 않으면 실제 terminal 상태까지 permit을 유지해 동시성 한도를 보존한다
  ([#1684](https://github.com/bluetape4k/bluetape4k-projects/issues/1684)).
- `Int.quarterPeriod()`와 `Long.quarterPeriod()`가 분기를 월로 환산한 결과의
  `Int` 범위를 정확히 검사한다. 큰 양수·음수 입력이 반대 부호의 `Period`로
  조용히 바뀌지 않는다
  ([#1685](https://github.com/bluetape4k/bluetape4k-projects/issues/1685)).
- `TenantConnectionPoolRegistry.closeSuspending()`이 caller cancellation을 주 예외로
  유지하면서 pool cleanup 실패를 suppressed chain에 보존한다
  ([#1686](https://github.com/bluetape4k/bluetape4k-projects/issues/1686)).
- `LettuceMap`의 모든 command dispatch와 lock-owned transaction을 connection 단위로
  직렬화해 같은 connection의 일반 sync/async 명령과 `WATCH/MULTI/EXEC`가 섞이면서
  command output이 어긋나는 경합을 제거했다
  ([#1687](https://github.com/bluetape4k/bluetape4k-projects/issues/1687)).

### 마이그레이션

- `CsvSettings`를 전체 인자를 받는 JVM 생성자로 직접 호출하는 Java 소비자는
  `strictRowWidth` trailing 인자를 포함하도록 재컴파일해야 한다. Kotlin의 기본값/
  named 호출과 기존 lenient 동작은 유지되며, V1 `TsvRecordReader`에는 이 옵션이
  적용되지 않는다.
- `ConcurrentReducer.add()`가 반환한 promise를 취소하면 해당 호출이 반환한 source
  `CompletionStage.toCompletableFuture()`에 취소를 요청한다. 원본 stage가 bridge의
  취소를 전파하지 않으면 source terminal 전까지 active permit이 유지된다. 여러 호출이
  하나의 cancellable stage를 공유하는 사용자는 lifecycle을 분리해야 한다.
- `quarterPeriod()`의 월 환산 결과가 `Int` 범위를 벗어나면 이제 잘못된 `Period` 대신
  `IllegalArgumentException`을 던진다. wrap-around 결과에 의존한 코드는 입력 범위를
  검증해야 한다.
- `LettuceMap`의 lock-owned transaction과 같은 connection을 공유할 때는
  `LettuceMap`/`LettuceSuspendMap`을 통해 명령을 보내야 한다. raw connection 명령이나
  다른 wrapper의 동시 명령은 공용 gate를 우회하므로 지원하지 않는다. 사용자 정의 하위
  클래스는 sync dispatch에 `withConnectionLock`, async dispatch에 `dispatchAsync`를 사용해야
  한다. sync API는 Netty event-loop에서 호출하지 않아야 한다.

### 제거

- `2.1.0` 개발선부터 Apache Ignite 2 runtime 의존성, 전용 Testcontainers image
  family와 arm64 Nightly gate, legacy thin-client 의존성과 Java 25 `--add-opens`
  예외를 제거했다. 다만 `2.0.0`에서 공개한 `Ignite2Server`는 deprecated 호환성
  facade로 유지하며 public API 제거는 `3.0.0` breaking 경계에서 수행한다
  ([#1600](https://github.com/bluetape4k/bluetape4k-projects/issues/1600),
  [#1619](https://github.com/bluetape4k/bluetape4k-projects/issues/1619)).

## [2.1.0] - 2026-11-21

### 추가

- `bluetape4k-assertions`와 `bluetape4k-core`의 공개 검증 helper 대칭 API를
  확장하고 Java/Kotlin Duration 및 finite/sign 계약을 보강했습니다.

### 변경

- 외부 API의 deprecated 호출을 최신 API로 전환하고 cancellation 및
  Jakarta Persistence catalog 정합성을 유지했습니다.

## [2.0.0] — 2026-09-01

### 호환성 변경

- `bluetape4k-virtualthread-api`의 Java 21 호환 API 타입을
  `io.bluetape4k.concurrent.virtualthread.api`로 이동하고 core 유틸리티의
  패키지 소유권을 분리했다. JDK21/JDK25 ServiceLoader descriptor와
  downstream import를 함께 갱신했으며, 기존 패키지를 사용하는 소비자는
  재컴파일해야 한다. core와 virtualthread-api JAR의
  `java --validate-modules` 검증이 통과한다
  ([bluetape4k-graph #563](https://github.com/bluetape4k/bluetape4k-graph/issues/563)).

- 일반 published artifact의 Java runtime 바닥선을 Java 25로 올릴 준비를
  하고 `2.0.0` 호환성 계약을 고정했다. Java 21 호환성 섬은
  `bluetape4k-assertions`, `bluetape4k-junit5`, `bluetape4k-logging`,
  `bluetape4k-virtualthread-api`, `bluetape4k-virtualthread-jdk21`로
  유지한다. Java 21–24 소비자는 Java 25로 이동하거나 `1.13.x`를 유지해야
  한다 ([#1335](https://github.com/bluetape4k/bluetape4k-projects/issues/1335)).

<!-- issue-1335-java25-semver:end -->

<!-- issue-1520-ignite2-migration:start -->
- `Ignite2Server`의 2.0.0 custom image 계약을 fail-fast로 확정했다.
  `Ignite2Server(image = "custom/ignite")`는 더 이상 canonical tag를
  적용하지 않고 `IllegalArgumentException`과
  `Custom Ignite2 image requires an explicit tag` 메시지로 실패한다.
  Tag가 없는 `DockerImageName` custom 경로도 `IllegalArgumentException`과
  `Custom Ignite2 DockerImageName must include an explicit tag` 메시지로
  실패한다. Custom image는
  `Ignite2Server(image = "custom/ignite", tag = "2.18.0-custom")`처럼 tag를
  명시해야 한다. 지원하지 않는 아키텍처에서 canonical tag를 생략하면
  `IllegalStateException`과
  `Unsupported Ignite2 default image architecture: <architecture>` 메시지로
  실패하며, backward-compatible fallback은 제공하지 않는다. Public
  callable JVM descriptor는 published `1.12.1` baseline과 동일하게 유지한다
  ([#1520](https://github.com/bluetape4k/bluetape4k-projects/issues/1520)).
<!-- issue-1520-ignite2-migration:end -->

- QueryDSL Kotlin codegen은 Kotlin 2.4/JDK 25 환경에서 clean annotation
  processing을 통과하지 못하는 upstream `NullPointerException`으로 인해
  기본 지원 경로에서 제외했다. Java APT 생성 Q 타입과 QueryDSL association
  query 경로는 유지하며, 후보 재활성화는 upstream fix와 재현 matrix를 다시
  통과해야 한다 ([#1346](https://github.com/bluetape4k/bluetape4k-projects/issues/1346)).

- Hibernate-Lettuce near-cache의 root `bluetape4k.cache.lettuce-near.enabled`
  조건을 Hibernate customizer, metrics binder, Actuator endpoint 전체에
  일관되게 적용했다. `metrics.enabled=true`만으로 root disabled 상태를
  우회할 수 없고, 두 조건을 모두 만족할 때만 metrics와 endpoint Bean을
  등록한다. HTTP route 노출은 Spring Boot exposure 설정이 별도로 제어한다
  ([#1357](https://github.com/bluetape4k/bluetape4k-projects/issues/1357)).

### 마이그레이션

- Spring Boot 4.1 MongoDB 연결 설정은 `spring.data.mongodb.uri`에서
  `spring.mongodb.uri`로 이동해야 한다. legacy key만 남으면 기본 localhost
  연결을 막는 정확한 `IllegalStateException`으로 즉시 실패하고, 두 key가
  함께 있으면 새 namespace가 우선한다. 즉시 전환할 수 없는 소비자는 legacy
  namespace를 지원하는 이전 artifact를 임시로 pin한다
  ([#1358](https://github.com/bluetape4k/bluetape4k-projects/issues/1358)).

### 추가

- `bluetape4k-logging`에 전체 MDC snapshot을 복사·교체·복원하는
  `captureMdcContext`와 `withMdcContext`를 추가하고,
  `bluetape4k-spring-boot-core`에 재사용 worker용 `MdcTaskDecorator`를 제공한다.
  빈 caller context도 worker의 stale 값을 숨기며 정상·예외·중첩 실행 뒤 worker의
  이전 전체 map을 복원한다. executor와 bean lifecycle은 애플리케이션이 소유하고,
  Workshop 소비자 이전은 후속 #941에서 진행한다
  ([#1644](https://github.com/bluetape4k/bluetape4k-projects/issues/1644)).

- `InputStream`, Apache HC5 `HttpEntity`, JDK `HttpResponse<InputStream>`에 전체 본문을
  strict byte 상한 안에서 읽는 additive API를 추가했다. 상한 초과는 부분 결과 없이
  `ByteLimitExceededException`으로 실패하며 기존 truncation API는 그대로 유지한다.
  raw stream은 호출자가 닫고 HTTP adapter는 획득한 body stream만 닫으므로 상위
  response/client 수명은 호출자가 관리한다. `2.1.0` publish 뒤 중앙 catalog 또는 허용된
  repo-local override로 선택하고 소비자별 smoke와 독립 PR을 진행한다
  ([#1643](https://github.com/bluetape4k/bluetape4k-projects/issues/1643)).

- `bluetape4k-io`에 UTF-16 code unit 상한을 읽는 동안 적용하는
  `BoundedLineReader`를 추가했다. LF·CRLF·CR과 마지막 개행 없는 line을 지원하며,
  상한을 넘은 line은 전체 할당 없이 `LineLimitExceededException`으로 거부한다.
  wrapper가 제공받은 `Reader`를 닫지 않는 ownership 계약을 유지하고, Graph NDJSON
  consumer 적용은 별도 작업으로 남긴다
  ([#1642](https://github.com/bluetape4k/bluetape4k-projects/issues/1642),
  [Graph #615](https://github.com/bluetape4k/bluetape4k-graph/issues/615)).

- `bluetape4k-io`에 callback과 stream close가 성공한 뒤에만 sibling temporary file을
  atomic move하는 `Path.writeAtomically`를 추가했다. 지원하지 않는 atomic replacement는
  일반 move fallback을 사용하지 않으며, 기존 target 교체와 metadata는 filesystem
  provider 계약을 따른다
  ([#1645](https://github.com/bluetape4k/bluetape4k-projects/issues/1645)).

- NATS JetStream `ConsumerContext` pull consumer와 `JetStream` push
  subscription을 수집마다 생성·정리하는 cold `Flow<Message>` API를 추가했다.
  유한한 Flow 용량과 NATS pending limit을 검증하고, 취소 시 adapter 소유
  handle만 닫으며 pending queue drop은 `NatsConsumerFlowException`으로
  보고한다. adapter는 manual ack만 제공해 업무 처리 성공 뒤 caller가
  `ack()`/`nak()`/`term()`을 선택하도록 한다
  ([#1350](https://github.com/bluetape4k/bluetape4k-projects/issues/1350)).

### 버그 수정

- Cassandra `WriteOptions`가 nullable TTL/timestamp를 안전하게 처리한다.
  zero/subsecond TTL은 `TTL 0`으로 보존하고 negative 값은 거부하며, Int
  seconds 범위 초과는 `ArithmeticException`으로 보고한다. Cassandra
  timestamp는 microseconds 단위로 전달한다
  ([#1359](https://github.com/bluetape4k/bluetape4k-projects/issues/1359)).

- `BufferedSuspendedSink` 회귀 테스트가 모든 `write`/`writeAll` 오버로드의 정확한
  바이트열과 `flush()`/`close()`의 하위 sink 위임 횟수 및 데이터 전달 경계를
  검증하도록 강화됐다
  ([#1341](https://github.com/bluetape4k/bluetape4k-projects/issues/1341)).
- `BufferedResumableCollector`가 producer admission과 첫 terminal 상태를 하나의
  atomic 상태로 조정한다. `complete`/`error`와 producer가 경합해도 이미 수락된 값은
  모두 drain되고 첫 terminal cause가 유지되며, terminal 전에 enqueue하지 못한
  producer는 `IllegalStateException`으로 명시적으로 거부된다
  ([#1349](https://github.com/bluetape4k/bluetape4k-projects/issues/1349)).
- `SuspendJCacheEntryEventListener`와 `SuspendNearJCache`가
  `CancellationException`을 일반 실패로 소실하지 않고 호출자와 listener child job에
  재전파한다. listener callback은 immutable event snapshot과 close gate를 사용하며,
  제거·만료 이벤트의 nullable value는 읽지 않고 key-only snapshot으로 전파한다.
  비결정적인 `Thread.sleep` 검증을 `runTest` 기반 수명주기·비동기 회귀 검증으로
  교체했다. 1,000개 cooperative callback burst의 close 취소와 raw event metadata
  비노출도 검증했으며, callback fan-out bounded admission/coalescing은 별도 후속
  이슈로 분리했다
  ([#1360](https://github.com/bluetape4k/bluetape4k-projects/issues/1360),
  [#1474](https://github.com/bluetape4k/bluetape4k-projects/issues/1474)).

## [1.12.1] — 2026-08-06

### 버그 수정

- WireMock client-only 경로에서 사용하지 않는 Handlebars와 Jetty 11 embedded server 전이를 제외하고, 사용되지 않는 Kafka 4 generator를 제거해 JGit 취약 전이를 차단했다. Dokka와 dependency-check repo tooling의 jsoup은 first patched `1.23.1` 이상으로 해석되며 중앙 catalog와 publication dependency constraint는 변경하지 않는다
  ([#1414](https://github.com/bluetape4k/bluetape4k-projects/issues/1414)).
- `ZipFileSupport.unzip`이 정규화된 archive entry 경로와 `SecureDirectoryStream` 디렉토리 상대 handle을 사용하도록 강화했다. `NOFOLLOW_LINKS`와 디렉토리 식별자 검증으로 대상 조상·중간 디렉토리 교체와 최종 파일 symlink를 통한 외부 쓰기를 차단하며, secure directory handle을 지원하지 않는 파일 시스템에서는 `IOException`으로 fail-closed 한다. hard link·mount 변경·적대적인 파일 시스템 관리자는 여전히 caller가 통제해야 한다
  ([#1413](https://github.com/bluetape4k/bluetape4k-projects/issues/1413)).
- `HazelcastNearJCache(...)` 공개 factory가 Hazelcast JCache listener 직렬화 경계를 넘지 않도록 listener-free degraded 경로를 사용한다. read-through와 write-through는 유지하지만 peer front-cache propagation은 보장하지 않는다
  ([#1411](https://github.com/bluetape4k/bluetape4k-projects/issues/1411)).
- `NearJCache`의 namespace-wide `clear()`, `clearAllCache()`, 인자 없는 `removeAll()`을 기본 `NearJCacheClearAuthority.DENY`로 fail-closed 처리하고, back namespace 독점 소유를 확인한 caller만 `EXCLUSIVE_BACK_CACHE`로 opt-in하도록 했다. key-scoped removal은 유지하며 runtime-only 권한은 `NearJCacheConfig` 직렬화에 포함하지 않는다. 기존 destructive clear 호출자는 명시적 owner overload로 전환해야 한다
  ([#1368](https://github.com/bluetape4k/bluetape4k-projects/issues/1368)).
- Resilience4j 비동기 `Retry`와 `TimeLimiter` 확장의 caller-owned `ScheduledExecutorService`를 데코레이터가 종료하지 않도록 하고, scheduler를 생략한 호출은 invocation별 전용 scheduler를 terminal completion 뒤 정리하도록 고정했다. 따라서 동일한 decorated function의 반복 호출과 scheduler 공유가 성공·실패·timeout 경계에서 안전하다
  ([#1424](https://github.com/bluetape4k/bluetape4k-projects/issues/1424)).
- Maven Central에 없는 benchmark 또는 application 전용 모듈이 BOM에 포함되지 않도록 publication과 BOM module classifier를 통일했다. 생성한 BOM inventory와 publication POM inventory가 다르면 publication validation이 실패한다
  ([#1313](https://github.com/bluetape4k/bluetape4k-projects/issues/1313)).
- Java platform은 library publication 설정 밖에 두되 `Bluetape4k` publication을 NMCP aggregate에 포함했다. 따라서 `snapshot`과 stable bundle은 74개 publishable library module과 함께 BOM을 포함한다
  ([#1315](https://github.com/bluetape4k/bluetape4k-projects/issues/1315)).

## [1.12.0] — 2026-08-05

### 추가

- JUnit 5용 opt-in bounded-wait HTTP idempotency conformance fixture를 추가했다. Ktor와 Spring MockMvc에서 동일한 reference proof를 제공한다. 이 fixture는 관찰 가능한 HTTP 동작만 검증하며, atomic persistence, restart recovery, authorization, rate limiting 및 외부 부작용의 idempotency는 도입자가 계속 책임진다
  ([#1055](https://github.com/bluetape4k/bluetape4k-projects/issues/1055)). Adoption
  은 opt-in이며 fixture 호출을 제거하거나 이전 library version을 고정해 되돌릴 수 있다. public policy를 바꾸려면 client migration이 필요하다.
- 재사용 가능한 caller-validation 및 invariant helper와 함께, 명시적인 ownership contract를 갖춘 Redis 기반 multi-key lease, fencing token, lock 및 synchronizer를 추가했다
  ([#1065](https://github.com/bluetape4k/bluetape4k-projects/issues/1065),
  [#1068](https://github.com/bluetape4k/bluetape4k-projects/issues/1068),
  [#1076](https://github.com/bluetape4k/bluetape4k-projects/issues/1076),
  [#1080](https://github.com/bluetape4k/bluetape4k-projects/issues/1080)).
- `bluetape4k-coroutines`에 count-or-time batching, switching, idle timeout/fallback 및 bounded eager concatenation을 위한 선별된 contract-tested Flow parity operator를 확장했다. 필요한 의미론을 이미 제공하는 경우에는 표준 `kotlinx.coroutines` operator를 계속 우선한다
  ([#1297](https://github.com/bluetape4k/bluetape4k-projects/issues/1297)).

### 버그 수정

- Cache와 persistence 경로가 이제 destructive failure를 표면화하고 retryable state를 보존하며, 성공을 조용히 보고하는 대신 commit boundary를 통과해 distributed ownership을 유지한다
  ([#1269](https://github.com/bluetape4k/bluetape4k-projects/issues/1269),
  [#1270](https://github.com/bluetape4k/bluetape4k-projects/issues/1270),
  [#1273](https://github.com/bluetape4k/bluetape4k-projects/issues/1273),
  [#1275](https://github.com/bluetape4k/bluetape4k-projects/issues/1275)).
- `bluetape4k-hibernate-cache-lettuce`의 Hibernate cache-key canonicalization은 지원하지 않는 identifier graph에 대해 더 이상 `toString()` 또는 `hashCode()` byte로 fallback하지 않는다. 이제 read는 miss가 되고 write는 무시되며 keyed eviction은 cross-identifier key collision을 허용하지 않고 failure를 보고한다
  ([#1274](https://github.com/bluetape4k/bluetape4k-projects/issues/1274)).

  **마이그레이션:** 이전 text/hashCode fallback key로 기록한 cache entry는 접근할 수 없다. 그러한 identifier가 저장되었을 수 있으면 배포 전에 해당 Redis key를 flush해야 한다. 이제 Hibernate cache identifier에서 도달 가능한 모든 object는 완전한 `java.io.Serializable`이어야 한다.
- cancellation 및 shutdown 경로에서 coroutine terminal fanout, blocking-thread interruption, tracing correlation 및 closeable JWT refresh lifecycle을 보존했다
  ([#1267](https://github.com/bluetape4k/bluetape4k-projects/issues/1267),
  [#1276](https://github.com/bluetape4k/bluetape4k-projects/issues/1276),
  [#1277](https://github.com/bluetape4k/bluetape4k-projects/issues/1277),
  [#1278](https://github.com/bluetape4k/bluetape4k-projects/issues/1278)).
- storage-pairing conformance coverage를 통해 Zstd malformed-wire, native-result 및 caller-owned `ByteBuffer` boundary 동작을 강화했다
  ([#1263](https://github.com/bluetape4k/bluetape4k-projects/issues/1263),
  [#1264](https://github.com/bluetape4k/bluetape4k-projects/issues/1264)).

### 성능

<!-- issue-755-migration:start -->
- source state 보존과 target position commit/rollback contract를 갖춘 opt-in caller-owned `ByteBuffer` compressor default를 추가했다. Compatibility default는 여전히 payload 크기의 array를 할당할 수 있으며 codec-native 경로는 #755에서 별도로 제공하고 측정한다. 기존 caller는 migration할 필요가 없다. source position을 소비할 수 있는 일부 기존 one-argument `ByteBuffer` method와 달리 새 two-argument method는 모든 source state를 보존한다. 재사용 가능한 target과 최적화된 storage pairing에서만 opt-in해야 하며 fallback pairing은 correctness 전용이다. 표준 Java interface 진화와 마찬가지로 다른 erased-signature-equivalent default를 상속하는 구현은 명시적 override가 필요할 수 있고 conflict-free라고 보장하지 않는다.
- 재현 가능한 canonical JMH GC-profiler 두 번의 실행을 통해 모든 LZ4 및 Deflate storage pairing, 일치하는 heap/direct Zstd pairing 및 Snappy direct compression에 대해 allocation 감소 도입을 승인했다. Snappy direct decompression은 allocation을 줄였지만 validation-first decoding으로 medium/large throughput이 약 37~41% 감소했으므로 도입 대상에서 제외한다
  ([#1260](https://github.com/bluetape4k/bluetape4k-projects/issues/1260), [evidence](docs/benchmarks/2026-07-21-bytebuffer-compressor-allocation.md)).
<!-- issue-755-migration:end -->
<!-- issue-755-rollback:start -->
- codec-native override에 결함이 있으면 patch는 public default method와 wire contract를 유지하고 해당 override만 compatibility fallback으로 되돌린다. 그 patch 전에는 기존 allocating API 또는 문서화된 fallback storage pairing을 사용하며 runtime feature flag는 제공하지 않는다.
<!-- issue-755-rollback:end -->
- 기존 `ByteArray` API를 보존하면서 Protobuf message packing 및 serializer encode용 caller-owned `ByteBuffer` API를 추가했다. serializer decode는 상속된 copied `ByteBuffer` compatibility path를 유지한다
  ([#757](https://github.com/bluetape4k/bluetape4k-projects/issues/757)).
- 단일 NIO buffer를 사용할 수 있을 때 codec-owned `ByteArray` copy를 피하는 lower-copy contiguous Redisson `ByteBuf` decode path를 추가했다. composite 및 trusted-fallback input은 격리된 copied path를 유지한다
  ([#757](https://github.com/bluetape4k/bluetape4k-projects/issues/757)).
- caller-owned heap/direct `ByteBuf` target을 위한 bounded absolute-index Lettuce Protobuf writer를 추가했다. 성공한 뒤에만 writer index를 commit하며 compressed, fallback, custom-prefix 및 single-argument `ByteBuffer` path에서는 copied behavior를 유지한다. canonical JMH 두 번의 실행에서 copied Lettuce baseline보다 allocation이 약 28.8% 낮았지만 zero-copy 또는 throughput 보장은 아니다
  ([#757](https://github.com/bluetape4k/bluetape4k-projects/issues/757), [evidence](docs/benchmarks/2026-07-18-protobuf-buffer-allocation.md)).
- serializer `ByteBuffer` path를 위한 재현 가능한 JMH 2회 allocation evidence를 추가했다. shared direct decode dispatch rollback 뒤 serializer decode cell은 claim-ineligible compatibility measurement로 matrix에 남는다. 유지된 encode 및 Redisson claim에는 여전히 5% B/op gate가 필요하다
  ([#1039](https://github.com/bluetape4k/bluetape4k-projects/issues/1039), [evidence](docs/benchmarks/2026-07-18-bytebuffer-serializer-allocation.md)).
- web-framework startup과 steady-state memory 측정을 분리하고 benchmark teardown을 failure-safe로 만들어 lifecycle noise가 framework result로 보고되지 않게 했다
  ([#1279](https://github.com/bluetape4k/bluetape4k-projects/issues/1279)).

### 변경

- trusted Redisson fallback decoder는 temporary input을 동기적으로 소비하고 독립된 value를 반환해야 한다. Input retention, cross-thread transfer 및 derived `ByteBuf` view는 지원하지 않는다. decoded byte를 보존해야 하는 caller는 독립적으로 소유한 `ByteBuf.copy()`를 반환해야 한다.
- 이제 Detekt가 Kotlin subproject를 대상으로 실행되며 구성한 source set이 예기치 않게 `NO-SOURCE`로 확인되면 실패한다
  ([#1265](https://github.com/bluetape4k/bluetape4k-projects/issues/1265)).

### 문서화

- public identifier, command, link 및 bilingual manual parity를 보존하면서 repository-owned project documentation과 Kotlin KDoc을 한국어화했다
  ([#1092](https://github.com/bluetape4k/bluetape4k-projects/issues/1092)).
- 지원하는 Flow failure, cancellation 및 bounded-buffer policy를 기록했다. 구체적인 caller가 표준 Flow operator로 충족할 수 없는 contract를 제시할 때까지 delay-error와 Reactive Streams 방식 overflow API는 보류한다
  ([#1300](https://github.com/bluetape4k/bluetape4k-projects/issues/1300)).

## [1.11.0] — 2026-06-27

### 보안

- Jackson, Hibernate, Cassandra, Redis/Redisson, Protobuf, R2DBC, Kafka Logback, HTTP logging 및 gRPC helper 전반에서 serialization, encryption, codec, SQL interpolation 및 plaintext transport boundary를 강화했다
  ([#790](https://github.com/bluetape4k/bluetape4k-projects/issues/790),
  [#791](https://github.com/bluetape4k/bluetape4k-projects/issues/791),
  [#792](https://github.com/bluetape4k/bluetape4k-projects/issues/792),
  [#797](https://github.com/bluetape4k/bluetape4k-projects/issues/797),
  [#798](https://github.com/bluetape4k/bluetape4k-projects/issues/798),
  [#799](https://github.com/bluetape4k/bluetape4k-projects/issues/799),
  [#802](https://github.com/bluetape4k/bluetape4k-projects/issues/802),
  [#803](https://github.com/bluetape4k/bluetape4k-projects/issues/803),
  [#806](https://github.com/bluetape4k/bluetape4k-projects/issues/806),
  [#809](https://github.com/bluetape4k/bluetape4k-projects/issues/809),
  [#815](https://github.com/bluetape4k/bluetape4k-projects/issues/815),
  [#816](https://github.com/bluetape4k/bluetape4k-projects/issues/816),
  [#822](https://github.com/bluetape4k/bluetape4k-projects/issues/822),
  [#848](https://github.com/bluetape4k/bluetape4k-projects/issues/848)).
- secret-scanning CI가 사용하는 gitleaks release lookup 경로를 인증했다
  ([#860](https://github.com/bluetape4k/bluetape4k-projects/issues/860)).

### 버그 수정

- 대상 regression test와 함께 cancellation, failure propagation, typed-null binding, JDBC/R2DBC, Cassandra, Hibernate, rule-engine, date/time, measured-unit, histogram, JWT, Flake 및 Spring bean lookup contract를 복원했다
  ([#817](https://github.com/bluetape4k/bluetape4k-projects/issues/817),
  [#818](https://github.com/bluetape4k/bluetape4k-projects/issues/818),
  [#819](https://github.com/bluetape4k/bluetape4k-projects/issues/819),
  [#823](https://github.com/bluetape4k/bluetape4k-projects/issues/823),
  [#824](https://github.com/bluetape4k/bluetape4k-projects/issues/824),
  [#832](https://github.com/bluetape4k/bluetape4k-projects/issues/832),
  [#836](https://github.com/bluetape4k/bluetape4k-projects/issues/836),
  [#845](https://github.com/bluetape4k/bluetape4k-projects/issues/845),
  [#846](https://github.com/bluetape4k/bluetape4k-projects/issues/846),
  [#847](https://github.com/bluetape4k/bluetape4k-projects/issues/847),
  [#849](https://github.com/bluetape4k/bluetape4k-projects/issues/849),
  [#850](https://github.com/bluetape4k/bluetape4k-projects/issues/850),
  [#851](https://github.com/bluetape4k/bluetape4k-projects/issues/851),
  [#852](https://github.com/bluetape4k/bluetape4k-projects/issues/852),
  [#853](https://github.com/bluetape4k/bluetape4k-projects/issues/853),
  [#854](https://github.com/bluetape4k/bluetape4k-projects/issues/854),
  [#855](https://github.com/bluetape4k/bluetape4k-projects/issues/855),
  [#856](https://github.com/bluetape4k/bluetape4k-projects/issues/856),
  [#908](https://github.com/bluetape4k/bluetape4k-projects/issues/908)).
- coroutine Flow terminal contract와 Feign coroutine `Unit` response handling을 보존했다
  ([#770](https://github.com/bluetape4k/bluetape4k-projects/issues/770),
  [#773](https://github.com/bluetape4k/bluetape4k-projects/issues/773)).

### 변경

- Hibernate Reactive, Hibernate converter, Cassandra mapper, Redis serializer, Ktor OpenAPI 및 Testcontainers dependency를 runtime API 노출 및 deprecation boundary에 맞췄다
  ([#811](https://github.com/bluetape4k/bluetape4k-projects/issues/811),
  [#814](https://github.com/bluetape4k/bluetape4k-projects/issues/814),
  [#830](https://github.com/bluetape4k/bluetape4k-projects/issues/830),
  [#834](https://github.com/bluetape4k/bluetape4k-projects/issues/834),
  [#880](https://github.com/bluetape4k/bluetape4k-projects/issues/880),
  [#893](https://github.com/bluetape4k/bluetape4k-projects/issues/893),
  [#912](https://github.com/bluetape4k/bluetape4k-projects/issues/912)).
- data-module CI coverage를 확장하고 milestone 작업을 모두 완료하여 `1.11.0` release-train tracking issue를 닫힌 상태로 유지했다
  ([#900](https://github.com/bluetape4k/bluetape4k-projects/issues/900),
  [#723](https://github.com/bluetape4k/bluetape4k-projects/issues/723)).

### 문서화

- Redis serializer, Hibernate Lettuce, Cassandra demo, Spring WebClient, mock server, Ktor OpenAPI, R2DBC binding, Jackson Tink keyset durability 및 geo 사용 예제의 consumer-facing README와 API documentation을 바로잡았다
  ([#826](https://github.com/bluetape4k/bluetape4k-projects/issues/826),
  [#829](https://github.com/bluetape4k/bluetape4k-projects/issues/829),
  [#833](https://github.com/bluetape4k/bluetape4k-projects/issues/833),
  [#837](https://github.com/bluetape4k/bluetape4k-projects/issues/837),
  [#838](https://github.com/bluetape4k/bluetape4k-projects/issues/838),
  [#839](https://github.com/bluetape4k/bluetape4k-projects/issues/839),
  [#840](https://github.com/bluetape4k/bluetape4k-projects/issues/840),
  [#841](https://github.com/bluetape4k/bluetape4k-projects/issues/841),
  [#844](https://github.com/bluetape4k/bluetape4k-projects/issues/844)).

## [1.10.0] — 2026-06-01

### 추가

- Added the `bluetape4k-ktor-core`, `bluetape4k-ktor-observability`, and
  `bluetape4k-ktor-testing` module family, including route helpers,
  observability integration, testing support, and idgenerator example adoption
  ([#647](https://github.com/bluetape4k/bluetape4k-projects/pull/647),
  [#663](https://github.com/bluetape4k/bluetape4k-projects/pull/663),
  [#664](https://github.com/bluetape4k/bluetape4k-projects/pull/664),
  [#665](https://github.com/bluetape4k/bluetape4k-projects/pull/665),
  [#666](https://github.com/bluetape4k/bluetape4k-projects/pull/666),
  [#668](https://github.com/bluetape4k/bluetape4k-projects/pull/668)).
- Added route-scoped Ktor Resilience4j helpers and OpenAPI route helpers for
  the new Ktor integration surface
  ([#678](https://github.com/bluetape4k/bluetape4k-projects/pull/678),
  [#679](https://github.com/bluetape4k/bluetape4k-projects/pull/679)).

### 변경

- Kept Ktor client helper APIs in `io-http` after the module-boundary review
  and benchmark-backed planning pass
  ([#676](https://github.com/bluetape4k/bluetape4k-projects/pull/676),
  [#677](https://github.com/bluetape4k/bluetape4k-projects/pull/677)).
- Improved CSV UTF-8 scanning and writing paths with Okio segment/sink based
  implementations
  ([#673](https://github.com/bluetape4k/bluetape4k-projects/pull/673),
  [#675](https://github.com/bluetape4k/bluetape4k-projects/pull/675)).
- Reduced Redisson protobuf encoding allocation and clarified R2DBC pool
  contention guidance
  ([#680](https://github.com/bluetape4k/bluetape4k-projects/pull/680),
  [#681](https://github.com/bluetape4k/bluetape4k-projects/pull/681)).
- Updated release catalog selection, the shared dependencies catalog ref,
  benchmark report guidance, module documentation drift checks, Spring Boot 3
  retirement notes, and local work-note preservation for the 1.10.0 release
  train
  ([#639](https://github.com/bluetape4k/bluetape4k-projects/pull/639),
  [#641](https://github.com/bluetape4k/bluetape4k-projects/pull/641),
  [#682](https://github.com/bluetape4k/bluetape4k-projects/pull/682),
  [#683](https://github.com/bluetape4k/bluetape4k-projects/pull/683),
  [#684](https://github.com/bluetape4k/bluetape4k-projects/pull/684),
  [#687](https://github.com/bluetape4k/bluetape4k-projects/pull/687)).

### 버그 수정

- Preserved coroutine cancellation and interruption contracts for gRPC shutdown,
  Vert.x routes, and Lettuce suspended loaded-map close paths
  ([#669](https://github.com/bluetape4k/bluetape4k-projects/pull/669),
  [#670](https://github.com/bluetape4k/bluetape4k-projects/pull/670),
  [#672](https://github.com/bluetape4k/bluetape4k-projects/pull/672)).
- Hardened archive extraction against Zip Slip by validating canonical paths
  before writing extracted entries
  ([#686](https://github.com/bluetape4k/bluetape4k-projects/pull/686)).

## [1.9.2] — 2026-05-26

### 추가

- `bluetape4k-testcontainers` now provides a reusable DynamoDB Local launcher
  for AWS-compatible local integration tests.
- `io-http` HC5 clients gained production tuning defaults, a cache
  configuration DSL, and cache metrics helpers for cache-aware HTTP clients
  ([#582](https://github.com/bluetape4k/bluetape4k-projects/issues/582),
  [#583](https://github.com/bluetape4k/bluetape4k-projects/issues/583)).
- HTTP client benchmarks now include WebFlux-backed comparison charts plus
  CPU/GC profiling support for the 1.9.2 performance lane
  ([#584](https://github.com/bluetape4k/bluetape4k-projects/issues/584),
  [#585](https://github.com/bluetape4k/bluetape4k-projects/issues/585),
  [#589](https://github.com/bluetape4k/bluetape4k-projects/issues/589)).

### 변경

- The `io-http` README guidance now recommends Apache HC5 as the primary HTTP
  client surface after the 1.9.2 design evaluation
  ([#586](https://github.com/bluetape4k/bluetape4k-projects/issues/586)).
- The default bluetape4k dependency catalog source was pinned to the current
  release-train catalog ref for repeatable `snapshot` and release validation.

### 버그 수정

- Redisson container smoke tests avoid the Fory codec path that is unnecessary
  for the test support launcher.
- Remaining Korean KDoc in HTTP cache builders was converted to English for
  public API documentation consistency
  ([#633](https://github.com/bluetape4k/bluetape4k-projects/issues/633)).

## [1.9.1] — 2026-05-23

### 추가

- `bluetape4k-core` now publishes `io.bluetape4k.support.truncateUtf8(maxBytes)`,
  a UTF-8 byte-boundary-safe string truncation helper used to unblock downstream
  `bluetape4k-leader` migration work ([#607](https://github.com/bluetape4k/bluetape4k-projects/issues/607)).

### 버그 수정

- Apache Fory was kept on the 0.17.0-compatible `buildThreadSafeForyPool(int)`
  API so Fory-backed serializers and Redisson codecs do not hit the removed
  legacy pool-builder signature at runtime ([#608](https://github.com/bluetape4k/bluetape4k-projects/issues/608)).

## [1.9.0] — 2026-05-22

### 추가

- Added a reusable `EtcdServer` Testcontainers launcher and coverage for etcd
  readiness behavior ([#596](https://github.com/bluetape4k/bluetape4k-projects/issues/596)).
- Added the near-cache backend capability matrix and strengthened near-cache
  conformance tests across cache backends
  ([#493](https://github.com/bluetape4k/bluetape4k-projects/issues/493)).

### 호환성 변경

- Removed deprecated OpenTelemetry aliases `SpanBuilder.useSuspendSpan`, `spanExportOf`, and
  `batchSpanProcess`; use `useSpanSuspending`, `spanExporterOf`, and `batchSpanProcessorOf`
  instead ([#474](https://github.com/bluetape4k/bluetape4k-projects/issues/474)).
- Removed the deprecated Kafka/Kafka4 JDK-backed codecs (`JdkKafkaCodec`, `LZ4JdkKafkaCodec`, `SnappyJdkKafkaCodec`, `ZstdJdkKafkaCodec`) and the corresponding `KafkaCodecs.*Jdk` registry entries. Use the Fory or Kryo codec variants instead ([#474](https://github.com/bluetape4k/bluetape4k-projects/issues/474)).
- Removed the deprecated Kafka/Kafka4 Spring send aliases (`sendAndAwait`, `awaitSend`, `awaitSendDefault`, `sendSuspending`) and metrics aliases (`getMetricValue`). Use `suspendSend`, `suspendSendDefault`, and `getMetricValueOrNull` instead ([#474](https://github.com/bluetape4k/bluetape4k-projects/issues/474)).
- Removed deprecated cache, Redis, and Resilience4j aliases (`AsyncCache.getSuspending`,
  `LettuceSuspendNearCache.clearFrontCache`, Redis `DEFAULT_DELIMETER`, Redisson
  `DEFAULT_DELIMETER`, `RedisFuture.suspendAwait`, `RedisFuture.coAwait`, and
  `SuspendDecorators.decoreate`). Use the canonical replacements documented in
  each module instead ([#474](https://github.com/bluetape4k/bluetape4k-projects/issues/474)).

### 버그 수정

- Stabilized Nightly slices for IO HTTP, Elasticsearch-backed search messaging,
  and Memgraph-backed graph tests by tightening shared external test service
  setup ([#595](https://github.com/bluetape4k/bluetape4k-projects/issues/595)).
- Fory-backed Kafka and Kafka4 codecs now carry `@BluetapeDelicateApi` and
  explicit trust-boundary documentation so callers are warned about the default
  Fory deserialization risk for shared or external topics ([#580](https://github.com/bluetape4k/bluetape4k-projects/issues/580)).

### 추가

- `bluetape4k-assertions` module was added as the project-local assertion library foundation ([#326](https://github.com/bluetape4k/bluetape4k-projects/pull/326)).
- Collection assertion helper `shouldNotContainAny` was added ([#342](https://github.com/bluetape4k/bluetape4k-projects/pull/342)).
- Case-insensitive string assertions `assertEqualsIgnoringCase` and `assertNotEqualsIgnoringCase` were added ([#343](https://github.com/bluetape4k/bluetape4k-projects/pull/343)).
- `bluetape4k-bom` module README files were added in English and Korean ([#346](https://github.com/bluetape4k/bluetape4k-projects/pull/346)).
- `infra/` deprecated API inventory and follow-up cleanup PR split were documented ([#349](https://github.com/bluetape4k/bluetape4k-projects/pull/349), [#110](https://github.com/bluetape4k/bluetape4k-projects/issues/110)).
- Spring `AnnotatedElementUtils` / `AnnotationUtils` Kotlin reified helper APIs were added ([#365](https://github.com/bluetape4k/bluetape4k-projects/pull/365)).
- Unsigned range assertion coverage and helpers were added to the assertion DSL ([#360](https://github.com/bluetape4k/bluetape4k-projects/pull/360)).
- `bluetape4k-idgenerators` examples were added for Ktor and Spring Boot 4, with dedicated REST endpoints and tests ([#421](https://github.com/bluetape4k/bluetape4k-projects/pull/421), [#422](https://github.com/bluetape4k/bluetape4k-projects/pull/422)).
- Governance and agent guidance docs were expanded for lessons capture, Kover coverage policy, dependency governance, and GNO knowledge retrieval ([#370](https://github.com/bluetape4k/bluetape4k-projects/pull/370), [#373](https://github.com/bluetape4k/bluetape4k-projects/pull/373), [#377](https://github.com/bluetape4k/bluetape4k-projects/pull/377), [#398](https://github.com/bluetape4k/bluetape4k-projects/pull/398)).
- `bluetape4k-bucket4j` `RateLimitDiagnostics`, `RateLimitRejectionReason`, and rejected-result `retryAfter` were added to make retry and rejection reporting independent from Bucket4j probe types ([#434](https://github.com/bluetape4k/bluetape4k-projects/issues/434)).

### 변경

- Cache modules were reorganized under `cache/` while preserving existing Gradle project names, Maven artifact IDs, and Kotlin packages; users do not need to change `io.bluetape4k.cache.*` imports for the folder move ([#350](https://github.com/bluetape4k/bluetape4k-projects/pull/350), [#354](https://github.com/bluetape4k/bluetape4k-projects/issues/354)).
- Spring Boot 4 became the standard Spring Boot line, with migration follow-up fixes and versionless `spring-boot/*` modules ([#348](https://github.com/bluetape4k/bluetape4k-projects/pull/348), [#351](https://github.com/bluetape4k/bluetape4k-projects/pull/351)).
- Gradle catalog의 Spring Boot/Spring Cloud BOM alias를 `spring.boot.dependencies`와 `spring.cloud.dependencies`로 단일화했습니다.
- Nightly and Examples workflows were split and tuned for tiered Testcontainers, Docker shard timeouts, Memgraph images, Kover report behavior, Spring Boot 4-only checks, and graphdb retry policy ([#355](https://github.com/bluetape4k/bluetape4k-projects/pull/355), [#356](https://github.com/bluetape4k/bluetape4k-projects/pull/356), [#357](https://github.com/bluetape4k/bluetape4k-projects/pull/357), [#358](https://github.com/bluetape4k/bluetape4k-projects/pull/358), [#363](https://github.com/bluetape4k/bluetape4k-projects/pull/363), [#366](https://github.com/bluetape4k/bluetape4k-projects/pull/366), [#367](https://github.com/bluetape4k/bluetape4k-projects/pull/367), [#413](https://github.com/bluetape4k/bluetape4k-projects/pull/413), [#414](https://github.com/bluetape4k/bluetape4k-projects/pull/414), [#423](https://github.com/bluetape4k/bluetape4k-projects/pull/423), [#424](https://github.com/bluetape4k/bluetape4k-projects/pull/424)).
- Test code migrated from bluetape4k-assertions to `bluetape4k-assertions`, including `assertFailsWith<T>` / `assertNotFailsWith<T>` migration paths ([#328](https://github.com/bluetape4k/bluetape4k-projects/pull/328), [#330](https://github.com/bluetape4k/bluetape4k-projects/pull/330), [#345](https://github.com/bluetape4k/bluetape4k-projects/pull/345)).
- CI now uses paths-filter so only affected module test jobs run where possible ([#344](https://github.com/bluetape4k/bluetape4k-projects/pull/344)).
- Exposed ORM modules were extracted to the standalone `bluetape4k-exposed` repository ([#334](https://github.com/bluetape4k/bluetape4k-projects/pull/334)).
- AWS, images, texts, leader, and JaVers split cleanup continued by removing moved directories and updating follow-up docs ([#319](https://github.com/bluetape4k/bluetape4k-projects/pull/319), [#320](https://github.com/bluetape4k/bluetape4k-projects/pull/320), [#321](https://github.com/bluetape4k/bluetape4k-projects/pull/321), [#336](https://github.com/bluetape4k/bluetape4k-projects/pull/336), [#338](https://github.com/bluetape4k/bluetape4k-projects/pull/338)).
- Codex/agent guidance now points at Codex resources ([#347](https://github.com/bluetape4k/bluetape4k-projects/pull/347)).
- Dependabot assignment and dependency compatibility guard policies were adjusted, including Redis client major-version guards and compatibility-line dependency restoration ([#379](https://github.com/bluetape4k/bluetape4k-projects/pull/379), [#395](https://github.com/bluetape4k/bluetape4k-projects/pull/395), [#399](https://github.com/bluetape4k/bluetape4k-projects/pull/399), [#411](https://github.com/bluetape4k/bluetape4k-projects/pull/411), [#412](https://github.com/bluetape4k/bluetape4k-projects/pull/412)).
- Dependency baselines were refreshed across build plugins, GitHub Actions, Spring, Pulsar, Hibernate, GeoTools, Protobuf, OpenTelemetry instrumentation, and other library groups ([#378](https://github.com/bluetape4k/bluetape4k-projects/pull/378), [#382](https://github.com/bluetape4k/bluetape4k-projects/pull/382), [#383](https://github.com/bluetape4k/bluetape4k-projects/pull/383), [#384](https://github.com/bluetape4k/bluetape4k-projects/pull/384), [#386](https://github.com/bluetape4k/bluetape4k-projects/pull/386), [#387](https://github.com/bluetape4k/bluetape4k-projects/pull/387), [#388](https://github.com/bluetape4k/bluetape4k-projects/pull/388), [#389](https://github.com/bluetape4k/bluetape4k-projects/pull/389), [#392](https://github.com/bluetape4k/bluetape4k-projects/pull/392), [#393](https://github.com/bluetape4k/bluetape4k-projects/pull/393), [#394](https://github.com/bluetape4k/bluetape4k-projects/pull/394), [#397](https://github.com/bluetape4k/bluetape4k-projects/pull/397), [#401](https://github.com/bluetape4k/bluetape4k-projects/pull/401), [#402](https://github.com/bluetape4k/bluetape4k-projects/pull/402), [#403](https://github.com/bluetape4k/bluetape4k-projects/pull/403), [#404](https://github.com/bluetape4k/bluetape4k-projects/pull/404), [#405](https://github.com/bluetape4k/bluetape4k-projects/pull/405), [#407](https://github.com/bluetape4k/bluetape4k-projects/pull/407), [#408](https://github.com/bluetape4k/bluetape4k-projects/pull/408), [#409](https://github.com/bluetape4k/bluetape4k-projects/pull/409)).
- WIP and README image documentation were refreshed after the idgenerator example lane completed ([#417](https://github.com/bluetape4k/bluetape4k-projects/pull/417), [#425](https://github.com/bluetape4k/bluetape4k-projects/pull/425), [#429](https://github.com/bluetape4k/bluetape4k-projects/pull/429)).
- `bluetape4k-bucket4j` now validates prefixed bucket keys at 512 bytes, documents provider lifecycle/expiration ownership, supports distributed coroutine operation timeouts while retaining the Java one-argument constructor overload, and preserves identified-bandwidth configuration replacement behavior ([#434](https://github.com/bluetape4k/bluetape4k-projects/issues/434)).

### 호환성 변경

- `RateLimitResult(consumedTokens, availableTokens)` was removed. Use `RateLimitResult.consumed(...)` or `RateLimitResult.rejected(...)` and read the new `diagnostics` / `retryAfter` fields for retry guidance ([#434](https://github.com/bluetape4k/bluetape4k-projects/issues/434)).
- `RateLimitResult` primary constructor, `copy(...)`, and `componentN()` shape changed because `diagnostics` was added. Recompile Kotlin callers and update Java callers that construct or destructure the value type directly ([#434](https://github.com/bluetape4k/bluetape4k-projects/issues/434)).
- `AbstractCompressor.compress()` and `AbstractCompressor.decompress()` now propagate compression/decompression failures instead of returning `emptyByteArray` for failed non-empty input ([#317](https://github.com/bluetape4k/bluetape4k-projects/pull/317), [#325](https://github.com/bluetape4k/bluetape4k-projects/issues/325)).

#### Migration

| Previous expectation | Replacement |
| --- | --- |
| `RateLimitResult(consumedTokens, availableTokens)` | `RateLimitResult.consumed(consumedTokens, availableTokens)` or `RateLimitResult.rejected(availableTokens)` |
| Inspect Bucket4j probe types for retry delay | Use `RateLimitResult.retryAfter` or `result.diagnostics.nanosToWaitForRefill` |
| Distributed suspend calls can wait indefinitely on the async store | Use `DistributedSuspendRateLimiter(provider, defaultTimeout = ...)` or `consume(key, tokens, timeout)` |
| Failed `compress()` returns `emptyByteArray` | Use `compressOrNull()` when failures should return `null`, or catch the propagated exception from `compress()`. |
| Failed `decompress()` returns `emptyByteArray` | Use `decompressOrNull()` when corrupt input should return `null`, or catch the propagated exception from `decompress()`. |
| Corrupt compressed data is ignored | Use `decompressOrNull()` for nullable recovery, or catch the propagated exception from `decompress()`. |

### 버그 수정

- `AbstractCompressor.compress/decompress` no longer swallows exceptions; this behavior change is documented as a breaking change in this release ([#317](https://github.com/bluetape4k/bluetape4k-projects/pull/317)).
- `runSuspendIO` timeout was increased and `BluetapeHttpServer` eager initialization was fixed ([#337](https://github.com/bluetape4k/bluetape4k-projects/pull/337)).
- Kafka Wave 1-3 security, cancellation, DLT, and metrics follow-ups were applied ([#309](https://github.com/bluetape4k/bluetape4k-projects/pull/309), [#310](https://github.com/bluetape4k/bluetape4k-projects/pull/310), [#314](https://github.com/bluetape4k/bluetape4k-projects/pull/314)).
- Code scanning findings for workflow permissions, archive extraction, and secure cookie handling were addressed across multiple follow-up PRs ([#311](https://github.com/bluetape4k/bluetape4k-projects/pull/311), [#312](https://github.com/bluetape4k/bluetape4k-projects/pull/312), [#313](https://github.com/bluetape4k/bluetape4k-projects/pull/313), [#286](https://github.com/bluetape4k/bluetape4k-projects/pull/286), [#287](https://github.com/bluetape4k/bluetape4k-projects/pull/287), [#288](https://github.com/bluetape4k/bluetape4k-projects/pull/288)).
- Core bounded collections, string collection assertions, coroutines/IO helpers, assertions/JUnit boundaries, Lettuce/Redisson/Kafka/Kafka4 async contracts, Okio suspended sources, and Tink keyset rotation received regression hardening and documentation updates ([#352](https://github.com/bluetape4k/bluetape4k-projects/pull/352), [#368](https://github.com/bluetape4k/bluetape4k-projects/pull/368), [#369](https://github.com/bluetape4k/bluetape4k-projects/pull/369), [#371](https://github.com/bluetape4k/bluetape4k-projects/pull/371), [#372](https://github.com/bluetape4k/bluetape4k-projects/pull/372), [#374](https://github.com/bluetape4k/bluetape4k-projects/pull/374), [#375](https://github.com/bluetape4k/bluetape4k-projects/pull/375), [#376](https://github.com/bluetape4k/bluetape4k-projects/pull/376), [#380](https://github.com/bluetape4k/bluetape4k-projects/pull/380), [#381](https://github.com/bluetape4k/bluetape4k-projects/pull/381)).
- JUnit 5 runtime helpers were kept consumable for downstream test modules ([#361](https://github.com/bluetape4k/bluetape4k-projects/pull/361)).
- Daily regression fixes restored Spring Boot, nightly, and compatibility behavior after the Boot 4 and workflow migration waves ([#353](https://github.com/bluetape4k/bluetape4k-projects/pull/353), [#359](https://github.com/bluetape4k/bluetape4k-projects/pull/359), [#362](https://github.com/bluetape4k/bluetape4k-projects/pull/362)).
- Jackson 2/3 streaming EOF contracts were hardened ([#390](https://github.com/bluetape4k/bluetape4k-projects/pull/390), [#396](https://github.com/bluetape4k/bluetape4k-projects/pull/396)).
- Cache core, cache-lettuce, and cache-redisson suspend lifecycle and recovery contracts were hardened ([#400](https://github.com/bluetape4k/bluetape4k-projects/pull/400), [#406](https://github.com/bluetape4k/bluetape4k-projects/pull/406), [#410](https://github.com/bluetape4k/bluetape4k-projects/pull/410)).
- Redisson `RFuture` coroutine adapter dispatcher lookup was restored ([#415](https://github.com/bluetape4k/bluetape4k-projects/pull/415)).
- DAEAD chunk framing was hardened with authenticated v2 frames, and virtual-thread coverage/lifecycle tests were stabilized ([#427](https://github.com/bluetape4k/bluetape4k-projects/pull/427), [#428](https://github.com/bluetape4k/bluetape4k-projects/pull/428)).

---

## [1.8.0] — 2026-05-17

### 추가

#### images/** — libvips 고성능 이미지 처리 신규 모듈 그룹 ([#236](https://github.com/bluetape4k/bluetape4k-projects/pull/236), [#136](https://github.com/bluetape4k/bluetape4k-projects/issues/136))

scrimage(Java2D) 기반 `bluetape4k-images` 대비 메모리 1/10, 처리 속도 4~10× 향상. libvips demand-driven pipeline 기반.

**신규 모듈 3종**

- `bluetape4k-images-vips-api` — 바인딩 중립 인터페이스: `VipsImage`, `VipsRuntime`, `VipsEncodeOptions`, 예외 계층 (`VipsDecodeException`/`VipsOperationException`/`VipsEncodeException`)
- `bluetape4k-images-vips-java21` — JVips/JNI 바인딩 구현체 (Java 21+): `JVipsRuntime`, `JVipsImage`, `NativeHandle` Cleaner leak guard
- `bluetape4k-images-vips-java25` — vips-ffm/FFM API 바인딩 구현체 (Java 25+): `FfmVipsRuntime`, `FfmVipsImage`, `Arena.ofShared()` lifecycle

**주요 기능**

- `vipsImageOf(File|Path|ByteArray|InputStream)` / `suspendVipsImageOf(...)` 팩토리 함수
- `resize()` / `thumbnail()` / `crop()` / `toBytes()` / `writeTo()` 완전 구현
- JPEG/PNG/WebP 인코딩 (quality/lossless/effort 옵션)
- 보안: 포맷 허용 목록(JPEG/PNG/WebP magic byte), 50MB 입력 상한, `maxPixels` 픽셀 수 제한
- `VipsRuntime` 4-상태 CAS (`UNINITIALIZED→INITIALIZING→INITIALIZED→SHUTDOWN`), spin-wait 동시성 안전

**의존성**

- `com.criteo:jvips:8.12.2-69bf715` (java21 모듈)
- `app.photofox.vips-ffm:vips-ffm-core:1.9.6` (java25 모듈)

---

#### utils/images — 이미지 배치 플로우 처리 경로 추가 ([#234](https://github.com/bluetape4k/bluetape4k-projects/pull/234))

`bluetape4k-images` 모듈에 Flow 기반 배치 이미지 처리 파이프라인을 추가했습니다.

- `ImageBatchProcessor` — `Flow<ByteArray>` 기반 병렬 이미지 처리 파이프라인
- `ImageProcessingResult` — sealed (`Success`/`Failure`) 처리 결과 타입

---

#### infra/opentelemetry — Coroutines/Flow/WebFlux 트레이싱 API 추가 ([#214](https://github.com/bluetape4k/bluetape4k-projects/pull/214), [#150](https://github.com/bluetape4k/bluetape4k-projects/issues/150))

OpenTelemetry Java SDK를 Kotlin Coroutines / Flow / Spring WebFlux에서 사용하기 위한 래퍼를 추가했습니다.

- `withSpan {}` / `withSpanSuspend {}` — 코루틴 기반 span 생성 DSL
- `Flow<T>.traced()` — Flow 각 요소에 자동 span 부착 확장 함수
- WebFlux 요청 트레이싱 필터 및 Reactor Context 연동

---

#### testing/testcontainers — MiniStack AWS 에뮬레이터 서버 신규 ([#209](https://github.com/bluetape4k/bluetape4k-projects/pull/209))

경량 AWS 에뮬레이터 `ministackorg/ministack:1.3.14` 기반 `MiniStackServer`를 추가했습니다.

- `MiniStackServer` — S3/SQS/SNS/DynamoDB/Lambda 에뮬레이터 (단일 컨테이너)
- `AbstractMiniStackServiceTest` — 공통 테스트 기반 클래스

---

#### testing/testcontainers — FlociServer 기반 AWS 서비스 통합 테스트 추가 ([#207](https://github.com/bluetape4k/bluetape4k-projects/pull/207), [#202](https://github.com/bluetape4k/bluetape4k-projects/issues/202))

`FlociServer`를 활용한 S3/SQS/SNS/DynamoDB AWS 서비스 통합 테스트를 추가했습니다.

---

#### texts/** — 신규 모듈 그룹 (tokenizer/lingua/text-search 승격) ([#170](https://github.com/bluetape4k/bluetape4k-projects/issues/170))

`x-obsoleted/tokenizer` 및 `utils/` 하위 텍스트 처리 모듈을 `texts/**` 그룹으로 승격하였습니다.

**신규 모듈 그룹**

- `bluetape4k-tokenizer-core` — 토크나이저 공통 인터페이스 (`TokenizeRequest/Response`, `BlockwordRequest/Response`, `DictionaryProvider`)
- `bluetape4k-tokenizer-korean` — 한국어 형태소 분석기 (Open Korean Text 기반). **twitter-text 의존성 제거** — `TwitterCompatPatterns.kt` 인라인 정규식으로 대체
- `bluetape4k-tokenizer-japanese` — 일본어 형태소 분석기 (Kuromoji IPAdic 0.9.0)
- `bluetape4k-lingua` — 75+ 언어 감지 (Lingua 라이브러리 래퍼)
- `bluetape4k-text-search` — Aho-Corasick 다중 키워드 검색 (금칙어 필터/하이라이팅/Flow API)

**의존성 변경**

- `bluetape4k-tokenizer-korean`: `com.twitter.twittertext:twitter-text:3.1.0` 제거
- `TwitterCompatPatterns` 내부 구현: `VALID_URL` / `VALID_HASHTAG` / `VALID_MENTION_OR_LIST` / `VALID_CASHTAG` 4개 패턴

---

#### utils/science — NetCDF 지원 완성 (UCAR netCDF-Java 5.9.1) ([#127](https://github.com/bluetape4k/bluetape4k-projects/pull/127), [#107](https://github.com/bluetape4k/bluetape4k-projects/issues/107))

`bluetape4k-science` 모듈에 NetCDF 파일 임포트 파이프라인이 완성되었습니다.

**신규 클래스**

- `NetCdfException` — sealed 7종: `FileOpen` / `FileRecordNotFound` / `VariableNotFound` / `UnsupportedVariable` / `MissingCoordinate` / `UnsupportedProjection` / `ImportAlreadyRunning`
- `NetCdfCatalogService.registerFile()` / `importGridValues()` — UCAR cdm-core 5.9.1 기반 완전 구현
- `NetCdfImportProgressRepository` — heartbeat lease (`INSERT ON CONFLICT DO UPDATE WHERE RETURNING`)
- `service/internal/CoordinateReprojector` — sealed: Geographic 1D / Projected 2D pair
- `service/internal/VariableAxisMap` — AxisType + 이름 fallback 매핑

**스키마 변경**

- `NetCdfGridValueTable.location` → nullable (1D 시계열용)
- `NetCdfGridValueIndexes` — partial expression unique index 2종 (`MD5(ST_AsBinary(location))`)
- `NetCdfImportProgressTable` — `lastSliceIdx` 선형 커서 + `leaseExpiresAt` heartbeat

**CRS 재투영 (proj4j)**

- Geographic 1D: EPSG:4326 / EPSG:4269
- Projected 2D: EPSG:3857, UTM 32601~32760 (북) / 32701~32760 (남), EPSG:3413 / 3031 (Polar)

**Micrometer 5지표**

- `netcdf.register.duration` (Timer, status=success|failure)
- `netcdf.import.variable.records` (Counter, variable=)
- `netcdf.import.slice.duration` (Timer)
- `netcdf.import.nan.skipped` (Counter)
- `netcdf.import.status` (Counter, status=success|failure|resumed)

**의존성 변경**

- 제거: `edu.ucar:netcdfAll:5.6.0` (유령 아티팩트)
- 추가: `edu.ucar:cdm-core:5.9.1` + `edu.ucar:netcdf4:5.9.1` (compileOnly)
- 추가: `micrometer-core` + `guava` (compileOnly)

**CI**

- `ci.yml` `test-utils`에 `:bluetape4k-science:test -PexcludeTags=slow-netcdf` 추가
- `nightly-tests.yml` `test-utils`에 `:bluetape4k-science:test -PincludeTags=slow-netcdf` 추가

---

#### io/io + infra/redisson + infra/lettuce — FastFory Codec 추가 ([#122](https://github.com/bluetape4k/bluetape4k-projects/pull/122), [#113](https://github.com/bluetape4k/bluetape4k-projects/issues/113))

Fury `SCHEMA_CONSISTENT` + `refTracking=false` 모드 기반 고처리량 직렬화 Codec을 추가했습니다.

**io/io (BinarySerializers)**

- `FastFory` / `LZ4FastFory` / `ZstdFory` / `SnappyFory` / `GZipFory` lazy val 5종 추가
- `ForyBinarySerializer.fast()` — SCHEMA_CONSISTENT 모드 (~+70% throughput vs COMPATIBLE)
- `BinarySerializerBenchmark` FastFory 5종 `@Benchmark` 추가

**infra/redisson**

- `FastForyCodec` — Fory COMPATIBLE 바이트 fallback 읽기 지원
- `RedissonCodecs` FastFory 관련 10종 추가 (FastFory/LZ4/Zstd/Snappy/Gzip + Composite 5종)
- `RedissonCodecBenchmark` FastFory 4종 추가: FastFory +26% vs Fory (Apple M4 Pro 기준)

**infra/lettuce**

- `LettuceBinaryCodecs` FastFory 5종 팩토리 추가
- `LettuceCodecBenchmark` FastFory 4종 추가

> **와이어 포맷 경고**: FastFory(SCHEMA_CONSISTENT) ↔ Fory(COMPATIBLE) 비대칭.
> FastForyCodec → 구 Fory 바이트 fallback 읽기 가능, ForyCodec → FastFory 바이트 읽기 불가.
> **휘발성 캐시(TTL 있는 Redis)에서만 사용 권장.**

---

#### io/images — TIFF/SVG/AVIF·HEIC 포맷 확장 ([#199](https://github.com/bluetape4k/bluetape4k-projects/pull/199), [#134](https://github.com/bluetape4k/bluetape4k-projects/issues/134))

`bluetape4k-images` 모듈에 TIFF 다중 페이지, SVG 래스터화, AVIF/HEIC incubating 인터페이스를 추가했습니다.

**TIFF 지원 (TwelveMonkeys ImageIO)**

- `SuspendTiffWriter` — 단일 페이지 TIFF 비동기 저장 (`runInterruptible(Dispatchers.IO)` 적용, 취소 신호 정상 전파)
- `SuspendTiffMultiPageWriter` — 다중 페이지 TIFF 저장 (실패 시 부분 오염 방지: 내부 버퍼에 완성 후 복사)

**SVG 래스터화 (Apache Batik)**

- `BatikSvgRasterizer` / `SuspendSvgRasterizer` — SVG → PNG/JPEG 래스터화
- 보안: `KEY_EXECUTE_ONLOAD=false`, `KEY_ALLOWED_SCRIPT_TYPES=''`, `KEY_CONSTRAIN_SCRIPT_ORIGIN=true` (스크립트 실행 비활성화)
- `withTimeout(options.timeoutMillis)` 적용 (기본 10초), `KEY_MAX_WIDTH/HEIGHT` 항상 적용

**AVIF/HEIC Incubating 인터페이스**

- `AvifWriter` / `HeicReader` — `@IncubatingImageApi` (`@RequiresOptIn`) 어노테이션으로 안정성 경고 부착
- `AvifEncodeOptions.quality` 범위 검증 (`0.0f..1.0f`), `HeicReadOptions.pageIndex ≥ 0` 검증

**ImageFormat enum 확장**

- `TIFF`, `SVG`, `AVIF`, `HEIC` 항목 추가 (테스트 337 passing)

---

#### utils/images — 이미지 분석 기능 (DominantColor/BlurDetector/ExifData) ([#193](https://github.com/bluetape4k/bluetape4k-projects/pull/193), [#133](https://github.com/bluetape4k/bluetape4k-projects/issues/133))

`bluetape4k-images` 모듈에 이미지 분석 기능 3종을 추가했습니다.

- `DominantColor` — k-means 클러스터링 기반 지배 색상 추출 (Top-N 색상 + 비율 반환)
- `BlurDetector` — 라플라시안 분산 알고리즘 기반 흐림 감지 (임계값 조정 가능)
- `ExifData` — Apache Commons Imaging 기반 EXIF 메타데이터 추출 (GPS, Camera, Image 정보)

---

#### utils/images — 이미지 유사도 확장 ([#163](https://github.com/bluetape4k/bluetape4k-projects/pull/163), [#130](https://github.com/bluetape4k/bluetape4k-projects/issues/130))

`bluetape4k-images` 모듈에 4가지 유사도 알고리즘을 추가했습니다.

- `MssimSimilarity` — SSIM/MS-SSIM 구조적 유사도 (휘도·대비·구조 3요소 결합)
- `HashSimilarity` — 퍼셉추얼 해시 (aHash/dHash/pHash/wHash, 64~1024비트 정밀도 조정)
- `HistogramSimilarity` — 히스토그램 비교 (Bhattacharyya/Chi-Square/Correlation/Intersection 4가지 메트릭)
- `KeypointSimilarity` — ORB 특징점 매칭 기반 변환 불변 유사도 (FLANN/BF 매처)

---

#### utils/images — 필터·색보정 DSL ([#166](https://github.com/bluetape4k/bluetape4k-projects/pull/166), [#131](https://github.com/bluetape4k/bluetape4k-projects/issues/131))

`bluetape4k-images` 모듈에 필터·색보정 DSL과 신규 필터 5종을 추가했습니다.

**신규 필터**

- `MedianBlurFilter` — 중앙값 블러 (노이즈 제거)
- `RoundedCornerFilter` — 둥근 모서리 마스킹
- `ColorTemperatureFilter` — 색온도 조정 (웜/쿨 톤)
- `HueAdjustFilter` — 색상(Hue) 회전
- `SaturationAdjustFilter` — 채도 조정

**DSL 체이닝 (`imageFilter {}` 블록)**

- `ImageFilterChain` — 필터 파이프라인 빌더 (`blur {}`, `color {}`, `effect {}`, `style {}`, `transform {}` 섹션)
- `ColorSpaceConverter` — HSV/LAB/YCbCr 색공간 변환 유틸리티

---

#### utils/images — 변환 API ([#172](https://github.com/bluetape4k/bluetape4k-projects/pull/172), [#132](https://github.com/bluetape4k/bluetape4k-projects/issues/132))

`bluetape4k-images` 모듈에 이미지 변환 API 5종을 추가했습니다.

- `AutoCrop` — 여백 자동 감지·제거 (임계값 + 패딩 옵션)
- `SmartCrop` — 관심 영역 기반 지능형 크롭 (엔트로피/에지/안면 가중치)
- `Rotation` — 임의 각도 회전 + 자동 캔버스 확장 옵션
- `PerspectiveTransform` — 4점 호모그래피 기반 원근 보정
- `HistogramEqualization` (CLAHE) — 제한 대비 적응형 히스토그램 평활화
- `ImageFilterChainTransformOps` — 위 변환을 `imageFilter {}` DSL에 `transform {}` 블록으로 통합

---

#### infra/elasticsearch — Kotlin Coroutines 모듈 신규 구현 ([#167](https://github.com/bluetape4k/bluetape4k-projects/pull/167), [#146](https://github.com/bluetape4k/bluetape4k-projects/issues/146))

`bluetape4k-elasticsearch` 신규 모듈로 Elasticsearch Java Client 8.x를 Kotlin Coroutines로 래핑했습니다.

- `ElasticsearchClients` — `elasticsearchClientOf()` / `asyncElasticsearchClientOf()` 팩토리 (TLS/HTTPS/Basic Auth 지원)
- `ElasticsearchClientDsl` — `withElasticsearchClient {}` / `withAsyncElasticsearchClient {}` 스코프 함수
- `ElasticsearchCoroutines` — `indexAsync()` / `searchAsync()` / `deleteAsync()` 등 suspend 확장 함수
- `BulkApiCoroutines` — `bulkAsync()` / `bulkIndexAsync()` bulk 작업 suspend 래퍼
- `BulkIngesterCoroutines` — `BulkIngester` 기반 자동 플러시 bulk 인제스터 (suspend)

---

#### infra/pulsar — bluetape4k-pulsar 신규 모듈 ([#168](https://github.com/bluetape4k/bluetape4k-projects/pull/168), [#147](https://github.com/bluetape4k/bluetape4k-projects/issues/147))

Apache Pulsar 클라이언트를 Kotlin 관용구로 래핑한 `bluetape4k-pulsar` 신규 모듈을 추가했습니다.

- `PulsarClientSupport` — `pulsarClientOf()` / `withPulsarClient {}` 팩토리 + 스코프 함수
- `ProducerSupport` / `ProducerExtensions` — `producerOf()`, `withProducer {}`, `sendSuspend()`, `sendAsyncSuspend()`
- `ConsumerSupport` / `ConsumerExtensions` — `consumerOf()`, `withConsumer {}`, `receiveSuspend()`, `acknowledgeSuspend()`
- `ReaderSupport` / `ReaderExtensions` — `readerOf()`, `withReader {}`, `readNextSuspend()`
- `JacksonSchema` / `Jackson3Schema` — Jackson 기반 Pulsar 스키마 (ObjectMapper 주입)

---

#### testing/testcontainers — FalkorDB 컨테이너 추가 ([#161](https://github.com/bluetape4k/bluetape4k-projects/pull/161), [#160](https://github.com/bluetape4k/bluetape4k-projects/issues/160))

Redis 호환 그래프 데이터베이스 FalkorDB용 Testcontainers 래퍼를 추가했습니다.

- `FalkorDBServer` — `GenericContainer` 기반, `falkordb/falkordb:latest` 이미지, 포트 6379/3000
- `FalkorDBServerExtensions.kt` — `falkorDbClientOf()` / `falkorDbGraphClientOf()` 팩토리 확장 함수
- `FalkorDBServerTest` — 컨테이너 기동·그래프 CRUD 통합 테스트

---

#### testing/testcontainers — AwsEmulatorServer 공통 인터페이스 + FlociServer/ElasticMqServer/MailpitServer 추가 ([#164](https://github.com/bluetape4k/bluetape4k-projects/pull/164), [#155](https://github.com/bluetape4k/bluetape4k-projects/issues/155))

AWS 에뮬레이터 컨테이너를 위한 공통 인터페이스와 신규 서버 3종을 추가했습니다.

**공통 인터페이스**

- `AwsEmulatorServer` — `awsEndpoint`, `awsAccessKey`, `awsSecretKey` 프로퍼티 + `getCredentialProvider()` 확장 함수 계약 통일
- 런타임 에뮬레이터 전환: `-Dbluetape4k.aws.emulator=floci|localstack` JVM 속성

**신규 서버**

- `FlociServer` — AWS 에뮬레이터 (S3/DynamoDB/SQS/SNS/Lambda, 경량 Alpine 기반)
- `ElasticMqServer` — SQS/SNS 에뮬레이터 (elasticmq-native)
- `MailpitServer` — SES SMTP 에뮬레이터 (포트 1025/8025)

**기존 서버 마이그레이션**

- `LocalStackServer`, `MinIOServer` — `@Deprecated(WARNING)` 지정, FlociServer 마이그레이션 안내

---

#### data/hibernate — ORM 7.2.7.Final + Reactive 3.2.0.Final 업그레이드 ([#188](https://github.com/bluetape4k/bluetape4k-projects/pull/188), [#179](https://github.com/bluetape4k/bluetape4k-projects/issues/179))

Hibernate ORM 6.6.x → 7.2.7.Final, Hibernate Reactive 2.4.x → 3.2.0.Final로 업그레이드했습니다.

**핵심 API 변경**

- `SessionFactory.openStatelessSession()` → `SessionFactory.openSession()` (Reactive 3.x API)
- `Mutiny.SessionFactory` / `Stage.SessionFactory` suspend 래퍼 업데이트
- `persistence.xml` `hibernate.dialect` 명시 및 `hibernate.hbm2ddl.auto` 검증 강화

**호환성 처리**

- `@DisabledWithHibernate7AndSpringBoot3` 어노테이션 신설 — Spring Boot 3 + Hibernate 7 조합 미지원 테스트 조건부 비활성화
- `spring-boot3/hibernate-lettuce`: Hibernate 7 호환 `build.gradle.kts` 조정

**의존성 버전**

- `hibernate.version`: `6.6.44.Final` → `7.2.7.Final`
- `hibernate_reactive.version`: `2.4.11.Final` → `3.2.0.Final`

---

### 버그 수정

#### infra/kafka + infra/kafka4 — JacksonKafkaCodec class-reference 설정 시 allowedTypePackages 미적용 수정 ([#515](https://github.com/bluetape4k/bluetape4k-projects/pull/515))

1.8.0 보안 기능(`allowedTypePackages` 기본값 `emptySet()`)이 Kafka 속성에서 class-reference 방식으로 코덱을 지정할 때 적용되지 않던 문제를 수정했습니다.

- `CustomKafkaExamples` 테스트에서 `*_CLASS_CONFIG = JacksonKafkaCodec::class.java` → 인스턴스 기반 팩토리 설정(`ALLOW_ALL_TYPES_UNSAFE`)으로 교체
- Awaitility 대기 시간 기본 10초 → 30초로 연장 (CI 부하 여유분)
- `infra/kafka` / `infra/kafka4` 양쪽 동일 적용

---

#### bluetape4k/coroutines + bluetape4k/core + infra/lettuce + io/retrofit2 — 1.8.0 hard blocker batch ([#512](https://github.com/bluetape4k/bluetape4k-projects/pull/512))

- **Resumable stale waiter** ([#483](https://github.com/bluetape4k/bluetape4k-projects/issues/483)): `Resumable.await()`에 `invokeOnCancellation` 핸들러 추가 — 취소된 continuation이 슬롯에 잔류하는 문제 수정. `FutureToCompletableFutureWrapper.cancel()`이 하위 `Future`에 취소를 전파하도록 수정.
- **Lettuce write-behind drop** ([#476](https://github.com/bluetape4k/bluetape4k-projects/issues/476)): `LettuceSuspendedLoadedMap` write-behind 재시도 중 엔트리 유실 수정.
- **Retrofit HC5 cancel race** ([#484](https://github.com/bluetape4k/bluetape4k-projects/issues/484)): `Hc5CallFactory` cancel/enqueue race 수정, OkHttp request tag fallback 추가.
- **Retrofit Vert.x cancel+tag** ([#489](https://github.com/bluetape4k/bluetape4k-projects/issues/489)): pre-cancel 시 `promise.cancel(true)` 누락으로 30초 hang 발생하던 문제 수정. Vert.x call의 tag가 `okRequest.tag()`를 fallback으로 조회하도록 수정.

---

#### cache/cache-core — CacheCoroutineLocks per-key Mutex ref-counting 수정 ([#513](https://github.com/bluetape4k/bluetape4k-projects/pull/513), [#499](https://github.com/bluetape4k/bluetape4k-projects/issues/499))

`CacheCoroutineLocks.mutexFor()`와 `releaseMutex()`에 ref-counting을 추가하여 동시 호출 경쟁에서 Mutex 조기 제거로 인한 `NullPointerException` 수정.

---

#### cache/near-cache-core — suspend 이벤트 전파 누락 수정 ([#514](https://github.com/bluetape4k/bluetape4k-projects/pull/514), [#490](https://github.com/bluetape4k/bluetape4k-projects/issues/490))

`AbstractSuspendNearCache`의 `invalidate`/`invalidateAll`/`put` 이벤트가 suspend 경로에서 전파되지 않던 문제를 수정했습니다. Lettuce/Redisson 백엔드에 suspend 전파 계약 명시.

---

#### io/io — org.lz4 → at.yawk.lz4:1.11.0 CVE 보안 마이그레이션 ([#233](https://github.com/bluetape4k/bluetape4k-projects/pull/233), [#203](https://github.com/bluetape4k/bluetape4k-projects/issues/203))

- `org.lz4:lz4-java` → `at.yawk.lz4:lz4-java:1.11.0` 교체 — CVE-2025-12183 / CVE-2025-66566 취약점 수정
- `LZ4Factory` / `LZ4FastDecompressor` API 호환 — 소스 코드 변경 없음

---

#### bluetape4k/core — AssertSupport AssertionError 계약 복구 ([`c6d0ca1da`](https://github.com/bluetape4k/bluetape4k-projects/commit/c6d0ca1da))

- `assertXxx()` 함수가 `IllegalArgumentException` 대신 `AssertionError`를 던지도록 원복 (30+ 파일 테스트 계약 보호)
- 전체 프로덕션 코드의 `assertXxx()` → `requireXxx()` 마이그레이션 완료
- `AssertSupportTest` — 예외 타입 계약을 회귀 테스트로 고정

---

#### 전체 모듈 코드 리뷰 HIGH/CRITICAL 이슈 일괄 수정 (2026-04-28) ([#216](https://github.com/bluetape4k/bluetape4k-projects/pull/216)–[#232](https://github.com/bluetape4k/bluetape4k-projects/pull/232))

전체 모듈 코드 리뷰 결과 발견된 HIGH/CRITICAL 이슈를 모듈 그룹별로 수정했습니다.

| PR | 대상 모듈 | 주요 수정 내용 |
|----|-----------|---------------|
| [#216](https://github.com/bluetape4k/bluetape4k-projects/pull/216) | bluetape4k/core | `assertXxx` 예외 타입, `runCatching` 누수 패턴 |
| [#217](https://github.com/bluetape4k/bluetape4k-projects/pull/217) | infra/lettuce | NearCache 이중 해제, CancellationException 전파 |
| [#218](https://github.com/bluetape4k/bluetape4k-projects/pull/218) | infra/redisson, infra/micrometer | Dispatcher 누락, 타임아웃 처리 |
| [#219](https://github.com/bluetape4k/bluetape4k-projects/pull/219) | bluetape4k/coroutines | Subject CancellationException 전파 검증 |
| [#220](https://github.com/bluetape4k/bluetape4k-projects/pull/220) | data/hibernate, data/mongodb | Session 누수, 예외 래핑 |
| [#221](https://github.com/bluetape4k/bluetape4k-projects/pull/221) | data/r2dbc, data/exposed-postgresql | SQL identifier allowlist |
| [#222](https://github.com/bluetape4k/bluetape4k-projects/pull/222) | testing/junit5 | `@BeforeEach` suspend 패턴 |
| [#223](https://github.com/bluetape4k/bluetape4k-projects/pull/223) | io/vertx | 응답 누수 방지, shutdownNow fallback |
| [#224](https://github.com/bluetape4k/bluetape4k-projects/pull/224) | io/io, io/protobuf | `ObjectInputFilter` 보안 강화, 직렬화 거부 경로 |
| [#225](https://github.com/bluetape4k/bluetape4k-projects/pull/225) | io/feign | 재시도 로직, null 안전성 |
| [#226](https://github.com/bluetape4k/bluetape4k-projects/pull/226) | testing/mock-web-server, mock-webflux-server | `ApiErrorResponse.stackTraces` 제거 |
| [#227](https://github.com/bluetape4k/bluetape4k-projects/pull/227) | infra/kafka | 프로듀서/컨슈머 리소스 누수 |
| [#228](https://github.com/bluetape4k/bluetape4k-projects/pull/228) | spring-boot3/4 | 보안 헤더, 에러 응답 스택트레이스 노출 |
| [#229](https://github.com/bluetape4k/bluetape4k-projects/pull/229) | utils/idgenerators, jwt, geo, rule-engine | 입력 검증 강화 |
| [#230](https://github.com/bluetape4k/bluetape4k-projects/pull/230) | io/csv, texts/tokenizer-core | suspend 블로킹 I/O, InputStream 누수 |
| [#231](https://github.com/bluetape4k/bluetape4k-projects/pull/231) | io/http, io/grpc | 응답 누수 방지, gRPC shutdownNow fallback |
| [#232](https://github.com/bluetape4k/bluetape4k-projects/pull/232) | infra/elasticsearch, io/jackson, io/tink | PIT close 로그, Jackson silent 파싱 에러 |

---

#### CI — gitleaks 히스토리 스캔 false-positive 억제 ([#206](https://github.com/bluetape4k/bluetape4k-projects/pull/206), [#205](https://github.com/bluetape4k/bluetape4k-projects/issues/205))

- `.gitleaksignore` 설정으로 히스토리 내 테스트 픽스처 / 설정 파일 false-positive 5건 억제

---

#### infra/cache + CI — Caffeine `estimatedSize()` 간헐적 실패 및 워크플로우 개선 ([#123](https://github.com/bluetape4k/bluetape4k-projects/pull/123))

- `HazelcastLocalCache` / `LettuceCaffeineLocalCache` / `ResilientLocalJCache.estimatedSize()`: `cleanUp()` 후 호출로 CI 공유 2코어 환경 비동기 지연 문제 수정
- `HazelcastEntryEventListener` self-invalidation race condition 수정 — ADD 이벤트 무시, UPDATE/REMOVE 로컬 멤버 이벤트 무시
- `opentelemetry` 테스트 JVM에 `-Dreactor.netty.native=false` 추가 (io_uring 레이스 컨디션)
- `ci.yml` `paths-ignore` 추가 — `**.md`, `docs/**` 등 문서 변경 시 CI 빌드 스킵
- `security.yml` `gitleaks-action@v2` → CLI 직접 설치로 교체 (유료 라이선스 요구 문제 해결)

#### 코드 리뷰 HIGH 이슈 6건 수정 ([#201](https://github.com/bluetape4k/bluetape4k-projects/pull/201))

- `DisabledWithHibernate7AndSpringBoot3`: 무조건 비활성화 의미를 KDoc/TODO로 명시
- `ExifData.readExif`: `IOException` → warn, 파싱 예외 → debug로 로그 레벨 분리
- `ExifData.toExifData`: `runCatching.getOrNull()` → `runCatchingDebug()` 헬퍼 적용 (15개 필드)
- `DominantColor.dominantColors`: `extractor.extract()` 예외 처리 + `KLogging` 추가
- `MatrixSupport.toRealVector/toRealMatrix`: 최대 차원 상한 적용 (벡터 10M, 행렬 10K) + `StreamCorruptedException`/`EOFException` 컨텍스트 포함 래핑
- `SessionSupportStandaloneTest`: `executed.shouldNotBeNull()` → `executed.shouldBeTrue()`

#### utils/math — MatrixSupport 직렬화 버그 수정 ([#192](https://github.com/bluetape4k/bluetape4k-projects/pull/192), [#187](https://github.com/bluetape4k/bluetape4k-projects/issues/187))

- `MatrixSupport.toRealVector/toRealMatrix`: Java 직렬화 `defaultWriteObject()/defaultReadObject()` 호출 제거 — `Externalizable` 미구현 시 `StreamCorruptedException` 발생하던 버그 수정

#### CI — nightly-tests.yml: test-io-http job에 mock-web-server Docker 빌드 step 추가 ([#171](https://github.com/bluetape4k/bluetape4k-projects/pull/171))

- `nightly-tests.yml` `test-io-http` job에 `jibDockerBuild` 빌드 step 누락으로 발생하던 mock-web-server 컨테이너 기동 실패 수정

#### CI — nightly 테스트 타임아웃 완화 ([#174](https://github.com/bluetape4k/bluetape4k-projects/pull/174))

- `nightly-tests.yml` 일부 job의 `timeout-minutes` 상향 조정 — CI 환경 부하 시 간헐적 타임아웃 방지

---

### 변경

#### images/ 그룹 디렉토리 신설 — utils/images* 이동 ([#237](https://github.com/bluetape4k/bluetape4k-projects/pull/237))

`utils/images*` 4개 모듈을 `images/` 최상위 그룹으로 이동했습니다. 모듈 이름 불변(하위 호환성 유지).

---

#### io/vertx — Vert.x 4.5.26 → 5.0.11 업그레이드 ([#215](https://github.com/bluetape4k/bluetape4k-projects/pull/215), [#197](https://github.com/bluetape4k/bluetape4k-projects/issues/197))

- Vert.x 5.x API 마이그레이션 (`Vertx.factory` 제거, `VertxOptions` 변경 사항 반영)
- `bluetape4k-vertx`: Vert.x 5.0.11 기반 재빌드, 기존 코루틴 확장 함수 호환성 유지

---

#### data/hibernate — Hibernate 7 + Spring Boot 4 마이그레이션 ([#210](https://github.com/bluetape4k/bluetape4k-projects/pull/210))

Hibernate ORM 7.x + Spring Boot 4 조합 호환성 이슈를 수정했습니다.

- `data/hibernate` — `EntityManagerSupport`, JPA QueryDSL 6.x API 호환 수정
- `spring-boot4/jpa-querydsl-demo` — Spring Boot 4 BOM + Hibernate 7 통합 데모 빌드 정상화

---

#### data/exposed-** — Regex 인스턴스 companion object / top-level val 상수화 ([#213](https://github.com/bluetape4k/bluetape4k-projects/pull/213))

- 함수 로컬 `Regex(...)` 호출 → companion object/top-level `val` 상수로 이동 — 반복 컴파일 제거
- 적용 모듈: `exposed-core`, `exposed-dao`, `exposed-jdbc`, `exposed-r2dbc`

---

#### testing/testcontainers — Floci/MiniStack 테스트 기반 클래스 도입 ([#211](https://github.com/bluetape4k/bluetape4k-projects/pull/211))

- `AbstractFlociServiceTest` / `AbstractMiniStackServiceTest` — AWS 에뮬레이터 공통 초기화 추상화

---

#### chore — CodeRabbit 제거, OMC Code Review로 대체 ([`13e759d92`](https://github.com/bluetape4k/bluetape4k-projects/commit/13e759d92))

- `.coderabbit.yaml` 삭제
- PR 템플릿 및 CLAUDE.md 내 `/coderabbit:review` → `/oh-my-claudecode:code-reviewer` 변경

---

### Tests

#### data/exposed-jdbc + data/exposed-r2dbc — 테스트 커버리지 70%+ 달성 ([#124](https://github.com/bluetape4k/bluetape4k-projects/pull/124))

- `ReadableExtensionsTest` 등 누락 테스트 추가로 `exposed-jdbc` / `exposed-r2dbc` 라인 커버리지 70% 초과 달성

#### spring-boot3/hibernate-lettuce + spring-boot4/hibernate-lettuce — 테스트 커버리지 95.4% 달성 ([#125](https://github.com/bluetape4k/bluetape4k-projects/pull/125))

#### data/exposed-r2dbc — 테스트 커버리지 47.60% → 89.11% 달성 ([#180](https://github.com/bluetape4k/bluetape4k-projects/pull/180), [#176](https://github.com/bluetape4k/bluetape4k-projects/issues/176))

- R2DBC 전용 테스트 (`ReadableExtensionsTest`, `UpdatableExtensionsTest`, Repository 통합 테스트 등) 대거 추가로 라인 커버리지 89.11% 달성

#### io/http — 테스트 커버리지 32% → 72% 달성 ([#186](https://github.com/bluetape4k/bluetape4k-projects/pull/186), [#178](https://github.com/bluetape4k/bluetape4k-projects/issues/178))

- `AsyncHttpClient`(HC5) / `MinimalHttpAsyncClient` 테스트 22종 추가 (T1~T22), 독립 `ConnectionManager` 패턴으로 테스트 격리 문제 수정

#### utils/math — 테스트 커버리지 65.4% → 70.7% 달성 ([#183](https://github.com/bluetape4k/bluetape4k-projects/pull/183), [#181](https://github.com/bluetape4k/bluetape4k-projects/issues/181))

- `MatrixSupport` / `VectorSupport` / `StatisticsSupport` 엣지 케이스 테스트 추가

#### infra/nats — 테스트 커버리지 49% → 79.45% 달성 ([#182](https://github.com/bluetape4k/bluetape4k-projects/pull/182), [#177](https://github.com/bluetape4k/bluetape4k-projects/issues/177))

- NATS JetStream 구독/발행 / KV Store / Object Store 통합 테스트 추가, 코드 리뷰 HIGH 3건 수정

#### io/okio + infra/cache-core — 테스트 커버리지 80% 달성 ([#169](https://github.com/bluetape4k/bluetape4k-projects/pull/169))

- `io/okio`: `BufferedSuspendSourceTest` 대규모 보강 (스트림 길이 경계/인코딩/예외 케이스)
- `infra/cache-core`: JCache + Caffeine 통합 테스트 추가로 라인 커버리지 80% 초과

#### data/hibernate — LINE 커버리지 70.4% 달성 ([#194](https://github.com/bluetape4k/bluetape4k-projects/pull/194), [#179](https://github.com/bluetape4k/bluetape4k-projects/issues/179))

- `EntityManagerSupport`, `converters/**`, `criteria/**`, `listeners/**`, `model/**`, `querydsl/**` 유닛·통합 테스트 추가, Hibernate 7 호환성 수정

#### data/hibernate-reactive — 테스트 커버리지 37.8% → 85.7% 달성 ([#195](https://github.com/bluetape4k/bluetape4k-projects/pull/195), [#179](https://github.com/bluetape4k/bluetape4k-projects/issues/179))

- Mutiny API / Stage API 세션 CRUD 통합 테스트 추가 (`MutinySessionSupportTest`, `StageSessionSupportTest`)

#### infra/pulsar — DSL 라이프사이클 테스트 추가 ([#173](https://github.com/bluetape4k/bluetape4k-projects/pull/173))

- `PulsarClientSupportTest`, `ProducerSupportTest`, `ConsumerSupportTest`, `ReaderSupportTest` — Testcontainers Pulsar 기반 통합 테스트

---

### 문서화

#### utils/science — README 전면 재작성 (GIS/Shapefile/JTS/PostGIS/NetCDF 통합 가이드) ([#128](https://github.com/bluetape4k/bluetape4k-projects/issues/128))

`bluetape4k-science` 모듈의 README.md(영문) + README.ko.md(한국어)를 전면 재작성했습니다.

- 5개 도메인 상태 테이블 (GIS / Shapefile / JTS / PostGIS / NetCDF ⚠️ Phase 5)
- Mermaid 통합 아키텍처 다이어그램 3종 (모듈 관계도 + 좌표 변환 흐름 + DB 스키마)
- Module Layout 섹션 신설, Quick Start 5개 섹션, API 가이드, 성능/운영 가이드
- NetCDF 현황 정확히 반영: Table/Repository ✅, `NetCdfCatalogService` ⚠️ Phase 5

#### docs(kdoc) — FastFory 공개 API KDoc 강화 ([`30aaf462e`](https://github.com/bluetape4k/bluetape4k-projects/commit/30aaf462e))

- `ForyBinarySerializer.forHighThroughput()` 팩토리 메서드 추가 및 KDoc 예제 강화

#### docs — README Mermaid UML 다이어그램 / KDoc 커버리지 확대 ([#152](https://github.com/bluetape4k/bluetape4k-projects/issues/152))

10개 모듈 README에 Mermaid UML 다이어그램 추가 및 공개 API KDoc 전수 작성 완료.

**README Mermaid 다이어그램 추가 모듈 (10개)**

| 모듈 | 다이어그램 |
|------|-----------|
| `data/exposed-cache` | `classDiagram`: JdbcCacheRepository / SuspendedJdbc* / R2dbc* 계층, `sequenceDiagram`: Read-Through / Write-Through / Write-Behind |
| `data/exposed-jdbc-lettuce` | `classDiagram`: JdbcLettuceRepository 상속 구조 + NearCache 흐름도 |
| `data/exposed-jdbc-redisson` | `classDiagram`: JdbcRedissonRepository 계층 + 9종 Mermaid 다이어그램 |
| `data/exposed-jdbc-caffeine` | `classDiagram`: AbstractJdbcCaffeineRepository / AbstractSuspendedJdbcCaffeineRepository |
| `data/exposed-r2dbc` | `classDiagram`: R2DBC 파이프라인 + 4종 다이어그램 |
| `infra/cache-core` | `classDiagram`: NearCacheOperations / SuspendNearCacheOperations + `sequenceDiagram` NearCache get/put |
| `infra/cache-lettuce` | `classDiagram`: LettuceNearCache 계층 + `sequenceDiagram`: RESP3 Pub/Sub 무효화 흐름 |
| `infra/cache-redisson` | `classDiagram`: RedissonNearCache / Resp3 변형 + `sequenceDiagram`: RLocalCachedMap 흐름 |
| `infra/cache-hazelcast` | `classDiagram`: HazelcastNearCache + EntryListener 계층 + `sequenceDiagram`: 2-tier 흐름 |
| `utils/batch` | `classDiagram`: BatchJob/BatchStep/Chunk 파이프라인 + `sequenceDiagram`: 실행 흐름 |

**KDoc 전수 작성 완료 (공개 API)**

- `JdbcCacheRepository` / `SuspendedJdbcCacheRepository` / `R2dbcCacheRepository` — `@param`, `@return`, 사용 예제 포함
- `CacheMode` / `CacheWriteMode` / `LocalCacheConfig` — enum 항목별 KDoc + 제약 조건 설명
- `NearCacheOperations` / `SuspendNearCacheOperations` — checkpoint 시맨틱, 사용 순서 명시
- `BatchReader` / `BatchProcessor` / `BatchWriter` / `BatchJob` — 사용 패턴 + 예외 조건 문서화

#### infra/lettuce + infra/redisson + infra/cache-lettuce — JMH 벤치마크 결과 공개 ([#200](https://github.com/bluetape4k/bluetape4k-projects/pull/200), [#184](https://github.com/bluetape4k/bluetape4k-projects/issues/184))

`infra/lettuce`, `infra/redisson`, `infra/cache-lettuce` 모듈의 JMH 실측 벤치마크 결과를 문서화했습니다.

**NearCache JMH 벤치마크 인프라 추가 (infra/cache-lettuce)**

- `src/benchmark` 소스셋 신설 (`kotlinx_benchmark` 플러그인 + `allOpen` 설정)
- `NearCacheBenchmark` — `l1Hit` / `l2Hit` / `l2Miss` / `putSingle` / `putAll` 측정 (`@Param payloadSize: 512/4096/16384`, `batchSize: 100`)
- `NearCacheRemoveBenchmark` — `@Setup(Level.Invocation)` 격리 패턴
- Testcontainers Redis 7+ + RESP3 `RedisClient`, `LettuceNearCacheConfig(recordStats=true)` 사용

**벤치마크 결과 문서 (Benchmark.md + Benchmark.ko.md)**

- `infra/lettuce`: `LettuceCodecBenchmark` — Kryo/Fory/FastFory/LZ4/Zstd/Snappy 실측값 (Apple M4 Pro 기준)
- `infra/redisson`: `RedissonCodecBenchmark` — FastFory +26% vs Fory 수치 포함
- `infra/cache-lettuce`: NearCache L1/L2 히트율별 레이턴시 테이블

---

## [1.7.0] — 2026-04-24

### 추가

#### io/csv — univocity-parsers 제거, 자체 RFC 4180 엔진으로 교체 ([`c8ad4f97e`](https://github.com/bluetape4k/bluetape4k-projects/commit/c8ad4f97e))

`bluetape4k-csv` v1.5.0부터 내부 파서/라이터 엔진이 univocity-parsers 에서 자체 구현으로 교체됩니다.

**V1 — 기존 API 유지 (설정 타입만 변경)**

| 변경 전 (univocity) | 변경 후 (자체 엔진) |
|---------------------|-------------------|
| `CsvParserSettings` | `CsvSettings` |
| `TsvParserSettings` | `TsvSettings` |
| `CsvWriterSettings` | `CsvSettings` |
| `TsvWriterSettings` | `TsvSettings` |

- `CsvLexer` / `TsvLexer`: RFC 4180 문자 단위 상태 기계 렉서, BOM 감지·제거, CRLF/LF/CR 지원
- `DelimitedWriter` → `CsvLineWriter` / `TsvLineWriter`: null → 인용 없는 빈 필드, `""` → `""` 인용 출력 (RFC 4180 roundtrip 보장)
- `SuspendCsvRecordReader` / `SuspendTsvRecordReader`: `channelFlow + ensureActive()` 기반 코루틴 취소 협력
- `SuspendCsvRecordWriter` / `SuspendTsvRecordWriter`: `Mutex` 기반 동시 쓰기 보호
- `Record` 공개 인터페이스 (`io.bluetape4k.csv.Record`) — `com.univocity.parsers.common.record.Record` 대체

**V2 — Flow DSL API (신규, `io.bluetape4k.csv.v2`)**

- `CsvRow`: 불변 data class 레코드 (`getString`, `getInt`, `getLong`, `getBoolean`, …)
- `FlowCsvReader` / `FlowCsvReaderImpl`: `csvReader { } / tsvReader { }` DSL, `read(InputStream)` / `readFile(Path)` → `Flow<CsvRow>`
- `FlowCsvWriter` / `FlowCsvWriterImpl`: `csvWriter(writer) { quoteAll = true } / tsvWriter(writer) { }` DSL, `writeAll(Flow<Iterable<*>>)`, `Mutex` 동시성 보호
- `Record.toCsvRow()` (public): V1 Record → V2 CsvRow 변환

**마이그레이션**: [`io/csv/MIGRATION.md`](io/csv/MIGRATION.md) 참조

#### core — `virtualFutureOfNullable` 추가 ([`ce48b684b`](https://github.com/bluetape4k/bluetape4k-projects/commit/ce48b684b))

`virtualFutureOf`가 non-null 타입만 지원하던 한계를 해소합니다.

- `virtualFutureOfNullable<V> { }` — Virtual Thread 위에서 nullable 결과를 반환하는 `CompletableFuture<V?>` 생성

#### CI/CD — GitHub Actions 파이프라인 구성 ([`ce48b684b`](https://github.com/bluetape4k/bluetape4k-projects/commit/ce48b684b))

- `ci.yml`: push/PR on `develop`·`main` 트리거, 8개 job (validate-wrapper, build, test-core, test-io, test-utils, test-exposed-core, test-docker, ci-status)
- `publish-snapshot.yml`: `develop` 브랜치 push 시 Maven Central Snapshots 자동 배포 (`CENTRAL_USERNAME`, `CENTRAL_PASSWORD`, `SIGNING_KEY*`)

#### infra/redisson + infra/lettuce — JSON Codec 추가 ([`f3fa8d422`](https://github.com/bluetape4k/bluetape4k-projects/commit/f3fa8d422), [`a27926053`](https://github.com/bluetape4k/bluetape4k-projects/commit/a27926053))

Jackson 3.x / Fastjson2 / Lettuce 전용 JSON 직렬화 Codec을 추가했습니다.

**infra/redisson**
- `Jackson3Codec`: Jackson 3.x 기반 JSON Codec
- `Fastjson2Codec`: `[4-byte classNameLen]+[className UTF-8]+[JSONB bytes]` 포맷, pre-instantiation 보안 검증(`allowedPackagePrefixes`), 실패 시 fallback(`ForyCodec`) 자동 전환
- `RedissonCodecs`에 `jackson3` / `fastjson2` 팩토리 상수 추가
- `RedissonCodecBenchmark` JMH 벤치마크 추가 (JSON vs Binary vs Compressed 비교)

**infra/lettuce**
- `LettuceJsonCodec` + `LettuceJsonCodecs` 신규 구현
- `LettuceJsonCodecs.jackson3<V>()` / `fastjson2<V>()` 팩토리 메서드
- `LettuceCodecBenchmark` JMH 벤치마크 추가

#### utils/lingua — 모듈 승격 ([`b149fa793`](https://github.com/bluetape4k/bluetape4k-projects/commit/b149fa793))

`bluetape4k-lingua` 모듈이 `utils/lingua`로 정식 승격되었습니다.

- Nightly CI 파이프라인(`test-misc`) 에 `lingua` 모듈 추가
- CodeRabbit 코드 리뷰 워크플로 추가 (`.coderabbit.yaml`)

#### testing/testcontainers — Elasticsearch/Pulsar JVM 힙 크기 제한 환경 변수 추가 ([`d1135bc1`](https://github.com/bluetape4k/bluetape4k-projects/commit/d1135bc1))

Docker OOMKilled 방지를 위해 JVM 힙 크기를 환경 변수로 제한합니다.

- `ElasticsearchServer` / `ElasticsearchOssServer`: `ES_JAVA_OPTS=-Xms512m -Xmx512m` 추가
- `PulsarServer`: `PULSAR_MEM=-Xms256m -Xmx256m` 추가

#### testing/mock-webflux-server — Spring Boot 4 WebFlux 기반 Mock 서버 신규 추가 ([`f189a1e5b`](https://github.com/bluetape4k/bluetape4k-projects/commit/f189a1e5b))

Spring Boot 4 + WebFlux + Kotlin Coroutines 기반의 비동기 Mock HTTP 서버.

- `BluetapeWebfluxServer`: `bluetape4k/mock-webflux-server` Docker 이미지를 기반으로 하는 Testcontainers 래퍼
- 기존 `mock-web-server`(MVC/Virtual Thread)와 병행 제공
- `httpbinUrl`, `jsonplaceholderUrl`, `pingUrl` 프로퍼티 제공
- Jib 빌드: `arm64` / `amd64` 호스트 아키텍처 자동 감지

#### testing/mock-web-server — httpbin `/delay/{seconds}` 소수점 지원 ([`acd16ee7`](https://github.com/bluetape4k/bluetape4k-projects/commit/acd16ee7))

- `/delay/{seconds}` 경로가 `0.5`와 같은 소수점 값을 수신하여 밀리초 단위 delay 가능
- `Double` 파싱으로 교체하여 `1000`, `0.5`, `1.5` 모두 지원

### 버그 수정

#### testing/testcontainers — graphdb 서버 Docker 이미지 TAG 고정 버전으로 수정 ([`f4a3c700e`](https://github.com/bluetape4k/bluetape4k-projects/commit/f4a3c700e))

`latest` 또는 부동(floating) major 버전 태그를 사용하던 Graph DB 서버를 특정 버전으로 고정합니다.

| 서버 | 이전 TAG | 이후 TAG |
|------|----------|----------|
| `Neo4jServer` | `5` (floating major) | `5.26.24` |
| `MemgraphServer` | `3.2.1` | `3.9.0` |
| `PostgreSQLAgeServer` | `latest` | `release_PG17_1.6.0` |

- `PostgreSQLAgeServer` KDoc 불일치 수정: 주석의 `PG17_latest` → `release_PG17_1.6.0`
- `README.md` / `README.ko.md`: Graph DB 서버 Docker 이미지 버전 테이블 추가

#### infra/cache-lettuce — CLIENT TRACKING 경쟁 조건 수정 ([`5b806466`](https://github.com/bluetape4k/bluetape4k-projects/commit/5b806466))

`LettuceNearCache` / `LettuceSuspendNearCache`의 `registerTrackingKey` / `registerTrackingKeys`가 fire-and-forget 방식(await 없음)이어서 외부 SET이 tracking GET보다 먼저 Redis에 도달할 경우 invalidation 메시지가 발송되지 않는 경쟁 조건을 수정했습니다.

- `registerTrackingKey` / `registerTrackingKeys`: fire-and-forget → `await` 방식으로 변경

### 변경

#### 빌드 — Gradle 빌드 출력을 표준 모듈별 `build/` 디렉토리로 변경 ([`fe920ba2`](https://github.com/bluetape4k/bluetape4k-projects/commit/fe920ba2))

- 루트 공유 `build/` 대신 각 모듈 기본 `layout.buildDirectory`(`build/`) 사용
- kosogor 플러그인 제거 후 표준 Gradle 빌드 출력 경로로 대체 ([`c129b11f`](https://github.com/bluetape4k/bluetape4k-projects/commit/c129b11f))

#### CI/CD — Codecov → Coveralls 커버리지 리포터 교체 ([`d6b1d7de`](https://github.com/bluetape4k/bluetape4k-projects/commit/d6b1d7de))

- `codecov/codecov-action` 제거, `coverallsapp/github-action` 으로 전환
- README 뱃지: Kotlin, JVM 21, MIT 라이선스 뱃지 추가

#### CI/CD — Nightly Tests를 ci.yml 테스트 구조 기반으로 재편 ([`3aadab9f`](https://github.com/bluetape4k/bluetape4k-projects/commit/3aadab9f))

- `nightly-tests.yml`: `ci.yml`과 동일한 job 구조로 통일, `build` job 추가
- `test-aws` / `test-testcontainers` job은 Nightly 전용으로 유지
- `test-misc` → `test-misc` + `test-testcontainers` 분리

#### 의존성 — kotlin-stdlib 2.3.21 업그레이드 ([`1c5c8bce`](https://github.com/bluetape4k/bluetape4k-projects/commit/1c5c8bce))

- `kotlin-stdlib` 2.3.20 → 2.3.21

### 성능

#### bluetape4k/coroutines — Flow 처리량 +32.7% ([`549fa341`](https://github.com/bluetape4k/bluetape4k-projects/commit/549fa341))

- `parallelFlowMap`: per-rail Channel + `select` 기반 fan-in 재설계 (+506%)
- `AsyncFlow`: `LazyDeferred` atomic 제거, `start()` → `Deferred<T>` 직접 반환으로 단순화
- JMH 벤치마크: geomean 처리량 +32.7% 개선

#### data/exposed-jdbc — JMH 처리량 +78.9% ([`6df470a9`](https://github.com/bluetape4k/bluetape4k-projects/commit/6df470a9))

- JDBC 배치 insert/update 쿼리 최적화 (25,401 → 45,431 ops/s)
- HikariCP 풀 설정 및 커넥션 재사용 개선

#### io — ForyBinarySerializer.fast() + KryoBinarySerializer.fast() 최적화 (+97%) ([`126ab849`](https://github.com/bluetape4k/bluetape4k-projects/commit/126ab849))

- `ForyBinarySerializer.fast()`: `SCHEMA_CONSISTENT` + 비동기 컴파일 비활성화로 처리량 향상
- `KryoBinarySerializer.fast()`: `KryoProvider.createFastKryo()` + Output 풀 재사용으로 처리량 +97%

#### data — R2DBC 풀 과부하 튜닝 ([`07d6d823`](https://github.com/bluetape4k/bluetape4k-projects/commit/07d6d823))

- R2DBC 연결 풀 `initialSize` / `maxSize` / `maxIdleTime` 설정 최적화 가이드 고정 (#98)

### 제거

#### data/exposed-jasypt — 모듈 전체 삭제 ([`120c1f5a2`](https://github.com/bluetape4k/bluetape4k-projects/commit/120c1f5a2))

jasypt 기반 암호화 컬럼 타입을 `exposed-tink`(Google Tink AEAD/DAEAD)로 완전 대체합니다.

- `JasyptVarCharColumnType`, `JasyptBinaryColumnType`, `JasyptBlobColumnType` 및 테스트 전체 삭제
- `settings.gradle.kts`에서 `bluetape4k-exposed-jasypt` 모듈 제외

#### io/crypto — 모듈 전체 삭제 ([`120c1f5a2`](https://github.com/bluetape4k/bluetape4k-projects/commit/120c1f5a2))

jasypt(`org.jasypt.*`) 기반 `Encryptor`, `Digester` 등 암호화 유틸리티 모듈을 삭제합니다. 암호화는 `io/tink`(`TinkEncryptor`) 사용을 권장합니다.

- `Libs.jasypt` 상수 제거
- 5개 모듈(`okio`, `jackson2`, `jackson3`, `io`, `exposed-jdbc-tests`)에서 `bluetape4k-crypto` compileOnly 의존성 제거
- `data/exposed-core`의 deprecated `EncryptedVarCharColumnType` 등 3개 클래스 삭제

#### core — `@Deprecated` 항목 전수 제거 ([`da4b6dd1f`](https://github.com/bluetape4k/bluetape4k-projects/commit/da4b6dd1f), [`3d8bef82f`](https://github.com/bluetape4k/bluetape4k-projects/commit/3d8bef82f))

`bluetape4k-core` main source에서 `@Deprecated` 항목 26개를 모두 제거했습니다 (-665 lines).

| 파일 | 제거 항목 |
|------|----------|
| `Systemx` | `JAVA_CLASS_VERION`(오타), `processCount`, `javaIoTmpDir`, `isJava6`~`isJava10` |
| `TimeSpec` | `MILLIS_IN_DAY`, `MILLIS_IN_HOUR`, `MILLIS_IN_MINUTE` |
| `DateSupport` | `Date.plus(Date)`, `Timestamp.plus(Timestamp)` |
| `StringSupport` | `ifEmpty`(nullable), `asStringList`, `redact` |
| `NumberSupport` | `coerce` |
| `AutoCloseableSupport` | `using` infix |
| `EnumSupport` | `Class<E>`/`KClass<E>` 기반 함수 8개 |
| `ExecutorSupport` | deprecated `VirtualThreadExecutor` |
| `StructuredTaskScopeSupport` | `structuredTaskScopeFirst` |
| `ProgressionSupport` | `IntProgression.grouped()`, `LongProgression.grouped()` |
| `IterableSupport` / `SequenceSupport` | `tryMap` |
| `QueueSupport` | `linkedBlokcingDequeOf`·`QueueOf` 오타 함수 4개 |
| `AnySupport` | `areEquals` |
| `ArraySupport` | `removeLastValue` |
| `ApacheConstructorUtils` | `getAccessbleConstructor`(오타) |
| `images/ImageInputStream·OutputStream` | `using` deprecated |

---

## [1.6.2] - 2026-04-16

### 제거

#### spring-boot3/4 core — Retrofit2 통합 전면 제거

Jackson 버전 불일치(`spring-boot4`의 `DefaultRetrofitClientConfiguration`이 Jackson 2 API를 사용하는 버그)를 계기로, 두 모듈에서 Retrofit2 관련 코드를 모두 제거했습니다. Feign 사용이 주류이므로 유지 비용 없는 제거가 적절합니다.

**spring-boot3/core** 제거 항목:
- `retrofit2/` main 소스 8개 파일 (`DefaultRetrofitClientConfiguration`, `EnableRetrofitClients`, `Retrofit2Client`, `RetrofitAutoConfiguration`, `RetrofitClientContext`, `RetrofitClientFactoryBean`, `RetrofitClientSpecification`, `RetrofitClientsRegistrar`)
- `retrofit2/` 테스트 전체 (httpbin / jsonplaceholder API 테스트)
- `build.gradle.kts`: `bluetape4k-retrofit2`, `retrofit2_*`, `vertx_*`, `async_http_client*` 의존성 제거
- `application.yml`: retrofit2 서비스 설정 제거

**spring-boot4/core** 제거 항목: spring-boot3와 동일 (Jackson 3 기준으로도 `converter-jackson` 미지원)

---

## [1.6.1] - 2026-04-16

### 추가

#### testing/mock-web-server — `bluetape4k-mock-web-server` 신규 모듈 ([
`a340e49b4`](https://github.com/bluetape4k/bluetape4k-projects/commit/a340e49b4))

Spring Boot 4 + Java 25 + Virtual Threads 기반의 자체 내장 Mock HTTP 서버.
기존 외부 의존(`httpbin.org`, `jsonplaceholder.typicode.com`)을 컨테이너화된 로컬 서버로 대체합니다.

- **httpbin 시뮬레이터**: `GET /anything`, `POST /anything`, `/status/{code}`, `/delay/{n}`, `/headers`, `/ip`, `/uuid`, `/gzip`, `/stream/{n}`, `/image/{type}` 등 지원
- **jsonplaceholder 시뮬레이터**: posts / comments / albums / photos / todos / users CRUD API (인메모리 상태)
- **웹 컨텐츠 시뮬레이터**: naver / google / home / login / article HTML 페이지
- `/ping` → `"pong"` 반환 (Testcontainers wait strategy 호환)
- Jib 빌드: `arm64` / `amd64` 호스트 아키텍처 자동 감지
- Jackson 3 (`tools.jackson.*`) 사용 — Spring Boot 4 호환

#### testing/testcontainers — `BluetapeHttpServer` 추가, `HttpbinServer` 대체 ([`a340e49b4`](https://github.com/bluetape4k/bluetape4k-projects/commit/a340e49b4))

- `BluetapeHttpServer`: `bluetape4k/mock-web-server` Docker 이미지를 기반으로 하는 Testcontainers 래퍼
- `httpbinUrl`, `jsonplaceholderUrl`, `pingUrl` 프로퍼티 제공
- 기존 `HttpbinServer`, `HttpbinHttp2Server` 및 관련 테스트 제거

### 변경

#### testing/mock-web-server — 전체 모듈 `BluetapeHttpServer` 마이그레이션 ([
`22986785c`](https://github.com/bluetape4k/bluetape4k-projects/commit/22986785c))

io/feign, io/retrofit2, io/http, infra/micrometer, spring-boot3/4 등 외부 httpbin에 의존하던 테스트를 모두 `BluetapeHttpServer`로 전환하였습니다.

#### spring-boot3/4 cassandra — `ReactiveSession.executeSuspending` SimpleStatement 강제 경유 ([`6376544ae`](https://github.com/bluetape4k/bluetape4k-projects/commit/6376544ae))

Kotlin 오버로드 해석 문제(`execute(String, Map)` → `execute(String, Object...)` vararg로 잘못 dispatch)로 인해 Map 전체가 단일 BIGINT 값으로 직렬화되던 버그를 수정했습니다.

- `executeSuspending(query, vararg args)` → `execute(SimpleStatement.newInstance(query, *args)).awaitSingle()`
- `executeSuspending(query, Map)` → `execute(SimpleStatement.newInstance(query, args)).awaitSingle()`
- spring-boot3 / spring-boot4 cassandra 모듈 동시 적용

#### 빌드 — SB3 BOM 루트 제거, 각 모듈 명시적 선언으로 전환 ([`a340e49b4`](https://github.com/bluetape4k/bluetape4k-projects/commit/a340e49b4))

루트 `build.gradle.kts`에서 Spring Boot 3 / Spring Cloud / Spring Integration BOM을 제거하고 SB3 모듈(29개)에서 `implementation(platform(Libs.spring_boot3_dependencies))`를 직접 선언합니다.
SB4 모듈이 SB3 BOM에 오염되던 문제를 해소합니다.

### Docs

#### 전체 README — Mermaid UML 다이어그램 스타일 가이드 적용 ([`5e5ae1963`](https://github.com/bluetape4k/bluetape4k-projects/commit/5e5ae1963))

모든 모듈 README의 Mermaid 다이어그램(classDiagram / sequenceDiagram / flowchart)에 색상 테마 및 레이아웃 가이드를 일관되게 적용했습니다.

---

## [1.6.0] - 2026-04-14

### 추가

#### spring-boot3/batch-exposed — Spring Batch 5.x + Exposed JDBC Partitioned Step 모듈 추가 ([`853c140bc`](https://github.com/bluetape4k/bluetape4k-projects/commit/853c140bc))

- `Partitioned Step + VirtualThread Parallel Query` 전략의 배치 모듈 추가
- `ExposedRangePartitioner`: auto-increment PK를 ID 범위로 분할하는 파티셔너
- `ExposedKeysetItemReader`: keyset 페이징 + 재시작 지원 `ItemStreamReader`
- `ExposedItemWriter` / `ExposedUpdateItemWriter` / `ExposedUpsertItemWriter` 제공
- `virtualThreadPartitionTaskExecutor`, `partitionedBatchJob`, `ExposedBatchAutoConfiguration` 포함
- H2/PostgreSQL/MySQL 기반 테스트 및 파티션 벤치마크 추가

#### spring-boot4/batch-exposed — Spring Boot 4 + Exposed 통합 배치 모듈 추가 ([`a02e9201e`](https://github.com/bluetape4k/bluetape4k-projects/commit/a02e9201e))

- `ExposedKeysetItemReader`, `ExposedRangePartitioner`, `ExposedItemWriter` 계열을 Spring Boot 4 환경에 맞춰 제공
- `ExposedBatchAutoConfiguration` 및 배치 DSL 포함
- README/README.ko와 기본 통합 테스트 세트 함께 추가

#### utils/batch — Kotlin Coroutine 네이티브 경량 배치 프레임워크 모듈 추가 ([`0e9ae3096`](https://github.com/bluetape4k/bluetape4k-projects/commit/0e9ae3096))

- `No Spring`, `No runBlocking` 원칙의 코루틴 배치 실행 모델 제공
- `BatchReader` / `BatchProcessor` / `BatchWriter` chunk 파이프라인과 `BatchJob` / `BatchStep` / `BatchStepRunner` 코어 엔진 제공
- `BatchJobRepository` 기반 체크포인트 재시작, `SkipPolicy` / `RetryPolicy`, `batchJob {}` / `step {}` DSL 포함
- `BatchJob`의 `SuspendWork` 구현으로 `utils/workflow`와 직접 통합
- `ExposedJdbcBatchJobRepository` / `ExposedR2dbcBatchJobRepository` 및 JDBC/R2DBC Reader/Writer 제공

#### utils/rule-engine — Janino/Groovy 스크립트 엔진 추가 ([`833e31a39`](https://github.com/bluetape4k/bluetape4k-projects/commit/833e31a39))

기존 Kotlin Script / MVEL / SpEL 기반 규칙 실행기에 Janino와 Groovy 엔진 선택지를 추가했습니다.

- `io.bluetape4k.rule.engines.janino.*`: `ExpressionEvaluator` / `ScriptEvaluator` 기반 컴파일형 Java 표현식 엔진
- `io.bluetape4k.rule.engines.groovy.*`: `GroovyShell` + `NullSafeBinding` 기반 동적 스크립트 엔진
- 엔진별 `Condition` / `Action` / `Rule` / `Support` 타입 추가
- Janino/Groovy 예제·회귀 테스트 추가 및 README/README.ko 선택 가이드 보강

#### data/exposed-cache — 공통 캐시 인터페이스 모듈 추가 (구 `exposed-redis-api`) ([`d969a78e0`](https://github.com/bluetape4k/bluetape4k-projects/commit/d969a78e0))

`exposed-redis-api`를 `exposed-cache`로 리네이밍하고, DB + 캐시 조합의 공통 인터페이스를 정비한 모듈입니다.

**공통 캐시 인터페이스**
- `JdbcCacheRepository` / `SuspendedJdbcCacheRepository`: JDBC 기반 동기·코루틴 캐시 레포지토리
- `R2dbcCacheRepository`: R2DBC 기반 리액티브 캐시 레포지토리
- `JdbcRedisRepository` / `SuspendJdbcRedisRepository` / `R2dbcRedisRepository`: Redis 백엔드 전용 서브인터페이스 (`invalidateByPattern`)
- `LocalCacheConfig`: Caffeine 로컬 캐시 설정 data class (TTL, 최대 크기)
- `testFixtures`: Read/Write-Through/Behind 시나리오 공유 테스트 인프라

#### data/exposed-jdbc-caffeine — JDBC + Caffeine 로컬 캐시 모듈 추가 ([`d969a78e0`](https://github.com/bluetape4k/bluetape4k-projects/commit/d969a78e0))

- `JdbcCaffeineRepository`: JDBC + Caffeine 동기 로컬 캐시 (Read-Through / Write-Through / Write-Behind)
- `SuspendedJdbcCaffeineRepository`: 위와 동일, suspend 코루틴 버전
- Write-Behind: Channel 기반 비동기 쓰기 큐, `CoroutineScope` 생명주기 관리
- H2 인메모리 DB 기반 테스트 36개 (2 skipped — AutoInc Write-Behind)

#### data/exposed-r2dbc-caffeine — R2DBC + Caffeine AsyncCache 모듈 추가 ([`d969a78e0`](https://github.com/bluetape4k/bluetape4k-projects/commit/d969a78e0))

- `R2dbcCaffeineRepository`: Caffeine `AsyncCache` 기반 suspend 로컬 캐시 (R2DBC, runBlocking 없음)
- Read-Through / Write-Through / Write-Behind 전략 지원
- H2 인메모리 R2DBC 기반 테스트 18개 (1 skipped — AutoInc Write-Behind)

#### data/exposed-r2dbc — R2DBC 커넥션 풀 DSL 추가 ([`db91dd6af`](https://github.com/bluetape4k/bluetape4k-projects/commit/db91dd6af))

`io.bluetape4k.exposed.r2dbc.pool` 패키지에 커넥션 풀 구성을 위한 Kotlin DSL을 제공합니다.

- `R2dbcPoolConfig`: 커넥션 풀 설정 data class (스마트 기본값: CPU×8, 최소 100, TTL·타임아웃 등)
- `R2dbcConnectionConfig`: 커넥션 옵션 DSL 빌더 — 표준 r2dbc-spi 옵션 타입-안전 프로퍼티 + `option()` 드라이버 확장
- `connectionPoolOf(options) { }` / `connectionPoolOf(factory) { }` / `ConnectionFactoryOptions.toConnectionPool { }`
- `connectionFactoryOptionsOf { }` / `connectionFactoryOf { }` — DSL 람다 방식
- `connectionFactoryOptionsOf(url)` / `connectionFactoryOf(url)` — R2DBC URL 파싱 방식
- `r2dbcConnectionPool { connection { } pool { } }` — 연결·풀 설정 통합 DSL
- `r2dbcConnectionPool(url) { }` — URL + 풀 설정 간결 방식
- `R2dbcPoolConfig.toConnectionPoolConfiguration(factory)` 변환 유틸

### 변경

#### io/feign — 기본 구현 클래스와 상수 이름 정리 ([`11ec8881a`](https://github.com/bluetape4k/bluetape4k-projects/commit/11ec8881a))

- Feign 기본 구현 인스턴스 생성을 `Encoder.Default()` / `Decoder.Default()` / `Retryer.Default()`에서 `DefaultEncoder()` / `DefaultDecoder()` / `DefaultRetryer()`로 정리
- 잘못된 상수명 `JAVA_CLASS_VERION` → `JAVA_CLASS_VERSION`, `MILLIS_IN_DAY` → `MillisPerDay` 수정
- 관련 회귀 테스트와 오타성 테스트 코드 함께 정리

#### testing/testcontainers — Pulsar client API 및 의존성 버전 갱신 ([`75a1f84db`](https://github.com/bluetape4k/bluetape4k-projects/commit/75a1f84db))

- `testing/testcontainers`에 `pulsar-client-api` 의존성 추가
- Pulsar 3.3.9, Elasticsearch 9.3.3, CockroachDB 25.4.8로 관련 버전 업데이트
- `PulsarServer`, `ElasticsearchServer`, `CockroachServer` 연관 빌드 설정 동기화

#### spring-boot4/batch-exposed — Spring Batch 6.0 deprecated API 제거 ([`0c0bc8412`](https://github.com/bluetape4k/bluetape4k-projects/commit/0c0bc8412))

- `JobLauncherTestUtils` → `JobOperatorTestUtils`, `launchJob()` → `startJob()`로 테스트 유틸 정리
- `chunk(n, tm)` 호출을 `chunk(n).transactionManager(tm)` 패턴으로 전환
- Boot 3 대비 누락되었던 integration/benchmark 테스트 4종 추가

#### utils/idgenerators — kotlinx-benchmark 성능 측정 추가 ([`cb38152b0`](https://github.com/bluetape4k/bluetape4k-projects/commit/cb38152b0))

- `SingleThreadIdGeneratorBenchmark`, `ConcurrentIdGeneratorBenchmark` 추가
- `Benchmark.md`에 7개 ID 생성기 성능 비교와 컬러 바 차트 문서화

#### data/exposed-cache — 4개 Redis 캐시 모듈 인터페이스 통일 ([`b7311fccb`](https://github.com/bluetape4k/bluetape4k-projects/commit/b7311fccb), [`1385f8c41`](https://github.com/bluetape4k/bluetape4k-projects/commit/1385f8c41))

- `exposed-jdbc-lettuce` / `exposed-r2dbc-lettuce` / `exposed-jdbc-redisson` / `exposed-r2dbc-redisson` 4개 모듈 인터페이스 및 테스트 구조 표준화
- Lettuce fat 인터페이스 → `JdbcRedisRepository` / `R2dbcRedisRepository` 슬림 인터페이스로 분리
- `invalidateByPattern()`: Redis 전용 서브인터페이스로 분리 (공통 캐시 인터페이스에서 제거)
- `RedissonCacheConfig.name` 프로퍼티 추가

#### bluetape4k-core — `HasIdentifier` Deprecate ([`ac61e2864`](https://github.com/bluetape4k/bluetape4k-projects/commit/ac61e2864))

- `HasIdentifier` 인터페이스 `@Deprecated` 처리 — `java.io.Serializable` 직접 구현 권장
- 분산 캐시 직렬화는 `Serializable` + `serialVersionUID` 패턴으로 통일

#### bluetape4k-coroutines — `Deferred` 확장 함수 추가 ([`a52702e75`](https://github.com/bluetape4k/bluetape4k-projects/commit/a52702e75))

- `Deferred.zip(other)`: 두 `Deferred` 결과를 `Pair`로 결합
- `Deferred.zipWith(other, transform)`: 두 결과를 변환 함수로 합성

### 버그 수정

#### utils/workflow — suspend 워크플로 취소 전파 보강 ([`514b8c4d8`](https://github.com/bluetape4k/bluetape4k-projects/commit/514b8c4d8))

- `SuspendSequentialFlow`, `SuspendParallelFlow`, `SuspendRepeatFlow`, `SuspendRetryFlow`, `SuspendConditionalFlow`에서 `CancellationException` 전파를 일관되게 보장
- 실행 모델 비교 benchmark 및 README 설명 보강

#### utils/states — 종료 상태 조회 일관성 수정 ([`6a66dc0e7`](https://github.com/bluetape4k/bluetape4k-projects/commit/6a66dc0e7))

- 종료 상태에서도 `canTransition()` / `allowedEvents()`가 전이 가능해 보이던 불일치 수정
- 동기/코루틴 상태 머신 회귀 테스트 추가

#### utils/rule-engine — suspend 규칙 엔진 취소 전파 보강 ([`be865e94b`](https://github.com/bluetape4k/bluetape4k-projects/commit/be865e94b))

- `DefaultSuspendRuleEngine`의 `fire()` / `check()` 경로에서 코루틴 취소를 정상 전파하도록 수정
- 회귀 테스트 및 README 설명 갱신

#### bluetape4k-coroutines — `Flow.log()` / `AsyncFlow.log()` 로그 미출력 버그 수정 ([`f56b00a27`](https://github.com/bluetape4k/bluetape4k-projects/commit/f56b00a27), [`8c9a96681`](https://github.com/bluetape4k/bluetape4k-projects/commit/8c9a96681))

- `Flow.log()` 연산자가 실제 로그를 출력하지 않던 문제 수정
- `AsyncFlow.log()` 동일 버그 수정

#### data/exposed-cache — R2DBC Write-Behind 타이밍·UNIQUE 제약 위반 수정 ([`86fa30e83`](https://github.com/bluetape4k/bluetape4k-projects/commit/86fa30e83))

- Write-Behind 비동기 큐 플러시 타이밍 경쟁 조건 수정
- UUID 기반 테스트 테이블 추가로 AutoInc UNIQUE 제약 위반 방지

#### infra/redisson — `RedissonCacheConfig` bluetape4k-patterns 위반 수정 ([`4cffbcc2b`](https://github.com/bluetape4k/bluetape4k-projects/commit/4cffbcc2b), [`5d6da26af`](https://github.com/bluetape4k/bluetape4k-projects/commit/5d6da26af))

- stdlib `require()` → `requirePositiveNumber` / `requireGe` 등 bluetape4k 확장함수로 교체
- `validateUnsupportedMapSettings` 내부 상태 검증은 `check()` 유지 (패턴 원칙에 맞게 복원)

---

## [1.5.0] - 2026-04-05

### 추가

#### utils/workflow — Kotlin DSL 워크플로 모듈 추가 ([`685e25a4d`](https://github.com/bluetape4k/bluetape4k-projects/commit/685e25a4d))

j-easy/easy-flows에서 영감을 받아 Kotlin 2.3 + 코루틴 + Virtual Threads로 완전 재작성한 워크플로 엔진입니다.

**API**
- `WorkStatus`: `COMPLETED` / `FAILED` / `PARTIAL` / `CANCELLED` / `ABORTED` (5종)
- `WorkReport` sealed interface: `Success` / `Failure` / `PartialSuccess` / `Cancelled` / `Aborted`
- `WorkContext`: `ConcurrentHashMap` 기반, `compute()` 원자적 read-modify-write 지원
- `RetryPolicy`: 지수 백오프, `maxAttempts`(총 시도 횟수), `maxRetries` 편의 프로퍼티
- `ParallelPolicy`: `ALL`(ShutdownOnFailure) / `ANY`(ShutdownOnSuccess)
- `ErrorStrategy`: `STOP`(return) / `CONTINUE`(continue) — `ABORTED`는 ErrorStrategy 무관 break

**동기 플로우 5종 (Virtual Threads)**
- `SequentialWorkFlow`: 순차 실행, `CONTINUE` 전략 시 `PartialSuccess` 반환
- `ParallelWorkFlow`: `StructuredTaskScopes` 기반, `joinUntil(deadline)` 타임아웃, ALL/ANY 정책
- `ConditionalWorkFlow`: predicate 기반 then/otherwise 분기
- `RepeatWorkFlow`: `repeatWhile` / `until` 조건 + `maxIterations` 상한
- `RetryWorkFlow`: 지수 백오프 재시도

**코루틴 플로우 5종 (suspend)**
- `SuspendSequentialFlow` / `SuspendParallelFlow` / `SuspendConditionalFlow` / `SuspendRepeatFlow` / `SuspendRetryFlow`
- `SuspendParallelFlow` ANY 정책: Channel 기반 첫 성공 즉시 반환
- `workReportFlow()` / `executeAsFlow()`: Flow 스트리밍 지원

**DSL**
- `sequentialFlow {}` / `parallelFlow {}` / `conditionalFlow {}` / `repeatFlow {}` / `retryFlow {}`
- `suspendSequentialFlow {}` 등 코루틴 변형 전체 제공
- `parallelAllFlow {}` / `parallelAnyFlow {}` + nested `parallelAll` / `parallelAny`
- 단일 루트 강제: `require(rootWork == null)`

**테스트**: 173개 전체 통과, 주문처리 실무 예제 2개 (동기/코루틴)

#### utils/states — 코루틴 기반 유한 상태 머신(FSM) 모듈 추가 ([`3e9be7d25`](https://github.com/bluetape4k/bluetape4k-projects/commit/3e9be7d25))

- `BaseStateMachine` / `StateMachine` / `SuspendStateMachineInterface` 3계층 인터페이스 (시그니처 충돌 방지)
- `DefaultStateMachine`: `AtomicReference` CAS 기반 Thread-safe 동기 FSM
- `SuspendStateMachine`: `Mutex` + `MutableStateFlow` 기반 코루틴 FSM + 상태 관찰
- `stateMachine {}` / `suspendStateMachine {}` DSL + `on<E>()` 헬퍼 + Guard 조건 지원
- `TransitionBuilder`: Guard 조건 람다 DSL
- clinic-appointment Map 기반 O(1) 전이 패턴 채택
- 테스트 35개 (Turnstile, Order, Appointment, GuardedTransition)

#### utils/rule-engine — Kotlin DSL 기반 규칙 엔진 모듈 추가 ([`69de83742`](https://github.com/bluetape4k/bluetape4k-projects/commit/69de83742))

- `Rule` / `SuspendRule` / `Facts`(`ConcurrentHashMap`) / `RuleEngine` / `SuspendRuleEngine` 핵심 인터페이스
- `rule {}` / `suspendRule {}` DSL + `@Rule` / `@Condition` / `@Action` 어노테이션 + `RuleProxy` 변환
- `CompositeRule`: `ActivationRuleGroup` / `ConditionalRuleGroup` / `UnitRuleGroup`
- `InferenceRuleEngine`: 전방 추론(Forward Chaining) 지원
- Expression Engine: MVEL2 / SpEL / Kotlin Script (`BasicJvmScriptingHost`, 컴파일 캐시)
- Rule Reader: YAML / JSON / HOCON 파일에서 규칙 로드
- 테스트 72개 통과

#### testing/testcontainers — 신규 서버 8종 추가 ([`3b0e5af8`](https://github.com/bluetape4k/bluetape4k-projects/commit/3b0e5af8))

- `Neo4jServer`: Neo4j 그래프 DB, Bolt/HTTP 포트, `bolt-url` 프로퍼티 export
- `MemgraphServer`: Memgraph 그래프 DB, `bolt-port`/`log-port`/`bolt-url` export
- `PostgreSQLAgeServer`: PostgreSQL + Apache AGE 그래프 확장
- `ToxiproxyServer`: 카오스 테스트용 네트워크 프록시, `control-port`/`control-url` export, latency·bandwidth toxic 주입 테스트 구현
- `TrinoServer`: 분산 SQL 쿼리 엔진
- `WireMockServer`: HTTP stub/mock 서버, stale 커넥션 자동 재시도 (`resetAll`)
- `KeycloakServer`: Keycloak 인증 서버, `auth-url`/`admin-username`/`admin-password` export
- `InfluxDBServer`: InfluxDB 2.x 시계열 DB, `admin-token`/`organization`/`bucket` export

#### testing/testcontainers — `PropertyExportingServer` 계약 강화 ([`cc0d7204`](https://github.com/bluetape4k/bluetape4k-projects/commit/cc0d7204))

- `PropertyExportingServer` 인터페이스: `propertyKeys()` / `properties()` / `registerSystemProperties()` / `writeToSystemProperties()` 통일
- 프로퍼티 키 명명 규칙을 **kebab-case 소문자**로 통일 (`bootstrapServers` → `bootstrap-servers`, `bolt.url` → `bolt-url` 등)
- `withCompatKeys()`: kebab-case 키 추가 시 구 camelCase 키도 병행 등록 (하위 호환)

#### data/exposed-trino — Trino JDBC Dialect 모듈 추가 ([`28dab07f`](https://github.com/bluetape4k/bluetape4k-projects/commit/28dab07f), [`7816a3ca`](https://github.com/bluetape4k/bluetape4k-projects/commit/7816a3ca))

- `TrinoDatabase`: Trino JDBC 연결 팩토리 (`jdbc:trino://`)
- `suspendTransaction` / `queryFlow`: 코루틴 기반 Trino 쿼리 API
- autocommit 전용 (Trino는 트랜잭션 미지원)
- `testcontainers`의 `TrinoServer`와 연동 테스트 포함

### 변경

#### data/exposed-trino, exposed-bigquery, exposed-duckdb — Codex 개선 적용 ([`4ce6750b`](https://github.com/bluetape4k/bluetape4k-projects/commit/4ce6750b), [`c50998bf`](https://github.com/bluetape4k/bluetape4k-projects/commit/c50998bf))

- API 일관성·KDoc·테스트 코드 정리

### 버그 수정

- `virtualthread/api` — `StructuredTaskScopeAll.joinUntil(Instant)` 메서드 추가, `Jdk21AllScope` 구현: `ParallelWorkFlow` 타임아웃이 실제로 동작하지 않던 문제 수정 ([`685e25a4d`](https://github.com/bluetape4k/bluetape4k-projects/commit/685e25a4d))
- `virtualthread/jdk25` — `Jdk25AllScope.joinUntil(Instant)` 구현: JDK 25 `StructuredTaskScope`에 `joinUntil` 없음 → 스케줄러로 스레드 인터럽트 후 `TimeoutException` 변환
- `WireMockServer.resetAll()`: Apache HttpClient 5 stale 커넥션으로 인한 `NoHttpResponseException` 발생 시 클라이언트 재생성 후 1회 재시도 ([`c4adae7d`](https://github.com/bluetape4k/bluetape4k-projects/commit/c4adae7d))
- `ZooKeeperServer`: Curator 연결 타임아웃 안정화 — `RetryOneTime(1000)` + `blockUntilConnected(10s)` 추가 (IPv6→IPv4 폴백 대응) ([`0d05542d`](https://github.com/bluetape4k/bluetape4k-projects/commit/0d05542d))
- `ToxiproxyServer`: `useDefaultPort` 시 `exposeCustomPorts()` 누락 수정, KDoc 프로퍼티 키 `control.port` → `control-port` ([`a46226b8`](https://github.com/bluetape4k/bluetape4k-projects/commit/a46226b8))

---

## [1.5.0-RC1] - 2026-04-01

### 추가

#### utils/science — GIS 공간 데이터 처리 모듈 신규 추가 ([`a32d243b`](https://github.com/bluetape4k/bluetape4k-projects/commit/a32d243b))

debop4k-science를 Kotlin 2.3 + 최신 라이브러리로 완전 재작성한 `bluetape4k-science` 모듈입니다.

**coords 패키지 — 좌표계 및 변환**
- `GeoLocation(latitude, longitude)`: Haversine 거리 계산 (`distanceTo`)
- `BoundingBox`: 경계 박스 + `relationTo(other)` (DISJOINT/INTERSECTS/CONTAINS/WITHIN), JTS `Envelope` 변환
- `DM` / `DMS`: 도분/도분초 data class + `CoordConverters` (Degree ↔ DM ↔ DMS 왕복 변환)
- `UtmZoneSupport`: UTM Zone/Band 결정(`utmZoneOf`), 위도 밴드 `I·O` 제외 로직, `UtmZone.boundingBox()`

**geometry 패키지 — JTS 기반 공간 연산**
- `GeometryOperations`: 두 점 간 각도·거리, 선분 교차점, 위경도 유효성 검증
- `PolygonExtensions`: JTS `Polygon` 넓이(㎡), 무게중심, `BoundingBox` 변환

**projection 패키지 — Proj4J 기반 좌표계 변환**
- `Projections`: `utmToWgs84()`, `wgs84ToUtm()`, `transform(sourceCrs, targetCrs, coord)` — 임의 EPSG CRS 변환
- `CrsRegistry` (internal): EPSG 코드 기반 CRS 캐시 (`ConcurrentHashMap`)

**shapefile 패키지 — GeoTools 31.6 기반 Shapefile 처리**
- `ShapefileReader`: `loadShape(file)` (동기), `loadShapeAsync(file)` (`withContext(Dispatchers.IO)` 래핑)
- `ShapeModels`: `ShapeHeader`, `ShapeAttribute`, `ShapeRecord`, `Shape` — GeoTools 타입을 public API에 노출하지 않음
- `ShapefileExtensions`: `toGeoLocations()`, `filterByBoundingBox()`, `filterByAttribute()`, `computeBoundingBox()`

**exposed 패키지 — PostGIS DB 적재 파이프라인**
- `SpatialLayerTable` / `SpatialFeatureTable`: `AuditableLongIdTable` 상속, `geoGeometry()` + `jacksonb<Map<String,Any?>>()` JSONB
- `PoiTable`: POI 지점 저장 (`geoPoint()` + `jacksonb<Map<String,Any?>>()`)
- `NetCdfFileTable` / `NetCdfGridValueTable`: 테이블 DDL (UCAR 구현은 Phase 4 보류)
- `SpatialLayerRepository` / `SpatialFeatureRepository`: `LongJdbcRepository` 기반 CRUD
- `ShapefileImportService.importShapefile()`: Shapefile → PostGIS 배치 적재 (1,000건/트랜잭션, `ensureActive()`, JTS→WKT→PostGIS 변환)
- `NetCdfFileRepository` / `NetCdfCatalogService`: 구조 정의 (NetCDF 읽기는 Phase 4 후 구현)

> **[!NOTE]**
> GeoTools는 **LGPL** 라이선스로 `compileOnly`로만 선언됩니다. 빌드 스크립트에 OsGeo Maven 저장소 추가 필요:
> ```kotlin
> maven("https://repo.osgeo.org/repository/release/")
> ```

#### data/exposed-postgresql — GeoGeometryColumnType 추가

- `GeoGeometryColumnType`: 모든 PostGIS geometry 타입(Point/Polygon/LineString/MultiPolygon 등)을 수용하는 generic 컬럼 타입 ([`a32d243b`](https://github.com/bluetape4k/bluetape4k-projects/commit/a32d243b))
- `Table.geoGeometry(name)` 확장함수
- `ST_Distance(geography)`, `ST_DWithin(geography)`, `ST_Intersects`, `ST_Contains`, `ST_Within` Expression 클래스 추가

### 변경

#### aws-kotlin — 클라이언트 생성/해제 패턴 통일 ([`af247f65`](https://github.com/bluetape4k/bluetape4k-projects/commit/af247f65))

- 모든 서비스에 `xxxClientOf` + `withXxxClient` 팩토리 함수 쌍을 `*Support.kt`로 분리
  - 신규 파일: `KinesisClientSupport`, `SesClientSupport`, `SesV2ClientSupport`, `SnsClientSupport`, `SqsClientSupport`
- `withXxxClient`를 `xxxClientOf(...).useSafe { }` 패턴으로 통일 — 코루틴 취소·예외 시 자동 `close()` 보장
- `httpClient` 기본값을 `HttpClientEngineProvider.defaultHttpEngine`(CRT)으로 전체 통일
- `*Extensions.kt`에서 팩토리/with 함수 제거 — 확장 함수만 유지

> **[!NOTE]**
> AWS Kotlin SDK 클라이언트는 내부 HTTP 커넥션 풀·스레드를 보유합니다.
> 사용 후 반드시 `close()`를 호출하거나, **`withXxxClient { }` 블록을 사용하면 자동으로 리소스가 해제**됩니다.

### 버그 수정

- mutiny 테스트 병렬 실행 비활성화 ([`e0082a82`](https://github.com/bluetape4k/bluetape4k-projects/commit/e0082a82))
- JUnit Jupiter 병렬 실행 비활성화 ([`70cd469e`](https://github.com/bluetape4k/bluetape4k-projects/commit/70cd469e))

---

## [1.5.0-Beta3] - 2026-03-31

### 추가

#### spring-boot3/4 — Exposed Spring Data JDBC/R2DBC Repository 이관

- **`bluetape4k-spring-boot3-exposed-jdbc`** experimental → projects 이관 ([`08c6711a`](https://github.com/bluetape4k/bluetape4k-projects/commit/08c6711a))
  - `ExposedJdbcRepository<E, ID>`: PartTree 쿼리 자동 생성, QBE(Query By Example), Pageable/Sort 지원
  - `SimpleExposedJdbcRepository`: `findAll`, `findById`, `save`, `saveAll`, `deleteById`, `count`, `exists`
  - `ExposedQueryCreator`: 메서드명 기반 WHERE 절 자동 생성 (`findByName`, `findByPriceLessThan` 등)
  - `@EnableExposedJdbcRepositories`: Auto-Configuration 진입점
- **`bluetape4k-spring-boot4-exposed-jdbc`**: Spring Boot 4 BOM(`platform()`) 적용 동일 기능 제공

- **`bluetape4k-spring-boot3-exposed-r2dbc`** experimental → projects 이관 ([`08c6711a`](https://github.com/bluetape4k/bluetape4k-projects/commit/08c6711a))
  - `ExposedR2dbcRepository<T, ID>`: suspend CRUD (`findAll`, `findByIdOrNull`, `save`, `deleteById`), Flow 지원
  - `SimpleExposedR2dbcRepository`: `toDomain`, `toPersistValues`, `extractId` 오버라이드 패턴
  - `@EnableExposedR2dbcRepositories`: Auto-Configuration 진입점
- **`bluetape4k-spring-boot4-exposed-r2dbc`**: Spring Boot 4 BOM 적용 동일 기능 제공

#### spring-boot3/4 — Exposed Spring Data 데모 앱 추가

- **`bluetape4k-spring-boot3-exposed-jdbc-demo`** / **`bluetape4k-spring-boot4-exposed-jdbc-demo`** ([`3b3b2729`](https://github.com/bluetape4k/bluetape4k-projects/commit/3b3b2729))
  - Exposed DAO + Spring Data JDBC + Spring MVC CRUD 데모 (H2 in-memory, 검색 API 포함)
- **`bluetape4k-spring-boot3-exposed-r2dbc-demo`** / **`bluetape4k-spring-boot4-exposed-r2dbc-demo`** ([`3b3b2729`](https://github.com/bluetape4k/bluetape4k-projects/commit/3b3b2729))
  - Exposed R2DBC + suspend Repository + Spring WebFlux CRUD 데모 (H2 R2DBC in-memory)

#### spring-boot3/4 — Hibernate Lettuce NearCache Auto-Configuration 이관

- **`bluetape4k-spring-boot3-hibernate-lettuce`** experimental → projects 이관 ([`1f0eae55`](https://github.com/bluetape4k/bluetape4k-projects/commit/1f0eae55))
  - `LettuceNearCacheHibernateAutoConfiguration`: YAML 프로퍼티 → `HibernatePropertiesCustomizer` 자동 변환
  - `LettuceNearCacheSpringProperties`: `bluetape4k.cache.lettuce-near.*` 바인딩 — codec, useResp3, local(Caffeine), redisTtl(region별 오버라이드)
  - `LettuceNearCacheMetricsAutoConfiguration`: Micrometer Gauge — `lettuce.nearcache.active.regions`, `lettuce.nearcache.total.local.size`
  - `LettuceNearCacheActuatorAutoConfiguration`: `GET /actuator/nearcache`, `GET /actuator/nearcache/{region}` 엔드포인트
  - 13개 테스트 케이스 전체 통과 (ApplicationContextRunner 단위 + Testcontainers Redis 통합)
- **`bluetape4k-spring-boot4-hibernate-lettuce`**: Spring Boot 4 BOM 적용 (HibernatePropertiesCustomizer 패키지 `org.springframework.boot.hibernate.autoconfigure`로 변경) ([`93d9d10e`](https://github.com/bluetape4k/bluetape4k-projects/commit/93d9d10e))

#### spring-boot3/4 — Hibernate Lettuce NearCache 데모 앱 추가

- **`bluetape4k-spring-boot3-hibernate-lettuce-demo`** / **`bluetape4k-spring-boot4-hibernate-lettuce-demo`** ([`0c85c9e5`](https://github.com/bluetape4k/bluetape4k-projects/commit/0c85c9e5), [`1ebdaa3c`](https://github.com/bluetape4k/bluetape4k-projects/commit/1ebdaa3c))
  - `Product` JPA 엔티티 (`@Cacheable`, `@Cache(NONSTRICT_READ_WRITE)`) + Spring Data JPA
  - `ProductController`: CRUD REST API (`/api/products`)
  - `CacheController`: L1 캐시 통계 조회/evict API (`/api/cache/stats`, `/api/cache/evict`)
  - 6개 통합 테스트 (Testcontainers Redis + H2)

#### data/hibernate-cache-lettuce — Hibernate 2nd Level Cache + Lettuce NearCache 신규 추가

- **`bluetape4k-hibernate-cache-lettuce`** experimental → projects 이관 ([`de7cf96d`](https://github.com/bluetape4k/bluetape4k-projects/commit/de7cf96d))
  - `LettuceNearCacheRegionFactory`: `RegionFactoryTemplate` 상속, Redis 클라이언트/코덱 초기화, region별 `StorageAccess` 생성
  - `LettuceNearCacheStorageAccess`: `DomainDataStorageAccess` 구현, Caffeine(L1) + Redis(L2) 2-tier 캐시 브릿지, 복합키/NaturalId 키 정규화
  - `LettuceNearCacheProperties`: Hibernate properties 파싱, 15가지 코덱 지원(Fory/Kryo × 5가지 압축), region별 TTL 오버라이드
  - 14개 테스트 클래스, 58개 테스트 케이스 전체 통과 (Testcontainers Redis + H2)

#### data/exposed-bigquery — Google BigQuery REST API 통합 신규 추가

- **`bluetape4k-exposed-bigquery`** experimental → projects 이관 ([`d7acd494`](https://github.com/bluetape4k/bluetape4k-projects/commit/d7acd494))
  - `BigQueryContext`: Exposed DSL → H2(PostgreSQL 모드) SQL 생성 후 BigQuery REST API 실행. SELECT/INSERT/UPDATE/DELETE/DDL 지원
  - `BigQueryQueryExecutor`: `toList()`, `toListSuspending()`, `toFlow()`, 페이지네이션 자동 처리
  - `BigQueryResultRow`: Column 참조 기반 타입 안전 행 접근 (Long, BigDecimal, Instant 등)
  - `BigQueryDialect`: `PostgreSQLDialect` 상속 BigQuery 전용 다이얼렉트
  - `BigQueryEmulator`: 로컬 에뮬레이터(포트 9050) 자동 감지, 없으면 Testcontainers 자동 기동

#### data/exposed-duckdb — DuckDB JDBC 통합 신규 추가

- **`bluetape4k-exposed-duckdb`** experimental → projects 이관 ([`d7acd494`](https://github.com/bluetape4k/bluetape4k-projects/commit/d7acd494))
  - `DuckDBDialect`: `PostgreSQLDialect` 상속 DuckDB 전용 다이얼렉트 + `DuckDBDialectMetadata` (FK 제약 캐싱 no-op)
  - `DuckDBDatabase`: 인메모리/파일/읽기전용 연결 팩토리 (`object`)
  - `DuckDBConnectionWrapper`: JDBC 1.1.3 `prepareStatement` 오버로드 호환 래퍼
  - `suspendTransaction`: `Dispatchers.IO` 기반 suspend 트랜잭션 확장 함수
  - `queryFlow`: 대용량 결과셋 `Flow<T>` 스트리밍 확장 함수

#### data/exposed-postgresql — PostgreSQL 전용 Exposed 확장 신규 추가

- **`bluetape4k-exposed-postgresql`** 신규 추가 ([`06c5087f`](https://github.com/bluetape4k/bluetape4k-projects/commit/06c5087f))
  - PostGIS 공간 데이터 컬럼 타입 — `POINT`, `POLYGON` (H2 fallback 지원)
  - pgvector 벡터 검색 컬럼 타입 — `VECTOR(n)`, 유사도 검색 (`<->`, `<#>`, `<=>`)
  - TSTZRANGE 시간 범위 컬럼 타입

#### data/exposed-mysql8 — MySQL 8.0 GIS 전용 Exposed 확장 신규 추가

- **`bluetape4k-exposed-mysql8`** experimental → projects 이관 ([`5a9e32d7`](https://github.com/bluetape4k/bluetape4k-projects/commit/5a9e32d7))
  - GIS 공간 데이터 컬럼 타입 8종: `POINT`, `LINESTRING`, `POLYGON`, `MULTIPOINT`, `MULTILINESTRING`, `MULTIPOLYGON`, `GEOMETRYCOLLECTION`, `GEOMETRY`
  - JTS(Java Topology Suite) 기반 `Geometry` 컬럼 타입
  - 공간 함수: `ST_Contains`, `ST_Distance`, `ST_AsText`, `ST_GeomFromText` 등
  - MySQL Internal Format WKB 자동 변환

#### data/exposed-core — inet/phone 컬럼 타입 통합

- **`exposed-inet`, `exposed-phone`** 모듈을 `exposed-core`로 이관 ([`dd520942`](https://github.com/bluetape4k/bluetape4k-projects/commit/dd520942))
  - `inetAddress`, `cidr` 컬럼 타입 + PostgreSQL `<<` 네트워크 포함 연산자
  - `phoneNumber`, `phoneNumberString` 컬럼 타입 (libphonenumber opt-in)
  - 기존 별도 모듈 의존성 → `bluetape4k-exposed-core`로 통합

#### infra/lettuce — 확률적 자료구조 추가

- **BloomFilter / CuckooFilter**: Redis Lua 스크립트 기반 구현 (RedisBloom 서버 확장 불필요) ([`4a3d0fb9`](https://github.com/bluetape4k/bluetape4k-projects/commit/4a3d0fb9))
  - `BloomFilter<E>`: `add`, `mightContain`, `clear` — 지정 오류율·최대 항목 수 기반 비트배열 크기 자동 계산
  - `CuckooFilter<E>`: `add`, `mightContain`, `delete` 지원 — BloomFilter 대비 삭제 연산 지원
- **HyperLogLog**: PFADD/PFCOUNT/PFMERGE 래핑 ([`4a3d0fb9`](https://github.com/bluetape4k/bluetape4k-projects/commit/4a3d0fb9))
  - `HyperLogLog<E>`: `add`, `count`, `merge` — 대용량 카디널리티 근사 계산 (표준오차 ≈ 0.81%)

#### data/exposed — Auditable 감사 추적 패턴 추가

- **`exposed-core`**: `Auditable` 인터페이스 + `UserContext` (ScopedValue/ThreadLocal 듀얼 전략) + `AuditableIdTable` 베이스 테이블 추가 ([`207bcbca`](https://github.com/bluetape4k/bluetape4k-projects/commit/207bcbca))
- **`exposed-dao`**: `AuditableEntity` (`flush()` 오버라이드로 createdBy/updatedBy 자동 설정) + `AuditableEntityClass` DAO 추가 ([`207bcbca`](https://github.com/bluetape4k/bluetape4k-projects/commit/207bcbca))
- **`exposed-jdbc`**: `AuditableJdbcRepository` (`auditedUpdateById`/`auditedUpdateAll` — updatedAt/updatedBy DB CURRENT_TIMESTAMP 자동 설정) 추가 ([`207bcbca`](https://github.com/bluetape4k/bluetape4k-projects/commit/207bcbca))
- **`exposed-core/dao`**: ULID 커스텀 ID 지원 추가 (`UlidIdTable`, `UlidEntity`) ([`cd345b11`](https://github.com/bluetape4k/bluetape4k-projects/commit/cd345b11))

#### data/hibernate — Hibernate 6.6 NaturalId 확장

- **`Session`/`EntityManager`** 용 `bySimpleNaturalId`, 복합 NaturalId helper 추가 ([`5e7e7f00`](https://github.com/bluetape4k/bluetape4k-projects/commit/5e7e7f00))
- `ConcreteProxy`, embeddable inheritance 매핑 회귀 테스트 추가

#### io/tink — Redis Key Rotation 지원

- Versioned Keyset + Lettuce/Redisson 기반 Redis 키셋 저장소 추가 ([`02fe8621`](https://github.com/bluetape4k/bluetape4k-projects/commit/02fe8621))
- `TinkJsonProtoKeysetFormat` 기반 키셋 직렬화로 deprecated API 제거

#### io/http — MockWebServer 헤더 지연 헬퍼 추가

- **`enqueueBodyWithHeadersDelay`** 확장 함수 추가 — headers delay 기반 취소 테스트 안정화 ([`2a15d515`](https://github.com/bluetape4k/bluetape4k-projects/commit/2a15d515))

#### utils/idgenerators — Uuid 생성기 교체

- 테스트 코드 전반의 `TimebasedUuid` → `Uuid` 클래스 교체 완료 ([`db55831f`](https://github.com/bluetape4k/bluetape4k-projects/commit/db55831f))
  - `Uuid.V7` (EpochTimebased), `Uuid.V1` (DefaultTimebased), `Uuid.V6` (Reordered), `Uuid.V4` (Random), `Uuid.V5` (Namebased)

### 버그 수정

#### core/coroutines

- **`startCollectOn`**: upstream `launch` 의 `CancellationException` 을 error 로 변환하지 않도록 수정 ([`03c396e6`](https://github.com/bluetape4k/bluetape4k-projects/commit/03c396e6))
- **`DeferredValue.value`** / **`SuspendRingBuffer.iterator`** deprecated 처리 — blocking 계약 명확화 ([`712d7cbf`](https://github.com/bluetape4k/bluetape4k-projects/commit/712d7cbf))
- **`PublishSubject.emitError(null)`** 종료 계약 정리 ([`712d7cbf`](https://github.com/bluetape4k/bluetape4k-projects/commit/712d7cbf))
- **`firstCompleted`**: 첫 완료 기준으로 의미를 정렬하고 `firstSucceeded` 분리 ([`b9c55f5d`](https://github.com/bluetape4k/bluetape4k-projects/commit/b9c55f5d))

#### io/jackson

- **`JsonNode` 변환 로직**: `stringNode` 호출 수정 + `treeToValueOrNull()` `TreeNode` 캐스팅 명시 ([`97a8280e`](https://github.com/bluetape4k/bluetape4k-projects/commit/97a8280e))

#### io/retrofit2

- **Retry Call 재사용 버그**: 매 시도마다 `clone()` 된 Call 사용하도록 수정 ([`cbe6eeca`](https://github.com/bluetape4k/bluetape4k-projects/commit/cbe6eeca))

#### infra/resilience4j

- **Coroutine 예외 계약**: `CompletionStage recover` null cause 및 동기 예외 복구 정리, `CancellationException` 전파 보장 ([`d2b32b60`](https://github.com/bluetape4k/bluetape4k-projects/commit/d2b32b60))

#### infra/bucket4j

- **`RateLimitResult`**: 음수 값 불변식 추가 + error 결과 진단 메시지 보존 강화 ([`62b3d39d`](https://github.com/bluetape4k/bluetape4k-projects/commit/62b3d39d))

#### infra/kafka

- **`SuspendKafkaConsumerTemplate`**: subscribe/assign/commit/seek 관리 기능 추가, 종료 시 `CoroutineScope` 취소 보장 ([`aedc6e44`](https://github.com/bluetape4k/bluetape4k-projects/commit/aedc6e44))

#### infra/cache

- **`NearCacheResilienceConfig`** / **`HazelcastNearCacheConfig`**: 입력 제약 추가 ([`188163b4`](https://github.com/bluetape4k/bluetape4k-projects/commit/188163b4))
- **`RedissonNearCacheConfig`**: TTL/idle 입력 제약 추가 ([`79db098f`](https://github.com/bluetape4k/bluetape4k-projects/commit/79db098f))
- **`LettuceCacheConfig`**: 생성 시점 입력 제약 검증 추가 ([`d4cbd1dd`](https://github.com/bluetape4k/bluetape4k-projects/commit/d4cbd1dd))

#### data/hibernate-cache-lettuce

- **`LettuceNearCacheProperties`**: `Serializable` 처리 + 미지원 codec 즉시 검증 ([`3a061b72`](https://github.com/bluetape4k/bluetape4k-projects/commit/3a061b72))

#### data/exposed

- **`exposed-r2dbc`**: `ON CONFLICT DO NOTHING` PostgreSQL 표준 SQL로 일반화 ([`b9c0b838`](https://github.com/bluetape4k/bluetape4k-projects/commit/b9c0b838))
- **`exposed-r2dbc`**: 페이징 계약 강화 ([`e53024c1`](https://github.com/bluetape4k/bluetape4k-projects/commit/e53024c1))
- **`exposed-jdbc`**: 배치 조회 시 쿼리 조건 보존 수정 ([`b0a73d13`](https://github.com/bluetape4k/bluetape4k-projects/commit/b0a73d13))
- **`exposed lettuce loader/writer`**: `loadAllKeys` PK 오름차순 고정 + `chunkSize` 입력 검증 추가 ([`5fb405e0`](https://github.com/bluetape4k/bluetape4k-projects/commit/5fb405e0))
- **`exposed-postgresql`**: TSTZRANGE fractional seconds 파싱 수정 ([`d7607df2`](https://github.com/bluetape4k/bluetape4k-projects/commit/d7607df2))
- **`exposed-mysql8`**: Geometry literal 경로를 표준 WKB 기반으로 수정 ([`d7607df2`](https://github.com/bluetape4k/bluetape4k-projects/commit/d7607df2))

#### utils/geo

- **`GeoHashCircleQuery`**: 음수 반경 즉시 거부 검증 추가 ([`a4d555cc`](https://github.com/bluetape4k/bluetape4k-projects/commit/a4d555cc))

#### utils/idgenerators

- **UUID 시퀀스 API**: Base62 시퀀스 `size` 검증 일관성 정렬 ([`17f509b8`](https://github.com/bluetape4k/bluetape4k-projects/commit/17f509b8))

### 변경

#### 의존성 버전 업데이트

- `vertx`: 4.5.25 → 4.5.26
- `aws2`: 2.42.15 → 2.42.23
- `aws2_crt`: 0.43.8 → 0.44.0
- `aws_kotlin`: 1.6.18 → 1.6.46
- `aws_smithy_kotlin`: 1.6.2 → 1.6.7
([`42600939`](https://github.com/bluetape4k/bluetape4k-projects/commit/42600939))

#### infra/redisson

- **`RedissonCodecs`** deprecated 객체 제거 ([`52d84d11`](https://github.com/bluetape4k/bluetape4k-projects/commit/52d84d11))

---

## [1.5.0-Beta2] - 2026-03-21

### 추가

#### utils/idgenerators — ULID 통합

- **`bluetape4k-ulid` 실험 모듈 → `bluetape4k-idgenerators`에 통합** ([`a40a3392`](https://github.com/bluetape4k/bluetape4k-projects/commit/a40a3392))
  - `ULID` interface + `ULIDFactory` / `ULIDMonotonic` / `ULIDStatefulMonotonic` 구현체 마이그레이션 (`io.bluetape4k.ulid` → `io.bluetape4k.idgenerators.ulid`)
  - `UlidGenerator`: `ULID.StatefulMonotonic` 기반 `IdGenerator<String>` 어댑터 추가
  - `JavaUUIDSupport` / `KotlinUuidSupport` 확장 함수 포함
  - 동시성 테스트 추가: `MultithreadingTester`, `StructuredTaskScopeTester`, `SuspendedJobTester`

#### utils/idgenerators — Ksuid/Snowflake 어댑터

- **`KsuidGenerator`**: `Ksuid.Generator` 전략을 주입받는 `IdGenerator<String>` 어댑터 추가 ([`694a8340`](https://github.com/bluetape4k/bluetape4k-projects/commit/694a8340))
- **`SnowflakeGenerator`**: `Snowflake` 구현체를 주입받는 `IdGenerator<Long>` 어댑터 추가 ([`694a8340`](https://github.com/bluetape4k/bluetape4k-projects/commit/694a8340))
- **`Snowflakers.default(machineId)`** / **`Snowflakers.global()`** 팩토리 함수 추가 ([`694a8340`](https://github.com/bluetape4k/bluetape4k-projects/commit/694a8340))

### 변경

#### utils/idgenerators — ID 생성기 API 통일 (Uuid 패턴)

UUID, KSUID를 `object Uuid { interface Generator; object V1..V7 }` 패턴으로 통일 ([`945b7444`](https://github.com/bluetape4k/bluetape4k-projects/commit/945b7444), [`694a8340`](https://github.com/bluetape4k/bluetape4k-projects/commit/694a8340))

- **`object Uuid`**: `Uuid.Generator` interface + `Uuid.V1`/`V4`/`V5`/`V6`/`V7` nested objects
  - `Uuid.random(random)` — 커스텀 Random V4 생성기
  - `Uuid.epochRandom(random)` — 커스텀 Random V7 생성기
  - `Uuid.namebased(name)` — 결정론적 V5 생성기
  - 인코딩 `Url62.encode()` 로 통일 (`nextBase62()`, `nextBase62s(size)`)
- **`object Ksuid`**: `Ksuid.Generator` interface + `Ksuid.Seconds`(초 기반) / `Ksuid.Millis`(밀리초 기반) nested objects
- **`UuidGenerator(generator: Uuid.Generator = Uuid.V7)`**: `IdGenerator<UUID>` 어댑터
- 기존 `TimebasedUuidGenerator`, `RandomUuidGenerator`, `NamebasedUuidGenerator` → `@Deprecated(WARNING)` + `ReplaceWith` 유지
- 기존 `KsuidMillis` → `@Deprecated(WARNING)` + `Ksuid.Millis` 위임으로 하위 호환 유지

#### 마이그레이션 — deprecated 사용처 신규 API로 교체

`TimebasedUuid.Epoch` → `Uuid.V7`, `KsuidMillis` → `Ksuid.Millis` 교체 완료 ([`7163e35e`](https://github.com/bluetape4k/bluetape4k-projects/commit/7163e35e), [`4d9b712c`](https://github.com/bluetape4k/bluetape4k-projects/commit/4d9b712c))

- `spring-boot3/4/StopWatchSupport`, `utils/jwt/KeyChain`, `examples/coroutines-demo`
- `aws/aws/DynamoDbEntity` (`TimebasedUuidGenerator` → `Uuid.V7.nextBase62()`)
- `data/exposed-core/ColumnExtensions`, `data/hibernate`, `data/exposed-jdbc/r2dbc` 테스트 인프라
- `infra/cache-core` 테스트

---

### 추가 (Beta1)

#### spring-boot4 — Spring Boot 4.x 전용 모듈 신규 추가

- **`bluetape4k-spring-boot4-core`**: WebFlux/RestClient Coroutines DSL (`suspendGet`, `suspendPost`, `suspendPut`, `suspendPatch`, `suspendDelete`), Jackson 2 ObjectMapper 커스터마이저, Retrofit2 통합, WebClient/WebTestClient 확장
- **`bluetape4k-spring-boot4-data-redis`**: Spring Data Redis 고성능 직렬화 (`RedisBinarySerializer`, `RedisCompressSerializer`, `redisSerializationContext {}` DSL)
- **`bluetape4k-spring-boot4-r2dbc`**: Spring Data R2DBC 코루틴 확장 (`XyzSuspending` 패턴)
- **`bluetape4k-spring-boot4-mongodb`**: Spring Data MongoDB Reactive 코루틴 확장, Criteria/Query/Update infix DSL
- **`bluetape4k-spring-boot4-cassandra`**: Spring Data Cassandra 코루틴 확장
- **`bluetape4k-spring-boot4-cassandra-demo`**: Cassandra + Spring Data Cassandra 종합 예제

> Spring Boot 4 BOM은 `implementation(platform(...))` 방식으로 적용 (`dependencyManagement { imports }` 방식은 KGP 2.3.x와 충돌)

### 변경

#### spring-boot3, spring-boot4 — Deprecated 함수 제거

- `spring-boot3/r2dbc`, `spring-boot4/r2dbc`: `suspend*` 접두사 deprecated 래퍼 함수 제거 (총 18개)
  - 제거: `suspendFindOneById`, `suspendSelectOne`, `suspendInsert`, `suspendUpdate`, `suspendDelete`, `suspendCount`, `suspendExists` 등
- `spring-boot3/cassandra`, `spring-boot4/cassandra`: `suspend*`/`co*` 접두사 deprecated 래퍼 함수 제거 (총 130개 이상)
  - 제거: `suspendQuery`, `coQuery`, `suspendExecute`, `suspendSelectOne`, `suspendInsert`, `suspendUpdate`, `suspendDelete` 등
  - 사용처 모두 `XyzSuspending` 형식으로 교체 완료

### 버그 수정

- `gradle.properties`에서 deprecated `kotlin.incremental.useClasspathSnapshot=false` 속성 제거 (KGP 2.3.x에서 불필요)



#### infra/cache-core — JCache 기반 NearCache

- **`NearJCache<K, V>`**: Caffeine front + JCache back 2-Tier 동기 NearCache (`JCache<K,V>` 위임) ([
  `0a09c19d`](https://github.com/bluetape4k/bluetape4k-projects/commit/0a09c19d))
- **`SuspendNearJCache<K, V>`**: Caffeine front + SuspendJCache back 코루틴 NearCache ([
  `0a09c19d`](https://github.com/bluetape4k/bluetape4k-projects/commit/0a09c19d))
- **`NearJCacheConfig<K, V>`** + **`NearJCacheConfigBuilder`** + **`nearJCacheConfig {}`** DSL ([
  `b19b48b9`](https://github.com/bluetape4k/bluetape4k-projects/commit/b19b48b9))
- `AbstractNearCacheOperationsTest` / `AbstractSuspendNearCacheOperationsTest` 동시성 테스트 추가 ([
  `a4c0bf14`](https://github.com/bluetape4k/bluetape4k-projects/commit/a4c0bf14))
- `ResilientNearCacheDecorator` 단위 테스트 추가 ([
  `054be42a`](https://github.com/bluetape4k/bluetape4k-projects/commit/054be42a))

#### infra/cache-lettuce — 팩토리 확장

- **`LettuceCaches.suspendJCache()`**: `LettuceSuspendJCache<V>` 팩토리 ([
  `0b0ebbf6`](https://github.com/bluetape4k/bluetape4k-projects/commit/0b0ebbf6))
- **`LettuceCaches.nearJCache()`**: DSL/Config 오버로드로 `NearJCache<K,V>` 생성 ([
  `0b0ebbf6`](https://github.com/bluetape4k/bluetape4k-projects/commit/0b0ebbf6))
- **`LettuceCaches.suspendNearJCache()`**: DSL/Config 오버로드로 `SuspendNearJCache<K,V>` 생성 ([
  `0b0ebbf6`](https://github.com/bluetape4k/bluetape4k-projects/commit/0b0ebbf6))

#### README 최신화

- 통합 모듈별 README.md 신규 작성: `spring/boot3`, `vertx`, `aws`, `aws-kotlin`, `utils/geo`
- `io/jackson2`, `io/jackson3` — 바이너리(CBOR, Ion, Smile, Avro, Protobuf) 및 텍스트(YAML, CSV, TOML, Properties) 포맷 지원 섹션 추가

### 변경

#### 모듈 리네이밍

- **`bluetape4k-jackson` → `bluetape4k-jackson2`** (디렉토리: `io/jackson` → `io/jackson2`)
  — `bluetape4k-jackson3`과의 버전 대칭을 위한 명시적 리네이밍
- **`bluetape4k-exposed-jackson` → `bluetape4k-exposed-jackson2`** (디렉토리: `data/exposed-jackson` → `data/exposed-jackson2`)

#### 모듈 통합 — io

- **`bluetape4k-jackson2`**: 구 `bluetape4k-jackson-binary`(CBOR, Ion, Smile, Avro, Protobuf) + `bluetape4k-jackson-text`(YAML, CSV, TOML, Properties) 통합 ([`9ca9b975`](https://github.com/bluetape4k/bluetape4k-projects/commit/9ca9b975), [`35d32eb0`](https://github.com/bluetape4k/bluetape4k-projects/commit/35d32eb0))
- **`bluetape4k-jackson3`**: 구 `bluetape4k-jackson3-binary` + `bluetape4k-jackson3-text` 통합 ([`b3415a0f`](https://github.com/bluetape4k/bluetape4k-projects/commit/b3415a0f))

#### 모듈 통합 — utils

- **`bluetape4k-geo`**: 구 `bluetape4k-geocode`(Bing/Google) + `bluetape4k-geohash` + `bluetape4k-geoip2`(MaxMind) 통합 ([`84553efe`](https://github.com/bluetape4k/bluetape4k-projects/commit/84553efe))

#### 모듈 통합 — spring

- **`bluetape4k-spring-boot3`** (`spring/boot3`): 구 `spring/core` + `spring/webflux` + `spring/retrofit2` + `spring/tests` + `spring/jpa` 통합 ([`9f0b5fa2`](https://github.com/bluetape4k/bluetape4k-projects/commit/9f0b5fa2))

#### 모듈 통합 — vertx

- **`bluetape4k-vertx`**: 구 `vertx/core` + `vertx/sqlclient` + `vertx/resilience4j` 통합 ([`a0ba94ad`](https://github.com/bluetape4k/bluetape4k-projects/commit/a0ba94ad))

#### 모듈 통합 — aws

- **`bluetape4k-aws`**: 구 `aws/core`, `aws/dynamodb`, `aws/s3`, `aws/ses`, `aws/sns`, `aws/sqs`, `aws/kms`, `aws/cloudwatch`, `aws/kinesis`, `aws/sts` 통합 (22개 → 2개) ([`f2c36d53`](https://github.com/bluetape4k/bluetape4k-projects/commit/f2c36d53))
- **`bluetape4k-aws-kotlin`**: 구 `aws-kotlin/core`, `aws-kotlin/dynamodb`, `aws-kotlin/s3`, `aws-kotlin/ses`, `aws-kotlin/sesv2`, `aws-kotlin/sns`, `aws-kotlin/sqs`, `aws-kotlin/kms`, `aws-kotlin/cloudwatch`, `aws-kotlin/kinesis`, `aws-kotlin/sts` 통합 ([`f2c36d53`](https://github.com/bluetape4k/bluetape4k-projects/commit/f2c36d53))

#### infra/cache — 일관성 리팩토링

- **`LettuceBinaryCodec` 통일**: 팩토리 파라미터의 `BinarySerializer` → `LettuceBinaryCodec<V>` 교체 ([
  `598c88c0`](https://github.com/bluetape4k/bluetape4k-projects/commit/598c88c0))
- **`LettuceSuspendCacheManager`**: 미사용 파라미터 실제 활용으로 개선 ([
  `495f5330`](https://github.com/bluetape4k/bluetape4k-projects/commit/495f5330))
- **`RedissonCaches`**: 팩토리 네이밍 통일 ([`a10df979`](https://github.com/bluetape4k/bluetape4k-projects/commit/a10df979))
- **`HazelcastCaches.nearJCache/suspendNearJCache`**: 파라미터 2개로 축소 + DSL 지원 ([
  `7f7cdb52`](https://github.com/bluetape4k/bluetape4k-projects/commit/7f7cdb52))
- `JCache NearCache`를 `nearcache.jcache` 서브패키지로 이동 ([
  `f405197b`](https://github.com/bluetape4k/bluetape4k-projects/commit/f405197b))

### 사용 중단

#### io/crypto

- **`bluetape4k-crypto`**: Jasypt 기반 암호화 모듈 Deprecated — `bluetape4k-tink` (Google Tink AEAD)로 대체 ([
  `38a05c26`](https://github.com/bluetape4k/bluetape4k-projects/commit/38a05c26))

#### io/okio

- **Cipher/Jasypt Sink/Source**: `io/okio` 모듈에서 cipher 및 jasypt 관련 클래스 제거 — `io/tink`의 `TinkEncryptSink`/
  `TinkDecryptSource` 사용 권장 ([`27edccc5`](https://github.com/bluetape4k/bluetape4k-projects/commit/27edccc5))

#### utils-deprecated

- **`ahocorasick`**: `utils/` → `utils-deprecated/` 이동, 빌드 제외 ([
  `2cdfacf4`](https://github.com/bluetape4k/bluetape4k-projects/commit/2cdfacf4))
- **`lingua`**: `utils/` → `utils-deprecated/` 이동, 빌드 제외 ([
  `2cdfacf4`](https://github.com/bluetape4k/bluetape4k-projects/commit/2cdfacf4))
- **`naivebayes`**: `utils/` → `utils-deprecated/` 이동, 빌드 제외 ([
  `2cdfacf4`](https://github.com/bluetape4k/bluetape4k-projects/commit/2cdfacf4))
- **`mutiny-examples`**: 예제성 모듈 → `utils-deprecated/` 이동, 빌드 제외 ([
  `2cdfacf4`](https://github.com/bluetape4k/bluetape4k-projects/commit/2cdfacf4))

### 제거

- 구 서브모듈 소스 파일 정리 (`jackson-binary/text`, `jackson3-binary/text`, `geocode`, `geohash`, `geoip2`, `vertx/core`, `vertx/sqlclient`, `vertx/resilience4j`, aws 개별 서브모듈) ([`c7fb930c`](https://github.com/bluetape4k/bluetape4k-projects/commit/c7fb930c))
- **`TiDBServer`**: 테스트 인프라에서 TiDB Testcontainers 지원 제거 ([
  `bf617426`](https://github.com/bluetape4k/bluetape4k-projects/commit/bf617426))
- **예제성 모듈 제거**: 사용 빈도 낮은 예제 모듈 빌드에서 제외 (`utils-deprecated/`, `x-obsoleted/` 이동) ([
  `2cdfacf4`](https://github.com/bluetape4k/bluetape4k-projects/commit/2cdfacf4))
- **`bloomfilter`**: 사용 빈도 낮아 `x-obsoleted/bloomfilter`로 이동 ([
  `8b30555c`](https://github.com/bluetape4k/bluetape4k-projects/commit/8b30555c))
- **`captcha`**: 사용 빈도 낮아 `x-obsoleted/captcha`로 이동 ([
  `8b30555c`](https://github.com/bluetape4k/bluetape4k-projects/commit/8b30555c))
- **`logback-kafka`**: 사용 빈도 낮아 `x-obsoleted/logback-kafka`로 이동 ([
  `8b30555c`](https://github.com/bluetape4k/bluetape4k-projects/commit/8b30555c))
- **`nats`**: 사용 빈도 낮아 `x-obsoleted/nats`로 이동
- **`javers`**: 사용 빈도 낮아 `x-obsoleted/javers`로 이동
- **`tokenizer`**: 사용 빈도 낮아 `x-obsoleted/tokenizer`로 이동

### 버그 수정

#### utils/javatimes

- `MinPeriodTime` / `MaxPeriodTime` import 누락 수정 ([`1962525d`](https://github.com/bluetape4k/bluetape4k-projects/commit/1962525d))

#### infra/kafka

- `StringKafkaCodec` deserializer 인코딩 키 버그 수정 ([`ec7d0d99`](https://github.com/bluetape4k/bluetape4k-projects/commit/ec7d0d99))

#### data/cassandra

- `CqlDuration` nano 파트 변환 버그 수정 ([`e13d043e`](https://github.com/bluetape4k/bluetape4k-projects/commit/e13d043e))

#### utils/geo

- `bluetape4k-geo` 소스 디렉토리 경로 수정 ([`873e64e3`](https://github.com/bluetape4k/bluetape4k-projects/commit/873e64e3))

### Chores

- 전 모듈 코드 리뷰: KDoc 보강, `!!` 남용 패턴 개선, `requireNotNull` 중복 제거 (javatimes, geoip2, geohash, logback-kafka, math, naivebayes, vertx, spring-core, aws-kotlin 등)
- CLAUDE.md 모듈 구조 섹션 업데이트 (모듈 통합 반영) ([`4d111851`](https://github.com/bluetape4k/bluetape4k-projects/commit/4d111851))

---

## [1.4.0] - 2026-03-12

> **Full diff**: [`1.3.0...1.4.0`](https://github.com/bluetape4k/bluetape4k-projects/compare/1.3.0...1.4.0)

### 추가

#### infra/lettuce

- **`LettuceIntCodec`**: Int 값을 4바이트 big-endian으로 직렬화하는 `RedisCodec<String, Int>` (Redisson `IntegerCodec`과 바이너리 호환) ([`1277dbf`](https://github.com/bluetape4k/bluetape4k-projects/commit/1277dbfc))
- **`LettuceLongCodec`**: Long 값을 8바이트 big-endian으로 직렬화하는 `RedisCodec<String, Long>` (Redisson `LongCodec`과 바이너리 호환) ([`1277dbf`](https://github.com/bluetape4k/bluetape4k-projects/commit/1277dbfc))
- **`LettuceLeaderElection`** / **`LettuceSuspendLeaderElection`**: 분산 리더 선출 ([`17063567`](https://github.com/bluetape4k/bluetape4k-projects/commit/17063567))
- **`LettuceLeaderGroupElection`** / **`LettuceSuspendLeaderGroupElection`**: 분산 그룹 리더 선출 ([`17063567`](https://github.com/bluetape4k/bluetape4k-projects/commit/17063567))
- **`LeaderElectionOptions`** / **`LeaderGroupElectionOptions`**: `bluetape4k-leaders` 모듈 옵션 클래스 ([`5a026a2`](https://github.com/bluetape4k/bluetape4k-projects/commit/5a026a2a))
- Lettuce cache contracts 강화 및 Redis 8 테스트 추가 ([`19339945`](https://github.com/bluetape4k/bluetape4k-projects/commit/19339945))

#### infra/cache-lettuce

- **`LettuceMemoizer<K, V>`**: `LettuceMap<V>` 기반 동기 메모이제이션 (`Memoizer<K,V>` 인터페이스) ([`6b2b1aa`](https://github.com/bluetape4k/bluetape4k-projects/commit/6b2b1aa6))
- **`LettuceAsyncMemoizer<K, V>`**: `LettuceMap<V>` 기반 비동기 메모이제이션 (`AsyncMemoizer<K,V>` 인터페이스) ([`6b2b1aa`](https://github.com/bluetape4k/bluetape4k-projects/commit/6b2b1aa6))
- **`LettuceSuspendMemoizer<K, V>`**: `LettuceMap<V>` 기반 suspend 메모이제이션 (`SuspendMemoizer<K,V>` 인터페이스) ([`6b2b1aa`](https://github.com/bluetape4k/bluetape4k-projects/commit/6b2b1aa6))

#### infra/redisson

- **`RedissonMemoizer`** / **`AsyncRedissonMemoizer`** / **`RedissonSuspendMemoizer`**: `Memoizer<K,V>` 인터페이스 구현체 추가 ([`a6baef8`](https://github.com/bluetape4k/bluetape4k-projects/commit/a6baef84))

#### cache-core (testFixtures)

- **`AbstractMemoizerTest`** / **`AbstractAsyncMemoizerTest`** / **`AbstractSuspendMemoizerTest`**: Memoizer 공통 테스트 기반 클래스 ([`384311a`](https://github.com/bluetape4k/bluetape4k-projects/commit/384311a1))

#### cache-hazelcast / cache-ignite

- `HazelcastMemoizer`, `IgniteMemoizer` 등 `Memoizer<K,V>` 인터페이스 구현 추가 ([`384311a`](https://github.com/bluetape4k/bluetape4k-projects/commit/384311a1))
- cache 모듈별 **Factory object** 추가 및 JCache SPI 정리 ([`5c7ec82`](https://github.com/bluetape4k/bluetape4k-projects/commit/5c7ec829))

#### io/protobuf (신규 모듈)

- `io/grpc`에서 Protobuf 유틸리티 분리 → `io/protobuf` 독립 모듈 ([`63abe48`](https://github.com/bluetape4k/bluetape4k-projects/commit/63abe486))

#### io/okio (신규 모듈)

- `io/io` 모듈의 okio 패키지 → `io/okio` 독립 모듈로 분리 ([`5b92c2d`](https://github.com/bluetape4k/bluetape4k-projects/commit/5b92c2dd))

### 변경

#### infra/lettuce

- **분산 Primitive 클래스명 변경** (`Redis*` → `Lettuce*`): `RedisMap` → `LettuceMap`, `RedisSuspendMap` → `LettuceSuspendMap`, `RedisAtomicLong` → `LettuceAtomicLong`, `RedisSemaphore` → `LettuceSemaphore`, `RedisLock` → `LettuceLock` 등 ([`92625766`](https://github.com/bluetape4k/bluetape4k-projects/commit/92625766))
- **`LettuceMap<V>`**: `syncCommands` 접근자 `protected` 변경, `putTtl` / `putAllTtl` 메서드 추가 ([`5949f7a`](https://github.com/bluetape4k/bluetape4k-projects/commit/5949f7a4))
- Memoizer 기능: `infra/lettuce` → `infra/cache-lettuce` 이동, `LettuceMemoizer<K:Any, V:Any>` Generic화 ([`6b2b1aa`](https://github.com/bluetape4k/bluetape4k-projects/commit/6b2b1aa6))
- 분산 Primitive 리팩토링 및 동시성 테스트 강화 ([`5949f7a`](https://github.com/bluetape4k/bluetape4k-projects/commit/5949f7a4))

#### infra/redis (모듈 분리)

- `bluetape4k-redis` 단일 모듈 → `lettuce` + `redisson` + `spring-data-redis` 3개 모듈로 분리 ([`953321b`](https://github.com/bluetape4k/bluetape4k-projects/commit/953321bf))
- `awaitSuspending()`: 자체 구현 → `kotlinx.coroutines.future.await`로 대체 ([`221c6d5`](https://github.com/bluetape4k/bluetape4k-projects/commit/221c6d51))

#### utils/leader

- leader local election flows 단순화 (불필요한 중간 state 제거) ([`5ad9477`](https://github.com/bluetape4k/bluetape4k-projects/commit/5ad9477c))
- `LeaderElectionOptions` / `LeaderGroupElectionOptions` 옵션 클래스 lettuce/redisson 모듈에 적용 ([`647ed27`](https://github.com/bluetape4k/bluetape4k-projects/commit/647ed272))

#### bluetape4k-core

- 핵심 유틸리티 코드 단순화 리팩토링 ([`0c5fa93`](https://github.com/bluetape4k/bluetape4k-projects/commit/0c5fa939))

#### infra/cache-core

- **`SuspendNearCache.clear()`**: front/back cache 모두 clear 완료 후 info 로그 추가 ([`db4d25b`](https://github.com/bluetape4k/bluetape4k-projects/commit/db4d25b8))

#### infra/cache-lettuce

- **`ResilientLettuceSuspendNearCacheTest`**: write-behind 동기화 timeout 3초 → 5초로 증가 (테스트 안정성 개선) ([`db4d25b`](https://github.com/bluetape4k/bluetape4k-projects/commit/db4d25b8))

#### infra/cache-redisson

- **`RedisSuspendNearCacheTest`**: Redisson `DEFAULT_EXPIRY_CHECK_PERIOD`(30s)를 고려한 clearAll timeout 30→40초 조정, `untilSuspending`에 `atMost` 명시 ([`db4d25b`](https://github.com/bluetape4k/bluetape4k-projects/commit/db4d25b8))

#### infra/nats

- **`ServerPoolExample`**: `@TestInstance(PER_CLASS)` + `@BeforeAll`/`@AfterAll` 방식으로 NATS 서버 관리 개선, 순차 기동으로 Docker 레이스 컨디션 방지 ([`db4d25b`](https://github.com/bluetape4k/bluetape4k-projects/commit/db4d25b8))

### 제거

#### infra/cache-ignite2

- **`cache-ignite2` 모듈 완전 제거**: cache umbrella에서 ignite2 의존성 삭제, 모듈 소스 및 테스트 전체 삭제 ([`4972b98`](https://github.com/bluetape4k/bluetape4k-projects/commit/4972b985))
  - Apache Ignite 2.x 지원 종료 (Ignite 3.x `cache-ignite`로 대체)

#### examples

- vertx 관련 예제 제거 (미사용) ([`fa64ee3`](https://github.com/bluetape4k/bluetape4k-projects/commit/fa64ee3c))

### 버그 수정

#### infra/lettuce

- **`LettuceIntCodec` / `LettuceLongCodec`**: `decodeValue`에서 absolute read → `bytes.duplicate()` 방식으로 수정 (caller position 불변) ([`d59db75`](https://github.com/bluetape4k/bluetape4k-projects/commit/d59db750))
- **`LettuceJCaching`**: 기본값 `localhost:6379` 에 자동 연결되는 문제 수정 ([`7074c27`](https://github.com/bluetape4k/bluetape4k-projects/commit/7074c27c))

#### infra/cache-lettuce

- **`LettuceAsyncMemoizer`**: `thenApply` 내부 blocking sync 호출 → `thenCompose` + `getAsync()`로 교체 ([`d59db75`](https://github.com/bluetape4k/bluetape4k-projects/commit/d59db750))
- **`LettuceAsyncMemoizer.clear()`**: dangling future 방지를 위한 `inFlight.clear()` 제거 ([`d59db75`](https://github.com/bluetape4k/bluetape4k-projects/commit/d59db750))
- **`ResilientLettuceSuspendNearCache.close()`**: 채널을 먼저 닫고 `consumerJob.join()`으로 write-behind 커맨드 소진 대기 후 `scope.cancel()`하도록 종료 순서 개선 (커맨드 유실 방지) ([`db4d25b`](https://github.com/bluetape4k/bluetape4k-projects/commit/db4d25b8))
- `LettuceNearCache` / `RedissonNearCache` 기본 코덱을 LZ4 + Fory로 지정 ([`ee5de36`](https://github.com/bluetape4k/bluetape4k-projects/commit/ee5de362))
- Write-behind `DEFAULT_BATCH_SIZE` 변경 (100 → 500) ([`52320804`](https://github.com/bluetape4k/bluetape4k-projects/commit/52320804))

#### infra/cache-hazelcast

- **`HazelcastJCaching`**: 기본 포트(5701)에 무한 재시도하는 문제 수정 ([`ee63b31`](https://github.com/bluetape4k/bluetape4k-projects/commit/ee63b317))

#### infra/cache-ignite

- **`IgniteAsyncMemoizer`**: 비동기 API(`*Async()`)로 개선하여 ARM64 타임아웃 문제 해결 ([`3d96439`](https://github.com/bluetape4k/bluetape4k-projects/commit/3d96439e))
- `untilSuspending` 의 hang 방지 및 timeout 전파 수정 (root cause 보존) ([`12766771`](https://github.com/bluetape4k/bluetape4k-projects/commit/12766771))
- redisson 비동기 near cache 테스트를 `runSuspendIO`로 전환 ([`12766771`](https://github.com/bluetape4k/bluetape4k-projects/commit/12766771))
- ignite 동적 cache readiness 회귀 테스트 추가 ([`12766771`](https://github.com/bluetape4k/bluetape4k-projects/commit/12766771))

#### infra/cache-redisson

- **`RedissonSuspendCache`**: 모든 `*Async()` 호출의 `awaitSuspending()` → `kotlinx.coroutines.future.await()`로 교체 ([`db4d25b`](https://github.com/bluetape4k/bluetape4k-projects/commit/db4d25b8))

#### aws-kotlin (dynamodb / s3 / sqs / sts)

- `existsTable` 전체 페이지 순회 개선, s3 `exists/putAll/getAll` 보강 ([`aa5aecc`](https://github.com/bluetape4k/bluetape4k-projects/commit/aa5aecc4))
- sqs `receive` 기본 대기시간 결함 수정, sts `durationSeconds` 계약 검증 추가 ([`1b693960`](https://github.com/bluetape4k/bluetape4k-projects/commit/1b693960))

#### testing/testcontainers

- Testcontainers 1.21.4 → 2.0.3 업그레이드 안정화 (2.x 좌표 체계 반영) ([`1aaf713`](https://github.com/bluetape4k/bluetape4k-projects/commit/1aaf7130))
- **`NatsServer`**: NATS 이미지 태그 `2.10` → `2.12` 업그레이드 ([`db4d25b`](https://github.com/bluetape4k/bluetape4k-projects/commit/db4d25b8))
- **`LocalStackServerTest`**: custom network 테스트 `@Disabled` 처리 (Ryuk 레이스 컨디션, Docker Desktop macOS 이슈) ([`db4d25b`](https://github.com/bluetape4k/bluetape4k-projects/commit/db4d25b8))

#### bluetape4k-coroutines

- Coroutines 함수 호출 버그 수정 ([`ec0570c`](https://github.com/bluetape4k/bluetape4k-projects/commit/ec0570c8))

#### testing/junit5

- **`untilSuspending`**: `coroutineScope` → `withContext(Dispatchers.IO)` 변경으로 hang 방지 ([`db4d25b`](https://github.com/bluetape4k/bluetape4k-projects/commit/db4d25b8))
- Awaitility 4.2+ 필드명 변경(`timeoutConstraint` → `waitConstraint`) 호환성 대응 ([`db4d25b`](https://github.com/bluetape4k/bluetape4k-projects/commit/db4d25b8))

#### 기타

- infra/nats: 관리 API 예외 계약 정리 ([`51ba07c`](https://github.com/bluetape4k/bluetape4k-projects/commit/51ba07c7))
- infra/bucket4j: probe 기반 잔여 토큰 계산 최적화 ([`4af6eba`](https://github.com/bluetape4k/bluetape4k-projects/commit/4af6ebac))
- infra/micrometer: Timer/Retrofit 계측 경로 회귀 보강 ([`740eab5`](https://github.com/bluetape4k/bluetape4k-projects/commit/740eab5e))
- infra/opentelemetry: Span/Coroutine helper 예외 처리 정리 ([`5c033fb`](https://github.com/bluetape4k/bluetape4k-projects/commit/5c033fb4))
- infra/resilience4j: 코드리뷰, KDoc 보강, README 최신화 ([`905554a`](https://github.com/bluetape4k/bluetape4k-projects/commit/905554a0))
- vertx/sqlclient: Transaction CancellationException 전파 보강, TupleMapper 리플렉션 캐시 도입 ([`e6a11a1`](https://github.com/bluetape4k/bluetape4k-projects/commit/e6a11a19))
- utils/tokenizer: Korean/NounTokenizer topN 검증, fallback offset 보정 최적화 ([`56aaa23`](https://github.com/bluetape4k/bluetape4k-projects/commit/56aaa23d))
- utils/javatimes: ISO nullable 포맷 정렬, 캘린더 주 동작 계약 정렬 및 범위 계약 강화 ([`ff943f5`](https://github.com/bluetape4k/bluetape4k-projects/commit/ff943f53))
- testing/junit5: 스트레스 테스터 실행 모델 개선 (대량 rounds 시 메모리 안정화) ([`3c6f1cb`](https://github.com/bluetape4k/bluetape4k-projects/commit/3c6f1cba))

### Chores

- ConsulServer Docker 이미지 `hashicorp/consul 1.20`으로 업데이트 ([`7aa5761`](https://github.com/bluetape4k/bluetape4k-projects/commit/7aa5761f))

---

## [1.3.0] - 2026-03-06

### 추가

#### io/tink (신규 모듈)

- **`bluetape4k-tink`**: Google Tink 기반 현대적 암호화 모듈
    - AEAD: AES-GCM, ChaCha20-Poly1305, XChaCha20-Poly1305
    - DAEAD: AES-SIV (결정적 암호화)
    - MAC: HMAC-SHA256/SHA512
    - `TinkEncryptSink` / `TinkDecryptSource` (Okio 스트리밍 암복호화)

#### io/jackson, io/jackson3

- Google Tink 기반 JSON 필드 암호화 지원 (`@EncryptedJsonField`)

#### data/exposed

- **`bluetape4k-exposed-tink`**: Google Tink 기반 Exposed 암호화 컬럼 (AEAD/DAEAD)
- `kotlin.uuid.Uuid` 타입 지원 (exposed-core)

#### cache-core / cache-*

- **Resilient NearCache** (write-behind + retry + graceful degradation):
  `ResilientLettuceNearCache`, `ResilientLettuceSuspendNearCache`,
  `ResilientRedissonNearCache`, `ResilientRedissonSuspendNearCache`

#### io/serialization

- **`ForyBinarySerializer` / `KryoBinarySerializer`**: 보안 모드 (`secureFory` / `secure`) 추가

### 변경

#### cache-core / cache-* (모듈 통합)

- **10개 → 5개(+umbrella)로 통합**:
    - `cache-local` → `cache-core`에 병합
    - `cache-hazelcast-near` → `cache-hazelcast`에 병합
    - `cache-ignite-near` → `cache-ignite`에 병합
    - `cache-redisson-near` → `cache-redisson`에 병합
- `JCaching`의 Redisson/Hazelcast/Ignite 객체를 각 모듈로 분리

#### data/exposed

- Exposed 암호화 컬럼: `bluetape4k-crypto` → `bluetape4k-tink` 전환
- `AbstractValueObject.equalProperties/hashCode` → `abstract`으로 변경

#### build

- Gradle 9.3.1 → 9.4.0 업그레이드
- 전역 싱글톤 `unsafeLazy` → `lazy(SYNCHRONIZED)` 일괄 변경

### 버그 수정

- 암호화 모듈에서 민감 정보 로깅 제거 (보안)
- io/avro: codec 기본값·Snappy 매핑 정합화, reflect 안정성 개선
- redis memorizer: in-flight dedup 로직 추가로 동시 호출 중복 계산 방지
- CloudWatch Logs: `"logs"` 서비스 지정 누락 수정
- while-delay 구문 → `await-untilSuspending` 전환

---

## [1.2.3] - 2026-03-03

### 추가

#### data/mongodb (신규 모듈)

- MongoDB Kotlin Coroutine Driver 기반 확장 모듈
    - `mongoClient {}` DSL, `MongoClientProvider`
    - `findFirst`, `exists`, `upsert`, `findAsFlow` 확장 함수
    - `documentOf {}` DSL, Aggregation Pipeline DSL (`pipeline {}`)

#### spring/mongodb (신규 모듈)

- Spring Data MongoDB Reactive 확장 (코루틴 기반)

#### aws / aws-kotlin

- **CloudWatch Metrics / Logs**: 메트릭 발행/조회, 로그 그룹/스트림/이벤트 (Java SDK + Kotlin SDK)
- **Kinesis**: 스트림 관리, 레코드 전송/조회 (Java SDK + Kotlin SDK)
- **STS**: GetCallerIdentity, AssumeRole, 세션 토큰 발급 (Java SDK + Kotlin SDK)

#### utils/leader

- **`LeaderGroupElection`** / **`SuspendLeaderGroupElection`**: 분산 그룹 리더 선출

#### data/exposed

- **`bluetape4k-exposed-jackson3`**: Jackson 3.x 기반 Exposed JSON 컬럼 지원

#### utils/measured

- Angle, Area, Volume, Temperature, Pressure, Storage, Frequency, Energy/Power, BinarySize, GraphicsLength 단위 추가

#### cache

- **Ignite3 NearCache JCache SPI** 구현 (CachingProvider, CacheManager)

### 변경

- KDoc 표준화 보강 (spring/aws/kafka/opentelemetry/micrometer/bucket4j/cache/redis/nats/resilience4j/jackson/feign/retrofit2 등 전 모듈)

---

## [1.2.2] - 2026-03-01

### 버그 수정

- Snapshot 배포(publish) 버그 수정

---

## [1.2.1] - 2026-02-28

### 변경

- Maven Central 배포 설정 변경

---

## [1.2.0] - 2026-02-28

### 추가

#### aws / aws-kotlin

- **`bluetape4k-aws-kms`**: AWS KMS 암호화 키 관리 (Java SDK v2)
- **`bluetape4k-aws-kotlin-kms`**: AWS KMS Kotlin SDK 확장

#### infra/cache

- **Lettuce `SuspendCache`** 구현
- **cache-redisson-near / cache-hazelcast-near / cache-ignite-near** 전용 near cache 모듈 신설
- **Hazelcast/Ignite2 `SuspendCache`** 서버 연동 구현

#### data/exposed

- **`bluetape4k-exposed-measured`**: Exposed Custom ColumnType 및 DB 방언 매트릭스 테스트
- **`bluetape4k-measured`** 코어 모듈: Units/Measure 기반 단위 조합 연산 (Length/Time/Mass)
- Measured 확장: Angle, Area, Storage, Pressure, Volume, Temperature

### 변경

- cache 모듈을 core/provider 구조로 재편:
    - `bluetape4k-cache-core` (공통 API, NearCache, SuspendCache 추상화)
    - `cache-local/redisson/hazelcast/ignite` provider 분리
- `cache-core` testFixtures 도입 (Abstract 테스트 공통 재사용)
- Virtual Threads 예제 구조화 (part1/part2/part3)

---

## [1.1.0] - 2026-02-22

### 추가

#### utils/virtualthread (신규 모듈)

- **Java 21/25 Virtual Threads** 지원 모듈 분리
    - `VirtualThreadExecutor`, `VirtualThreadDispatcher`
    - `StructuredTaskScope` API 추상화 (Jdk21/Jdk25 공용)

#### data/exposed (모듈 분리)

- `bluetape4k-exposed` → `exposed-core` + `exposed-dao` + `exposed-jdbc` 3개 모듈 분리
    - `exposed-core`: JDBC 불필요 핵심 (컬럼 타입, ID 확장, HasIdentifier, ExposedPage)
    - `exposed-dao`: DAO 엔티티 확장, 커스텀 IdTable
    - `exposed-jdbc`: JDBC Repository, SuspendedQuery, VirtualThreadTransaction
    - `exposed`: umbrella (하위 호환)

#### spring

- **WebClient** 설정 개선 및 테스트 보강
- **spring-tests**: HTTP 클라이언트 확장 함수 추가

### 변경

- `CloseableCoroutineScope` 도입 및 Scope 구현체 리팩토링
- Coroutines MDC 컨텍스트 처리 개선 (`logging` 모듈 의존성 변경)
- R2DBC 코루틴 확장 네이밍 정리
- Cassandra 코루틴 함수명 정리
- 리소스 종료(shutdown) 로직 안전성 개선

### 버그 수정

- `Ksuid`, `KsuidMillis`에서 사용하는 `BytesBase62` 버그 수정
- `javatimes` range/period 로직 및 테스트 보강
- images 스트림 유틸 개선

---

## [1.0.0] - 2026-02-03

### 추가

- **Eclipse Collections** 적용 및 컬렉션 처리 전반 최적화
- **spring-tests**: `RestClient` / `WebClient` / `WebTestClient` 확장 함수 추가

### 변경

- Atomic 관련 구조: `kotlinx.atomicfu` 기반으로 통일
- UUID 대신 Base58로 키 생성 방식 변경
- `SuspendRingBuffer` 및 Parallel 코드 개선

---

## [0.1.7] - 2026-01-26

### 변경

- `ExposedRepository.batchUpdate` → `batchUpsert`로 변경 및 기능 개선
- `kotlinx-atomicfu` → Java standard atomics로 교체
- Exposed Entity `toStringBuilder` 명칭 변경

### 버그 수정

- `TimebasedUuid` Deprecated 메시지 오타 수정

---

## [0.1.6] - 2026-01-23

### 변경

- **`KLogging` → `KLoggingChannel`** 전환 (전 모듈, 코루틴 환경 로깅 개선)
- `TimebasedUuid` 생성 방식 변경 (Reordered 사용)
- Kotlin `Enum.entries` 활용으로 변경
- `CoLeaderElection` 인터페이스 제거 (사용 중단됨)

---

## [0.1.5] - 2026-01-09

의존성 업그레이드 및 내부 안정성 개선.

---

## [0.1.4] - 2026-01-09

### 추가

#### io/jackson3 (신규 모듈)

- **`bluetape4k-jackson3`**: Jackson 3.x 기반 JSON 처리 및 확장
- **`bluetape4k-jackson3-binary`**: CBOR, Ion, Smile 포맷 직렬화
- **`bluetape4k-jackson3-text`**: CSV, Properties, YAML, TOML 포맷 지원

#### io/jackson

- **`@JsonMasker`**: JSON 필드 마스킹 직렬화 지원
- **`@JsonEncrypt`**: JSON 필드 암호화/복호화 직렬화 지원

#### data/exposed

- **`bluetape4k-exposed-jackson3`**: Jackson 3.x 기반 Exposed JSON 컬럼 지원

---

## [0.1.3] - 2025-09-27

의존성 업그레이드 및 내부 안정성 개선.

---

## [0.1.2] - 2025-09-26

### 변경

- **Fory Codec** 관련 Serializer 추가
- **Fury Serializer** Deprecated 처리 시작

---

## [0.1.0] - 2025-09-26

### 변경

- **Fury → Fory** 전체 교체 (`io.fury.*` → `org.apache.fory.*`)
- 대규모 의존성 버전 업그레이드 (Kotlin, Spring Boot, Exposed, Hibernate, Vert.x, AWS 등)
- Elasticsearch 8.18.x → 9.1.x 업그레이드
- `suspendedTransactionAsync`를 사용하여 DB 트랜잭션 처리 개선
- Spring DataBuffer 관련 확장 함수 추가

---

## [0.0.10] - 2025-06-11

### 변경

- `runSuspendTest` → `runSuspendIO` 리네이밍
- suspend 함수 리네이밍 전반 (`coXxx` → `xxxSuspending` 패턴 적용)
- 코루틴 기반 테스트 로직 개선
- Bloom Filter suspend 기반 구현 추가
- 코루틴 기반 Writer/City/Country 테스트 보강

---

## [0.0.9] - 2025-05-28

의존성 업그레이드 및 내부 안정성 개선.

---

## [0.0.8] - 2025-05-28

### 추가

- **Exposed-R2DBC 확장**: `TableExtensions`, `QueryExtensions`, `ReadableExtensions`
- `BatchInsertOnConflictDoNothing` 지원
- R2DBC 기반 Redisson 캐싱 및 테스트

### 변경

- Exposed v1.0.0-beta-2 업그레이드 및 API 마이그레이션

### 버그 수정

- `findAll()` 함수 `List<T>` 반환 수정
- `findLastOrNull()` 함수 수정

---

## [0.0.7] - 2025-05-19

의존성 업그레이드.

---

## [0.0.6] - 2025-05-19

### 변경

- **`KLogging` → `KLoggingChannel`** 전환 시작 (코루틴 환경 로깅 개선)
- Fury 0.10.2 업그레이드 (Javers 예외 해결)

---

## [0.0.5] - 2025-03-25

### 추가

- **`bluetape4k-fastjson2`**: Fastjson2 기반 직렬화 모듈
- **`bluetape4k-exposed-fastjson2`**: Exposed Fastjson2 JSON 컬럼 지원

### 버그 수정

- Pulsar, RabbitMQ, ZipKin 버전 다운그레이드 (안정성)
- Entity `equals`에 type 비교 추가
- `idEquals` 에서 backReferencedOn 관계 테이블 참조 수정

---

## [0.0.4] - 2025-03-11

### 추가

- **`bluetape4k-exposed-jasypt`**: Jasypt 기반 Exposed 암호화 컬럼 지원
- **`bluetape4k-exposed-tests`**: Exposed 공통 테스트 인프라
- **`ExposedRepository`** / **`ExposedCoroutineRepository`**: 범용 Exposed Repository 패턴 구현
- Exposed Jackson 컬럼 (`jackson`, `jacksonb`) 구현
- `KsuidMillisTable` 추가

### 변경

- Gradle 8.13, Spring Boot 3.4.3, Exposed 0.60.0 업그레이드

---

## [0.0.2] - 2024-11-28

### 추가

- **`bluetape4k-spring-r2dbc`**: Spring Data R2DBC 모듈
- **`bluetape4k-spring-tests`**: Spring 테스트 유틸리티 모듈
- **`Measurable` / `MeasurableUnit`** 인터페이스 도입 (단위 추상화 기반)
- Temperature, Angle 단위 추가

### 변경

- Kotlin 2.1.0 업그레이드
- Gradle 8.11.1 업그레이드
- Coroutines 용 Controller 정의

---

## [0.0.1] - 2024-11-22

### 추가

초기 릴리즈. 다음 모듈 포함:

- **`bluetape4k-aws-kotlin`**: AWS Kotlin SDK 기반 (core, dynamodb, s3, ses, sns, sqs)
- **`bluetape4k-logback-kafka`**: Logback Kafka Appender
- **`bluetape4k-coroutines`**: Kotlin Coroutines 유틸리티
- Examples: Cassandra, JPA+QueryDSL, Coroutines, MongoDB, Spring Webflux, Vert.x, Redisson, Mutiny, MapStruct

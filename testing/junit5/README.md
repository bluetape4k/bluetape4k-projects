# Module bluetape4k-junit5

English | [한국어](./README.ko.md)

An extension library that reduces repetitive boilerplate in JUnit 5 tests.

## Architecture

### Extension Component Overview

![Extension Component Overview diagram](../../docs/images/readme-diagrams/testing-junit5-diagram-01.png)

### Class Diagram

![JUnit5 Class Structure diagram](../../docs/images/readme-diagrams/testing-junit5-diagram-02.png)

## Key Features

- `StopwatchExtension` — measure and log test execution time
- `TempFolderExtension` — provide temp directories/files, auto-deleted after the test
- Output capture helpers — capture `System.out`/`System.err` for assertion
- Random/Faker data injection — inject fake or randomized objects into test fields/parameters
- System property helpers — set properties before a test and restore them after
- Awaitility + coroutine helpers — `suspendUntil` / `awaitSuspending` / `untilAssertedSuspending`
- Coroutine cancellation contracts — verify propagation, waiter cleanup, and resource cancellation
- HTTP observability conformance — verify stable routes, classifications, correlation, and sensitive-data exclusion
- Stress-testing utilities — `MultithreadingTester`, `SuspendedJobTester`, `StructuredTaskScopeTester`
- Parameter-source extensions — `FieldSource` for parameterized tests
- Mermaid-based reporting — Gantt timeline of test execution

## Usage Examples

### StopwatchExtension

```kotlin
@ExtendWith(StopwatchExtension::class)
class MyTest {
    @Test
    fun `measure execution time`() {
        // Logs: Starting test: [measure execution time]
        // ...
        // Logs: Completed test: [measure execution time] took 123 msecs.
    }
}

// Or use the annotation shortcut
@StopwatchTest
fun `annotated stopwatch test`() { }
```

### TempFolderExtension

`TempFolder.createFile(name)` and `createDirectory(name)` accept relative names under the temporary root only. Blank names, absolute paths, `..` traversal, and symlink parents that resolve outside the temporary root are rejected.

```kotlin
@ExtendWith(TempFolderExtension::class)
class FileProcessingTest {
    lateinit var tempFolder: TempFolder

    @BeforeEach
    fun setup(tempFolder: TempFolder) {
        this.tempFolder = tempFolder
    }

    @Test
    fun `file processing test`() {
        val inputFile = tempFolder.createFile("input.txt")
        inputFile.writeText("test data")
        val outputDir = tempFolder.createDirectory("output")
        processFile(inputFile, outputDir)
    }
}
```

### OutputCapture

```kotlin
@OutputCapture
class OutputCaptureTest {
    @Test
    fun `capture stdout`(capturer: OutputCapturer) {
        println("Hello, Console!")
        capturer.capture() shouldContain "Hello, Console!"
    }
}
```

### FakeValue / Fakers

```kotlin
@ExtendWith(FakeValueExtension::class)
class FakeValueTest {
    @FakeValue(provider = "name.fullName")
    private lateinit var fullName: String

    @Test
    fun `injected fake value`() {
        println(fullName)  // e.g. "John Doe"
    }
}

// Fakers utility
val randomText = Fakers.randomString(10, 20)
val phone = Fakers.numberString("010-####-####")
```

### Random extension

Use `@RandomSeed` when a failing generated input must be replayed:

```kotlin
@RandomSeed(42L)
class DeterministicRandomTest {
    @Test
    fun `the same invocation input is reproducible`(@RandomValue value: String) {
        // The same seed and random-consumption order produce the same value.
    }

    @Test
    @RandomSeed(7L) // method seed takes precedence over the class seed
    fun `method seed overrides the class seed`(@RandomValue value: String) { }
}
```

Each invocation gets its own `EnhancedRandom`. `@RandomValue` fields are refreshed
before the test and restored after `@AfterEach`; parameters in the same invocation
share that invocation state. A `PER_CLASS` test must not use random fields with
`@Execution(CONCURRENT)`; use parameters or `SAME_THREAD` instead. The class seed
also covers constructor/initial-field and class-lifecycle data, while a method seed
covers the invocation only.

Java callers can use `@RandomSeed(seed = 42L)`, `@RandomValue`, and the preserved
public `new RandomExtension()` constructor. Move legacy file-level activation to a
class-level annotation when migrating:

```kotlin
// before: @file:RandomizedTest (does not activate every class in the file)
// after:
@RandomizedTest
@RandomSeed(42L)
class UserTest { }
```

Failure events use the `random_seed_failure` event and record an explicit effective
seed. Generated seeds are recorded only when
`BLUETAPE4K_JUNIT5_LOG_EFFECTIVE_SEED=true` and `CI` is explicitly `false`, `0`, or
`no`. Random-beans values are synthetic test data, not cryptographic randomness;
do not use them for passwords, tokens, authorization material, cookies, or nonces.

### Stress Testing

```kotlin
// Platform threads
MultithreadingTester()
    .workers(Runtime.getRuntime().availableProcessors())
    .rounds(100)
    .add { counter.incrementAndGet() }
    .run()

// Coroutines
SuspendedJobTester()
    .workers(16)
    .rounds(100)
    .add { delay(10); results.add(1) }
    .run()

// Virtual Threads (Java 21+)
StructuredTaskScopeTester()
    .rounds(1000)
    .add { processRequest() }
    .run()

// With timeout — hangs are caught as TimeoutException
StructuredTaskScopeTester()
    .rounds(100)
    .withTimeout(5.seconds)   // run() throws TimeoutException if not done in 5s
    .add { processRequest() }
    .run()
```

### Coroutine Test Helpers

```kotlin
@Test
fun `basic suspend test`() = runSuspendTest {
    val result = someSuspendFunction()
    result shouldBe "expected"
}

@Test
fun `io dispatcher test`() = runSuspendIO {
    val data = readFromFile()
    processData(data)
}
```

### Coroutine Cancellation Contracts

Use the cancellation contract helpers when a suspend API wraps callbacks, futures, HTTP calls, or shared waiters.

```kotlin
@Test
fun `wrapper rethrows cancellation`() = runTest {
    assertCancellationPropagates {
        client.tryFetchSuspending {
            delay(Long.MAX_VALUE)
        }
    }
}

@Test
fun `cancelled waiter does not block the next waiter`() = runTest {
    assertCancellationClearsWaiter(
        awaiter = { gate.await() },
        releaser = { gate.resume() },
    )
}

@Test
fun `cancellation cancels the underlying call`() = runSuspendIO {
    assertResourceCancelledOnCoroutineCancellation(
        beforeCancel = { waitUntilRequestStarted() },
        resourceCancelled = { call.isCanceled },
    ) {
        call.suspendExecute()
    }
}
```

Do not wrap suspend APIs in plain `runCatching` when cancellation must propagate. `CancellationException` is the structured concurrency signal and must be rethrown. Use `runCatchingNonCancellation` or `resultOfNonCancellation`
when an API intentionally returns `Result` for non-cancellation failures.

### HTTP Observability Conformance

Adapt a framework-owned test registry or tracer result into `HttpOperationObservation`, then verify the same contract from Spring Boot, Ktor, or another server integration.

```kotlin
assertHttpOperationObservability(
    observation = HttpOperationObservation(
        operationName = "http.server.requests",
        routeTemplate = "/sales/{saleId}",
        statusCode = 200,
        classification = HttpOperationClassification.SUCCESS,
        correlation = HttpOperationCorrelation(
            inbound = requestId,
            outbound = responseRequestId,
            mode = HttpOperationCorrelationMode.PROPAGATED,
        ),
        metricAttributes = metricTags,
    ),
    expectation = HttpOperationExpectation(
        operationName = "http.server.requests",
        routeTemplate = "/sales/{saleId}",
        statusCode = 200,
        classification = HttpOperationClassification.SUCCESS,
        sensitiveValues = HttpOperationSensitiveValues(
            rawUrl = rawUrl,
            query = query,
            clientIp = clientIp,
            userId = userId,
            saleId = saleId,
            requestPayload = payload,
        ),
    ),
)
```

The fixture checks operation and route stability, status-compatible success/client-error/timeout-or-cancellation/dependency-failure classification, explicit propagated/generated/absent correlation semantics, and sensitive metric exclusion. All six representative sensitive inputs are required. A successful check logs only the bounded classification, status code, and metric-attribute count; assertion failures redact compared values and never log raw telemetry values.

The test remains the lifecycle owner. Create and close the fake registry, tracer, exporter, and OpenTelemetry SDK in the Spring Boot or Ktor test; this fixture only validates the framework-neutral snapshot and does not install or close telemetry infrastructure.

### Context Propagation Conformance

Use the provider-neutral fixture to prove that an actual framework adapter exposes the same parent marker across suspension, preserves the real terminal outcome, cleans its context, and isolates concurrent requests. The adapter is responsible for converting actual framework state into the snapshot; the fixture does not install interception.

`null` represents root context. `SUCCESS`, `FAILURE`, `CANCELLATION`, and `DEADLINE_EXCEEDED` are distinct terminal outcomes. Diagnostics identify only bounded coordinates and report `values redacted`; they never include raw marker values. Marker-bearing snapshot `toString()` output follows the same redaction rule.

Only test-owned synthetic marker values are allowed. Never supply production request IDs, user data, or external trace IDs. A `Serializable` snapshot is a test exchange value, not a persistence or wire contract, and must not be stored long-term. Enum additions are additive, so caller-side exhaustive when expressions need an `else` branch. Data-class constructor changes are compatibility-sensitive; do not destructure snapshots or depend on their constructor layout as a storage format.

```kotlin
import io.bluetape4k.junit5.observability.*
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

val marker = "synthetic-parent"
val markerContext = ThreadLocal<String?>()
val observation = runBlocking {
    val observed = mutableListOf<ContextMarkerObservation>()
    withContext(markerContext.asContextElement(marker)) {
        observed += ContextMarkerObservation(
            ContextObservationPoint.BOUNDARY_ENTER,
            markerContext.get(),
        )
        yield()
        observed += ContextMarkerObservation(
            ContextObservationPoint.AFTER_SUSPENSION,
            markerContext.get(),
        )
        observed += ContextMarkerObservation(
            ContextObservationPoint.BEFORE_TERMINAL,
            markerContext.get(),
        )
    }
    ContextPropagationObservation(
        boundary = ContextPropagationBoundary.COROUTINE,
        scenario = ContextPropagationScenario.SUCCESS,
        requestAlias = ContextRequestAlias.SINGLE,
        markerObservations = observed,
        cleanupProbes = listOf(
            ContextCleanupProbe(ContextProbeLocation.CALLER, markerContext.get()),
        ),
        terminal = ContextPropagationTerminal.SUCCESS,
    )
}
val expectedMarker = "synthetic-parent"
val expectation = ContextPropagationExpectation(
    boundary = ContextPropagationBoundary.COROUTINE,
    scenario = ContextPropagationScenario.SUCCESS,
    requestAlias = ContextRequestAlias.SINGLE,
    markerExpectations = listOf(
        ContextMarkerExpectation(
            ContextObservationPoint.BOUNDARY_ENTER,
            expectedMarker,
        ),
        ContextMarkerExpectation(
            ContextObservationPoint.AFTER_SUSPENSION,
            expectedMarker,
        ),
        ContextMarkerExpectation(
            ContextObservationPoint.BEFORE_TERMINAL,
            expectedMarker,
        ),
    ),
    cleanupExpectations = listOf(
        ContextCleanupExpectation(ContextProbeLocation.CALLER, null),
    ),
    expectedTerminal = ContextPropagationTerminal.SUCCESS,
)

assertContextPropagationConformance(observation, expectation)
```

```kotlin
import io.bluetape4k.junit5.observability.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

val markerContext = ThreadLocal<String?>()
val isolationObservation = runBlocking {
    val readyA = CompletableDeferred<Unit>()
    val readyB = CompletableDeferred<Unit>()

    suspend fun observe(
        alias: ContextRequestAlias,
        marker: String,
        ownReady: CompletableDeferred<Unit>,
        peerReady: CompletableDeferred<Unit>,
    ): ContextIsolationSample =
        withContext(markerContext.asContextElement(marker)) {
            ownReady.complete(Unit)
            peerReady.await()
            val observed = mutableListOf(markerContext.get())
            yield()
            observed += markerContext.get()
            ContextIsolationSample(alias, observed)
        }

    val sampleA = async {
        observe(ContextRequestAlias.REQUEST_A, "synthetic-parent-A", readyA, readyB)
    }
    val sampleB = async {
        observe(ContextRequestAlias.REQUEST_B, "synthetic-parent-B", readyB, readyA)
    }
    val probe = withContext(markerContext.asContextElement("synthetic-probe")) {
        markerContext.get()
    }
    ContextIsolationObservation(
        boundary = ContextPropagationBoundary.COROUTINE,
        samples = listOf(
            sampleA.await(),
            sampleB.await(),
            ContextIsolationSample(ContextRequestAlias.PROBE, listOf(probe)),
        ),
        cleanupProbes = listOf(
            ContextCleanupProbe(ContextProbeLocation.CALLER, markerContext.get()),
        ),
    )
}
val isolationExpectation = ContextIsolationExpectation(
    boundary = ContextPropagationBoundary.COROUTINE,
    samples = listOf(
        ContextIsolationSampleExpectation(
            requestAlias = ContextRequestAlias.REQUEST_A,
            mode = ContextMarkerExpectationMode.EXACT,
            expectedMarker = "synthetic-parent-A",
            minimumObservationCount = 2,
        ),
        ContextIsolationSampleExpectation(
            requestAlias = ContextRequestAlias.REQUEST_B,
            mode = ContextMarkerExpectationMode.EXACT,
            expectedMarker = "synthetic-parent-B",
            minimumObservationCount = 2,
        ),
        ContextIsolationSampleExpectation(
            requestAlias = ContextRequestAlias.PROBE,
            mode = ContextMarkerExpectationMode.NOT_IN,
            forbiddenMarkers = listOf(
                "synthetic-parent-A",
                "synthetic-parent-B",
            ),
        ),
    ),
    cleanupExpectations = listOf(
        ContextCleanupExpectation(ContextProbeLocation.CALLER, null),
    ),
)

assertContextIsolation(isolationObservation, isolationExpectation)
```

For complete framework-owned adapter proofs, see the compile-checked
[coroutine, Reactor, and executor conformance test](https://github.com/bluetape4k/bluetape4k-projects/blob/develop/infra/opentelemetry/src/test/kotlin/io/bluetape4k/opentelemetry/context/ContextPropagationConformanceTest.kt),
[Spring Observation test](https://github.com/bluetape4k/bluetape4k-projects/blob/develop/spring-boot/core/src/test/kotlin/io/bluetape4k/spring/observability/SpringContextPropagationConformanceTest.kt), and
[Ktor request test](https://github.com/bluetape4k/bluetape4k-projects/blob/develop/ktor/observability/src/test/kotlin/io/bluetape4k/ktor/observability/KtorContextPropagationConformanceTest.kt).

### Bounded-Wait HTTP Idempotency Conformance

Use the opt-in fixture to verify a framework adapter against the same observable HTTP contract. The configuration is instance-scoped test input, not a set of production defaults.

```kotlin
val config = BoundedWaitHttpIdempotencyConformanceConfig(
    waitTimeout = Duration.ofSeconds(2),
    scenarioTimeout = Duration.ofSeconds(15),
    maxWaitersPerKey = 8,
    retention = Duration.ofHours(24),
    inFlightRetryAfter = Duration.ofSeconds(1),
    overflowRetryAfter = Duration.ofSeconds(2),
    maxIdempotencyKeyBytes = 255,
    maxRequestBodyBytes = 64 * 1024,
    maxReplayBodyBytes = 64 * 1024,
    maxReplayHeaderNames = 8,
    maxReplayValuesPerHeader = 4,
    maxReplayHeaderValueBytes = 4 * 1024,
    maxReplayHeaderBytes = 16 * 1024,
)
assertBoundedWaitHttpIdempotencyConformance(adapter, config)
```

| Observation                                | Stable result                                                           | Caller action                                                          |
|--------------------------------------------|-------------------------------------------------------------------------|------------------------------------------------------------------------|
| First request owns execution               | Terminal application response with `Idempotency-Replayed: false`        | Continue normal response handling.                                     |
| Same command reaches a terminal record     | Same terminal response with `Idempotency-Replayed: true`                | Treat it as terminal replay; do not repeat the business effect.        |
| Same key has a different canonical payload | `409 idempotency_key_reused`                                            | Stop automatic retries and investigate key reuse.                      |
| A bounded waiter reaches `waitTimeout`     | `409 idempotency_in_flight` with `Retry-After`                          | Treat it as an ambiguous, retriable response within the retry horizon. |
| The per-key waiter budget is full          | `429 idempotency_waiters_exceeded` with `Retry-After`                   | Back off and apply tenant/global admission controls.                   |
| Authentication or authorization fails      | The application's normal `401` or `403`, independent of record presence | Authenticate and authorize before idempotency lookup.                  |

`Retry-After` is a positive delta-seconds value: `409 idempotency_in_flight` uses `inFlightRetryAfter`, while
`429 idempotency_waiters_exceeded` uses `overflowRetryAfter`. HTTP-date is outside this fixture contract.

The caller key lifecycle is deliberately explicit:

| Situation                    | Caller action                                                                                    |
|------------------------------|--------------------------------------------------------------------------------------------------|
| Ambiguous/retriable response | Reuse the same key and canonical payload only while the documented retry horizon remains open.   |
| Terminal replay              | Accept the replayed terminal response and stop retrying that business command.                   |
| Changed-payload conflict     | Treat `idempotency_key_reused` as a caller defect; never mutate the payload behind the same key. |
| Retention expiry             | Expect the same key to become eligible for new ownership at the configured boundary.             |
| New business intent          | Generate a new key; do not recycle a previous command's key.                                     |

Apply a suitability gate before adopting the fixture:

| Input or operation                                    | Support decision                                                                                      |
|-------------------------------------------------------|-------------------------------------------------------------------------------------------------------|
| Bounded UTF-8 command with a canonical representation | Supported by the shared proof.                                                                        |
| Binary, large, multipart, or streaming body           | Unsupported by this fixture; use a domain-specific fingerprint and integration proof.                 |
| SSE, WebSocket, or long-running operation             | Unsupported; prefer a `status-resource` policy.                                                       |
| External provider side effect                         | Observable HTTP behavior is covered, but provider idempotency and reconciliation need separate proof. |

Resolve authentication and authorization before lookup, derive tenant scope on the server, and never log raw keys, payloads, or tenant identifiers. Persist only an explicit replay allowlist. `Authorization`, `Cookie`, credential-like, and hop-by-hop headers remain non-overridable denylist entries even when configured in the allowlist.

`maxWaitersPerKey` bounds only duplicate fan-in for one key. It does not replace tenant/global connection limits, rate limits, or admission control. The shared conformance workload accepts `maxWaitersPerKey <= 32` so tests stay bounded; that ceiling is not a production recommendation. Validate a larger production limit with a representative test instance and a separate load test. A blocking adapter needs at least `3 * (maxWaitersPerKey + 1) + 1` test-executor threads for the shared three-key fan-in scenario, or caller-owned virtual threads. `scenarioTimeout` is cooperative; blocking calls must use an interruptible bridge, and non-cooperative code cannot be force-stopped safely.

The compile-checked references are
[`KtorHttpIdempotencyConformanceTest`](../../ktor/testing/src/test/kotlin/io/bluetape4k/ktor/testing/idempotency/KtorHttpIdempotencyConformanceTest.kt)
and
[`SpringHttpIdempotencyConformanceTest`](../../spring-boot/core/src/test/kotlin/io/bluetape4k/spring/idempotency/SpringHttpIdempotencyConformanceTest.kt). The Ktor test owns `testApplication`; the Spring test owns and closes its blocking executor/dispatcher. The fixture owns only its watchdog and calls adapter cleanup after each scenario.

Passing the fixture proves in-memory, observable HTTP behavior only. It does not prove atomic business-result and idempotency-record commit, restart/crash recovery, or external `exactly-once` effects. Add durable integration tests for those boundaries. Adoption is opt-in; rollback means removing the fixture call or pinning the previous library version. Changing the public policy requires API versioning and client migration guidance.

### SystemProperty

```kotlin
@SystemProperty(name = "app.environment", value = "test")
class SystemPropertyTest {
    @Test
    fun `system property set`() {
        System.getProperty("app.environment") shouldBe "test"
    }
}
```

### FieldSource (Parameterized Test)

```kotlin
class FieldSourceTest {
    val isBlankArguments = listOf(
        argumentOf(null, true),
        argumentOf("", true),
        argumentOf("not blank", false)
    )

    @ParameterizedTest
    @FieldSource("isBlankArguments")
    fun `isBlank test`(input: String?, expected: Boolean) {
        input.isNullOrBlank() shouldBe expected
    }
}
```

### Mermaid Report

```bash
# Extract Mermaid Gantt timeline from test output
./gradlew :testing:junit5:test | awk 'f||/^gantt$/{f=1; print}' > gantt.mermaid
```

The listener sequence below shows how JUnit callbacks become a Mermaid Gantt report.

![Mermaid report sequence](../../docs/images/readme-diagrams/testing-junit5-diagram-03.png)

### Awaitility + Coroutines

`untilSuspending`, `awaitSuspending`, and `untilAssertedSuspending` keep the `ConditionFactory` timing contract while evaluating a
`suspend` condition or assertion block on a coroutine dispatcher.

```kotlin
await
    .atLeast(Duration.ofMillis(100))
    .during(Duration.ofMillis(200))
    .atMost(Duration.ofSeconds(2))
    .pollInterval(Duration.ofMillis(25))
    .untilSuspending { isReady() }

await
    .atMost(Duration.ofSeconds(2))
    .untilAssertedSuspending {
        response.status shouldBeEqualTo 200
    }
```

The coroutine adapter preserves `atLeast`, `during`, `failFast`, poll delay/interval, and ignored-exception settings. `untilAssertedSuspending` retries `AssertionError` and preserves the last assertion failure as the timeout cause. Other exceptions are propagated immediately unless the `ConditionFactory` ignore policy matches them; coroutine cancellation is always propagated. It cancels an in-flight poll when the overall `atMost` deadline is reached. The condition itself must be cancellation-cooperative; a non-cooperative blocking call cannot be made non-blocking by this adapter. Awaitility settings are read through a small version adapter; an unsupported
`ConditionFactory` layout fails explicitly instead of silently applying arbitrary defaults.

## Best Practices

- Use `TempFolderExtension` instead of ad hoc file paths in tests.
- Keep `TempFolder` names relative to the temporary root; path traversal and symlink escapes are rejected.
- Capture stdout/stderr when assertions depend on console output.
- Prefer `FakeValue` / `Fakers` providers for sample values instead of hardcoded data.
- Use the provided stress-testing helpers for concurrency-heavy tests — they maintain a stable worker pool regardless of round count.
- For suspend APIs, rethrow `CancellationException`, clear registered waiters/continuations on cancellation, and cancel wrapped futures or HTTP calls.
- Avoid plain `runCatching` around suspend APIs unless `CancellationException` is caught and rethrown before producing `Result.failure`.

## Adding the Dependency

```kotlin
dependencies {
    testImplementation("io.github.bluetape4k:bluetape4k-junit5:${version}")
}
```

## References

- [JUnit 5 User Guide](https://junit.org/junit5/docs/current/user-guide/)
- [Awaitility](https://github.com/awaitility/awaitility)
- [Data Faker](https://www.datafaker.net/)

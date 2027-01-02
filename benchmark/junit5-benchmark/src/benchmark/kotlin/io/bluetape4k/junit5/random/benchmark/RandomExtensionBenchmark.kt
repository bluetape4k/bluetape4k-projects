package io.bluetape4k.junit5.random.benchmark

import io.bluetape4k.junit5.random.RandomSeed
import io.bluetape4k.junit5.random.RandomValue
import io.bluetape4k.junit5.random.RandomizedTest
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.BenchmarkMode
import kotlinx.benchmark.Mode
import kotlinx.benchmark.OutputTimeUnit
import kotlinx.benchmark.Scope
import kotlinx.benchmark.State
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.RepeatedTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.extension.AfterEachCallback
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.platform.launcher.Launcher
import org.junit.platform.launcher.LauncherDiscoveryRequest
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder
import org.junit.platform.launcher.core.LauncherFactory
import org.junit.platform.launcher.listeners.SummaryGeneratingListener
import org.junit.platform.engine.discovery.DiscoverySelectors.selectClass
import org.openjdk.jmh.infra.Blackhole
import java.util.concurrent.TimeUnit

private const val FIXTURE_SEED = 42L
private const val FIELD_INVOCATIONS = 2
private const val LARGE_LIST_SIZE = 10

@State(Scope.Thread)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
class RandomExtensionBenchmark {
    private lateinit var launcher: Launcher

    @org.openjdk.jmh.annotations.Setup
    fun setup() {
        launcher = LauncherFactory.create()
    }

    @Benchmark
    fun parameterString(blackhole: Blackhole) = execute(StringParameterFixture::class.java, blackhole)

    @Benchmark
    fun parameterRecord(blackhole: Blackhole) = execute(RecordParameterFixture::class.java, blackhole)

    @Benchmark
    fun parameterList2(blackhole: Blackhole) = execute(List2ParameterFixture::class.java, blackhole)

    @Benchmark
    fun parameterList10(blackhole: Blackhole) = execute(List10ParameterFixture::class.java, blackhole)

    @Benchmark
    fun perClassFieldRefresh(blackhole: Blackhole) =
        execute(PerClassFieldFixture::class.java, blackhole, FIELD_INVOCATIONS.toLong())

    @Benchmark
    fun perMethodLauncher(blackhole: Blackhole) = execute(PerMethodFixture::class.java, blackhole)

    @Benchmark
    fun perClassLauncher(blackhole: Blackhole) = execute(PerClassFixture::class.java, blackhole)

    private fun execute(testClass: Class<*>, blackhole: Blackhole, expected: Long = 1L) {
        blackhole.consume(launcher.executeFixture(testClass, expected))
        blackhole.consume(testClass.name.hashCode())
    }
}

/** 실제 호출 수가 시나리오와 일치해야 JMH가 해당 측정값을 사용한다. */
fun Launcher.executeFixture(testClass: Class<*>, expected: Long = 1L): Long {
    require(expected > 0) { "Expected a positive invocation count" }
    val listener = SummaryGeneratingListener()
    val request: LauncherDiscoveryRequest = LauncherDiscoveryRequestBuilder.request()
        .selectors(selectClass(testClass))
        .build()
    execute(request, listener)
    val summary = listener.summary
    with(summary) {
        val countsMatch = testsFoundCount == expected &&
                testsStartedCount == expected &&
                testsSucceededCount == expected
        val completed = totalFailureCount == 0L &&
                testsSkippedCount == 0L && testsAbortedCount == 0L &&
                containersSkippedCount == 0L && containersAbortedCount == 0L
        if (!countsMatch || !completed) {
            throw IllegalStateException(
                "Benchmark fixture ${testClass.name}: expected=$expected, found=$testsFoundCount, " +
                        "started=$testsStartedCount, succeeded=$testsSucceededCount, skipped=$testsSkippedCount, " +
                        "aborted=$testsAbortedCount, failed=$testsFailedCount, " +
                        "containersFailed=$containersFailedCount, " +
                        "containersSkipped=$containersSkippedCount, containersAborted=$containersAbortedCount",
                failures.firstOrNull()?.exception,
            )
        }
    }
    return summary.testsSucceededCount
}

data class BenchmarkRecord(
    val name: String = "",
    val age: Int = 0,
    val active: Boolean = false,
)

@RandomSeed(FIXTURE_SEED)
class StringParameterFixture {
    @Test
    fun parameter(@RandomValue value: String) {
        check(value.isNotEmpty())
    }
}

@RandomSeed(FIXTURE_SEED)
class RecordParameterFixture {
    @Test
    fun parameter(@RandomValue value: BenchmarkRecord) {
        check(value.name.isNotBlank() || value.age != 0 || value.active)
    }
}

@RandomSeed(FIXTURE_SEED)
class List2ParameterFixture {
    @Test
    fun parameter(@RandomValue(type = BenchmarkRecord::class, size = 2) values: List<BenchmarkRecord>) {
        check(values.size == 2)
    }
}

@RandomSeed(FIXTURE_SEED)
class List10ParameterFixture {
    @Test
    fun parameter(@RandomValue(type = BenchmarkRecord::class, size = LARGE_LIST_SIZE) values: List<BenchmarkRecord>) {
        check(values.size == LARGE_LIST_SIZE)
    }
}

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
@ExtendWith(PerClassFieldFixture.VerifyRestoration::class)
@RandomSeed(FIXTURE_SEED)
class PerClassFieldFixture {
    @field:RandomValue
    private lateinit var value: BenchmarkRecord
    private lateinit var initial: BenchmarkRecord
    private var invocations = 0

    @BeforeAll
    fun captureInitialValue() {
        initial = value
    }

    @RepeatedTest(FIELD_INVOCATIONS)
    fun refresh() {
        // 고정 seed에서는 값이 같을 수 있으므로 주입된 객체의 참조를 확인한다.
        check(value !== initial) { "RandomValue field was not refreshed" }
        invocations++
    }

    @AfterAll
    fun verifyReuse() {
        check(invocations == FIELD_INVOCATIONS) { "Expected $FIELD_INVOCATIONS calls on the same instance" }
    }

    // 먼저 등록된 확장의 afterEach는 RandomExtension의 복원이 끝난 뒤 실행된다.
    class VerifyRestoration: AfterEachCallback {
        override fun afterEach(context: ExtensionContext) {
            val fixture = context.requiredTestInstance as PerClassFieldFixture
            check(fixture.value === fixture.initial) { "RandomValue field was not restored" }
        }
    }
}

@RandomizedTest
@RandomSeed(FIXTURE_SEED)
class PerMethodFixture {
    @Test
    fun test() = Unit
}

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@RandomizedTest
@RandomSeed(FIXTURE_SEED)
class PerClassFixture {
    @Test
    fun test() = Unit
}

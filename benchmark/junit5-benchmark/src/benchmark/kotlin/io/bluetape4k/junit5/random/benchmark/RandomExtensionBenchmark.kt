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
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.platform.launcher.Launcher
import org.junit.platform.launcher.LauncherDiscoveryRequest
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder
import org.junit.platform.launcher.core.LauncherFactory
import org.junit.platform.launcher.listeners.SummaryGeneratingListener
import org.junit.platform.engine.discovery.DiscoverySelectors.selectClass
import org.openjdk.jmh.infra.Blackhole
import java.util.concurrent.TimeUnit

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
    fun perClassFieldRefresh(blackhole: Blackhole) = execute(PerClassParameterFixture::class.java, blackhole)

    @Benchmark
    fun perMethodLauncher(blackhole: Blackhole) = execute(PerMethodFixture::class.java, blackhole)

    @Benchmark
    fun perClassLauncher(blackhole: Blackhole) = execute(PerClassFixture::class.java, blackhole)

    private fun execute(testClass: Class<*>, blackhole: Blackhole) {
        val listener = SummaryGeneratingListener()
        val request: LauncherDiscoveryRequest = LauncherDiscoveryRequestBuilder.request()
            .selectors(selectClass(testClass))
            .build()
        launcher.execute(request, listener)
        val summary = listener.summary
        check(summary.totalFailureCount == 0L) {
            "benchmark fixture failed: ${testClass.name}, failures=${summary.totalFailureCount}"
        }
        blackhole.consume(summary.testsSucceededCount)
        blackhole.consume(testClass.name.hashCode())
    }
}

data class BenchmarkRecord(
    val name: String = "",
    val age: Int = 0,
    val active: Boolean = false,
)

@RandomSeed(42L)
class StringParameterFixture {
    @Test
    fun parameter(@RandomValue value: String) {
        check(value.isNotEmpty())
    }
}

@RandomSeed(42L)
class RecordParameterFixture {
    @Test
    fun parameter(@RandomValue value: BenchmarkRecord) {
        check(value.name.isNotBlank() || value.age != 0 || value.active)
    }
}

@RandomSeed(42L)
class List2ParameterFixture {
    @Test
    fun parameter(@RandomValue(type = BenchmarkRecord::class, size = 2) values: List<BenchmarkRecord>) {
        check(values.size == 2)
    }
}

@RandomSeed(42L)
class List10ParameterFixture {
    @Test
    fun parameter(@RandomValue(type = BenchmarkRecord::class, size = 10) values: List<BenchmarkRecord>) {
        check(values.size == 10)
    }
}

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@RandomizedTest
@RandomSeed(42L)
class PerClassParameterFixture {
    @Test
    fun parameter(@RandomValue value: BenchmarkRecord) {
        check(value.name.isNotBlank() || value.age != 0 || value.active)
    }
}

@RandomizedTest
@RandomSeed(42L)
class PerMethodFixture {
    @Test
    fun test() = Unit
}

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@RandomizedTest
@RandomSeed(42L)
class PerClassFixture {
    @Test
    fun test() = Unit
}

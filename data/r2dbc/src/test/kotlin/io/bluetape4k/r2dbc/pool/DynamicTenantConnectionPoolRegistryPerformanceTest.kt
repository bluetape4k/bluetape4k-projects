package io.bluetape4k.r2dbc.pool

import io.bluetape4k.junit5.coroutines.runSuspendIO
import io.mockk.every
import io.mockk.mockk
import io.r2dbc.pool.ConnectionPool
import org.junit.jupiter.api.Test
import java.util.Collections
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.time.Duration.Companion.seconds

/** 동적 route 조회·변경 경로의 재현 가능한 bounded smoke 측정입니다. */
class DynamicTenantConnectionPoolRegistryPerformanceTest {

    @Test
    fun `dynamic registry performance smoke reports static baseline and retirement backlog`() = runSuspendIO {
        val matrix = listOf(
            Matrix(lookupThreads = 8, routeCount = 64, mutationPercent = 0),
            Matrix(lookupThreads = 8, routeCount = 64, mutationPercent = 1),
            Matrix(lookupThreads = 8, routeCount = 64, mutationPercent = 10),
        )

        val measurements = matrix.map { measure(it) }
        measurements.forEach { measurement ->
            println(
                "dynamic-registry smoke threads=${measurement.matrix.lookupThreads} " +
                        "routes=${measurement.matrix.routeCount} " +
                        "mutation=${measurement.matrix.mutationPercent}% " +
                        "static-p99=${measurement.staticP99Nanos}ns " +
                        "dynamic-acquire-p99=${measurement.dynamicAcquireP99Nanos}ns " +
                        "mutation-p99=${measurement.mutationP99Nanos}ns " +
                        "max-retirement-backlog=${measurement.maxRetirementBacklog}",
            )
            check(measurement.dynamicSamples >= 1_000) {
                "The dynamic smoke must collect at least 1,000 samples."
            }
            // Nanosecond-scale static lookups are too small for a stable ratio on a shared CI host.
            val baselineFloorNanos = TimeUnit.MILLISECONDS.toNanos(10)
            val comparableStaticP99 = max(measurement.staticP99Nanos, baselineFloorNanos)
            check(measurement.dynamicAcquireP99Nanos <= comparableStaticP99 * 2) {
                "Dynamic acquire p99 exceeded twice the static baseline after the 10 ms noise floor."
            }
            check(measurement.dynamicAcquireP99Nanos < TimeUnit.MILLISECONDS.toNanos(100)) {
                "Dynamic acquire p99 exceeded the bounded smoke budget."
            }
            check(measurement.mutationP99Nanos < TimeUnit.MILLISECONDS.toNanos(100)) {
                "Dynamic mutation p99 exceeded the bounded smoke budget."
            }
            check(measurement.maxRetirementBacklog <= measurement.matrix.routeCount * 4) {
                "Retirement backlog exceeded the configured admission limit."
            }
        }

        if (System.getProperty("r2dbcDynamicRegistryExtended") == "true") {
            listOf(
                Matrix(lookupThreads = 64, routeCount = 256, mutationPercent = 1),
                Matrix(lookupThreads = 256, routeCount = 1_024, mutationPercent = 10),
            ).forEach { extendedMatrix ->
                val measurement = measure(extendedMatrix)
                println(
                    "dynamic-registry extended threads=${measurement.matrix.lookupThreads} " +
                            "routes=${measurement.matrix.routeCount} " +
                            "mutation=${measurement.matrix.mutationPercent}% " +
                            "static-p99=${measurement.staticP99Nanos}ns " +
                            "dynamic-acquire-p99=${measurement.dynamicAcquireP99Nanos}ns " +
                            "mutation-p99=${measurement.mutationP99Nanos}ns " +
                            "max-retirement-backlog=${measurement.maxRetirementBacklog}",
                )
                val baselineFloorNanos = TimeUnit.MILLISECONDS.toNanos(10)
                val comparableStaticP99 = max(measurement.staticP99Nanos, baselineFloorNanos)
                check(measurement.dynamicAcquireP99Nanos <= comparableStaticP99 * 2)
                check(measurement.dynamicAcquireP99Nanos < TimeUnit.MILLISECONDS.toNanos(100))
                check(measurement.mutationP99Nanos < TimeUnit.MILLISECONDS.toNanos(100))
            }
        }
    }

    private fun measure(matrix: Matrix): Measurement {
        val dynamicPools = createPools(matrix.routeCount)
        val dynamicRegistry = DynamicTenantConnectionPoolRegistry(
            initialEntries = dynamicPools.withIndex().associate { (index, pool) ->
                tenantKey(index) to TenantConnectionPoolEntry.borrowed(pool)
            },
            limits = DynamicTenantConnectionPoolRegistryLimits(
                maxRoutes = matrix.routeCount,
                maxRetiredGenerations = matrix.routeCount * 4,
            ),
        )
        val staticPools = createPools(matrix.routeCount)
        val staticRegistry = TenantConnectionPoolRegistry(
            staticPools.withIndex().associate { (index, pool) -> tenantKey(index) to pool },
        )
        val executor = Executors.newFixedThreadPool(matrix.lookupThreads)

        return try {
            val staticSamples = invokeWorkers(executor, matrix) { index ->
                val key = tenantKey(index % matrix.routeCount)
                val started = System.nanoTime()
                staticRegistry[key]
                System.nanoTime() - started
            }
            val dynamicSamples = Collections.synchronizedList(ArrayList<Long>())
            val mutationSamples = Collections.synchronizedList(ArrayList<Long>())
            val maxBacklog = java.util.concurrent.atomic.AtomicInteger()
            val tasks = (0 until matrix.lookupThreads).map { worker ->
                Callable {
                    val localSamples = ArrayList<Long>()
                    repeat(256) { operation ->
                        val routeIndex = (worker * 256 + operation) % matrix.routeCount
                        val key = tenantKey(routeIndex)
                        if ((worker * 256 + operation) % 100 < matrix.mutationPercent) {
                            val started = System.nanoTime()
                            val replacement = mockk<ConnectionPool>(relaxed = true).also {
                                every { it.isDisposed } returns false
                            }
                            val retirement = dynamicRegistry.replace(
                                key,
                                TenantConnectionPoolEntry.borrowed(replacement),
                            )
                            retirement.awaitBlocking(5.seconds)
                            mutationSamples += System.nanoTime() - started
                        } else {
                            val started = System.nanoTime()
                            val lease = dynamicRegistry.acquire(key)
                            lease.close()
                            localSamples += System.nanoTime() - started
                        }
                        maxBacklog.accumulateAndGet(
                            dynamicRegistry.diagnostics().activeRetirements,
                            ::maxOf,
                        )
                    }
                    dynamicSamples += localSamples
                    null
                }
            }
            executor.invokeAll(tasks).forEach { it.get() }
            val sortedDynamic = dynamicSamples.toList().sorted()
            val sortedMutation = mutationSamples.toList().sorted()
            Measurement(
                matrix = matrix,
                staticP99Nanos = percentile(staticSamples),
                dynamicAcquireP99Nanos = percentile(sortedDynamic),
                mutationP99Nanos = if (sortedMutation.isEmpty()) 0L else percentile(sortedMutation),
                dynamicSamples = sortedDynamic.size,
                maxRetirementBacklog = maxBacklog.get(),
            )
        } finally {
            dynamicRegistry.close()
            staticRegistry.close()
            executor.shutdownNow()
        }
    }

    private fun invokeWorkers(
        executor: java.util.concurrent.ExecutorService,
        matrix: Matrix,
        operation: (Int) -> Long,
    ): List<Long> {
        val tasks = (0 until matrix.lookupThreads).map { worker ->
            Callable {
                List(256) { operation(worker * 256 + it) }
            }
        }
        return executor.invokeAll(tasks).flatMap { it.get() }
    }

    private fun percentile(samples: List<Long>): Long {
        check(samples.isNotEmpty()) { "A smoke measurement must contain samples." }
        return samples[max(0, (samples.size * 99 / 100) - 1)]
    }

    private fun createPools(routeCount: Int): List<ConnectionPool> = List(routeCount) {
        mockk<ConnectionPool>(relaxed = true).also { every { it.isDisposed } returns false }
    }

    private fun tenantKey(index: Int): String = "tenant-$index"

    private data class Matrix(
        val lookupThreads: Int,
        val routeCount: Int,
        val mutationPercent: Int,
    )

    private data class Measurement(
        val matrix: Matrix,
        val staticP99Nanos: Long,
        val dynamicAcquireP99Nanos: Long,
        val mutationP99Nanos: Long,
        val dynamicSamples: Int,
        val maxRetirementBacklog: Int,
    )
}

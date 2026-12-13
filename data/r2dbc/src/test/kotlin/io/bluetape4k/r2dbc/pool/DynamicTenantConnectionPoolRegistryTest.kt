package io.bluetape4k.r2dbc.pool

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldContain
import io.bluetape4k.assertions.shouldNotBeEqualTo
import io.bluetape4k.assertions.shouldNotBeSameInstanceAs
import io.bluetape4k.concurrent.await
import io.bluetape4k.junit5.coroutines.runSuspendIO
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.r2dbc.pool.ConnectionPool
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.ConcurrentModificationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeoutException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Duration.Companion.milliseconds

class DynamicTenantConnectionPoolRegistryTest {

    private val tenantPool = mockk<ConnectionPool>(relaxed = true)

    @BeforeEach
    fun beforeEach() {
        clearAllMocks()
        every { tenantPool.isDisposed } returns false
    }

    @Test
    fun `register_and_acquire_exposes_a_factory_wrapper`() {
        val registry = DynamicTenantConnectionPoolRegistry<String>()
        registry.register("tenant-a", TenantConnectionPoolEntry.owned(tenantPool))

        val lease = registry.acquire("tenant-a")

        lease.connectionFactory shouldNotBeSameInstanceAs tenantPool
        (lease.connectionFactory is ConnectionPool).shouldBeFalse()
        registry.keys shouldContain "tenant-a"

        lease.close()
        registry.close()

        verify(exactly = 1) { tenantPool.dispose() }
    }

    @Test
    fun `unknown_key_and_closed_registry_fail_closed`() {
        val registry = DynamicTenantConnectionPoolRegistry<String>()

        val unknown = assertFailsWith<NoSuchElementException> {
            registry.acquire("missing")
        }
        unknown.message shouldContain "No connection pool configured"

        registry.close()

        val closed = assertFailsWith<IllegalStateException> {
            registry.acquire("missing")
        }
        closed.message shouldContain "closed"
    }

    @Test
    fun `with_pool_releases_the_lease`() = runSuspendIO {
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf("tenant-a" to TenantConnectionPoolEntry.borrowed(tenantPool)),
        )

        val result = registry.withPool("tenant-a") { factory ->
            factory shouldNotBeSameInstanceAs tenantPool
            "completed"
        }

        result shouldBeEqualTo "completed"
        registry.closeSuspending()

        verify(exactly = 0) { tenantPool.dispose() }
    }

    @Test
    fun `replace_returns_a_generation_retirement`() {
        val replacementPool = mockk<ConnectionPool>(relaxed = true)
        every { replacementPool.isDisposed } returns false
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf("tenant-a" to TenantConnectionPoolEntry.owned(tenantPool)),
        )
        val oldGeneration = registry.generation("tenant-a")

        val retirement = registry.replace(
            key = "tenant-a",
            expectedGeneration = oldGeneration,
            entry = TenantConnectionPoolEntry.owned(replacementPool),
        )

        retirement.generation shouldBeEqualTo oldGeneration
        registry.generation("tenant-a") shouldNotBeEqualTo oldGeneration
        retirement.awaitBlocking(5.seconds)
        registry.close()

        verify(exactly = 1) { tenantPool.dispose() }
        verify(exactly = 1) { replacementPool.dispose() }
    }

    @Test
    fun `unregister_returns_null_for_unknown_key`() {
        val registry = DynamicTenantConnectionPoolRegistry<String>()

        check(registry.unregister("missing") == null)
        registry.close()
    }

    @Test
    fun `initial_entries_are_validated_before_ownership_transfer`() {
        val failure = assertFailsWith<IllegalArgumentException> {
            DynamicTenantConnectionPoolRegistry(
                initialEntries = mapOf(
                    "tenant-a" to TenantConnectionPoolEntry.owned(tenantPool),
                    "tenant-b" to TenantConnectionPoolEntry.owned(tenantPool),
                ),
            )
        }

        failure.message shouldContain "Shared"
        verify(exactly = 0) { tenantPool.dispose() }
    }

    @Test
    fun `unregister_drains_before_dispose`() {
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf("tenant-a" to TenantConnectionPoolEntry.owned(tenantPool)),
        )
        val lease = registry.acquire("tenant-a")
        val retirement = registry.unregister("tenant-a") ?: error("retirement is required")

        retirement.diagnostics().state shouldBeEqualTo TenantConnectionPoolRetirementState.DRAINING
        verify(exactly = 0) { tenantPool.dispose() }

        lease.close()
        retirement.awaitBlocking(5.seconds)

        retirement.diagnostics().state shouldBeEqualTo TenantConnectionPoolRetirementState.COMPLETED
        verify(exactly = 1) { tenantPool.dispose() }
        registry.close()
    }

    @Test
    fun `replace_isolated_from_old_leases`() {
        val replacementPool = freshPool()
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf("tenant-a" to TenantConnectionPoolEntry.owned(tenantPool)),
        )
        val oldLease = registry.acquire("tenant-a")
        val retirement = registry.replace("tenant-a", TenantConnectionPoolEntry.owned(replacementPool))
        val newLease = registry.acquire("tenant-a")

        newLease.connectionFactory shouldNotBeSameInstanceAs oldLease.connectionFactory
        verify(exactly = 0) { tenantPool.dispose() }

        oldLease.close()
        retirement.awaitBlocking(5.seconds)
        verify(exactly = 1) { tenantPool.dispose() }

        newLease.close()
        registry.close()
        verify(exactly = 1) { replacementPool.dispose() }
    }

    @Test
    fun `stale_generation_replace_is_rejected`() {
        val replacementPool = freshPool()
        val rejectedPool = freshPool()
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf("tenant-a" to TenantConnectionPoolEntry.owned(tenantPool)),
        )
        val firstGeneration = registry.generation("tenant-a")
        registry.replace("tenant-a", TenantConnectionPoolEntry.owned(replacementPool))

        val failure = assertFailsWith<ConcurrentModificationException> {
            registry.replace(
                key = "tenant-a",
                expectedGeneration = firstGeneration,
                entry = TenantConnectionPoolEntry.owned(rejectedPool),
            )
        }
        failure.message shouldContain "stale"
        verify(exactly = 0) { rejectedPool.dispose() }

        registry.close()
        verify(exactly = 1) { tenantPool.dispose() }
        verify(exactly = 1) { replacementPool.dispose() }
    }

    @Test
    fun `shared_owned_pool_disposes_once_after_last_alias`() {
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf(
                "tenant-a" to TenantConnectionPoolEntry.owned(tenantPool),
                "tenant-b" to TenantConnectionPoolEntry.owned(tenantPool),
            ),
            limits = DynamicTenantConnectionPoolRegistryLimits(allowSharedPool = true),
        )

        val firstRetirement = registry.unregister("tenant-a") ?: error("first retirement is required")
        firstRetirement.awaitBlocking(5.seconds)
        verify(exactly = 0) { tenantPool.dispose() }

        val secondRetirement = registry.unregister("tenant-b") ?: error("second retirement is required")
        secondRetirement.awaitBlocking(5.seconds)
        registry.close()

        verify(exactly = 1) { tenantPool.dispose() }
    }

    @Test
    fun `borrowed_pool_is_never_disposed`() {
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf("tenant-a" to TenantConnectionPoolEntry.borrowed(tenantPool)),
        )
        val retirement = registry.unregister("tenant-a") ?: error("retirement is required")

        retirement.awaitBlocking(5.seconds)
        registry.close()

        retirement.diagnostics().state shouldBeEqualTo TenantConnectionPoolRetirementState.COMPLETED
        verify(exactly = 0) { tenantPool.dispose() }
    }

    @Test
    fun `retired_generation_limit_rejects_without_transfer`() {
        val replacementPool = freshPool()
        val rejectedPool = freshPool()
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf("tenant-a" to TenantConnectionPoolEntry.owned(tenantPool)),
            limits = DynamicTenantConnectionPoolRegistryLimits(maxRetiredGenerations = 1),
        )
        val lease = registry.acquire("tenant-a")
        registry.replace("tenant-a", TenantConnectionPoolEntry.owned(replacementPool))

        assertFailsWith<IllegalStateException> {
            registry.replace("tenant-a", TenantConnectionPoolEntry.owned(rejectedPool))
        }
        verify(exactly = 0) { rejectedPool.dispose() }

        lease.close()
        registry.close()
        verify(exactly = 1) { tenantPool.dispose() }
        verify(exactly = 1) { replacementPool.dispose() }
    }

    @Test
    fun `limits_and_disposed_pool_are_rejected_before_ownership_transfer`() {
        assertFailsWith<IllegalArgumentException> {
            DynamicTenantConnectionPoolRegistryLimits(maxRoutes = 0)
        }
        assertFailsWith<IllegalArgumentException> {
            DynamicTenantConnectionPoolRegistryLimits(maxRetiredGenerations = 0)
        }
        assertFailsWith<IllegalArgumentException> {
            DynamicTenantConnectionPoolRegistryLimits(closeTimeout = Duration.ZERO)
        }

        val disposedPool = freshPool()
        every { disposedPool.isDisposed } returns true
        val registry = DynamicTenantConnectionPoolRegistry<String>()
        assertFailsWith<IllegalArgumentException> {
            registry.register("tenant-a", TenantConnectionPoolEntry.owned(disposedPool))
        }
        verify(exactly = 0) { disposedPool.dispose() }
        registry.close()
    }

    @Test
    fun `diagnostics_are_low_cardinality_and_opaque`() {
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf("tenant-secret" to TenantConnectionPoolEntry.borrowed(tenantPool)),
        )
        val retirement = registry.unregister("tenant-secret") ?: error("retirement is required")

        val registryDiagnostics = registry.diagnostics()
        val retirementDiagnostics = retirement.diagnostics()
        registryDiagnostics.toString() shouldNotContain "tenant-secret"
        retirementDiagnostics.toString() shouldNotContain "tenant-secret"
        retirementDiagnostics.state shouldBeEqualTo TenantConnectionPoolRetirementState.COMPLETED
        registry.close()
    }

    @Test
    fun `close_timeout_keeps_registry_closing_until_lease_drains`() {
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf("tenant-a" to TenantConnectionPoolEntry.owned(tenantPool)),
            limits = DynamicTenantConnectionPoolRegistryLimits(closeTimeout = 50.milliseconds),
        )
        val lease = registry.acquire("tenant-a")

        assertFailsWith<TimeoutException> { registry.close() }
        registry.diagnostics().state shouldBeEqualTo DynamicTenantConnectionPoolRegistryState.CLOSING
        assertFailsWith<IllegalStateException> { registry.acquire("tenant-a") }
        assertFailsWith<IllegalStateException> {
            registry.register("tenant-b", TenantConnectionPoolEntry.owned(freshPool()))
        }

        lease.close()
        registry.close()
        registry.diagnostics().state shouldBeEqualTo DynamicTenantConnectionPoolRegistryState.CLOSED
        verify(exactly = 1) { tenantPool.dispose() }
    }

    @Test
    fun `concurrent_close_shares_completion`() {
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf("tenant-a" to TenantConnectionPoolEntry.owned(tenantPool)),
        )
        val lease = registry.acquire("tenant-a")
        val secondStarted = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)

        try {
            val first = executor.submit<Unit> { registry.close() }
            val second = executor.submit<Unit> {
                secondStarted.countDown()
                registry.close()
            }
            secondStarted.await(5.seconds).shouldBeTrue()
            first.isDone.shouldBeFalse()
            second.isDone.shouldBeFalse()

            lease.close()
            first.get(5, java.util.concurrent.TimeUnit.SECONDS)
            second.get(5, java.util.concurrent.TimeUnit.SECONDS)
        } finally {
            lease.close()
            executor.shutdownNow()
        }

        verify(exactly = 1) { tenantPool.dispose() }
        registry.diagnostics().state shouldBeEqualTo DynamicTenantConnectionPoolRegistryState.CLOSED
    }

    @Test
    fun `close_suspending_preserves_caller_cancellation`() = runSuspendIO {
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf("tenant-a" to TenantConnectionPoolEntry.borrowed(tenantPool)),
        )
        val cancellation = CancellationException("caller cancelled")
        val observed = java.util.concurrent.atomic.AtomicReference<Throwable>()

        val caller = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                currentCoroutineContext().cancel(cancellation)
                registry.closeSuspending()
            } catch (failure: Throwable) {
                observed.set(failure)
            }
        }
        caller.join()

        observed.get() shouldBeEqualTo cancellation
        registry.diagnostics().state shouldBeEqualTo DynamicTenantConnectionPoolRegistryState.CLOSED
    }

    @Test
    fun `disposal_failure_is_reported_by_retirement_and_registry_close`() {
        val failure = IllegalStateException("dispose failed")
        every { tenantPool.dispose() } throws failure
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf("tenant-a" to TenantConnectionPoolEntry.owned(tenantPool)),
        )
        val retirement = registry.unregister("tenant-a") ?: error("retirement is required")

        val retirementFailure = assertFailsWith<IllegalStateException> {
            retirement.awaitBlocking(5.seconds)
        }
        retirementFailure shouldBeEqualTo failure
        val closeFailure = assertFailsWith<IllegalStateException> { registry.close() }
        closeFailure shouldBeEqualTo failure
        registry.diagnostics().failedRetirements shouldBeEqualTo 1
        verify(exactly = 1) { tenantPool.dispose() }
    }

    @Test
    fun `disposal_failures_are_aggregated`() {
        val firstFailure = IllegalStateException("tenant-a dispose failed")
        val secondPool = freshPool()
        val secondFailure = IllegalArgumentException("tenant-b dispose failed")
        every { tenantPool.dispose() } throws firstFailure
        every { secondPool.dispose() } throws secondFailure
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf(
                "tenant-a" to TenantConnectionPoolEntry.owned(tenantPool),
                "tenant-b" to TenantConnectionPoolEntry.owned(secondPool),
            ),
        )
        val schedulerField = registry.javaClass.getDeclaredField("disposalScheduler")
        schedulerField.isAccessible = true
        schedulerField.set(registry, { task: Runnable -> task.run() })

        val failure = assertFailsWith<IllegalStateException> { registry.close() }
        failure shouldBeEqualTo firstFailure
        failure.suppressed.single() shouldBeEqualTo secondFailure
        registry.diagnostics().failedRetirements shouldBeEqualTo 2
        verify(exactly = 1) { tenantPool.dispose() }
        verify(exactly = 1) { secondPool.dispose() }
    }

    @Test
    fun `error_is_rethrown_after_all_disposal_signals`() {
        val fatalFailure = AssertionError("fatal dispose failure")
        val secondPool = freshPool()
        val secondFailure = IllegalStateException("second dispose failure")
        every { tenantPool.dispose() } throws fatalFailure
        every { secondPool.dispose() } throws secondFailure
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf(
                "tenant-a" to TenantConnectionPoolEntry.owned(tenantPool),
                "tenant-b" to TenantConnectionPoolEntry.owned(secondPool),
            ),
        )
        val schedulerField = registry.javaClass.getDeclaredField("disposalScheduler")
        schedulerField.isAccessible = true
        schedulerField.set(registry, { task: Runnable -> task.run() })

        val failure = assertFailsWith<AssertionError> { registry.close() }
        failure shouldBeEqualTo fatalFailure
        registry.diagnostics().failedRetirements shouldBeEqualTo 2
        verify(exactly = 1) { tenantPool.dispose() }
        verify(exactly = 1) { secondPool.dispose() }
    }

    @Test
    fun `close_suspending_preserves_cancellation_and_cleanup_failure`() = runSuspendIO {
        val cleanupFailure = IllegalStateException("dispose failed")
        every { tenantPool.dispose() } throws cleanupFailure
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf("tenant-a" to TenantConnectionPoolEntry.owned(tenantPool)),
        )
        val schedulerField = registry.javaClass.getDeclaredField("disposalScheduler")
        schedulerField.isAccessible = true
        schedulerField.set(registry, { task: Runnable -> task.run() })
        val cancellation = CancellationException("caller cancelled")
        val observed = java.util.concurrent.atomic.AtomicReference<Throwable>()

        val caller = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                currentCoroutineContext().cancel(cancellation)
                registry.closeSuspending()
            } catch (failure: Throwable) {
                observed.set(failure)
            }
        }
        caller.join()

        val failure = observed.get()
        failure shouldBeSameInstanceAs cancellation
        failure.suppressed.single() shouldBeSameInstanceAs cleanupFailure
        verify(exactly = 1) { tenantPool.dispose() }
    }

    @Test
    fun `executor_rejection_completes_retirement`() {
        val registry = DynamicTenantConnectionPoolRegistry(
            initialEntries = mapOf("tenant-a" to TenantConnectionPoolEntry.owned(tenantPool)),
        )
        val schedulerField = registry.javaClass.getDeclaredField("disposalScheduler")
        schedulerField.isAccessible = true
        schedulerField.set(registry, { _: Runnable -> throw RejectedExecutionException("scheduler rejected") })

        val retirement = registry.unregister("tenant-a") ?: error("retirement is required")
        val failure = assertFailsWith<RejectedExecutionException> {
            retirement.awaitBlocking(5.seconds)
        }
        failure.message shouldContain "rejected"
        retirement.diagnostics().failureKind shouldBeEqualTo TenantConnectionPoolRetirementFailureKind.RESERVATION
        registry.diagnostics().failedRetirements shouldBeEqualTo 1
        assertFailsWith<RejectedExecutionException> { registry.close() }
    }

    private fun freshPool(): ConnectionPool = mockk<ConnectionPool>(relaxed = true).also {
        every { it.isDisposed } returns false
    }

    private infix fun String.shouldNotContain(value: String) {
        check(!contains(value)) { "Expected '$this' not to contain '$value'." }
    }
}

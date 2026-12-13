@file:Suppress(
    "ThrowingExceptionFromFinally",
    "TooManyFunctions",
    "TooGenericExceptionCaught",
    "ReturnCount",
    "ThrowsCount",
)

package io.bluetape4k.r2dbc.pool

import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.warn
import io.r2dbc.pool.ConnectionPool
import io.r2dbc.spi.Connection
import io.r2dbc.spi.ConnectionFactory
import io.r2dbc.spi.ConnectionFactoryMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.reactivestreams.Publisher
import java.util.Collections
import java.util.ConcurrentModificationException
import java.util.IdentityHashMap
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.jvm.JvmSynthetic
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds

/** registry가 [ConnectionPool] lifecycle을 종료할 책임이 있는지 나타냅니다. */
public enum class TenantConnectionPoolOwnership {
    /** pool lifecycle을 registry가 소유하며 마지막 route drain 뒤 pool을 dispose합니다. */
    OWNED,

    /** pool lifecycle은 caller가 소유하며 registry는 pool을 dispose하지 않습니다. */
    BORROWED,
}

/**
 * dynamic tenant registry에 등록할 pool과 lifecycle ownership을 표현합니다.
 *
 * raw [ConnectionPool]은 factory가 반환한 private entry에만 보관됩니다. 등록 뒤 public lease가
 * raw pool을 다시 노출하지 않으므로 pool dispose 권한은 trusted control plane과 registry 내부에
 * 남습니다. tenant parsing, authentication/authorization, pool readiness 검사는 caller 책임입니다.
 */
public interface TenantConnectionPoolEntry {

    /** 이 entry의 pool lifecycle ownership입니다. */
    public val ownership: TenantConnectionPoolOwnership

    public companion object {
        /** registry가 pool lifecycle을 소유하는 entry를 만듭니다. */
        public fun owned(pool: ConnectionPool): TenantConnectionPoolEntry =
            DynamicTenantConnectionPoolEntry(pool, TenantConnectionPoolOwnership.OWNED)

        /** caller가 pool lifecycle을 소유하는 entry를 만듭니다. */
        public fun borrowed(pool: ConnectionPool): TenantConnectionPoolEntry =
            DynamicTenantConnectionPoolEntry(pool, TenantConnectionPoolOwnership.BORROWED)
    }
}

/**
 * dynamic registry가 보유한 한 route generation의 connection factory lease입니다.
 *
 * [connectionFactory]는 [ConnectionPool]이 아닌 delegating wrapper입니다. lease를 더 이상 사용하지
 * 않을 때 반드시 [close] 또는 [closeSuspending]을 호출해야 하며, publisher를 callback 밖으로
 * 반환하는 비동기 작업은 lease를 직접 보유하고 작업 완료 뒤 닫아야 합니다.
 */
public interface TenantConnectionPoolLease: AutoCloseable {

    /** pool dispose 권한을 노출하지 않는 connection factory wrapper입니다. */
    public val connectionFactory: ConnectionFactory

    /** release를 예약하고 즉시 반환합니다. release/dispose 실패는 [closeSuspending]에서 관찰합니다. */
    public override fun close()

    /** release와 필요한 pool retirement completion을 비차단 방식으로 기다립니다. */
    public suspend fun closeSuspending()
}

/** retirement가 관찰할 수 있는 lifecycle 상태입니다. */
public enum class TenantConnectionPoolRetirementState {
    DRAINING,
    DISPOSAL_SCHEDULED,
    COMPLETED,
    FAILED,
}

/** retirement failure의 low-cardinality 원인입니다. */
public enum class TenantConnectionPoolRetirementFailureKind {
    NONE,
    DISPOSE,
    RESERVATION,
    TIMEOUT,
    FATAL,
}

/** dynamic registry lifecycle 상태입니다. */
public enum class DynamicTenantConnectionPoolRegistryState {
    OPEN,
    CLOSING,
    CLOSED,
}

/**
 * retirement의 raw key와 pool 정보를 제외한 진단 값입니다.
 *
 * [age]는 retirement 생성 이후 경과 시간이며, [activeLeases]는 해당 generation에 남은 lease 수입니다.
 */
public data class TenantConnectionPoolRetirementDiagnostics(
    public val id: Long,
    public val generation: Long,
    public val state: TenantConnectionPoolRetirementState,
    public val failureKind: TenantConnectionPoolRetirementFailureKind,
    public val activeLeases: Int,
    public val age: Duration,
)

/** registry 전체의 low-cardinality lifecycle 진단 값입니다. */
public data class DynamicTenantConnectionPoolRegistryDiagnostics(
    public val id: Long,
    public val state: DynamicTenantConnectionPoolRegistryState,
    public val activeRetirements: Int,
    public val failedRetirements: Int,
)

/**
 * dynamic registry의 admission과 caller wait 정책입니다.
 *
 * route/generation 제한은 자원 고갈을 막는 admission guard이며, lease를 강제로 닫거나 pool을
 * 조기 dispose하지 않습니다. [allowSharedPool]은 동일 isolation domain을 trusted control plane이
 * 검증했을 때만 선택해야 합니다.
 */
public data class DynamicTenantConnectionPoolRegistryLimits(
    public val maxRoutes: Int = 1024,
    public val maxRetiredGenerations: Int = 1024,
    public val allowSharedPool: Boolean = false,
    public val closeTimeout: Duration = 30.seconds,
) {

    init {
        require(maxRoutes >= 1) { "maxRoutes must be at least 1." }
        require(maxRetiredGenerations >= 1) { "maxRetiredGenerations must be at least 1." }
        require(closeTimeout.isFinite() && closeTimeout > Duration.ZERO) {
            "closeTimeout must be finite and positive."
        }
    }
}

/**
 * route가 사라진 뒤 generation drain과 owned pool disposal completion을 표현합니다.
 *
 * timeout은 caller의 wait bound일 뿐 background cleanup을 취소하지 않습니다. timeout 뒤에도
 * lease를 닫고 다시 [await]하거나 registry close를 호출해 최종 상태를 관찰할 수 있습니다.
 */
public class TenantConnectionPoolRetirement private constructor(
    private val delegate: RetirementDelegate,
) {

    internal companion object {
        @JvmSynthetic
        internal fun create(delegate: Any): TenantConnectionPoolRetirement =
            TenantConnectionPoolRetirement(delegate as RetirementDelegate)
    }

    /** opaque retirement id입니다. */
    public val id: Long
        get() = delegate.id

    /** retire된 route generation입니다. */
    public val generation: Long
        get() = delegate.generation

    /** raw key와 pool 정보가 없는 현재 retirement 진단을 반환합니다. */
    public fun diagnostics(): TenantConnectionPoolRetirementDiagnostics = delegate.diagnostics()

    /** registry 기본 [DynamicTenantConnectionPoolRegistryLimits.closeTimeout]으로 blocking wait합니다. */
    public fun awaitBlocking() {
        delegate.awaitBlocking(delegate.defaultTimeout)
    }

    /** 지정한 finite positive timeout 동안 blocking wait합니다. */
    public fun awaitBlocking(timeout: Duration) {
        delegate.awaitBlocking(timeout)
    }

    /** registry 기본 close timeout을 사용해 비차단 suspend wait를 수행합니다. */
    public suspend fun await() {
        delegate.await(delegate.defaultTimeout)
    }

    /** 지정한 timeout 동안 비차단 suspend wait를 수행합니다. */
    public suspend fun await(timeout: Duration) {
        delegate.await(timeout)
    }
}

/** public retirement wrapper가 사용하는 internal completion contract입니다. */
private interface RetirementDelegate {
    val id: Long
    val generation: Long
    val defaultTimeout: Duration
    fun diagnostics(): TenantConnectionPoolRetirementDiagnostics
    fun awaitBlocking(timeout: Duration)
    suspend fun await(timeout: Duration)
}

private class DynamicTenantConnectionPoolEntry(
    val pool: ConnectionPool,
    override val ownership: TenantConnectionPoolOwnership,
): TenantConnectionPoolEntry

private class DelegatingConnectionFactory(
    private val pool: ConnectionPool,
): ConnectionFactory {

    override fun create(): Publisher<out Connection> = pool.create()

    override fun getMetadata(): ConnectionFactoryMetadata = pool.metadata
}

private val defaultDisposalScheduler: (Runnable) -> Unit = { task ->
    Dispatchers.IO.dispatch(EmptyCoroutineContext, task)
}

/**
 * 실행 중 tenant route를 교체·해제할 수 있는 connection pool registry입니다.
 *
 * route mutation은 현재 route table과 generation별 lease를 원자적으로 갱신합니다. 새 lookup은
 * 새 pool을 사용하고 기존 lease는 old pool을 계속 사용합니다. [TenantConnectionPoolEntry.owned]는
 * 마지막 route와 lease가 사라진 뒤 pool을 dispose하며, [TenantConnectionPoolEntry.borrowed]는
 * pool을 종료하지 않습니다. 기본값은 shared pool alias를 거부하므로 동일 isolation domain을
 * 명시적으로 검증한 trusted control plane만 [DynamicTenantConnectionPoolRegistryLimits.allowSharedPool]을
 * 켜야 합니다.
 *
 * tenant key canonicalization, authentication/authorization, readiness, transaction, request context와
 * framework lifecycle callback은 caller 책임입니다. lease를 닫지 않으면 retirement와 close가
 * [DynamicTenantConnectionPoolRegistryLimits.closeTimeout] 뒤에도 [DynamicTenantConnectionPoolRegistryState.CLOSING]
 * 상태로 남을 수 있습니다.
 */
public class DynamicTenantConnectionPoolRegistry<K: Any>: AutoCloseable {

    private constructor(
        initialEntries: Map<K, TenantConnectionPoolEntry>,
        limits: DynamicTenantConnectionPoolRegistryLimits,
        disposalScheduler: (Runnable) -> Unit,
    ) {
        this.limits = limits
        this.disposalScheduler = disposalScheduler
        initialize(initialEntries)
    }

    /** 빈 dynamic registry를 만듭니다. */
    public constructor(): this(emptyMap(), DynamicTenantConnectionPoolRegistryLimits(), defaultDisposalScheduler)

    /** 초기 route를 검증한 뒤 등록하는 dynamic registry를 만듭니다. */
    public constructor(initialEntries: Map<K, TenantConnectionPoolEntry>): this(
        initialEntries,
        DynamicTenantConnectionPoolRegistryLimits(),
        defaultDisposalScheduler,
    )

    /** 초기 route와 admission/timeout 정책을 함께 지정합니다. */
    public constructor(
        initialEntries: Map<K, TenantConnectionPoolEntry>,
        limits: DynamicTenantConnectionPoolRegistryLimits,
    ): this(initialEntries, limits, defaultDisposalScheduler)

    private val lock = ReentrantLock()
    private lateinit var limits: DynamicTenantConnectionPoolRegistryLimits
    private lateinit var disposalScheduler: (Runnable) -> Unit
    private val registryId: Long = registryIds.incrementAndGet()
    private val routes = LinkedHashMap<K, RouteState>()
    private val generationHistory = HashMap<K, Long>()
    private val holders = IdentityHashMap<ConnectionPool, PoolHolder>()

    @Volatile
    private var routeKeys: Set<K> = emptySet()

    @Volatile
    private var lifecycleState: DynamicTenantConnectionPoolRegistryState = DynamicTenantConnectionPoolRegistryState.OPEN

    private var closeCompletion: CompletableFuture<Unit>? = null
    private var closeFailure: Throwable? = null
    private var activeRetirements: Int = 0
    private var failedRetirements: Int = 0

    /** 현재 route key의 변경 불가 집합입니다. */
    public val keys: Set<K>
        get() = routeKeys

    /** registry의 opaque id, lifecycle state, retirement 수를 반환합니다. */
    public fun diagnostics(): DynamicTenantConnectionPoolRegistryDiagnostics = lock.withLock {
        DynamicTenantConnectionPoolRegistryDiagnostics(
            id = registryId,
            state = lifecycleState,
            activeRetirements = activeRetirements,
            failedRetirements = failedRetirements,
        )
    }

    /** 열린 route의 현재 generation을 반환합니다. */
    public fun generation(key: K): Long = lock.withLock {
        validateKey(key)
        ensureOpen()
        routes[key]?.generation
            ?: throw NoSuchElementException("No connection pool configured for the requested key.")
    }

    /** 새 tenant route를 등록합니다. 이미 존재하는 key와 admission 초과는 원자적으로 거부합니다. */
    public fun register(key: K, entry: TenantConnectionPoolEntry) {
        val actions = Actions()
        lock.withLock {
            validateKey(key)
            ensureOpen()
            require(!routes.containsKey(key)) {
                "A connection pool is already configured for the requested key."
            }
            check(routes.size < limits.maxRoutes) {
                "The maximum route limit has been reached."
            }

            val poolEntry = validateEntry(entry)
            val generation = nextGenerationValueLocked(key, generationHistory[key])
            val holder = attachHolderLocked(poolEntry, null)
            generationHistory[key] = generation
            routes[key] = RouteState(key, generation, holder)
            refreshRouteKeysLocked()
        }
        flush(actions)
    }

    /** 현재 route를 새 entry로 교체하고 old generation retirement를 반환합니다. */
    public fun replace(key: K, entry: TenantConnectionPoolEntry): TenantConnectionPoolRetirement =
        replaceInternal(key, null, entry)

    /** expected generation이 현재 값과 일치할 때만 route를 교체합니다. */
    public fun replace(
        key: K,
        expectedGeneration: Long,
        entry: TenantConnectionPoolEntry,
    ): TenantConnectionPoolRetirement = replaceInternal(key, expectedGeneration, entry)

    /** route를 제거하고 generation drain 결과를 반환합니다. 없는 key는 null입니다. */
    public fun unregister(key: K): TenantConnectionPoolRetirement? {
        val actions = Actions()
        val result = lock.withLock {
            validateKey(key)
            ensureOpen()
            val route = routes[key] ?: return@withLock null
            ensureRetirementCapacityLocked()
            routes.remove(key)
            val retirement = retireRouteLocked(route, actions)
            refreshRouteKeysLocked()
            retirement.publicHandle
        }
        flush(actions)
        return result
    }

    /** 열린 route의 dispose 권한 없는 connection factory lease를 획득합니다. */
    public fun acquire(key: K): TenantConnectionPoolLease {
        lock.withLock {
            validateKey(key)
            ensureOpen()
            val route = routes[key]
                ?: throw NoSuchElementException("No connection pool configured for the requested key.")
            route.activeLeases += 1
            return Lease(this, route, DelegatingConnectionFactory(route.holder.pool))
        }
    }

    /**
     * callback 동안 lease를 유지하고 callback 종료 후 release completion까지 기다립니다.
     * callback 밖으로 publisher를 반환해야 하면 [acquire]를 사용해 lease를 직접 관리해야 합니다.
     */
    public suspend fun <R> withPool(
        key: K,
        block: suspend (ConnectionFactory) -> R,
    ): R {
        val lease = acquire(key)
        var primaryFailure: Throwable? = null
        try {
            return block(lease.connectionFactory)
        } catch (failure: Throwable) {
            primaryFailure = failure
            throw failure
        } finally {
            try {
                lease.closeSuspending()
            } catch (cleanupFailure: Throwable) {
                val primary = primaryFailure
                if (primary == null) {
                    throw cleanupFailure
                }
                if (cleanupFailure is Error) {
                    cleanupFailure.addSuppressed(primary)
                    throw cleanupFailure
                }
                if (cleanupFailure !== primary) {
                    primary.addSuppressed(cleanupFailure)
                }
            }
        }
    }

    /** 모든 route를 retire하고 close timeout 동안 shared completion을 blocking wait합니다. */
    override fun close() {
        val completion = beginClose()
        awaitBlockingFuture(completion, limits.closeTimeout)
    }

    /** caller cancellation과 독립적으로 cleanup을 완료한 뒤 cancellation/failure를 재전파합니다. */
    public suspend fun closeSuspending() {
        val callerContext = currentCoroutineContext()
        val completion = beginClose()
        var cleanupFailure: Throwable? = null
        try {
            cleanupFailure = withContext(NonCancellable) {
                awaitSuspendingFuture(completion, limits.closeTimeout)
            }
        } catch (failure: Throwable) {
            cleanupFailure = failure
        }

        try {
            callerContext.ensureActive()
        } catch (cancellation: CancellationException) {
            cleanupFailure?.let { failure ->
                if (failure !== cancellation && cancellation.suppressed.none { it === failure }) {
                    cancellation.addSuppressed(failure)
                }
            }
            throw cancellation
        }
        cleanupFailure?.let { throw it }
    }

    private fun initialize(initialEntries: Map<K, TenantConnectionPoolEntry>) {
        require(initialEntries.size <= limits.maxRoutes) {
            "The initial route count exceeds maxRoutes."
        }

        val validatedEntries = LinkedHashMap<K, DynamicTenantConnectionPoolEntry>(initialEntries.size)
        val initialHolders = IdentityHashMap<ConnectionPool, PoolHolder>()
        initialEntries.forEach { (key, entry) ->
            requireNotNull(key) { "Tenant key must not be null." }
            val poolEntry = validateEntry(entry)
            val existing = initialHolders[poolEntry.pool]
            if (existing != null) {
                require(limits.allowSharedPool) {
                    "Shared pool identity requires allowSharedPool=true."
                }
                require(existing.ownership == poolEntry.ownership) {
                    "The same pool cannot be registered with different ownership."
                }
            } else {
                initialHolders[poolEntry.pool] = PoolHolder(poolEntry.pool, poolEntry.ownership)
            }
            validatedEntries[key] = poolEntry
        }

        lock.withLock {
            validatedEntries.forEach { (key, entry) ->
                val holder = initialHolders[entry.pool]
                    ?: error("Validated entry holder is missing.")
                holder.routeReferences += 1
                routes[key] = RouteState(key, 1L, holder)
                generationHistory[key] = 1L
            }
            initialHolders.forEach { (pool, holder) -> holders[pool] = holder }
            refreshRouteKeysLocked()
        }
    }

    private fun replaceInternal(
        key: K,
        expectedGeneration: Long?,
        entry: TenantConnectionPoolEntry,
    ): TenantConnectionPoolRetirement {
        val actions = Actions()
        val result = lock.withLock {
            validateKey(key)
            ensureOpen()
            val oldRoute = routes[key]
                ?: throw NoSuchElementException("No connection pool configured for the requested key.")
            if (expectedGeneration != null && oldRoute.generation != expectedGeneration) {
                throw ConcurrentModificationException("The tenant route generation is stale.")
            }
            val poolEntry = validateEntry(entry)
            ensureRetirementCapacityLocked()
            val generation = nextGenerationValueLocked(key, oldRoute.generation)
            val newHolder = attachHolderLocked(poolEntry, oldRoute.holder)
            newHolder.routeReferences += 1
            generationHistory[key] = generation
            routes[key] = RouteState(key, generation, newHolder)
            val retirement = retireRouteLocked(oldRoute, actions)
            refreshRouteKeysLocked()
            retirement.publicHandle
        }
        flush(actions)
        return result
    }

    private fun validateEntry(entry: TenantConnectionPoolEntry): DynamicTenantConnectionPoolEntry {
        val internal = entry as? DynamicTenantConnectionPoolEntry
            ?: throw IllegalArgumentException("Entry must be created by TenantConnectionPoolEntry.owned or borrowed.")
        require(!internal.pool.isDisposed) { "A disposed connection pool cannot be registered." }
        return internal
    }

    private fun attachHolderLocked(
        entry: DynamicTenantConnectionPoolEntry,
        replacing: PoolHolder?,
    ): PoolHolder {
        val existing = holders[entry.pool]
        if (existing != null) {
            check(!existing.quarantined && existing.state == HolderState.ACTIVE) {
                "The connection pool identity is already retiring or failed."
            }
            require(existing.ownership == entry.ownership) {
                "The same pool cannot be registered with different ownership."
            }
            if (existing !== replacing) {
                require(limits.allowSharedPool) {
                    "Shared pool identity requires allowSharedPool=true."
                }
            }
            return existing
        }

        val holder = PoolHolder(entry.pool, entry.ownership)
        holders[entry.pool] = holder
        return holder
    }

    private fun nextGenerationValueLocked(key: K, previous: Long?): Long {
        val last = previous ?: generationHistory[key] ?: 0L
        check(last != Long.MAX_VALUE) { "Tenant route generation overflowed." }
        return last + 1L
    }

    private fun validateKey(key: K) {
        requireNotNull(key) { "Tenant key must not be null." }
    }

    private fun ensureRetirementCapacityLocked() {
        check(activeRetirements < limits.maxRetiredGenerations) {
            "The maximum retired generation limit has been reached."
        }
    }

    private fun retireRouteLocked(route: RouteState, actions: Actions): GenerationRetirement {
        check(route.retirement == null) { "The route generation is already retired." }
        val retirement = GenerationRetirement(route.key, route.generation, route.holder, route.activeLeases)
        route.retirement = retirement
        route.holder.routeReferences -= 1
        route.holder.retirements += retirement
        activeRetirements += 1
        if (retirement.activeLeases == 0) {
            onGenerationDrainedLocked(retirement, actions)
        }
        return retirement
    }

    private fun onGenerationDrainedLocked(retirement: GenerationRetirement, actions: Actions) {
        if (retirement.isTerminal) return
        val holder = retirement.holder
        if (holder.ownership == TenantConnectionPoolOwnership.BORROWED || holder.routeReferences > 0) {
            finishRetirementLocked(retirement, null, TenantConnectionPoolRetirementFailureKind.NONE, actions)
            maybeRemoveBorrowedHolderLocked(holder)
            return
        }

        if (holder.retirements.all { it.activeLeases == 0 }) {
            if (!holder.disposalScheduled) {
                holder.disposalScheduled = true
                holder.quarantined = true
                holder.retirements.forEach { pending ->
                    if (!pending.isTerminal) {
                        pending.state = TenantConnectionPoolRetirementState.DISPOSAL_SCHEDULED
                    }
                }
                actions.schedules += holder
            }
        }
    }

    private fun maybeRemoveBorrowedHolderLocked(holder: PoolHolder) {
        if (holder.ownership == TenantConnectionPoolOwnership.BORROWED &&
            holder.routeReferences == 0 &&
            holder.retirements.isEmpty()
        ) {
            holders.remove(holder.pool)
        }
    }

    private fun finishRetirementLocked(
        retirement: GenerationRetirement,
        failure: Throwable?,
        failureKind: TenantConnectionPoolRetirementFailureKind,
        actions: Actions,
    ) {
        if (retirement.isTerminal) return
        retirement.failure = failure
        retirement.failureKind = failureKind
        retirement.state = if (failure == null) {
            TenantConnectionPoolRetirementState.COMPLETED
        } else {
            TenantConnectionPoolRetirementState.FAILED
        }
        retirement.holder.retirements.remove(retirement)
        activeRetirements -= 1
        if (failure != null) {
            failedRetirements += 1
            aggregateCloseFailureLocked(failure)
        }
        actions.retirements += retirement
        maybeFinalizeCloseLocked(actions)
    }

    private fun aggregateCloseFailureLocked(failure: Throwable) {
        val existing = closeFailure
        if (existing == null) {
            closeFailure = failure
        } else if (existing !== failure) {
            existing.addSuppressed(failure)
        }
    }

    private fun maybeFinalizeCloseLocked(actions: Actions) {
        if (lifecycleState == DynamicTenantConnectionPoolRegistryState.CLOSING && activeRetirements == 0) {
            lifecycleState = DynamicTenantConnectionPoolRegistryState.CLOSED
            actions.closeCompletion = closeCompletion
        }
    }

    private fun beginClose(): CompletableFuture<Unit> {
        val actions = Actions()
        val completion = lock.withLock {
            val existing = closeCompletion
            if (existing != null) {
                existing
            } else {
                val created = CompletableFuture<Unit>()
                closeCompletion = created
                lifecycleState = DynamicTenantConnectionPoolRegistryState.CLOSING
                val currentRoutes = routes.values.toList()
                routes.clear()
                refreshRouteKeysLocked()
                currentRoutes.forEach { route ->
                    retireRouteLocked(route, actions)
                }
                maybeFinalizeCloseLocked(actions)
                created
            }
        }
        flush(actions)
        return completion
    }

    private fun scheduleDisposal(holder: PoolHolder) {
        try {
            disposalScheduler(Runnable { disposeHolder(holder) })
        } catch (failure: Throwable) {
            val actions = Actions()
            lock.withLock {
                val failureKind = if (failure is Error) {
                    TenantConnectionPoolRetirementFailureKind.FATAL
                } else {
                    TenantConnectionPoolRetirementFailureKind.RESERVATION
                }
                holder.retirements.toList().forEach { retirement ->
                    finishRetirementLocked(retirement, failure, failureKind, actions)
                }
                holder.state = HolderState.FAILED
                holder.failure = failure
            }
            flush(actions)
        }
    }

    private fun disposeHolder(holder: PoolHolder) {
        var failure: Throwable? = null
        try {
            holder.pool.dispose()
        } catch (throwable: Throwable) {
            failure = throwable
        }

        val actions = Actions()
        lock.withLock {
            holder.state = if (failure == null) HolderState.DISPOSED else HolderState.FAILED
            holder.failure = failure
            holder.retirements.toList().forEach { retirement ->
                val kind = when (failure) {
                    null -> TenantConnectionPoolRetirementFailureKind.NONE
                    is Error -> TenantConnectionPoolRetirementFailureKind.FATAL
                    else -> TenantConnectionPoolRetirementFailureKind.DISPOSE
                }
                finishRetirementLocked(retirement, failure, kind, actions)
            }
            if (failure == null) {
                holders.remove(holder.pool)
            }
        }
        if (failure != null) {
            val failureType = failure::class.simpleName
            log.warn {
                "Dynamic tenant connection pool disposal failed for registry=$registryId " +
                        "failure=$failureType"
            }
        }
        flush(actions)
    }

    private fun flush(actions: Actions) {
        actions.schedules.forEach(::scheduleDisposal)
        actions.retirements.forEach { retirement ->
            retirement.failure?.let {
                retirement.completion.completeExceptionally(it)
            }
                ?: retirement.completion.complete(Unit)
        }
        actions.closeCompletion?.let { completion ->
            closeFailure?.let { completion.completeExceptionally(it) } ?: completion.complete(Unit)
        }
    }

    private fun refreshRouteKeysLocked() {
        routeKeys = Collections.unmodifiableSet(LinkedHashSet(routes.keys))
    }

    private fun ensureOpen() {
        check(lifecycleState == DynamicTenantConnectionPoolRegistryState.OPEN) {
            "Dynamic tenant connection pool registry is closed or closing."
        }
    }

    private fun release(route: RouteState): CompletableFuture<Unit> {
        val actions = Actions()
        val completion = lock.withLock {
            check(route.activeLeases > 0) { "The tenant connection pool lease was released too many times." }
            route.activeLeases -= 1
            val retirement = route.retirement
            if (retirement == null) {
                CompletableFuture.completedFuture(Unit)
            } else {
                retirement.activeLeases -= 1
                if (route.activeLeases == 0) {
                    onGenerationDrainedLocked(retirement, actions)
                }
                retirement.completion
            }
        }
        flush(actions)
        return completion
    }

    private fun awaitBlockingFuture(future: CompletableFuture<Unit>, timeout: Duration) {
        validateTimeout(timeout)
        try {
            future.get(timeout.inWholeNanoseconds, TimeUnit.NANOSECONDS)
        } catch (failure: TimeoutException) {
            throw failure
        } catch (failure: InterruptedException) {
            Thread.currentThread().interrupt()
            throw failure
        } catch (failure: ExecutionException) {
            throw unwrapFailure(failure.cause ?: failure)
        }
    }

    private suspend fun awaitSuspendingFuture(future: CompletableFuture<Unit>, timeout: Duration): Throwable? {
        validateTimeout(timeout)
        val outcome = withTimeoutOrNull(timeout) { awaitFutureOutcome(future) }
        return outcome?.failure ?: if (outcome == null) {
            TimeoutException("Dynamic tenant connection pool registry close timed out.")
        } else {
            null
        }
    }

    private suspend fun awaitFutureOutcome(future: CompletableFuture<Unit>): AwaitOutcome {
        return suspendCancellableCoroutine { continuation ->
            future.whenComplete { _, failure ->
                if (!continuation.isActive) return@whenComplete
                continuation.resume(AwaitOutcome(failure?.let(::unwrapFailure)))
            }
        }
    }

    private data class AwaitOutcome(val failure: Throwable?)

    private fun validateTimeout(timeout: Duration) {
        require(timeout.isFinite() && timeout > Duration.ZERO) {
            "timeout must be finite and positive."
        }
    }

    private fun unwrapFailure(failure: Throwable): Throwable = when (failure) {
        is CompletionException -> failure.cause ?: failure
        is ExecutionException -> failure.cause ?: failure
        else -> failure
    }

    private inner class Actions {
        val schedules: MutableList<PoolHolder> = ArrayList()
        val retirements: MutableList<GenerationRetirement> = ArrayList()
        var closeCompletion: CompletableFuture<Unit>? = null
    }

    private inner class PoolHolder(
        val pool: ConnectionPool,
        val ownership: TenantConnectionPoolOwnership,
    ) {
        var routeReferences: Int = 0
        var disposalScheduled: Boolean = false
        var quarantined: Boolean = false
        var state: HolderState = HolderState.ACTIVE
        var failure: Throwable? = null
        val retirements: MutableList<GenerationRetirement> = ArrayList()
    }

    private enum class HolderState {
        ACTIVE,
        DISPOSED,
        FAILED,
    }

    private inner class RouteState(
        val key: K,
        val generation: Long,
        val holder: PoolHolder,
    ) {
        var activeLeases: Int = 0
        var retirement: GenerationRetirement? = null
    }

    private inner class GenerationRetirement(
        val key: K,
        override val generation: Long,
        val holder: PoolHolder,
        initialActiveLeases: Int,
    ): RetirementDelegate {
        override val id: Long = retirementIds.incrementAndGet()
        override val defaultTimeout: Duration = limits.closeTimeout
        val completion = CompletableFuture<Unit>()
        var activeLeases: Int = initialActiveLeases
        var state: TenantConnectionPoolRetirementState = TenantConnectionPoolRetirementState.DRAINING
        var failureKind: TenantConnectionPoolRetirementFailureKind = TenantConnectionPoolRetirementFailureKind.NONE
        var failure: Throwable? = null

        val publicHandle: TenantConnectionPoolRetirement = TenantConnectionPoolRetirement.create(this)

        val isTerminal: Boolean
            get() = state == TenantConnectionPoolRetirementState.COMPLETED ||
                    state == TenantConnectionPoolRetirementState.FAILED

        override fun diagnostics(): TenantConnectionPoolRetirementDiagnostics = lock.withLock {
            TenantConnectionPoolRetirementDiagnostics(
                id = id,
                generation = generation,
                state = state,
                failureKind = failureKind,
                activeLeases = activeLeases,
                age = (System.nanoTime() - createdAtNanos).coerceAtLeast(0L).nanoseconds,
            )
        }

        override fun awaitBlocking(timeout: Duration) {
            awaitBlockingFuture(completion, timeout)
        }

        override suspend fun await(timeout: Duration) {
            awaitSuspendingFuture(completion, timeout)?.let { throw it }
        }

        private val createdAtNanos: Long = System.nanoTime()
    }

    private inner class Lease(
        private val owner: DynamicTenantConnectionPoolRegistry<K>,
        private val route: RouteState,
        override val connectionFactory: ConnectionFactory,
    ): TenantConnectionPoolLease {
        private val releaseFuture = AtomicReference<CompletableFuture<Unit>?>(null)
        private val releaseStarted = AtomicBoolean(false)

        override fun close() {
            beginRelease()
        }

        override suspend fun closeSuspending() {
            val callerContext = currentCoroutineContext()
            val completion = beginRelease()
            var cleanupFailure: Throwable? = null
            try {
                cleanupFailure = withContext(NonCancellable) {
                    awaitFutureOutcome(completion).failure
                }
            } catch (failure: Throwable) {
                cleanupFailure = failure
            }
            try {
                callerContext.ensureActive()
            } catch (cancellation: CancellationException) {
                cleanupFailure?.let { failure ->
                    if (failure !== cancellation && cancellation.suppressed.none { it === failure }) {
                        cancellation.addSuppressed(failure)
                    }
                }
                throw cancellation
            }
            cleanupFailure?.let { throw it }
        }

        private fun beginRelease(): CompletableFuture<Unit> {
            releaseFuture.get()?.let { return it }
            if (releaseStarted.compareAndSet(false, true)) {
                val completion = try {
                    owner.release(route)
                } catch (failure: Throwable) {
                    CompletableFuture<Unit>().also { it.completeExceptionally(failure) }
                }
                releaseFuture.set(completion)
                return completion
            }
            while (true) {
                releaseFuture.get()?.let { return it }
                Thread.yield()
            }
        }
    }

    private companion object: KLogging() {
        private val registryIds = AtomicLong()
        private val retirementIds = AtomicLong()
    }
}

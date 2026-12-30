# Module bluetape4k-cache-hazelcast

English | [한국어](./README.ko.md)

`bluetape4k-cache-hazelcast` provides a Hazelcast-based JCache provider, coroutine-friendly cache implementations, and a
**Caffeine + Hazelcast IMap 2-tier near cache**.

> The former `bluetape4k-cache-hazelcast-near` module was merged into this module.

## Package / Import Stability

The cache folder reorganization moved this module under `cache/cache-hazelcast/`, but the Gradle project name, Maven artifact ID, and Kotlin packages remain stable:

- Gradle project: `:bluetape4k-cache-hazelcast`
- Maven artifact: `io.github.bluetape4k:bluetape4k-cache-hazelcast`
- Kotlin package root: `io.bluetape4k.cache`

No user import migration is required for the reorganization.

## Provided Features

- `HazelcastJCaching`
- `HazelcastSuspendCache`
- `HazelcastNearCache<V>`
- `HazelcastSuspendNearCache<V>`
- `ResilientHazelcastNearCache<V>`
- `ResilientHazelcastSuspendNearCache<V>`
- `HazelcastNearCacheConfig`
- `ResilientHazelcastNearCacheConfig`
- `HazelcastLocalCache<V>`
- `CaffeineHazelcastLocalCache<V>`
- `HazelcastEntryEventListener`
- sync / async / suspend memoizers based on `IMap`

## NearCache Architecture

Two main modes are supported:

- **Write-through**
  - front-cache hit returns immediately
  - front-cache miss reads from IMap and repopulates the front cache
  - synchronous and suspending `put` and `putAll` update the front cache after IMap succeeds. On failure or cancellation, they invalidate the affected local keys so the next read sees any partial writes.
  - invalidation is handled through `IMap` `EntryListener`

- **Write-behind (Resilient)**
  - front cache is updated immediately
  - remote writes are processed asynchronously through a queue
  - stale-read prevention and retry handling are built in

## Architecture Diagrams

### HazelcastNearCache Class Hierarchy

![HazelcastNearCache Class Hierarchy diagram](../../docs/images/readme-diagrams/cache-cache-hazelcast-diagram-01.png)

### HazelcastNearCache Runtime Flow

![HazelcastNearCache Runtime Flow diagram](../../docs/images/readme-diagrams/cache-cache-hazelcast-diagram-02.png)

### 2-Tier NearCache Sequence

![2-Tier NearCache Flow diagram](../../docs/images/readme-diagrams/cache-cache-hazelcast-sequence-01.png)

## Installation

```kotlin
dependencies {
    implementation("io.github.bluetape4k:bluetape4k-cache-hazelcast:${bluetape4kVersion}")
}
```

## Factory (`HazelcastCaches`)

`HazelcastCaches` offers convenient factory functions for JCache, suspend cache, near cache, and resilient near-cache variants.

## JCache-Based NearCache (`nearcache.jcache` package)

`NearJCache<K,V>` and
`SuspendNearJCache<K,V>` directly implement the JCache interface with a Caffeine (front) + Hazelcast IMap (back) structure.

The class and runtime diagrams above include the JCache adapters and the listener-related caveat, including why factory-created `SuspendNearJCache` uses `withoutListener(front, back)` for the Hazelcast client case.

## Near-Cache Capability

Hazelcast IMap native near caches are fully supported by the shared
`NearCacheOperations` / `SuspendNearCacheOperations` conformance suites.

Hazelcast JCache near-cache factories are intentionally listener-free because Hazelcast distributes JCache listener configuration through serialization and the current listener captures non-serializable front-cache state. Factory-created JCache near caches, including `HazelcastCaches.nearJCache(...)` and
`HazelcastNearJCache(...)`, support read-through and write-through, but peer front-cache propagation is not promised. Direct listener-backed construction is unsupported and covered by explicit tests.

The factory-created wrapper owns only its front cache for lifecycle purposes. Calling `close()` does not close the supplied Hazelcast instance or back cache. Cleanup failures are propagated with the first failure as primary and later failures as suppressed; a successful close is idempotent. If construction fails after front creation, rollback follows the same exception policy.

See the full [Near-Cache Backend Capability Matrix](../../docs/cache/near-cache-capability-matrix.md).

<!-- issue-1369-bulk-policy:start -->

## Bounded bulk front residency

<!-- contract: default-bypass; bounded-all-or-nothing; single-key-get-unchanged; repeated-back-read; legacy-safe-default -->

```kotlin
val cache = HazelcastCaches.nearJCache<String, User>(hazelcastInstance) {
    cacheName = "users"
    bulkFrontPopulationPolicy = BulkFrontPopulationPolicy.PopulateIfAtMost(128)
}
```

`BulkFrontPopulationPolicy.BypassFront` is the safe default for new config and a restored legacy stream. It returns every hit but can cause repeated back reads on repeated `getAll` calls. `BulkFrontPopulationPolicy.PopulateIfAtMost(n)`
stores all bulk back hits only when `backValues.size <= n`; it never stores a partial oversized batch. This entry count is not resident byte size or a back query size limit. Single-key `get()` population is unchanged.

The configuration MXBean reports `BYPASS_FRONT` or `POPULATE_IF_AT_MOST` and
`bulkFrontPopulationMaximumEntryCount`; `0` means not applicable for bypass. Choose a bound only after reviewing Caffeine capacity and local heap budget.
<!-- issue-1369-bulk-policy:end -->

<!-- nearjcache-clear-authority-contract -->

### #1368 Hazelcast NearJCache clear authority

`HazelcastCaches.nearJCache` defaults to `NearJCacheClearAuthority.DENY` and does not infer Hazelcast namespace ownership. `clear()`, `clearAllCache()`, and no-arg
`removeAll()` raise `SecurityException`; an exclusive owner must opt in with
`NearJCacheClearAuthority.EXCLUSIVE_BACK_CACHE`. Key-scoped `removeAll(keys)` is safe for a shared namespace. Listener-free factory creation does not change this authority, and `close()` closes only the wrapper front, not the Hazelcast back or instance.

```kotlin
val shared = HazelcastCaches.nearJCache<String, User>(hazelcastInstance)
shared.removeAll(setOf("tenant-a:key-1"))
val owner = HazelcastCaches.nearJCache<String, User>(
    hazelcastInstance,
    NearJCacheClearAuthority.EXCLUSIVE_BACK_CACHE,
) { cacheName = "users-owner" }
owner.clear()
```

<!-- /nearjcache-clear-authority-contract -->

## Class Structure

The main pieces are:

- blocking and coroutine NearCache operation interfaces
- `HazelcastNearCache` / `HazelcastSuspendNearCache`
- `HazelcastLocalCache` and its Caffeine-backed implementation
- `HazelcastEntryEventListener` for invalidation
- `HazelcastNearCacheConfig` for sizing and expiration rules

## Usage Examples

Typical usage includes:

- `HazelcastSuspendCache`
- `HazelcastNearCache`
- `HazelcastSuspendNearCache`
- resilient near-cache variants with retry configuration
- factory-based cache creation through `HazelcastCaches`

## `HazelcastNearCacheConfig` Options

Important options include:

- `cacheName`
- `maxLocalSize`
- `frontExpireAfterWrite`
- `frontExpireAfterAccess`
- `recordStats`

Validation rules from the Korean README still apply:

- `cacheName` must not be blank
- `maxLocalSize` must be greater than zero
- expiration durations must be greater than zero when configured

## `ResilientHazelcastNearCacheConfig` Options

Resilient configuration extends the normal near-cache configuration with queue sizes, retry behavior, failure-handling strategy, and write-behind controls.

## Registered `CachingProvider` List

When multiple JCache providers are present on the classpath, explicitly choose the Hazelcast provider when needed, especially in Spring or shared umbrella-module setups.

## Failure and lifecycle contract

The affected Caffeine suspend, Hazelcast suspend, and Redisson suspend/async memoizers order cache publication with clear. An evaluation started before clear can still return to its original caller, but cannot repopulate the cleared cache or overwrite a newer generation. This guarantee is local to the memoizer instance, not a distributed invalidation protocol.

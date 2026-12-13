# bluetape4k Probabilistic

In-memory probabilistic data structures for JVM applications.

This module provides dependency-free Bloom Filter and Counting Bloom Filter implementations. It does not use Guava or Eclipse Collections internally.

## Gradle

```kotlin
dependencies {
    implementation("io.github.bluetape4k:bluetape4k-probabilistic:${bluetape4kVersion}")
}
```

## Bloom Filter

```kotlin
import io.bluetape4k.probabilistic.bloomfilter.bloomFilter

val filter = bloomFilter<String>(
    expectedInsertions = 1_000_000L,
    fpp = 0.01,
)

if (!filter.mightContain(url)) {
    filter.put(url)
    crawl(url)
}
```

## Counting Bloom Filter

Use the separate counting API when temporary membership must support removal
without rebuilding the filter or adding Redis:

```kotlin
import io.bluetape4k.probabilistic.bloomfilter.countingBloomFilter

val filter = countingBloomFilter<String>(
    expectedInsertions = 100_000L,
    fpp = 0.01,
    maxCounter = 15,
)

filter.add("job-123")
filter.remove("job-123")
```

Repeated `add` calls increment the counters and one `remove` call reverses one
successful insertion. Counters saturate at `maxCounter` (the default is `15`)
instead of overflowing; the valid range is `1..255`. Insertions beyond that
limit are intentionally not counted and cannot all be reversed later. `remove` returns `false`
when any target counter is zero. Because a probabilistic filter cannot prove
that a value was inserted, removing an uninserted value that collides with all
of another value's hash positions can create a false negative. Callers must
remove only successful insertions. The counting implementation is not
thread-safe and uses one byte per counter, so it requires more memory than the
bitset Bloom Filter.

## Coroutine API

```kotlin
import io.bluetape4k.probabilistic.bloomfilter.suspendBloomFilter

val filter = suspendBloomFilter<String>(expectedInsertions = 100_000L, fpp = 0.01)

filter.put("https://example.com")
val exists = filter.mightContain("https://example.com")
```

The suspend implementation is still an in-memory, non-blocking operation. It does not switch dispatchers.

## Notes

- `mightContain(false)` means the element is definitely absent.
- `mightContain(true)` means the element may exist; false positives are possible.
- `put(false)` means all target bits were already set. It does not prove the element was previously inserted.
- The implementation is not thread-safe. Synchronize externally for concurrent writes.
- `putAll` only merges filters created with compatible settings and hashers.
- For distributed Redis-backed filters, use `infra/lettuce`.

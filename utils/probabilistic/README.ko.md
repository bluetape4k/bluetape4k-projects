# bluetape4k Probabilistic

JVM 애플리케이션에서 사용할 인메모리 확률적 자료구조 모듈입니다.

현재는 외부 구현 의존성 없이 직접 구현한 Bloom Filter, Counting Bloom Filter와 HyperLogLog를 제공합니다. 내부 구현에 Guava 또는 Eclipse Collections를 사용하지 않습니다.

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

필터를 다시 만들거나 Redis를 추가하지 않고 임시 membership을 삭제해야 하면
별도의 counting API를 사용합니다.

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

같은 원소를 여러 번 `add`하면 counter가 누적되고, `remove` 한 번은 성공한
삽입 한 번을 되돌립니다. counter는 `maxCounter`(기본값 `15`)에서 포화되며
overflow하지 않고, 허용 범위는 `1..255`입니다. 한도를 넘은 삽입 횟수는
기록되지 않으므로 나중에 모두 정확히 되돌릴 수 없습니다. 대상 counter 중 하나라도
0이면 `remove`는 `false`를 반환합니다. 확률적 필터는 원소의 실제 삽입 여부를
증명할 수 없으므로, 삽입하지 않은 원소가 다른 원소와 모든 hash 위치에서
충돌할 때 제거하면 false negative가 발생할 수 있습니다. 성공한 삽입에 대해서만
`remove`를 호출해야 합니다. Counting 구현도 thread-safe하지 않으며 counter마다
1 byte를 사용하므로 bitset Bloom Filter보다 메모리를 더 사용합니다.

## HyperLogLog

Redis 없이 단일 JVM에서 대략적인 distinct count가 필요하면 인메모리
HyperLogLog를 사용합니다.

```kotlin
import io.bluetape4k.probabilistic.hyperloglog.hyperLogLog

val hll = hyperLogLog<String>(precision = 14)
hll.add("user-1")
hll.add("user-1")
val estimate = hll.count()
```

`precision`은 `4..20` 범위에서 설정하며 `2^precision`개의 1 byte register를
사용합니다. 기본값 `14`는 register 저장 공간 16 KiB와 이론적 상대 표준오차
약 `0.81%`(`1.04 / sqrt(registerCount)`)를 제공합니다. 작은 cardinality에는
linear-counting 보정을 적용합니다. `add`는 register가 바뀌지 않으면 `false`를
반환하고, `clear`는 sketch를 초기화하며, `merge`는 같은 precision과 hasher를
사용하는 필터만 허용합니다. 구현은 thread-safe하지 않으므로 동시 접근 시
호출자가 외부에서 동기화해야 합니다. 반환값은 정확한 distinct count가 아닌
추정값입니다.

## Coroutine API

```kotlin
import io.bluetape4k.probabilistic.bloomfilter.suspendBloomFilter

val filter = suspendBloomFilter<String>(expectedInsertions = 100_000L, fpp = 0.01)

filter.put("https://example.com")
val exists = filter.mightContain("https://example.com")
```

suspend 구현은 현재 I/O 없는 인메모리 연산입니다. 별도 dispatcher 전환을 수행하지 않습니다.

## 주의 사항

- `mightContain(false)`는 미포함을 보장합니다.
- `mightContain(true)`는 포함 가능성만 의미하며 오탐이 발생할 수 있습니다.
- `put(false)`는 대상 bit가 이미 모두 켜져 있었다는 뜻입니다. 원소가 이전에 삽입되었음을 증명하지 않습니다.
- 기본 구현은 thread-safe가 아닙니다. 동시 쓰기가 필요하면 호출자가 외부에서 동기화해야 합니다.
- `putAll`은 같은 설정과 hasher로 생성된 호환 필터끼리만 병합합니다.
- Redis 기반 분산 필터가 필요하면 `infra/lettuce`를 사용하세요.

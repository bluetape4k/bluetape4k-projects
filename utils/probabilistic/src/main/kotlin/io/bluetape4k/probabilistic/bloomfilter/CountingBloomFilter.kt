package io.bluetape4k.probabilistic.bloomfilter

/**
 * 원소를 삭제할 수 있는 Counting Bloom Filter 계약입니다.
 *
 * 일반 [BloomFilter]의 bit는 삭제할 수 없으므로, 이 계약은 별도의 counter 배열을 사용합니다.
 * 동일 원소를 여러 번 [add]하면 counter가 누적되고 [remove]는 한 번의 삽입만 되돌립니다.
 * counter가 최댓값에 도달하면 이후 삽입 횟수는 손실되므로, 포화 이후의 모든 삽입을
 * 정확히 되돌려야 하는 사용 사례에는 적절한 [CountingBloomFilter]가 아닙니다.
 * [remove] 대상이 성공적으로 삽입된 원소라는 보장은 호출자가 유지해야 합니다. 삽입되지 않은
 * 원소가 다른 원소와 모든 hash 위치에서 충돌하면 counter가 감소해 false negative가 발생할 수
 * 있습니다.
 *
 * 구현체는 기본적으로 thread-safe를 보장하지 않습니다.
 *
 * @param T 필터에 넣을 원소 타입
 */
interface CountingBloomFilter<T: Any> {

    /** 필터 생성 시 가정한 예상 삽입 원소 수입니다. */
    val expectedInsertions: Long

    /** 필터 생성 시 목표로 한 오탐률입니다. */
    val falsePositiveProbability: Double

    /** counter 슬롯 개수입니다. 기존 Bloom Filter의 bitSize와 같은 hash 공간입니다. */
    val bitSize: Long

    /** 원소 하나당 계산하는 hash offset 개수입니다. */
    val hashFunctionCount: Int

    /** 하나 이상의 counter가 양수인 슬롯 수입니다. */
    val activeCounterCount: Long

    /** [maxCounter]까지 포화된 슬롯 수입니다. */
    val saturatedCounterCount: Long

    /** 각 counter가 저장할 수 있는 최댓값입니다. */
    val maxCounter: Int

    /** 필터가 비어 있는지 여부입니다. */
    val isEmpty: Boolean get() = activeCounterCount == 0L

    /** 원소가 포함될 가능성이 있는지 검사합니다. */
    fun mightContain(element: T): Boolean

    /** 원소를 한 번 삽입하고, 하나 이상의 counter가 증가했으면 `true`를 반환합니다. */
    fun add(element: T): Boolean

    /** 원소를 한 번 제거하고, 모든 대상 counter가 양수여서 감소했으면 `true`를 반환합니다. */
    fun remove(element: T): Boolean

    /** 모든 counter를 0으로 초기화합니다. */
    fun clear()
}

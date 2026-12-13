package io.bluetape4k.probabilistic.hyperloglog

/**
 * 원소의 distinct cardinality를 근사하는 HyperLogLog 계약입니다.
 *
 * 정확한 원소 목록을 저장하지 않으므로 [count]는 추정값입니다. 구현체는 기본적으로
 * thread-safe를 보장하지 않으며, [merge]는 같은 precision과 hash semantics를 사용하는
 * 호환 가능한 스케치에 대해서만 허용합니다.
 *
 * @param T 필터에 넣을 원소 타입
 */
interface HyperLogLog<T: Any> {

    /** precision `p`입니다. register 수는 `2^p`입니다. */
    val precision: Int

    /** 내부 register 개수입니다. */
    val registerCount: Int

    /** 설정된 register 수에서 기대하는 이론적 상대 표준오차입니다. */
    val relativeStandardError: Double

    /** 원소를 추가하고 하나 이상의 register가 변경되었으면 `true`를 반환합니다. */
    fun add(element: T): Boolean

    /** 현재 distinct cardinality의 근사값을 반환합니다. */
    fun count(): Long

    /** 모든 register를 초기화합니다. */
    fun clear()

    /** 호환 가능한 다른 스케치의 register를 현재 스케치에 병합합니다. */
    fun merge(other: HyperLogLog<T>)
}

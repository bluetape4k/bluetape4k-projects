package io.bluetape4k.probabilistic.hyperloglog

import io.bluetape4k.probabilistic.bloomfilter.BloomHasher
import io.bluetape4k.probabilistic.bloomfilter.DefaultBloomHasher

/**
 * 인메모리 HyperLogLog를 생성합니다.
 *
 * @param precision register 수를 결정하는 precision `p`. 유효 범위는 `4..20`입니다.
 * @param hasher 원소를 안정적인 hash 입력 byte 배열로 변환하는 전략
 */
fun <T: Any> hyperLogLog(
    precision: Int = 14,
    hasher: BloomHasher<T> = DefaultBloomHasher,
): InMemoryHyperLogLog<T> = InMemoryHyperLogLog(precision, hasher)

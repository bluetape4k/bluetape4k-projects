package io.bluetape4k.probabilistic.hyperloglog

import io.bluetape4k.probabilistic.bloomfilter.BloomHasher
import io.bluetape4k.probabilistic.bloomfilter.DefaultBloomHasher
import java.security.MessageDigest
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * 외부 의존성 없이 JDK만으로 구현한 인메모리 HyperLogLog입니다.
 *
 * 입력은 SHA-256으로 해시하고, 상위 [precision] 비트로 register를 선택한 뒤 남은 비트의
 * leading-zero rank를 register에 기록합니다. 작은 cardinality에서는 빈 register 수를
 * 이용한 linear-counting 보정을 적용합니다. register마다 1 byte를 사용하므로 precision을
 * 높이면 오차는 줄지만 메모리 사용량은 `2^precision` byte만큼 증가합니다.
 *
 * 구현체는 thread-safe하지 않습니다. 동시 접근이 필요하면 호출자가 외부에서 동기화해야
 * 합니다. 서로 다른 [BloomHasher] 인스턴스는 같은 바이트 변환을 하더라도 merge 호환성을
 * 보장할 수 없으므로 병합할 수 없습니다.
 */
open class InMemoryHyperLogLog<T: Any>(
    override val precision: Int = DEFAULT_PRECISION,
    private val hasher: BloomHasher<T> = DefaultBloomHasher,
): HyperLogLog<T> {

    init {
        require(precision in MIN_PRECISION..MAX_PRECISION) {
            "precision must be between $MIN_PRECISION and $MAX_PRECISION."
        }
    }

    override val registerCount: Int = 1 shl precision

    override val relativeStandardError: Double =
        STANDARD_ERROR_FACTOR / sqrt(registerCount.toDouble())

    private val registers = ByteArray(registerCount)

    override fun add(element: T): Boolean {
        val hash = hash(element)
        val registerIndex = (hash ushr (Long.SIZE_BITS - precision)).toInt()
        val rank = rank(hash)
        val before = registers[registerIndex].toInt() and BYTE_MASK
        if (rank <= before) {
            return false
        }

        registers[registerIndex] = rank.toByte()
        return true
    }

    override fun count(): Long {
        val estimate = estimateCardinality()
        if (!estimate.isFinite() || estimate >= Long.MAX_VALUE.toDouble()) {
            return Long.MAX_VALUE
        }
        return estimate.roundToLong().coerceAtLeast(0L)
    }

    override fun clear() {
        registers.fill(0)
    }

    override fun merge(other: HyperLogLog<T>) {
        require(other is InMemoryHyperLogLog<*>) {
            "other must be InMemoryHyperLogLog"
        }
        @Suppress("UNCHECKED_CAST")
        val otherFilter = other as InMemoryHyperLogLog<T>
        require(precision == otherFilter.precision && hasher == otherFilter.hasher) {
            "HyperLogLog precision or hasher is not compatible"
        }

        registers.indices.forEach { index ->
            if (otherFilter.registers[index] > registers[index]) {
                registers[index] = otherFilter.registers[index]
            }
        }
    }

    private fun hash(element: T): Long = HashSupport.hash(hasher.bytes(element))

    private fun rank(hash: Long): Int {
        val shifted = hash shl precision
        val maxRank = Long.SIZE_BITS - precision + 1
        return (java.lang.Long.numberOfLeadingZeros(shifted) + 1).coerceAtMost(maxRank).coerceAtMost(MAX_REGISTER_VALUE)
    }

    private fun estimateCardinality(): Double {
        var inverseSum = 0.0
        var zeroRegisters = 0

        registers.forEach { value ->
            val rank = value.toInt() and BYTE_MASK
            if (rank == 0) {
                zeroRegisters++
            }
            inverseSum += 2.0.pow(-rank.toDouble())
        }

        val registerCountAsDouble = registerCount.toDouble()
        val rawEstimate = alpha(registerCount) * registerCountAsDouble * registerCountAsDouble / inverseSum
        return when {
            rawEstimate <= SMALL_RANGE_THRESHOLD * registerCountAsDouble && zeroRegisters > 0 ->
                registerCountAsDouble * ln(registerCountAsDouble / zeroRegisters.toDouble())

            rawEstimate > LARGE_RANGE_THRESHOLD && rawEstimate < TWO_TO_64 ->
                -TWO_TO_64 * ln(1.0 - rawEstimate / TWO_TO_64)

            else -> rawEstimate
        }
    }

    private companion object {
        private const val DEFAULT_PRECISION = 14
        private const val MIN_PRECISION = 4
        private const val MAX_PRECISION = 20
        private const val MAX_REGISTER_VALUE = 255
        private const val BYTE_MASK = 0xFF
        private const val STANDARD_ERROR_FACTOR = 1.04
        private const val SMALL_RANGE_THRESHOLD = 2.5
        private const val TWO_TO_64 = 18_446_744_073_709_551_616.0
        private const val LARGE_RANGE_DIVISOR = 30.0
        private const val ALPHA_FOR_16 = 0.673
        private const val ALPHA_FOR_32 = 0.697
        private const val ALPHA_FOR_64 = 0.709
        private const val ALPHA_NUMERATOR = 0.7213
        private const val ALPHA_CORRECTION = 1.079
        private const val LARGE_RANGE_THRESHOLD = TWO_TO_64 / LARGE_RANGE_DIVISOR
        private const val REGISTER_COUNT_16 = 16
        private const val REGISTER_COUNT_32 = 32
        private const val REGISTER_COUNT_64 = 64

        private fun alpha(registerCount: Int): Double = when (registerCount) {
            REGISTER_COUNT_16 -> ALPHA_FOR_16
            REGISTER_COUNT_32 -> ALPHA_FOR_32
            REGISTER_COUNT_64 -> ALPHA_FOR_64
            else -> ALPHA_NUMERATOR / (1.0 + ALPHA_CORRECTION / registerCount.toDouble())
        }
    }

    private object HashSupport {
        private const val HASH_ALGORITHM = "SHA-256"
        private const val BYTE_SHIFT = 8
        private const val BYTE_MASK_LONG = 0xFFL
        private val digestThreadLocal = ThreadLocal.withInitial { MessageDigest.getInstance(HASH_ALGORITHM) }

        fun hash(bytes: ByteArray): Long {
            val digest = digestThreadLocal.get()
            digest.reset()
            val hash = digest.digest(bytes)
            return (0 until Long.SIZE_BYTES).fold(0L) { result, index ->
                (result shl BYTE_SHIFT) or (hash[index].toLong() and BYTE_MASK_LONG)
            }
        }
    }
}

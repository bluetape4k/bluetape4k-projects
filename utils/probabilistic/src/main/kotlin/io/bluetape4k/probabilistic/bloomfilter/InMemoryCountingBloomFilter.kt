package io.bluetape4k.probabilistic.bloomfilter

/**
 * JDK/Kotlin만 사용해 구현한 인메모리 Counting Bloom Filter입니다.
 *
 * counter는 unsigned byte 범위로 저장되며 [maxCounter]에서 포화됩니다. 포화된 counter는 더
 * 증가하지 않으므로 overflow하지 않습니다. 저장 공간은 [bitSize]만큼의 byte를 사용하므로
 * 일반 bitset Bloom Filter보다 많은 메모리가 필요합니다.
 */
open class InMemoryCountingBloomFilter<T: Any>(
    config: BloomFilterConfig = BloomFilterConfig(),
    override val maxCounter: Int = DEFAULT_MAX_COUNTER,
    private val hasher: BloomHasher<T> = DefaultBloomHasher,
): CountingBloomFilter<T> {

    init {
        require(maxCounter in MIN_COUNTER..MAX_COUNTER) {
            "maxCounter must be between $MIN_COUNTER and $MAX_COUNTER."
        }
        require(config.bitSize <= Int.MAX_VALUE.toLong()) {
            "Counting Bloom Filter bitSize must fit in a JVM array: ${config.bitSize}."
        }
    }

    override val expectedInsertions: Long = config.expectedInsertions
    override val falsePositiveProbability: Double = config.falsePositiveProbability
    override val bitSize: Long = config.bitSize
    override val hashFunctionCount: Int = config.hashFunctionCount

    private val counters = ByteArray(bitSize.toInt())
    private var activeCounters: Long = 0L
    private var saturatedCounters: Long = 0L

    override val activeCounterCount: Long
        get() = activeCounters

    override val saturatedCounterCount: Long
        get() = saturatedCounters

    override fun mightContain(element: T): Boolean = indexes(element).all { counterAt(it) > 0 }

    override fun add(element: T): Boolean {
        var changed = false
        indexes(element).forEach { index ->
            val before = counterAt(index)
            if (before < maxCounter) {
                val after = before + 1
                counters[index.toInt()] = after.toByte()
                if (before == 0) {
                    activeCounters++
                }
                if (after == maxCounter) {
                    saturatedCounters++
                }
                changed = true
            }
        }
        return changed
    }

    override fun remove(element: T): Boolean {
        val indexes = indexes(element)
        if (indexes.any { counterAt(it) == 0 }) {
            return false
        }

        indexes.forEach { index ->
            val before = counterAt(index)
            if (before == maxCounter) {
                saturatedCounters--
            }
            if (before == 1) {
                activeCounters--
            }
            counters[index.toInt()] = (before - 1).toByte()
        }
        return true
    }

    override fun clear() {
        counters.fill(0)
        activeCounters = 0L
        saturatedCounters = 0L
    }

    private fun counterAt(index: Long): Int = counters[index.toInt()].toInt() and BYTE_MASK

    private fun indexes(element: T): LongArray {
        val rawIndexes = BloomHashSupport.indexes(hasher.bytes(element), hashFunctionCount, bitSize)
        if (rawIndexes.size < 2) {
            return rawIndexes
        }

        val uniqueIndexes = LongArray(rawIndexes.size)
        var uniqueSize = 0
        rawIndexes.forEach { index ->
            var duplicate = false
            for (candidate in 0 until uniqueSize) {
                if (uniqueIndexes[candidate] == index) {
                    duplicate = true
                    break
                }
            }
            if (!duplicate) {
                uniqueIndexes[uniqueSize++] = index
            }
        }
        return uniqueIndexes.copyOf(uniqueSize)
    }

    private companion object {
        private const val MIN_COUNTER = 1
        private const val MAX_COUNTER = 255
        private const val DEFAULT_MAX_COUNTER = 15
        private const val BYTE_MASK = 0xFF
    }
}

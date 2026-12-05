package io.bluetape4k.collections.permutations

import io.bluetape4k.assertions.shouldBeEmpty
import io.bluetape4k.assertions.shouldHaveSize
import io.bluetape4k.logging.KLogging
import org.junit.jupiter.api.Test

/**
 * 크기 계산 테스트
 */
class SizeTest: AbstractPermutationTest() {

    companion object: KLogging()

    @Test
    fun `빈 순열의 크기`() {
        emptyPermutation.shouldBeEmpty()
        emptyPermutation shouldHaveSize 0
    }

    @Test
    fun `고정 순열의 크기`() {
        permutationOf(1) shouldHaveSize 1
        permutationOf(2, 3) shouldHaveSize 2
        permutationOf('a', 'b', 'c') shouldHaveSize 3
        permutationOf(expectedList) shouldHaveSize expectedList.size
    }

    @Test
    fun `지연 순열의 크기`() {
        lazy() shouldHaveSize expectedList.size
    }
}

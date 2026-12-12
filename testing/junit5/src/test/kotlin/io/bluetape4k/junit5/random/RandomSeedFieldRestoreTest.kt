package io.bluetape4k.junit5.random

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestMethodOrder
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.MethodOrderer.OrderAnnotation

@RandomSeed(99L)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(OrderAnnotation::class)
class RandomSeedFieldRestoreTest {

    @RandomValue
    private lateinit var value: String

    private var firstValue: String? = null

    @Test
    @Order(1)
    fun `invocation receives a generated field value`() {
        assertNotNull(value)
        firstValue = value
        value = "mutated by test"
    }

    @Test
    @Order(2)
    fun `field is restored before the next invocation`() {
        assertEquals(firstValue, value)
    }
}

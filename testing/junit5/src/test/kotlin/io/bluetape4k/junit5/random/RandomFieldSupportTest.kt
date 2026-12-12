package io.bluetape4k.junit5.random

import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class RandomFieldSupportTest {

    @Test
    fun `uninitialized lateinit field is restored as uninitialized`() {
        val fixture = LateinitFixture()
        val snapshots = RandomFieldSupport.snapshots(fixture)

        RandomFieldSupport.restore(snapshots)

        assertThrows(UninitializedPropertyAccessException::class.java) { fixture.value }
    }

    private class LateinitFixture {
        @RandomValue
        lateinit var value: String
    }
}

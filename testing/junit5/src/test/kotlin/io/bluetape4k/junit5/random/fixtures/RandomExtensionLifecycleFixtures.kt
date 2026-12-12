package io.bluetape4k.junit5.randomfixtures

import io.bluetape4k.junit5.random.RandomSeed
import io.bluetape4k.junit5.random.RandomValue
import io.bluetape4k.junit5.random.RandomExtension
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode

@EnabledIfSystemProperty(named = "bluetape4k.lifecycle.fixture", matches = "true")
@RandomSeed(77L)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LifecycleFixture {
    companion object {
        val events = mutableListOf<String>()
        var initialField: String = ""
        var fieldAfterAll: String = ""

        fun reset() {
            events.clear()
            initialField = ""
            fieldAfterAll = ""
        }
    }

    @RandomValue
    lateinit var randomField: String

    @BeforeAll
    fun beforeAll(@RandomValue value: String) {
        events += "beforeAll"
        initialField = randomField
        assertTrue(value.isNotEmpty())
    }

    @BeforeEach
    fun beforeEach(@RandomValue value: String) {
        events += "beforeEach"
        assertTrue(value.isNotEmpty())
    }

    @Test
    fun test(@RandomValue value: String) {
        events += "test"
        assertTrue(value.isNotEmpty())
        assertTrue(randomField.isNotEmpty())
    }

    @AfterEach
    fun afterEach(@RandomValue value: String) {
        events += "afterEach"
        assertTrue(value.isNotEmpty())
    }

    @AfterAll
    fun afterAll(@RandomValue value: String) {
        events += "afterAll"
        fieldAfterAll = randomField
        assertTrue(value.isNotEmpty())
    }
}

@EnabledIfSystemProperty(named = "bluetape4k.lifecycle.fixture", matches = "true")
@RandomSeed(11L)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.CONCURRENT)
class ConcurrentPerClassFixture {
    @RandomValue
    lateinit var randomField: String

    @Test
    fun test() {
        assertTrue(randomField.isNotEmpty())
    }
}

@EnabledIfSystemProperty(named = "bluetape4k.lifecycle.fixture", matches = "true")
@RandomSeed(11L)
class DuplicateRegistrationFixture {
    companion object {
        @JvmField
        @RegisterExtension
        val extension = RandomExtension()
    }

    @Test
    fun test(@RandomValue value: String) {
        assertTrue(value.isNotEmpty())
    }
}

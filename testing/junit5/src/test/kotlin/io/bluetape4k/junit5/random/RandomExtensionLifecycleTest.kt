package io.bluetape4k.junit5.random

import io.bluetape4k.junit5.output.InMemoryLogbackAppender
import io.bluetape4k.junit5.randomfixtures.ConcurrentPerClassFixture
import io.bluetape4k.junit5.randomfixtures.DuplicateRegistrationFixture
import io.bluetape4k.junit5.randomfixtures.LifecycleFixture
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.extension.ExtensionConfigurationException
import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder
import org.junit.platform.launcher.core.LauncherFactory
import org.junit.platform.launcher.listeners.SummaryGeneratingListener
import java.util.Optional

class RandomExtensionLifecycleTest {

    @Test
    fun `class lifecycle and invocation callbacks use the expected ordering`() {
        LifecycleFixture.reset()

        val summary = execute(LifecycleFixture::class.java)

        assertEquals(1, summary.testsSucceededCount)
        assertEquals(
            listOf("beforeAll", "beforeEach", "test", "afterEach", "afterAll"),
            LifecycleFixture.events,
        )
        assertEquals(LifecycleFixture.initialField, LifecycleFixture.fieldAfterAll)
    }

    @Test
    fun `PER_CLASS concurrent random field is rejected before refresh`() {
        val summary = execute(ConcurrentPerClassFixture::class.java)

        assertEquals(0, summary.testsSucceededCount)
        assertTrue(summary.failures.any { failure ->
            failure.exception.message?.contains("CONCURRENT_PER_CLASS_RANDOM_VALUE_FIELD") == true
        })
    }

    @Test
    fun `declarative and programmatic registration is rejected before test execution`() {
        val summary = execute(DuplicateRegistrationFixture::class.java)

        assertEquals(0, summary.testsSucceededCount)
        assertTrue(summary.failures.any { failure ->
            failure.exception.message?.contains("DUPLICATE_RANDOM_EXTENSION") == true
        })
    }

    @Test
    fun `existing user failure keeps cleanup marker and reports both events`() {
        val userFailure = AssertionError("user failure")
        val context = mockk<ExtensionContext>(relaxed = true)
        val store = mockk<ExtensionContext.Store>(relaxed = true)
        every { context.root } returns context
        every { context.getStore(any()) } returns store
        every { context.uniqueId } returns "[engine:junit-jupiter]/[class:RandomExtensionLifecycleTest]"
        every { context.testClass } returns Optional.of(RandomExtensionLifecycleTest::class.java)
        every { context.testMethod } returns Optional.empty()
        every { context.executionException } returns Optional.of(userFailure)

        val inaccessibleField = String::class.java.getDeclaredField("value")
        val state = RandomInvocationState(
            EffectiveRandomSeed(42L, RandomSeedSource.EXPLICIT),
            newEnhancedRandom(42L),
            phase = RandomInvocationPhase.WRITTEN,
            snapshots = listOf(RandomFieldSnapshot(inaccessibleField, "value", "before", true)),
        )
        val cleanup = RandomExtension::class.java.getDeclaredMethod(
            "cleanup",
            ExtensionContext::class.java,
            RandomInvocationState::class.java,
            Boolean::class.javaPrimitiveType,
        ).apply { isAccessible = true }

        InMemoryLogbackAppender(RandomFailureReporter::class).use { appender ->
            cleanup.invoke(RandomExtension(), context, state, true)
            every { store.get(any(), RandomWatcherRecord::class.java) } returns
                RandomWatcherRecord(state.seed, cleanupFailed = true, cleanupOnly = false)

            RandomExtension().testFailed(context, userFailure)

            assertTrue(userFailure.suppressed.any { it is ExtensionConfigurationException })
            assertEquals(2, appender.size)
        }
    }

    private fun execute(testClass: Class<*>): org.junit.platform.launcher.listeners.TestExecutionSummary {
        val listener = SummaryGeneratingListener()
        val launcher = LauncherFactory.create()
        val request = LauncherDiscoveryRequestBuilder.request()
            .selectors(org.junit.platform.engine.discovery.DiscoverySelectors.selectClass(testClass))
            .build()
        launcher.registerTestExecutionListeners(listener)
        val previous = System.getProperty("bluetape4k.lifecycle.fixture")
        System.setProperty("bluetape4k.lifecycle.fixture", "true")
        try {
            launcher.execute(request)
        } finally {
            if (previous == null) System.clearProperty("bluetape4k.lifecycle.fixture")
            else System.setProperty("bluetape4k.lifecycle.fixture", previous)
        }
        return listener.summary
    }

}

package io.bluetape4k.junit5.random

import io.bluetape4k.logging.KLogging
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.extension.AfterAllCallback
import org.junit.jupiter.api.extension.AfterEachCallback
import org.junit.jupiter.api.extension.BeforeAllCallback
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.ExtensionConfigurationException
import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.api.extension.InvocationInterceptor
import org.junit.jupiter.api.extension.ParameterContext
import org.junit.jupiter.api.extension.ParameterResolutionException
import org.junit.jupiter.api.extension.ParameterResolver
import org.junit.jupiter.api.extension.ReflectiveInvocationContext
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.api.extension.TestInstanceFactoryContext
import org.junit.jupiter.api.extension.TestInstancePreConstructCallback
import org.junit.jupiter.api.extension.TestInstancePostProcessor
import org.junit.jupiter.api.extension.TestWatcher
import org.junit.jupiter.api.extension.TestInstantiationAwareExtension
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Optional

/**
 * [RandomValue]가 선언된 필드와 파라미터에 random-beans 기반 값을 주입하는 JUnit5 확장입니다.
 *
 * 각 invocation은 독립적인 generator를 사용하며, invocation 종료 후 instance field를
 * 최초 값으로 복원합니다. [RandomSeed]가 선언되면 실패 event에서 재현 가능한 seed를 기록합니다.
 */
class RandomExtension:
    TestInstancePostProcessor,
    ParameterResolver,
    BeforeAllCallback,
    BeforeEachCallback,
    AfterEachCallback,
    AfterAllCallback,
    TestWatcher,
    InvocationInterceptor,
    TestInstantiationAwareExtension,
    TestInstancePreConstructCallback {

    companion object: KLogging()

    override fun getTestInstantiationExtensionContextScope(rootContext: ExtensionContext): TestInstantiationAwareExtension.ExtensionContextScope =
        TestInstantiationAwareExtension.ExtensionContextScope.TEST_METHOD

    override fun preConstructTestInstance(factoryContext: TestInstanceFactoryContext, context: ExtensionContext) {
        rejectDuplicateRegistration(factoryContext.testClass, context)
    }

    override fun postProcessTestInstance(testInstance: Any, context: ExtensionContext) {
        rejectDuplicateRegistration(testInstance, context)
        RandomFieldSupport.validateFields(testInstance)
        rejectConcurrentPerClassFields(testInstance, context)

        val initialization = initializationState(context)
        val snapshots = RandomFieldSupport.snapshots(testInstance)
        try {
            val values = RandomFieldSupport.generatedValues(testInstance, initialization.generator)
            RandomFieldSupport.writeAll(values, testInstance)
        } catch (failure: Throwable) {
            try {
                RandomFieldSupport.restore(snapshots)
            } catch (restoreFailure: Throwable) {
                failure.addSuppressed(restoreFailure)
            }
            throw failure
        }
    }

    override fun beforeAll(context: ExtensionContext) {
        // Class lifecycle parameters are resolved lazily from initializationState().
    }

    override fun beforeEach(context: ExtensionContext) {
        val instance = context.requiredTestInstance
        rejectDuplicateRegistration(instance, context)
        RandomFieldSupport.validateFields(instance)
        rejectConcurrentPerClassFields(instance, context)

        prepareInvocation(context, instance)
    }

    private fun prepareInvocation(context: ExtensionContext, instance: Any): RandomInvocationState {
        RandomInvocationStore.invocation(context)?.let { return it }
        val seed = RandomSeedPolicy.resolve(context)
        val state = RandomInvocationState(seed, newEnhancedRandom(seed.value))
        state.snapshots = RandomFieldSupport.snapshots(instance)
        state.phase = RandomInvocationPhase.PREPARED
        RandomInvocationStore.putInvocation(context, state)
        RandomInvocationStore.putWatcher(context, RandomWatcherRecord(seed))

        try {
            val values = RandomFieldSupport.generatedValues(instance, state.generator)
            state.phase = RandomInvocationPhase.WRITING
            RandomFieldSupport.writeAll(values, instance)
            state.phase = RandomInvocationPhase.WRITTEN
        } catch (failure: Throwable) {
            state.cleanupFailed = true
            try {
                RandomFieldSupport.restore(state.snapshots)
            } catch (restoreFailure: Throwable) {
                failure.addSuppressed(restoreFailure)
            }
            throw failure
        }
        return state
    }

    override fun afterEach(context: ExtensionContext) {
        val state = RandomInvocationStore.invocation(context) ?: return
        try {
            cleanup(context, state, reportFailure = true)
        } finally {
            RandomInvocationStore.removeInvocation(context)
        }
    }

    override fun afterAll(context: ExtensionContext) {
        // Initialization state belongs to the ExtensionContext.Store and is closed with its scope.
    }

    override fun supportsParameter(parameterContext: ParameterContext, extensionContext: ExtensionContext): Boolean =
        parameterContext.parameter.getAnnotation(RandomValue::class.java) != null

    override fun resolveParameter(parameterContext: ParameterContext, extensionContext: ExtensionContext): Any {
        val annotation = parameterContext.parameter.getAnnotation(RandomValue::class.java)
            ?: throw IllegalStateException("RandomValue annotation is required")
        val executable = parameterContext.parameter.declaringExecutable
        val generator = when {
            executable is Constructor<*> -> initializationState(extensionContext).generator
            isClassLifecycleMethod(executable) -> initializationState(extensionContext).generator
            else -> RandomInvocationStore.invocation(extensionContext)?.generator
                ?: missingInvocationState(extensionContext)
        }
        return RandomFieldSupport.resolve(parameterContext.parameter.type, annotation, generator)
    }

    override fun testSuccessful(context: ExtensionContext) = removeWatcherSafely(context)

    override fun testAborted(context: ExtensionContext, cause: Throwable?) = removeWatcherSafely(context)

    override fun testDisabled(context: ExtensionContext, reason: Optional<String>) = removeWatcherSafely(context)

    override fun testFailed(context: ExtensionContext, cause: Throwable?) {
        try {
            val record = RandomInvocationStore.watcher(context)
            if (record != null) {
                if (!record.cleanupFailed || !record.cleanupOnly) {
                    RandomFailureReporter.report(context, "TEST_FAILED", record)
                }
            } else if (RandomInvocationStore.markMissingEvent(context)) {
                RandomFailureReporter.report(context, "RANDOM_STATE_MISSING")
            }
        } finally {
            removeWatcherSafely(context)
        }
    }

    override fun <T: Any?> interceptTestFactoryMethod(
        invocation: InvocationInterceptor.Invocation<T>,
        invocationContext: ReflectiveInvocationContext<Method>,
        extensionContext: ExtensionContext,
    ): T {
        val instance = extensionContext.testInstance.orElse(null)
        val createdHere = instance != null && RandomInvocationStore.invocation(extensionContext) == null
        if (createdHere) {
            prepareInvocation(extensionContext, instance)
        }
        return try {
            invocation.proceed()
        } catch (failure: Throwable) {
            val record = RandomInvocationStore.watcher(extensionContext)
                ?: RandomWatcherRecord(RandomSeedPolicy.resolve(extensionContext))
            RandomFailureReporter.report(extensionContext, "TEST_FAILED", record)
            throw failure
        } finally {
            if (createdHere) {
                try {
                    RandomInvocationStore.invocation(extensionContext)?.let { cleanup(extensionContext, it, reportFailure = false) }
                } finally {
                    RandomInvocationStore.removeInvocation(extensionContext)
                }
            }
            removeWatcherSafely(extensionContext)
        }
    }

    override fun <T: Any> interceptTestClassConstructor(
        invocation: InvocationInterceptor.Invocation<T>,
        invocationContext: ReflectiveInvocationContext<Constructor<T>>,
        extensionContext: ExtensionContext,
    ): T = invocation.proceed()

    private fun initializationState(context: ExtensionContext): RandomInitializationState {
        var current: ExtensionContext? = context
        while (current != null) {
            RandomInvocationStore.initialization(current)?.let { return it }
            current = current.parent.orElse(null)
        }

        val classSeed = context.requiredTestClass.getDeclaredAnnotation(RandomSeed::class.java)?.seed
        val effective = classSeed?.let { EffectiveRandomSeed(it, RandomSeedSource.EXPLICIT) }
            ?: EffectiveRandomSeed(java.util.concurrent.ThreadLocalRandom.current().nextLong(), RandomSeedSource.GENERATED)
        return RandomInitializationState(effective, newEnhancedRandom(effective.value)).also {
            RandomInvocationStore.putInitialization(context, it)
        }
    }

    private fun isClassLifecycleMethod(executable: java.lang.reflect.Executable): Boolean {
        if (executable !is Method) return false
        return executable.getAnnotation(BeforeAll::class.java) != null ||
            executable.getAnnotation(AfterAll::class.java) != null
    }

    private fun missingInvocationState(context: ExtensionContext): Nothing {
        if (RandomInvocationStore.markMissingEvent(context)) {
            RandomFailureReporter.report(context, "RANDOM_STATE_MISSING")
        }
        throw ParameterResolutionException(
            "RANDOM_STATE_MISSING: 현재 JUnit 실행 범위의 random state를 찾을 수 없습니다."
        )
    }

    private fun cleanup(context: ExtensionContext, state: RandomInvocationState, reportFailure: Boolean) {
        if (state.phase == RandomInvocationPhase.CLEANED || state.phase == RandomInvocationPhase.NOT_STARTED) return
        var restoreFailure: Throwable? = null
        try {
            RandomFieldSupport.restore(state.snapshots)
        } catch (failure: Throwable) {
            restoreFailure = failure
            state.cleanupFailed = true
            val cleanupOnly = context.executionException.isEmpty
            RandomInvocationStore.putWatcher(
                context,
                RandomWatcherRecord(state.seed, cleanupFailed = true, cleanupOnly = cleanupOnly),
            )
            if (reportFailure) {
                RandomFailureReporter.report(
                    context,
                    "CLEANUP_FAILED",
                    null,
                )
            }
        } finally {
            state.phase = RandomInvocationPhase.CLEANED
        }
        if (restoreFailure != null && reportFailure) {
            val marker = ExtensionConfigurationException(
                "CLEANUP_FAILED: RandomExtension가 invocation state를 정리하지 못했습니다.",
                restoreFailure,
            )
            val existingFailure = context.executionException.orElse(null)
            if (existingFailure != null) {
                if (existingFailure.suppressed.none { it is ExtensionConfigurationException && it.message == marker.message }) {
                    existingFailure.addSuppressed(marker)
                }
            } else {
                throw marker
            }
        }
    }

    private fun removeWatcherSafely(context: ExtensionContext) {
        try {
            RandomInvocationStore.removeWatcher(context)
        } catch (_: Throwable) {
            // Watcher cleanup must never change the test result.
        }
    }

    private fun rejectConcurrentPerClassFields(instance: Any, context: ExtensionContext) {
        if (context.testInstanceLifecycle.orElse(TestInstance.Lifecycle.PER_METHOD) != TestInstance.Lifecycle.PER_CLASS) return
        if (RandomFieldSupport.fields(instance).isEmpty()) return
        val classConcurrent = context.requiredTestClass.getAnnotation(Execution::class.java)?.value == ExecutionMode.CONCURRENT
        val methodConcurrent = context.testMethod.orElse(null)?.getAnnotation(Execution::class.java)?.value == ExecutionMode.CONCURRENT
        if (classConcurrent || methodConcurrent) {
            throw ExtensionConfigurationException(
                "CONCURRENT_PER_CLASS_RANDOM_VALUE_FIELD: PER_CLASS와 CONCURRENT에서는 @RandomValue 필드를 사용할 수 없습니다. 필드를 parameter로 바꾸거나 SAME_THREAD를 사용하십시오."
            )
        }
    }

    private fun rejectDuplicateRegistration(instance: Any, context: ExtensionContext) {
        rejectDuplicateRegistration(instance.javaClass, context, instance)
    }

    private fun rejectDuplicateRegistration(testClass: Class<*>, context: ExtensionContext, instance: Any? = null) {
        val extensionFields = generateSequence(testClass as Class<*>?) { it.superclass }
            .flatMap { it.declaredFields.asSequence() }
            .filter { it.getAnnotation(RegisterExtension::class.java) != null }
            .toList()
        val randomExtensionFields = extensionFields.filter { field ->
            field.isAccessible = true
            val value = runCatching {
                if (Modifier.isStatic(field.modifiers)) field.get(null) else instance?.let { field.get(it) }
            }.getOrNull()
            when {
                field.type == RandomExtension::class.java -> true
                value is RandomExtension -> throw ExtensionConfigurationException(
                    "DUPLICATE_RANDOM_EXTENSION: @RegisterExtension field type must be exactly RandomExtension."
                )
                else -> false
            }
        }
        val declarative = context.requiredTestClass.getDeclaredAnnotation(RandomSeed::class.java) != null ||
            context.requiredTestClass.getDeclaredAnnotation(RandomizedTest::class.java) != null ||
            context.requiredTestClass.getDeclaredAnnotation(org.junit.jupiter.api.extension.ExtendWith::class.java)
                ?.value?.any { it.java == RandomExtension::class.java } == true ||
            context.testMethod.orElse(null)?.getDeclaredAnnotation(RandomSeed::class.java) != null ||
            context.testMethod.orElse(null)?.getDeclaredAnnotation(RandomizedTest::class.java) != null ||
            context.testMethod.orElse(null)?.getDeclaredAnnotation(org.junit.jupiter.api.extension.ExtendWith::class.java)
                ?.value?.any { it.java == RandomExtension::class.java } == true
        if (randomExtensionFields.size > 1 || (randomExtensionFields.isNotEmpty() && declarative)) {
            throw ExtensionConfigurationException(
                "DUPLICATE_RANDOM_EXTENSION: RandomExtension은 선언형 등록 또는 @RegisterExtension 중 한 방식만 사용하십시오."
            )
        }
    }
}

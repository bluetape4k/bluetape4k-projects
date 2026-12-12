package io.bluetape4k.junit5.random

import io.github.benas.randombeans.api.EnhancedRandom
import org.junit.jupiter.api.extension.ExtensionContext

internal enum class RandomInvocationPhase {
    NOT_STARTED,
    PREPARED,
    WRITING,
    WRITTEN,
    CLEANED,
}

internal data class RandomInitializationState(
    val seed: EffectiveRandomSeed,
    val generator: EnhancedRandom,
)

internal class RandomInvocationState(
    val seed: EffectiveRandomSeed,
    val generator: EnhancedRandom,
    var phase: RandomInvocationPhase = RandomInvocationPhase.NOT_STARTED,
    var snapshots: List<RandomFieldSnapshot> = emptyList(),
    var cleanupFailed: Boolean = false,
)

internal data class RandomWatcherRecord(
    val seed: EffectiveRandomSeed,
    val cleanupFailed: Boolean = false,
    val cleanupOnly: Boolean = false,
)

internal object RandomInvocationStore {
    val NAMESPACE: ExtensionContext.Namespace = ExtensionContext.Namespace.create("bluetape4k", "random-seed")

    private const val INITIALIZATION_KEY = "initialization"
    private const val INVOCATION_KEY = "invocation"
    private const val MISSING_EVENT_KEY = "missing-event"

    fun store(context: ExtensionContext): ExtensionContext.Store = context.getStore(NAMESPACE)

    fun initialization(context: ExtensionContext): RandomInitializationState? =
        store(context).get(INITIALIZATION_KEY, RandomInitializationState::class.java)

    fun putInitialization(context: ExtensionContext, state: RandomInitializationState) {
        store(context).put(INITIALIZATION_KEY, state)
    }

    fun invocation(context: ExtensionContext): RandomInvocationState? =
        store(context).get(INVOCATION_KEY, RandomInvocationState::class.java)

    fun putInvocation(context: ExtensionContext, state: RandomInvocationState) {
        store(context).put(INVOCATION_KEY, state)
    }

    fun removeInvocation(context: ExtensionContext) {
        store(context).remove(INVOCATION_KEY)
    }

    fun markMissingEvent(context: ExtensionContext): Boolean {
        val store = store(context)
        if (store.get(MISSING_EVENT_KEY) == null) {
            store.put(MISSING_EVENT_KEY, true)
            return true
        }
        return false
    }

    fun putWatcher(context: ExtensionContext, record: RandomWatcherRecord) {
        context.root.getStore(NAMESPACE).put(context.uniqueId, record)
    }

    fun watcher(context: ExtensionContext): RandomWatcherRecord? =
        context.root.getStore(NAMESPACE).get(context.uniqueId, RandomWatcherRecord::class.java)

    fun removeWatcher(context: ExtensionContext) {
        context.root.getStore(NAMESPACE).remove(context.uniqueId)
    }
}

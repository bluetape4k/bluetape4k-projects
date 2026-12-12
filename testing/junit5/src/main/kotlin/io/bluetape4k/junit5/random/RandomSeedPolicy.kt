package io.bluetape4k.junit5.random

import org.junit.jupiter.api.extension.ExtensionContext
import java.util.concurrent.ThreadLocalRandom

internal enum class RandomSeedSource {
    EXPLICIT,
    GENERATED,
}

internal data class EffectiveRandomSeed(
    val value: Long,
    val source: RandomSeedSource,
)

internal object RandomSeedPolicy {

    const val LOG_EFFECTIVE_SEED_ENV = "BLUETAPE4K_JUNIT5_LOG_EFFECTIVE_SEED"
    const val CI_ENV = "CI"

    fun resolve(context: ExtensionContext): EffectiveRandomSeed {
        val methodSeed = context.testMethod.orElse(null)?.getDeclaredAnnotation(RandomSeed::class.java)?.seed
        if (methodSeed != null) {
            return EffectiveRandomSeed(methodSeed, RandomSeedSource.EXPLICIT)
        }

        val classSeed = context.requiredTestClass.getDeclaredAnnotation(RandomSeed::class.java)?.seed
        if (classSeed != null) {
            return EffectiveRandomSeed(classSeed, RandomSeedSource.EXPLICIT)
        }

        return EffectiveRandomSeed(ThreadLocalRandom.current().nextLong(), RandomSeedSource.GENERATED)
    }

    fun shouldLog(seed: EffectiveRandomSeed): Boolean = when (seed.source) {
        RandomSeedSource.EXPLICIT -> true
        RandomSeedSource.GENERATED -> {
            val optIn = System.getenv(LOG_EFFECTIVE_SEED_ENV)?.trim()?.lowercase() == "true"
            val ci = System.getenv(CI_ENV)?.trim()?.lowercase()
            optIn && ci in setOf("false", "0", "no")
        }
    }
}

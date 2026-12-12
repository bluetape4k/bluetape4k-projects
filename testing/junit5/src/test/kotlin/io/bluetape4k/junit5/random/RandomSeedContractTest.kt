package io.bluetape4k.junit5.random

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import java.lang.annotation.Retention
import java.lang.annotation.RetentionPolicy

class RandomSeedContractTest {

    @Test
    fun `random seed annotation keeps runtime class and function targets`() {
        val annotation = RandomSeed::class.java
        assertEquals(RetentionPolicy.RUNTIME, annotation.getAnnotation(Retention::class.java).value)
        assertEquals(RandomExtension::class.java, annotation.getAnnotation(ExtendWith::class.java).value.single().java)
        annotation.getAnnotation(kotlin.annotation.Target::class.java).allowedTargets.toSet()
            .let { assertTrue(it.containsAll(setOf(kotlin.annotation.AnnotationTarget.CLASS, kotlin.annotation.AnnotationTarget.FUNCTION))) }
    }

    @Test
    fun `same seed produces the same first values`() {
        val first = newEnhancedRandom(42L)
        val second = newEnhancedRandom(42L)

        assertEquals(first.nextObject(String::class.java), second.nextObject(String::class.java))
        assertEquals(first.nextObject(Int::class.javaObjectType), second.nextObject(Int::class.javaObjectType))
    }

    @Test
    fun `different generators do not share mutable state`() {
        val first = newEnhancedRandom(42L)
        val second = newEnhancedRandom(42L)

        first.nextObject(String::class.java)
        assertEquals(second.nextObject(String::class.java), newEnhancedRandom(42L).nextObject(String::class.java))
    }
}

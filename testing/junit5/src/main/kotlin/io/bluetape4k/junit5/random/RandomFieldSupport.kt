package io.bluetape4k.junit5.random

import io.github.benas.randombeans.api.EnhancedRandom
import org.junit.jupiter.api.extension.ExtensionConfigurationException
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.stream.Stream
import kotlin.streams.asSequence

internal data class RandomFieldSnapshot(
    val field: Field,
    val instance: Any,
    val value: Any?,
    val initialized: Boolean,
)

internal object RandomFieldSupport {

    const val STATIC_FIELD_ERROR =
        "STATIC_RANDOM_VALUE_FIELD: static @RandomValue 필드는 지원하지 않습니다. instance field 또는 parameter injection을 사용하십시오."

    fun fields(instance: Any): List<Pair<Field, RandomValue>> = instance.javaClass.declaredFields
        .mapNotNull { field -> field.getAnnotation(RandomValue::class.java)?.let { field to it } }
        .sortedWith(compareBy({ it.first.declaringClass.name }, { it.first.name }))

    fun validateFields(instance: Any) {
        fields(instance).forEach { (field, _) ->
            if (Modifier.isStatic(field.modifiers)) {
                throw ExtensionConfigurationException(STATIC_FIELD_ERROR)
            }
        }
    }

    fun snapshots(instance: Any): List<RandomFieldSnapshot> = fields(instance).map { (field, _) ->
        field.isAccessible = true
        field.get(instance).let { value -> RandomFieldSnapshot(field, instance, value, value != null) }
    }

    fun generatedValues(instance: Any, generator: EnhancedRandom): List<Pair<Field, Any>> =
        fields(instance).map { (field, annotation) -> field to resolve(field.type, annotation, generator) }

    fun writeAll(values: List<Pair<Field, Any>>, instance: Any) {
        values.forEach { (field, value) ->
            field.isAccessible = true
            field.set(instance, value)
        }
    }

    fun restore(snapshots: List<RandomFieldSnapshot>) {
        var firstFailure: Throwable? = null
        snapshots.forEach { snapshot ->
            try {
                snapshot.field.isAccessible = true
                snapshot.field.set(snapshot.instance, if (snapshot.initialized) snapshot.value else null)
            } catch (failure: Throwable) {
                if (firstFailure == null) firstFailure = failure else firstFailure.addSuppressed(failure)
            }
        }
        firstFailure?.let { throw it }
    }

    fun resolve(targetType: Class<*>, annotation: RandomValue, generator: EnhancedRandom): Any = when {
        Set::class.java.isAssignableFrom(targetType) ->
            generator.objects(annotation.type.java, annotation.size, *annotation.excludes).asSequence().toSet()

        List::class.java.isAssignableFrom(targetType) || Collection::class.java.isAssignableFrom(targetType) ->
            generator.objects(annotation.type.java, annotation.size, *annotation.excludes).toList()

        Stream::class.java.isAssignableFrom(targetType) ->
            generator.objects(annotation.type.java, annotation.size, *annotation.excludes)

        Sequence::class.java.isAssignableFrom(targetType) ->
            generator.objects(annotation.type.java, annotation.size, *annotation.excludes).asSequence()

        Iterator::class.java.isAssignableFrom(targetType) ->
            generator.objects(annotation.type.java, annotation.size, *annotation.excludes).iterator()

        Iterable::class.java.isAssignableFrom(targetType) ->
            generator.objects(annotation.type.java, annotation.size, *annotation.excludes).toList()

        targetType == String::class.java ->
            generator.nextObject(String::class.java, *annotation.excludes).toString()

        else -> generator.nextObject(targetType, *annotation.excludes)
    }
}

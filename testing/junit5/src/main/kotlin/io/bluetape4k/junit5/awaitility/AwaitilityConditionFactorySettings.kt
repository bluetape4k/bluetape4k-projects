package io.bluetape4k.junit5.awaitility

import org.awaitility.constraint.WaitConstraint
import org.awaitility.core.ConditionFactory
import org.awaitility.core.ExceptionIgnorer
import org.awaitility.core.FailFastCondition
import org.awaitility.pollinterval.FixedPollInterval
import org.awaitility.pollinterval.PollInterval
import java.lang.reflect.Field
import java.time.Duration

/**
 * Awaitility 설정을 코루틴 폴러가 소비할 수 있는 immutable snapshot으로 보관합니다.
 *
 * Awaitility 4.x는 이 설정에 대한 public accessor를 제공하지 않으므로 private field 접근을 이
 * adapter에 한정합니다. 필드명·타입·접근 권한이 바뀌면 임의 기본값으로 진행하지 않고 명시적으로
 * 실패해 설정 손실에 따른 false-positive를 막습니다.
 */
internal data class AwaitilityConditionFactorySettings(
    val maxWaitTime: Duration,
    val minWaitTime: Duration,
    val holdPredicateTime: Duration,
    val pollInterval: PollInterval,
    val pollDelay: Duration,
    val exceptionIgnorer: ExceptionIgnorer,
    val failFastCondition: FailFastCondition?,
)

// 팩토리별 값은 매번 읽고, 클래스가 살아 있는 동안 필드 접근 정보만 공유한다.
private val settingsFields = object: ClassValue<SettingsFields>() {
    override fun computeValue(type: Class<*>): SettingsFields = SettingsFields(type)
}

private class SettingsFields(type: Class<*>) {
    val waitConstraint: Field
    val pollInterval: Field
    val pollDelay: Field
    val exceptionIgnorer: Field
    val failFastCondition: Field

    init {
        val lookup = AwaitilityFieldLookup(type)
        waitConstraint = lookup.resolve("waitConstraint", "timeoutConstraint")
        pollInterval = lookup.resolve("pollInterval")
        pollDelay = lookup.resolve("pollDelay")
        exceptionIgnorer = lookup.resolve("exceptionsIgnorer", "exceptionIgnorer")
        failFastCondition = lookup.resolve("failFastCondition")
    }
}

internal fun ConditionFactory.readAwaitilityConditionSettings(): AwaitilityConditionFactorySettings {
    val fields = settingsFields.get(javaClass)
    val waitConstraint = fields.waitConstraint.readRequired<WaitConstraint>(this)
    val pollInterval = fields.pollInterval.readRequired<PollInterval>(this)
    val pollDelay = fields.pollDelay.readNullable<Duration>(this) ?: defaultPollDelay(pollInterval)
    val exceptionIgnorer = fields.exceptionIgnorer.readRequired<ExceptionIgnorer>(this)
    val failFastCondition = fields.failFastCondition.readNullable<FailFastCondition>(this)

    return AwaitilityConditionFactorySettings(
        maxWaitTime = waitConstraint.getMaxWaitTime(),
        minWaitTime = waitConstraint.getMinWaitTime(),
        holdPredicateTime = waitConstraint.getHoldPredicateTime(),
        pollInterval = pollInterval,
        pollDelay = pollDelay,
        exceptionIgnorer = exceptionIgnorer,
        failFastCondition = failFastCondition,
    )
}

private fun defaultPollDelay(pollInterval: PollInterval): Duration =
    if (pollInterval is FixedPollInterval) {
        pollInterval.next(1, Duration.ZERO)
    } else {
        Duration.ZERO
    }

internal class AwaitilityFieldLookup(type: Class<*>) {
    private val hierarchy = ArrayList<Array<Field>>()

    init {
        var current: Class<*>? = type
        while (current != null && current != Any::class.java) {
            hierarchy.add(current.declaredFields)
            current = current.superclass
        }
    }

    fun resolve(vararg names: String): Field {
        // 하위 클래스의 별칭이 상위 클래스의 기본 이름보다 우선한다.
        val field = hierarchy.firstNotNullOfOrNull { fields ->
            names.firstNotNullOfOrNull { name -> fields.firstOrNull { it.name == name } }
        } ?: throw IllegalStateException(
            "Unsupported Awaitility ConditionFactory: none of ${names.joinToString(", ")} is available",
        )
        runCatching { field.isAccessible = true }.getOrElse { throw inaccessibleField(field, it) }
        return field
    }
}

internal inline fun <reified T: Any> Field.readRequired(factory: Any): T =
    readNullable<T>(factory)
        ?: throw IllegalStateException("Awaitility ConditionFactory field $name has incompatible type null")

internal inline fun <reified T: Any> Field.readNullable(factory: Any): T? {
    val value = readValue(factory) ?: return null
    return value as? T ?: throw IllegalStateException(
        "Awaitility ConditionFactory field $name has incompatible type ${value.javaClass.name}",
    )
}

internal fun Field.readValue(factory: Any): Any? =
    runCatching { get(factory) }.getOrElse { throw inaccessibleField(this, it) }

private fun inaccessibleField(field: Field, cause: Throwable): IllegalStateException =
    IllegalStateException(
        "Cannot access Awaitility ConditionFactory field ${field.name}; refusing to use defaults",
        cause,
    )

package io.bluetape4k.mockwebflux.jsonplaceholder

// 생략된 필드만 기존 값을 유지한다. 명시한 null이나 잘못된 타입은 400으로 처리한다.
internal fun Map<String, Any?>.longField(name: String, current: Long): Long {
    if (name !in this) return current
    return when (val value = this[name]) {
        is Int -> value.toLong()
        is Long -> value
        else -> throw IllegalArgumentException("$name must be a 64-bit integer")
    }
}

internal fun Map<String, Any?>.stringField(name: String, current: String): String =
    getOrDefault(name, current) as? String ?: throw IllegalArgumentException("$name must be a string")

internal fun Map<String, Any?>.booleanField(name: String, current: Boolean): Boolean =
    getOrDefault(name, current) as? Boolean ?: throw IllegalArgumentException("$name must be a boolean")

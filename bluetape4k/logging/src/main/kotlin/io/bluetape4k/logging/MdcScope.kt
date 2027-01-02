package io.bluetape4k.logging

import org.slf4j.MDC

@PublishedApi
@JvmSynthetic
internal inline fun <T> withMdcValue(key: String, value: Any?, restorePrevious: Boolean, block: () -> T): T {
    val text = value?.toString() ?: return block()
    val previous = if (restorePrevious) MDC.get(key) else null
    return try {
        MDC.put(key, text)
        block()
    } finally {
        restoreMdcValue(key, previous)
    }
}

@PublishedApi
@JvmSynthetic
internal fun applyMdcValues(map: Map<String, Any?>, restorePrevious: Boolean): List<String?> {
    // 변환이 모두 성공할 때까지 MDC를 건드리지 않는다. 적용한 값의 자리를 복원용으로 재사용한다.
    val entries = ArrayList<String?>(map.size * 2)
    for ((key, value) in map) {
        if (value == null) continue
        entries.add(key)
        entries.add(value.toString())
    }
    var applied = 0
    var complete = false
    try {
        while (applied < entries.size) {
            val key = checkNotNull(entries[applied])
            val previous = if (restorePrevious) MDC.get(key) else null
            val text = entries.set(applied + 1, previous)
            applied += 2
            MDC.put(key, text)
        }
        complete = true
    } finally {
        if (!complete) restoreMdcValues(entries.subList(0, applied))
    }
    return entries
}

@PublishedApi
@JvmSynthetic
internal fun restoreMdcValues(entries: List<String?>) {
    for (index in entries.indices step 2) {
        restoreMdcValue(checkNotNull(entries[index]), entries[index + 1])
    }
}

@PublishedApi
@JvmSynthetic
internal fun restoreMdcValue(key: String, previous: String?) {
    runCatching {
        if (previous == null) MDC.remove(key) else MDC.put(key, previous)
    }
}

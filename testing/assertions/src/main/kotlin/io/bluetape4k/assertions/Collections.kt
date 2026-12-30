@file:Suppress("TooManyFunctions")

package io.bluetape4k.assertions

import io.bluetape4k.assertions.internal.Failures
import io.bluetape4k.assertions.internal.Messages

/**
 * 문자열 컬렉션이 대소문자를 무시하고 [expected] 문자열을 포함하는지 검증한다.
 *
 * 예:
 * ```kotlin
 * listOf("GET", "POST") shouldContainIgnoringCase "post"
 * ```
 *
 * @receiver 검증할 문자열 컬렉션 (nullable 허용)
 * @param expected 대소문자 무시하고 포함해야 하는 문자열
 * @return non-null receiver (체이닝 지원)
 */
infix fun Iterable<String>?.shouldContainIgnoringCase(expected: String): Iterable<String> {
    if (this == null || this.none { it.equals(expected, ignoreCase = true) }) {
        Failures.fail(
            "Expected ${Messages.stringify(this)} to contain (ignoring case) ${Messages.stringify(expected)}, but it did not."
        )
    }
    return this
}

/**
 * 컬렉션이 [expected] 원소를 포함하는지 검증한다.
 *
 * @receiver 검증할 컬렉션 (nullable 허용)
 * @param expected 포함해야 하는 원소
 * @return non-null receiver (체이닝 지원)
 */
infix fun <T> Iterable<T>?.shouldContain(expected: T): Iterable<T> {
    if (this == null || !this.contains(expected)) {
        Failures.fail(
            "Expected ${Messages.stringify(this)} to contain ${Messages.stringify(expected)}, but it did not."
        )
    }
    return this
}

/**
 * 문자열 컬렉션이 대소문자를 무시하고 [expected] 문자열을 포함하지 않는지 검증한다.
 *
 * 예:
 * ```kotlin
 * listOf("GET", "POST") shouldNotContainIgnoringCase "not-exists"
 * ```
 *
 * @receiver 검증할 문자열 컬렉션 (nullable 허용)
 * @param expected 대소문자 무시하고 포함해야 하는 문자열
 * @return non-null receiver (체이닝 지원)
 */
infix fun Iterable<String>?.shouldNotContainIgnoringCase(expected: String): Iterable<String>? {
    if (this != null && this.any { it.equals(expected, ignoreCase = true) }) {
        Failures.fail(
            "Expected ${Messages.stringify(this)} not to contain (ignoring case) " +
                "${Messages.stringify(expected)}, but it did."
        )
    }
    return this
}

/**
 * 컬렉션이 [expected] 원소를 포함하지 않는지 검증한다.
 *
 * @receiver 검증할 컬렉션 (nullable 허용)
 * @param expected 포함하지 않아야 하는 원소
 * @return receiver (체이닝 지원)
 */
infix fun <T> Iterable<T>?.shouldNotContain(expected: T): Iterable<T>? {
    if (this != null && this.contains(expected)) {
        Failures.fail(
            "Expected ${Messages.stringify(this)} not to contain ${Messages.stringify(expected)}, but it did."
        )
    }
    return this
}

/**
 * 컬렉션이 [expected] 컬렉션의 모든 원소를 포함하는지 검증한다.
 *
 * @receiver 검증할 컬렉션 (nullable 허용)
 * @param expected 모두 포함해야 하는 원소들
 * @return non-null receiver (체이닝 지원)
 */
infix fun <T> Iterable<T>?.shouldContainAll(expected: Iterable<T>): Iterable<T> {
    val candidates = expected.toList()
    val missing = missingCandidates(candidates)
    if (missing.isNotEmpty()) {
        Failures.fail(
            "Expected $containmentSubject to contain all of ${Messages.stringify(candidates)}, " +
                    "but was missing: ${Messages.stringify(missing)}."
        )
    }
    return this ?: emptyList()
}

/**
 * 컬렉션이 [expected] vararg 원소를 모두 포함하는지 검증한다.
 *
 * @receiver 검증할 컬렉션 (nullable 허용)
 * @param expected 모두 포함해야 하는 원소들
 * @return non-null receiver (체이닝 지원)
 */
fun <T> Iterable<T>?.shouldContainAll(vararg expected: T): Iterable<T> =
    shouldContainAll(expected.toList())

/**
 * 컬렉션이 [expected] 컬렉션의 원소 중 하나 이상을 포함하는지 검증한다.
 *
 * @receiver 검증할 컬렉션 (nullable 허용)
 * @param expected 하나 이상 포함해야 하는 원소들
 * @return non-null receiver (체이닝 지원)
 */
infix fun <T> Iterable<T>?.shouldContainAny(expected: Iterable<T>): Iterable<T> {
    if (this == null || !containsCandidate(expected)) {
        Failures.fail(
            "Expected $containmentSubject to contain at least one of ${expected.candidateDescription}, " +
                    "but contained none."
        )
    }
    return this
}

/**
 * 컬렉션이 [expected] vararg 원소 중 하나 이상을 포함하는지 검증한다.
 *
 * @receiver 검증할 컬렉션 (nullable 허용)
 * @param expected 하나 이상 포함해야 하는 원소들
 * @return non-null receiver (체이닝 지원)
 */
fun <T> Iterable<T>?.shouldContainAny(vararg expected: T): Iterable<T> =
    shouldContainAny(expected.toList())

/**
 * 컬렉션이 [expected] 컬렉션의 원소를 하나도 포함하지 않는지 검증한다.
 *
 * @receiver 검증할 컬렉션 (nullable 허용)
 * @param expected 포함하지 않아야 하는 원소들
 * @return receiver (체이닝 지원)
 */
infix fun <T> Iterable<T>?.shouldContainNone(expected: Iterable<T>): Iterable<T>? {
    if (this == null) return null
    containsCandidate(expected) { match ->
        Failures.fail(
            "Expected $containmentSubject to contain none of ${expected.candidateDescription}, " +
                    "but contained: ${Messages.stringify(listOf(match))}."
        )
    }
    return this
}

private fun <T> Iterable<T>?.missingCandidates(candidates: List<T>): List<T> {
    if (this == null || candidates.isEmpty()) return candidates
    // 정렬 집합 등에서 정의한 고유한 포함 판정 방식을 유지한다.
    if (this is Set<T>) return candidates.filterNot { contains(it) }

    val remaining = candidates.toMutableSet()
    for (item in this) {
        if (remaining.remove(item) && remaining.isEmpty()) return emptyList()
    }
    return candidates.filter { it in remaining }
}

// 실패 메시지를 만들 때 일회성 원본의 iterator나 toString을 다시 호출하지 않는다.
private val Iterable<*>?.containmentSubject: String
    get() = when (this) {
        null -> "<null>"
        is Collection<*> -> "<Collection(size=$size)>"
        else -> "<Iterable>"
    }

private val Iterable<*>.candidateDescription: String
    get() = if (this is Collection<*>) Messages.stringify(this) else "<Iterable>"

private inline fun <T> Iterable<T>.containsCandidate(
    candidates: Iterable<T>,
    onMatch: (T) -> Unit = {},
): Boolean {
    // 집합의 포함 규약을 지키고, 기대값만 지연 입력이면 첫 일치에서 순회를 끝낸다.
    if (this is Set<T>) {
        for (candidate in candidates) {
            if (contains(candidate)) {
                onMatch(candidate)
                return true
            }
        }
        return false
    }
    if (this is Collection<T> && candidates !is Collection<T>) {
        val expected = candidates.iterator()
        if (!expected.hasNext() || isEmpty()) return false
        val first = expected.next()
        // 첫 기대값을 찾는 동안 읽은 원소를 보관해 이후 기대값은 원본을 다시 읽지 않는다.
        val seen = HashSet<T>()
        for (item in this) {
            if (item == first) {
                onMatch(item)
                return true
            }
            seen.add(item)
        }
        for (candidate in expected) {
            if (candidate in seen) {
                onMatch(candidate)
                return true
            }
        }
        return false
    }
    val lookup = candidates.toHashSet()
    if (lookup.isEmpty()) return false
    return any { item ->
        if (item !in lookup) return@any false
        onMatch(item)
        true
    }
}

/**
 * 컬렉션이 [expected] 컬렉션의 원소를 하나도 포함하지 않는지 검증한다. (bluetape4k-assertions 호환 이름)
 *
 * `shouldContainNone`의 alias.
 *
 * @receiver 검증할 컬렉션 (nullable 허용)
 * @param expected 포함하지 않아야 하는 원소들
 * @return receiver (체이닝 지원)
 */
infix fun <T> Iterable<T>?.shouldNotContainAny(expected: Iterable<T>): Iterable<T>? =
    shouldContainNone(expected)

/**
 * 컬렉션이 [expected] vararg 원소를 하나도 포함하지 않는지 검증한다. (bluetape4k-assertions 호환 이름)
 *
 * `shouldContainNone`의 alias.
 *
 * @receiver 검증할 컬렉션 (nullable 허용)
 * @param expected 포함하지 않아야 하는 원소들
 * @return receiver (체이닝 지원)
 */
fun <T> Iterable<T>?.shouldNotContainAny(vararg expected: T): Iterable<T>? =
    shouldContainNone(expected.toList())

/**
 * 컬렉션의 크기가 [size]와 같은지 검증한다.
 *
 * @receiver 검증할 컬렉션 (nullable 허용)
 * @param size 기대하는 크기
 * @return non-null receiver (체이닝 지원)
 */
infix fun <T> Iterable<T>?.shouldHaveSize(size: Int): Iterable<T> {
    val actualSize = this?.count() ?: 0
    if (actualSize != size) {
        Failures.failComparison(
            "Expected collection to have size $size, but had size $actualSize.",
            size,
            actualSize
        )
    }
    return this ?: emptyList()
}

/**
 * 첫 원소의 존재 여부만 확인한다. null은 빈 입력으로 처리한다.
 *
 * @receiver 검증할 컬렉션 (nullable 허용)
 * @return receiver (체이닝 지원)
 */
fun <T> Iterable<T>?.shouldBeEmpty(): Iterable<T>? {
    if (this != null && iterator().hasNext()) {
        Failures.fail("Expected collection to be empty, but it had at least one element.")
    }
    return this
}

/**
 * 컬렉션이 비어있지 않은지 검증한다.
 *
 * @receiver 검증할 컬렉션 (nullable 허용)
 * @return non-null receiver (체이닝 지원)
 */
fun <T> Iterable<T>?.shouldNotBeEmpty(): Iterable<T> {
    if (this == null || !this.iterator().hasNext()) {
        Failures.fail("Expected collection to not be empty, but was empty.")
    }
    return this
}

/**
 * 값이 [collection] 컬렉션에 포함되어 있는지 검증한다.
 *
 * @receiver 검증할 값
 * @param collection 포함 여부를 검증할 컬렉션
 * @return receiver (체이닝 지원)
 */
infix fun <T> T.shouldBeIn(collection: Iterable<T>): T {
    if (!collection.contains(this)) {
        Failures.fail(
            "Expected ${Messages.stringify(this)} to be in ${Messages.stringify(collection)}, but it was not."
        )
    }
    return this
}

/**
 * 값이 [array] 배열에 포함되어 있는지 검증한다.
 *
 * @receiver 검증할 값
 * @param array 포함 여부를 검증할 배열
 * @return receiver (체이닝 지원)
 */
infix fun <T> T.shouldBeIn(array: Array<T>): T = shouldBeIn(array.toList())

/**
 * 값이 [array] 배열에 포함되어 있지 않은지 검증한다.
 *
 * @receiver 검증할 값
 * @param array 포함 여부를 검증할 배열
 * @return receiver (체이닝 지원)
 */
infix fun <T> T.shouldNotBeIn(array: Array<T>): T = shouldNotBeIn(array.toList())

/**
 * 값이 [collection] 컬렉션에 포함되어 있지 않은지 검증한다.
 *
 * @receiver 검증할 값
 * @param collection 포함 여부를 검증할 컬렉션
 * @return receiver (체이닝 지원)
 */
infix fun <T> T.shouldNotBeIn(collection: Iterable<T>): T {
    if (collection.contains(this)) {
        Failures.fail(
            "Expected ${Messages.stringify(this)} to not be in ${Messages.stringify(collection)}, but it was."
        )
    }
    return this
}

/**
 * 컬렉션의 모든 원소가 [predicate]를 만족하는지 검증한다.
 *
 * 빈 컬렉션은 항상 통과한다 (vacuous truth).
 *
 * @receiver 검증할 컬렉션 (nullable 허용)
 * @param predicate 각 원소가 만족해야 하는 조건
 * @return non-null receiver (체이닝 지원)
 */
infix fun <T> Iterable<T>?.shouldMatchAllWith(predicate: (T) -> Boolean): Iterable<T> {
    val failing = this?.filter { !predicate(it) } ?: emptyList()
    if (failing.isNotEmpty()) {
        Failures.fail(
            "Expected all elements of ${Messages.stringify(this)} to match the predicate, " +
                    "but these failed: ${Messages.stringify(failing)}."
        )
    }
    return this ?: emptyList()
}

/**
 * 컬렉션의 원소 중 하나 이상이 [predicate]를 만족하는지 검증한다.
 *
 * @receiver 검증할 컬렉션 (nullable 허용)
 * @param predicate 하나 이상의 원소가 만족해야 하는 조건
 * @return non-null receiver (체이닝 지원)
 */
infix fun <T> Iterable<T>?.shouldMatchAtLeastOneOf(predicate: (T) -> Boolean): Iterable<T> {
    if (this == null || !this.any(predicate)) {
        Failures.fail(
            "Expected at least one element of ${Messages.stringify(this)} to match the predicate, but none did."
        )
    }
    return this
}

/**
 * 두 컬렉션이 순서를 포함하여 동일한 내용을 가지는지 검증한다.
 *
 * - 양쪽 모두 null이면 통과한다.
 * - 한쪽만 null이면 실패한다.
 * - 순서가 다르면 실패한다.
 *
 * @receiver 검증할 컬렉션 (nullable 허용)
 * @param expected 기대하는 컬렉션 (nullable 허용)
 * @return receiver (체이닝 지원)
 */
infix fun <T> Iterable<T>?.shouldContentEqual(expected: Iterable<T>?): Iterable<T>? {
    if (this === expected) return this
    if (this == null || expected == null) {
        Failures.failComparison(
            "Expected ${Messages.stringify(this)} to content-equal ${Messages.stringify(expected)}, but one was null.",
            expected,
            this
        )
    }
    val actualList = this.toList()
    val expectedList = expected.toList()
    if (actualList != expectedList) {
        Failures.failComparison(
            "Expected ${Messages.stringify(actualList)} to content-equal ${Messages.stringify(expectedList)}, but they differed.",
            expectedList,
            actualList
        )
    }
    return this
}

/**
 * 두 컬렉션이 순서에 무관하게 동일한 원소(cardinality 포함)를 포함하는지 검증한다.
 *
 * - 양쪽 모두 null이면 통과한다.
 * - 한쪽만 null이면 실패한다.
 * - 각 원소의 출현 횟수까지 같아야 통과한다. 불일치 시 원본을 다시 읽지 않고 빈도표를 비교한다.
 *
 * @receiver 검증할 컬렉션 (nullable 허용)
 * @param expected 기대하는 컬렉션 (nullable 허용)
 * @return non-null receiver (체이닝 지원)
 */
infix fun <T> Iterable<T>?.shouldContainSame(expected: Iterable<T>?): Iterable<T> {
    if (this === expected) return this ?: emptyList()
    if (this == null || expected == null) {
        Failures.failComparison(
            "Expected collections to contain same elements, but one was null.",
            expected?.toList(),
            this?.toList()
        )
    }
    val actualFreq = this.groupingBy { it }.eachCount()
    val expectedFreq = expected.groupingBy { it }.eachCount()
    if (actualFreq != expectedFreq) {
        Failures.failComparison(
            "Expected collections to contain the same elements, but counts differed: " +
                    "expected ${Messages.stringify(expectedFreq)}, actual ${Messages.stringify(actualFreq)}.",
            expectedFreq,
            actualFreq
        )
    }
    return this
}

/**
 * 두 시퀀스가 순서를 포함하여 동일한 내용을 가지는지 검증한다.
 *
 * - 양쪽 모두 null이면 통과한다.
 * - 한쪽만 null이면 실패한다.
 * - 순서가 다르면 실패한다.
 *
 * @receiver 검증할 시퀀스 (nullable 허용)
 * @param expected 기대하는 시퀀스 (nullable 허용)
 * @return receiver (체이닝 지원)
 */
infix fun <T> Sequence<T>?.shouldContentEqual(expected: Sequence<T>?): Sequence<T>? {
    if (this === expected) return this
    if (this == null || expected == null) {
        Failures.fail(
            "Expected sequence to content-equal expected, but one was null."
        )
    }
    val actualList = this.toList()
    val expectedList = expected.toList()
    if (actualList != expectedList) {
        Failures.failComparison(
            "Expected ${Messages.stringify(actualList)} to content-equal ${Messages.stringify(expectedList)}, but they differed.",
            expectedList,
            actualList
        )
    }
    return this
}

// ── Negative counterparts ───────────────────────────────────────────────────

/** 컬렉션이 [expected]의 모든 원소를 포함하지는 않는지 검증한다. */
infix fun <T> Iterable<T>?.shouldNotContainAll(expected: Iterable<T>): Iterable<T>? {
    val expectedList = expected.toList()
    if (missingCandidates(expectedList).isEmpty()) {
        Failures.fail(
            "Expected $containmentSubject to not contain all of " +
                "${Messages.stringify(expectedList)}, but all were present."
        )
    }
    return this
}

/** 컬렉션이 [expected] vararg의 모든 원소를 포함하지는 않는지 검증한다. */
fun <T> Iterable<T>?.shouldNotContainAll(vararg expected: T): Iterable<T>? =
    shouldNotContainAll(expected.toList())

/** 모든 컬렉션 원소가 predicate를 만족하지는 않는지 검증한다. */
infix fun <T> Iterable<T>?.shouldNotMatchAllWith(predicate: (T) -> Boolean): Iterable<T>? {
    if (this == null || all(predicate)) {
        Failures.fail(
            "Expected not all elements of ${Messages.stringify(this)} to match the predicate, but all matched."
        )
    }
    return this
}

/** 컬렉션 원소 중 predicate를 만족하는 원소가 없음을 검증한다. */
infix fun <T> Iterable<T>?.shouldNotMatchAtLeastOneOf(predicate: (T) -> Boolean): Iterable<T>? {
    if (this != null && any(predicate)) {
        Failures.fail(
            "Expected no element of ${Messages.stringify(this)} to match the predicate, but one matched."
        )
    }
    return this
}

/** 컬렉션 크기가 [size]와 다름을 검증한다. */
infix fun <T> Iterable<T>?.shouldNotHaveSize(size: Int): Iterable<T>? = apply {
    if ((this?.count() ?: 0) == size) {
        Failures.fail("Expected collection to not have size $size, but it did.")
    }
}

/** 두 컬렉션의 순서 있는 내용이 다름을 검증한다. */
infix fun <T> Iterable<T>?.shouldNotContentEqual(expected: Iterable<T>?): Iterable<T>? = apply {
    if (this === expected) {
        Failures.failComparison(
            Messages.expectedNotToBe("content-equal to", expected, this),
            expected,
            this
        )
    }
    if (this != null && expected != null && this.toList() == expected.toList()) {
        Failures.failComparison(
            Messages.expectedNotToBe("content-equal to", expected, this),
            expected,
            this
        )
    }
}

/** 두 컬렉션이 같은 원소를 같은 개수로 포함하지 않음을 검증한다. */
infix fun <T> Iterable<T>?.shouldNotContainSame(
    expected: Iterable<T>?,
): Iterable<T>? = apply {
    val same = when {
        this === expected -> true
        this == null || expected == null -> false
        else -> this.groupingBy { it }.eachCount() == expected.groupingBy { it }.eachCount()
    }
    if (same) {
        Failures.failComparison(
            Messages.expectedNotToBe("contain the same elements as", expected, this),
            expected,
            this
        )
    }
}

/** 두 시퀀스의 순서 있는 내용이 다름을 검증한다. */
infix fun <T> Sequence<T>?.shouldNotContentEqual(
    expected: Sequence<T>?,
): Sequence<T>? = apply {
    if (this === expected) {
        Failures.fail("Expected sequences to not content-equal, but they did.")
    }
    if (this != null && expected != null && this.toList() == expected.toList()) {
        Failures.fail("Expected sequences to not content-equal, but they did.")
    }
}

package io.bluetape4k.coroutines.context

import io.bluetape4k.assertions.shouldBeEqualTo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class PropertySnapshotTest {

    @Test
    fun `항목 하나를 추가하고 제거하는 동안에도 복사할 수 있다`() = runTest {
        val context = PropertyCoroutineContext()
        val started = CompletableDeferred<Unit>()
        val writer = launch(Dispatchers.Default) {
            context["key"] = 1
            started.complete(Unit)
            while (isActive) {
                context["key"] = null
                context["key"] = 1
            }
        }
        try {
            started.await()
            repeat(200_000) {
                val copy = context.properties
                check(copy.isEmpty() || (copy.size == 1 && copy["key"] == 1))
            }
        } finally {
            writer.cancelAndJoin()
        }
    }

    @Test
    fun `여러 키의 동시 변경 중에도 복사한 맵은 원본의 후속 변경과 독립적이다`() = runTest {
        val context = PropertyCoroutineContext(mapOf("fixed" to 42))
        val started = CompletableDeferred<Unit>()
        val writer = launch(Dispatchers.Default) {
            context["a"] = 1
            started.complete(Unit)
            while (isActive) {
                context["b"] = 2
                context["a"] = null
                context["a"] = 1
                context["b"] = null
            }
        }
        try {
            started.await()
            repeat(10_000) {
                val copy = context.properties
                check(copy["fixed"] == 42)
                check(copy["a"] == null || copy["a"] == 1)
                check(copy["b"] == null || copy["b"] == 2)
            }
        } finally {
            writer.cancelAndJoin()
        }
        context.putAll("a" to 1, "b" to 2)
        val snapshot = context.properties
        context.putAll("a" to null, "b" to 3)
        snapshot shouldBeEqualTo mapOf("fixed" to 42, "a" to 1, "b" to 2)
        context.properties shouldBeEqualTo mapOf("fixed" to 42, "b" to 3)
    }
}

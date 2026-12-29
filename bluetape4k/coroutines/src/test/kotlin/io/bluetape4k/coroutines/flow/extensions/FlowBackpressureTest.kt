package io.bluetape4k.coroutines.flow.extensions

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeLessOrEqualTo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class FlowBackpressureTest {

    @Test
    fun `제한형은 출력 대기 중인 빈 그룹과 완료된 그룹도 동시성 한도에 포함한다`() = runTest {
        for (capacity in listOf(0, 1, 8)) {
            val gate = CompletableDeferred<Unit>()
            var started = 0
            val result = async {
                (1..1_000).asFlow().concatMapEager(3, capacity) { index ->
                    started++
                    flow {
                        if (index == 1) gate.await()
                        if (index % 2 == 1) emit(index)
                    }
                }.toList()
            }
            runCurrent()
            val beforeRelease = started
            gate.complete(Unit)
            result.await() shouldBeEqualTo (1..1_000 step 2).toList()
            beforeRelease shouldBeEqualTo 3
        }
    }
}

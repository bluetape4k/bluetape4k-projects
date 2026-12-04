package io.bluetape4k.concurrent

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldHaveSize
import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.debug
import org.junit.jupiter.api.Test
import kotlin.random.Random

class WorkStealingPoolExamples {

    companion object: KLogging()

    @Test
    fun `invlid parallelism value`() {
        assertFailsWith<IllegalArgumentException> {
            withWorkStealingPool(0) { 42L }.join()
        }
    }

    @Test
    fun `execute action with work stealing pool`() {
        val task = withWorkStealingPool(4) {
            Thread.sleep(100)
            log.debug { "Task executed in work stealing pool 111..." }

            Thread.sleep(100)
            log.debug { "Task executed in work stealing pool 222 ..." }
        }
        task.join()
        log.debug { "Finished." }
    }

    @Test
    fun `executeAll multiple actions with work stealing pool`() {
        val tasks = List(20) { index ->
            {
                Thread.sleep(Random.nextLong(100, 200))
                log.debug { "Current ${Thread.currentThread().name} thread is executing >>> $index" }
                "callable type thread task: $index"
            }
        }

        val result = withWorkStealingPool(4, tasks).join()
        result shouldHaveSize 20
    }
}

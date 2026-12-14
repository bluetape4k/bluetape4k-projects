package io.bluetape4k.spring.virtualthread

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeInstanceOf
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldContain
import io.bluetape4k.assertions.shouldNotBeNull
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.getBean
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.task.AsyncTaskExecutor
import org.springframework.core.task.SimpleAsyncTaskExecutor
import org.springframework.core.task.TaskRejectedException
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

class VirtualThreadAutoConfigurationTest {

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(VirtualThreadAutoConfiguration::class.java)

    private var executors = emptyList<SimpleAsyncTaskExecutor>()

    @AfterEach
    fun tearDown() {
        executors.forEach(SimpleAsyncTaskExecutor::close)
        executors = emptyList()
    }

    @Test
    fun `unset concurrency limit preserves unbounded virtual thread executor`() {
        contextRunner.run { context ->
            val executor = context.getBean<AsyncTaskExecutor>().shouldBeInstanceOf<SimpleAsyncTaskExecutor>()
            executors += executor

            executor.submit(Callable { Thread.currentThread().isVirtual })
                .get(5, TimeUnit.SECONDS)
                .shouldBeTrue()
            executor.concurrencyLimit shouldBeEqualTo SimpleAsyncTaskExecutor.UNBOUNDED_CONCURRENCY
        }
    }

    @Test
    fun `positive concurrency limit is applied to virtual thread executor`() {
        contextRunner
            .withPropertyValues("bluetape4k.spring.virtualthread.concurrency-limit=2")
            .run { context ->
                val executor = context.getBean<AsyncTaskExecutor>().shouldBeInstanceOf<SimpleAsyncTaskExecutor>()
                executors += executor

                executor.submit(Callable { Thread.currentThread().isVirtual })
                    .get(5, TimeUnit.SECONDS)
                    .shouldBeTrue()
                executor.concurrencyLimit shouldBeEqualTo 2
            }
    }

    @ParameterizedTest
    @ValueSource(ints = [0, -1])
    fun `non-positive concurrency limit is rejected clearly`(limit: Int) {
        contextRunner
            .withPropertyValues("bluetape4k.spring.virtualthread.concurrency-limit=$limit")
            .run { context ->
                val failure = context.startupFailure.shouldNotBeNull()
                val messages = generateSequence(failure) { it.cause }
                    .mapNotNull { it.message }
                    .toList()
                    .joinToString("\n")

                messages shouldContain "concurrencyLimit"
                messages shouldContain "greater than 0"
            }
    }

    @Test
    fun `concurrency limit blocks caller until an active task completes`() {
        val firstStarted = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val secondStarted = CountDownLatch(1)
        val caller = Executors.newSingleThreadExecutor()
        var first: Future<*>? = null
        var callerSubmission: Future<*>? = null

        try {
            contextRunner
                .withPropertyValues("bluetape4k.spring.virtualthread.concurrency-limit=1")
                .run { context ->
                    val executor = context.getBean<AsyncTaskExecutor>().shouldBeInstanceOf<SimpleAsyncTaskExecutor>()
                    executors += executor

                    first = executor.submit {
                        firstStarted.countDown()
                        releaseFirst.await(5, TimeUnit.SECONDS)
                    }
                    firstStarted.await(5, TimeUnit.SECONDS).shouldBeTrue()

                    callerSubmission = caller.submit {
                        executor.execute { secondStarted.countDown() }
                    }

                    callerSubmission?.isDone?.shouldBeFalse()
                    secondStarted.await(100, TimeUnit.MILLISECONDS).shouldBeFalse()

                    releaseFirst.countDown()
                    secondStarted.await(5, TimeUnit.SECONDS).shouldBeTrue()
                    callerSubmission?.get(5, TimeUnit.SECONDS)
                }
        } finally {
            releaseFirst.countDown()
            callerSubmission?.cancel(true)
            first?.cancel(true)
            caller.shutdownNow()
        }
    }

    @Test
    fun `reject policy rejects tasks when the configured limit is reached`() {
        val firstStarted = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)

        try {
            contextRunner
                .withPropertyValues(
                    "bluetape4k.spring.virtualthread.concurrency-limit=1",
                    "bluetape4k.spring.virtualthread.reject-tasks-when-limit-reached=true",
                )
                .run { context ->
                    val executor = context.getBean<AsyncTaskExecutor>().shouldBeInstanceOf<SimpleAsyncTaskExecutor>()
                    executors += executor

                    executor.execute {
                        firstStarted.countDown()
                        releaseFirst.await(5, TimeUnit.SECONDS)
                    }
                    firstStarted.await(5, TimeUnit.SECONDS).shouldBeTrue()

                    assertFailsWith<TaskRejectedException> {
                        executor.execute { }
                    }
                }
        } finally {
            releaseFirst.countDown()
        }
    }

    @Test
    fun `custom async task executor prevents default bean registration`() {
        ApplicationContextRunner()
            .withUserConfiguration(
                CustomExecutorConfiguration::class.java,
                VirtualThreadAutoConfiguration::class.java,
            )
            .run { context ->
                context.containsBean("virtualThreadTaskExecutor").shouldBeFalse()
                context.getBean<AsyncTaskExecutor>().shouldBeInstanceOf<SimpleAsyncTaskExecutor>()
            }
    }

    @Configuration(proxyBeanMethods = false)
    private class CustomExecutorConfiguration {
        @Bean
        fun customExecutor(): AsyncTaskExecutor = SimpleAsyncTaskExecutor()
    }
}

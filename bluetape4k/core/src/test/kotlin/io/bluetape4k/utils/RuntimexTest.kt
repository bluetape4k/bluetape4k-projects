package io.bluetape4k.utils

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeGreaterOrEqualTo
import io.bluetape4k.assertions.shouldBeGreaterThan
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldContain
import io.bluetape4k.assertions.shouldNotBeNull
import io.bluetape4k.concurrent.virtualthread.virtualThread
import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.debug
import io.bluetape4k.logging.info
import io.bluetape4k.logging.trace
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class RuntimexTest {

    companion object: KLogging()

    @Test
    fun `컴퓨터 CPU Core 수를 얻습니다`() {
        log.debug { "CPU Core = ${Runtimex.availableProcessors}" }
        Runtimex.availableProcessors shouldBeGreaterThan 1
    }

    @Test
    fun `가용 메모리 얻기`() {
        log.debug { "Available Memory = ${Runtimex.availableMemory} bytes" }
        Runtimex.availableMemory shouldBeGreaterThan 0
    }

    @Test
    fun `가용 메모리 Percentage 계산`() {
        log.debug { "Available Memory Percentage = ${Runtimex.availableMemoryPercent} %" }
        Runtimex.availableMemoryPercent shouldBeGreaterThan 0.0
    }

    @Test
    fun `Free 메모리 얻기`() {
        log.debug { "Free Memory = ${Runtimex.freeMemory} bytes" }
        Runtimex.freeMemory shouldBeGreaterOrEqualTo 0
    }

    @Test
    fun `Free 메모리 Percentage 계산`() {
        log.debug { "Free Memory Percentage = ${Runtimex.freeMemoryPercent} %" }
        Runtimex.freeMemoryPercent shouldBeGreaterOrEqualTo 0.0
    }

    @Test
    fun `add shutdown hook`() {
        Runtimex.addShutdownHook {
            log.info { "JVM Shutdown gracefully." }
        }
    }

    @Test
    fun `run process and capture output`() {
        val process = ProcessBuilder("bash", "-c", "ls").start()
        val result = Runtimex.run(process)

        log.debug { "process result=$result" }
        result.out shouldContain "build.gradle.kts"
    }

    @Test
    fun `run process captures stderr and non-zero exit code`() {
        val process = ProcessBuilder("bash", "-c", "echo 'failure message' 1>&2; exit 7").start()
        val result = Runtimex.run(process)

        result.exitCode shouldBeEqualTo 7
        result.out shouldContain "failure message"
        result.out shouldContain "err>failure message"
    }

    @Test
    fun `class location returns code source`() {
        val location = Runtimex.classLocation(Runtimex::class.java)
        location.shouldNotBeNull()
    }

    @Test
    @Timeout(5)
    fun `출력 수집에 실패하면 양쪽 스트림을 닫고 원래 예외를 전달한다`() {
        for (failStdout in listOf(true, false)) {
            val failure = IOException("read failed")
            fun stream(fail: Boolean) = object: InputStream() {
                val closed = AtomicBoolean()
                override fun read(): Int = if (fail) throw failure else -1
                override fun close() = closed.set(true)
            }
            val stdout = stream(failStdout)
            val stderr = stream(!failStdout)
            val process = TestProcess(stdout, stderr)

            val thrown = assertFailsWith<IOException> { Runtimex.run(process) }

            thrown shouldBeSameInstanceAs failure
            stdout.closed.get().shouldBeTrue()
            stderr.closed.get().shouldBeTrue()
        }
    }

    @Test
    @Timeout(5)
    fun `프로세스 대기가 중단되면 인터럽트 상태와 예외를 보존한다`() {
        val interruption = InterruptedException("interrupted")
        val process = object: TestProcess() {
            override fun waitFor(): Int = throw interruption
        }
        try {
            val thrown = assertFailsWith<InterruptedException> { Runtimex.run(process) }
            thrown shouldBeSameInstanceAs interruption
            Thread.currentThread().isInterrupted.shouldBeTrue()
        } finally {
            Thread.interrupted()
        }
    }

    @Test
    @Timeout(5)
    fun `한쪽 수집이 실패하면 인터럽트만으로 멈추지 않는 반대쪽 스트림도 닫는다`() {
        val started = CountDownLatch(1)
        val closed = CompletableFuture<Unit>()
        val blocked = object: InputStream() {
            override fun read(): Int {
                started.countDown()
                closed.join()
                return -1
            }

            override fun close() {
                closed.complete(Unit)
            }
        }
        val failure = IOException("failed stderr")
        val broken = object: InputStream() {
            override fun read(): Int {
                started.await()
                throw failure
            }
        }

        try {
            val thrown = assertFailsWith<IOException> { Runtimex.run(TestProcess(blocked, broken)) }
            thrown shouldBeSameInstanceAs failure
            closed.isDone.shouldBeTrue()
        } finally {
            blocked.close()
        }
    }

    @Test
    @Timeout(5)
    fun `수집 대기를 중단하면 읽기가 늦게 끝나더라도 호출자는 즉시 인터럽트를 전달받는다`() {
        val started = CountDownLatch(1)
        val release = CompletableFuture<Unit>()
        val input = object: InputStream() {
            override fun read(): Int {
                started.countDown()
                release.join()
                return -1
            }
        }
        val interrupted = CompletableFuture<Boolean>()
        val caller = virtualThread {
            try {
                Runtimex.run(TestProcess(input))
                interrupted.complete(false)
            } catch (_: InterruptedException) {
                interrupted.complete(Thread.currentThread().isInterrupted)
            }
        }
        try {
            started.await()
            caller.interrupt()
            interrupted.get(2, TimeUnit.SECONDS).shouldBeTrue()
        } finally {
            release.complete(Unit)
            caller.join()
        }
    }

    @Test
    fun `표준 출력과 오류가 동시에 기록돼도 각 행의 접두사와 내용이 보존된다`() {
        val count = 10_000
        val process = TestProcess("O\n".repeat(count).byteInputStream(), "E\n".repeat(count).byteInputStream())

        val result = Runtimex.run(process)

        result.exitCode shouldBeEqualTo 0
        val lines = result.out.removeSuffix(System.lineSeparator()).lineSequence()
        lines.groupingBy { it }.eachCount() shouldBeEqualTo mapOf("out>O" to count, "err>E" to count)
    }

    @Test
    fun `한글과 빈 행 및 개행 없는 마지막 행을 보존한다`() {
        val process = TestProcess("한글\r\n\n끝".byteInputStream())
        val newline = System.lineSeparator()

        Runtimex.run(process).out shouldBeEqualTo "out>한글${newline}out>${newline}out>끝$newline"
    }

    private open class TestProcess(
        private val stdout: InputStream = InputStream.nullInputStream(),
        private val stderr: InputStream = InputStream.nullInputStream(),
    ): Process() {
        override fun getInputStream(): InputStream = stdout
        override fun getErrorStream(): InputStream = stderr
        override fun getOutputStream(): OutputStream = OutputStream.nullOutputStream()
        override fun waitFor(): Int = 0
        override fun exitValue(): Int = 0
        override fun destroy() = Unit
    }
}

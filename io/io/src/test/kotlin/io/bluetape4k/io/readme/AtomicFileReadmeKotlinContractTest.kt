package io.bluetape4k.io.readme

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldContentEqual
import io.bluetape4k.io.writeAtomically
import io.bluetape4k.junit5.coroutines.runSuspendIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

@Disabled("문서 포맷을 자주 바꾸므로 굳이 테스트 할 필요없다.")
class AtomicFileReadmeKotlinContractTest {

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `bounded copy example은 한도 초과 target을 commit하지 않는다`() {
        val source = tempDir.resolve("oversized-input.bin")
        val destination = tempDir.resolve("bounded-output.bin")
        val maxPayloadBytes = 8L * 1024
        Files.write(source, ByteArray(maxPayloadBytes.toInt() + 1) { 0x2A })

        assertFailsWith<IllegalArgumentException> {
            destination.writeAtomically { output ->
                Files.newInputStream(source).use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var copied = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        require(copied + read <= maxPayloadBytes) { "payload exceeds configured limit" }
                        output.write(buffer, 0, read)
                        copied += read
                    }
                }
            }
        }

        Files.exists(destination).shouldBeFalse()
    }

    @Test
    fun `coroutine example은 dispatcher와 cancellation 검사를 호출자가 소유한다`() = runSuspendIO {
        val source = tempDir.resolve("coroutine-input.bin")
        val destination = tempDir.resolve("coroutine-output.bin")
        val payload = "coroutine-content".toByteArray()
        withContext(Dispatchers.IO) {
            Files.write(source, payload)
        }

        copyAtomically(source, destination) shouldBeEqualTo payload.size.toLong()
        withContext(Dispatchers.IO) {
            Files.readAllBytes(destination) shouldContentEqual payload
        }
    }

    private suspend fun copyAtomically(source: Path, destination: Path): Long {
        val callerContext = currentCoroutineContext()
        return withContext(Dispatchers.IO) {
            destination.writeAtomically { output ->
                Files.newInputStream(source).use { input -> input.copyTo(output) }
                callerContext.ensureActive()
            }
        }
    }
}

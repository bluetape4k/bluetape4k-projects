package io.bluetape4k.io.artifact

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.WRITE

/**
 * file/directory force와 hard-link no-replace를 포함하는 공용 artifact writer입니다.
 *
 * 임시 hard-link 정리 실패는 진행 중인 원인 예외를 가리지 않고 suppressed 예외로
 * 보존합니다. publish가 성공한 뒤 정리만 실패한 경우에는 target을 rollback한 뒤
 * [ArtifactPrimitiveException]을 던져, 예외가 반환된 작업이 이미 공개된 것처럼
 * 보이는 모호한 상태를 만들지 않습니다. rollback 자체의 실패도 suppressed로
 * 연결됩니다.
 */
object AtomicArtifactWriter {

    fun writeNoReplace(
        artifactRoot: Path,
        relativePath: Path,
        bytes: ByteArray,
        temporaryPrefix: String = ".artifact-",
        temporarySuffix: String = ".tmp",
    ): Path = writeNoReplaceInternal(
        artifactRoot = artifactRoot,
        relativePath = relativePath,
        bytes = bytes,
        temporaryPrefix = temporaryPrefix,
        temporarySuffix = temporarySuffix,
        temporaryCleanup = { path -> Files.deleteIfExists(path) },
        forceDirectory = TrustedArtifactPaths::forceDirectory,
    )

    @JvmSynthetic
    internal fun writeNoReplaceForTesting(
        artifactRoot: Path,
        relativePath: Path,
        bytes: ByteArray,
        temporaryPrefix: String = ".artifact-",
        temporarySuffix: String = ".tmp",
        temporaryCleanup: (Path) -> Unit,
        forceDirectory: (Path) -> Unit = TrustedArtifactPaths::forceDirectory,
    ): Path = writeNoReplaceInternal(
        artifactRoot = artifactRoot,
        relativePath = relativePath,
        bytes = bytes,
        temporaryPrefix = temporaryPrefix,
        temporarySuffix = temporarySuffix,
        temporaryCleanup = temporaryCleanup,
        forceDirectory = forceDirectory,
    )

    @Suppress("TooGenericExceptionCaught")
    private fun writeNoReplaceInternal(
        artifactRoot: Path,
        relativePath: Path,
        bytes: ByteArray,
        temporaryPrefix: String,
        temporarySuffix: String,
        temporaryCleanup: (Path) -> Unit,
        forceDirectory: (Path) -> Unit,
    ): Path {
        require(temporaryPrefix.length >= 3) { "temporaryPrefix must contain at least three characters" }
        val trustedRoot = TrustedArtifactPaths.ensureTrustedDirectory(artifactRoot)
        val target = TrustedArtifactPaths.resolveCreateTarget(trustedRoot, relativePath)
        val temporary = try {
            Files.createTempFile(target.parent, temporaryPrefix, temporarySuffix)
        } catch (error: Exception) {
            throw ArtifactPrimitiveException("artifact temporary file could not be created", error)
        }

        var published = false
        var primaryFailure: Throwable? = null
        var cleanupFailure: Throwable? = null
        var result: Path? = null
        try {
            publishArtifact(
                temporary = temporary,
                target = target,
                trustedRoot = trustedRoot,
                bytes = bytes,
                forceDirectory = forceDirectory,
                markPublished = { published = true },
            )
            result = target
        } catch (error: ArtifactPrimitiveException) {
            primaryFailure = error
            rollbackPublishedTarget(target, published, error)
        } catch (error: Error) {
            primaryFailure = error
            rollbackPublishedTarget(target, published, error)
        } catch (error: Exception) {
            val wrapped = ArtifactPrimitiveException("artifact could not be finalized atomically", error)
            primaryFailure = wrapped
            rollbackPublishedTarget(target, published, wrapped)
        } finally {
            cleanupFailure = try {
                temporaryCleanup(temporary)
                null
            } catch (failure: Throwable) {
                failure
            }
        }

        primaryFailure?.let { primary ->
            cleanupFailure?.let { failure -> primary.addSuppressedSafely(failure) }
            throw primary
        }

        cleanupFailure?.let { failure ->
            val cleanupException = ArtifactPrimitiveException(
                "artifact temporary cleanup failed after publication",
                failure,
            )
            rollbackPublishedTarget(target, published, cleanupException)
            throw cleanupException
        }

        return requireNotNull(result)
    }

    private fun publishArtifact(
        temporary: Path,
        target: Path,
        trustedRoot: Path,
        bytes: ByteArray,
        forceDirectory: (Path) -> Unit,
        markPublished: () -> Unit,
    ) {
        FileChannel.open(temporary, WRITE).use { channel ->
            writeFully(channel, bytes)
            channel.force(true)
        }
        try {
            Files.createLink(target, temporary)
            markPublished()
        } catch (error: FileAlreadyExistsException) {
            throw ArtifactPrimitiveException("artifact must not replace an existing file", error)
        }

        val finalized = target.toRealPath(NOFOLLOW_LINKS)
        if (
            !Files.isRegularFile(target, NOFOLLOW_LINKS) ||
            Files.isSymbolicLink(target) ||
            !finalized.startsWith(trustedRoot)
        ) {
            Files.deleteIfExists(target)
            throw ArtifactPrimitiveException("finalized artifact escaped its trusted run root")
        }
        forceDirectory(target.parent)
    }

    @Suppress("TooGenericExceptionCaught")
    private fun rollbackPublishedTarget(
        target: Path,
        published: Boolean,
        primary: Throwable,
    ) {
        if (!published) return
        try {
            Files.deleteIfExists(target)
        } catch (rollbackFailure: Throwable) {
            primary.addSuppressedSafely(rollbackFailure)
        }
    }

    private fun Throwable.addSuppressedSafely(secondary: Throwable) {
        if (this !== secondary && suppressed.none { it === secondary }) {
            addSuppressed(secondary)
        }
    }

    private fun writeFully(
        channel: FileChannel,
        bytes: ByteArray,
    ) {
        val buffer = ByteBuffer.wrap(bytes)
        while (buffer.hasRemaining()) {
            channel.write(buffer)
        }
    }
}

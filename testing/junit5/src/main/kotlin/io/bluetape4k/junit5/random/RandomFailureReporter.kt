package io.bluetape4k.junit5.random

import io.bluetape4k.logging.KLogging
import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.platform.engine.UniqueId
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Base64
import java.util.LinkedHashMap
import java.util.Locale

internal object RandomFailureReporter: KLogging() {

    private const val EVENT = "random_seed_failure"
    private const val MAX_CLASS_BYTES = 256
    private const val MAX_METHOD_BYTES = 128
    private const val MAX_RECORD_BYTES = 1024
    private val denylist = listOf(
        "password",
        "passwd",
        "passphrase",
        "token",
        "secret",
        "credential",
        "authorization",
        "auth",
        "bearer",
        "apikey",
        "privatekey",
        "accesskey",
        "encryptionkey",
        "nonce",
        "initializationvector",
        "sessionid",
        "jwt",
        "oauth",
        "cookie",
    )
    private val classIdentifier = Regex("[A-Za-z0-9_.$-]+")
    private val methodIdentifier = Regex("[A-Za-z0-9_$-]+")
    private val failureCodes = setOf("TEST_FAILED", "RANDOM_STATE_MISSING", "CLEANUP_FAILED")

    fun report(context: ExtensionContext, code: String, record: RandomWatcherRecord? = null) {
        val safeCode = code.takeIf { it in failureCodes } ?: "RANDOM_STATE_MISSING"
        val fields = LinkedHashMap<String, Any>()
        fields["event"] = EVENT
        fields["failureCode"] = safeCode

        // Cleanup and state-missing diagnostics intentionally never carry a seed.
        if (safeCode == "TEST_FAILED" && record != null && RandomSeedPolicy.shouldLog(record.seed)) {
            fields["effectiveSeed"] = record.seed.value
        }

        sanitizeClass(context.requiredTestClass.name)?.let { fields["testClass"] = it }
        context.testMethod.orElse(null)?.name
            ?.let { sanitizeMethod(it) }
            ?.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it.toByteArray(StandardCharsets.UTF_8)) }
            ?.let { fields["testMethodB64"] = it }
        invocationIndex(context)?.let { fields["invocationIndex"] = it }

        // Keep the required event/code and seed first; drop optional fields in the
        // prescribed order if the complete allowlisted record is too large.
        listOf("invocationIndex", "testMethodB64", "testClass").forEach { key ->
            if (recordSize(fields) > MAX_RECORD_BYTES) fields.remove(key)
        }

        var builder = log.atError()
        fields.forEach { (key, value) -> builder = builder.addKeyValue(key, value) }
        builder.log(EVENT)
    }

    internal fun sanitize(value: String): String? = sanitizeIdentifier(value, classIdentifier, MAX_CLASS_BYTES)

    private fun sanitizeClass(value: String): String? = sanitizeIdentifier(value, classIdentifier, MAX_CLASS_BYTES)

    private fun sanitizeMethod(value: String): String? = sanitizeIdentifier(value, methodIdentifier, MAX_METHOD_BYTES)

    private fun sanitizeIdentifier(value: String, allowed: Regex, maxBytes: Int): String? {
        val normalized = Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        if (!allowed.matches(normalized)) return null
        if (normalized.toByteArray(StandardCharsets.UTF_8).size > maxBytes) return null
        if (denylist.any(normalized::contains)) return null
        return normalized
    }

    private fun invocationIndex(context: ExtensionContext): Int? {
        val segments = try {
            UniqueId.parse(context.uniqueId).segments
        } catch (_: Throwable) {
            return null
        }
        val candidates = segments.filter { it.type == "repetition" || it.type == "test-template-invocation" }
        if (candidates.size != 1) return null
        val value = candidates.single().value.removePrefix("#")
        if (!value.matches(Regex("[1-9][0-9]{0,8}"))) return null
        return value.toIntOrNull()
    }

    private fun recordSize(fields: Map<String, Any>): Int = fields.entries.sumOf { (key, value) ->
        ("$key=$value\n").toByteArray(StandardCharsets.UTF_8).size
    }
}

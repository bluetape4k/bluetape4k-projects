package io.bluetape4k.io.digest

import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Domain-separated digest와 HMAC fingerprint를 위한 최소 공용 인코더입니다. */
object FingerprintEncoder {

    private const val NUL = '\u0000'
    private const val HMAC_SHA256 = "HmacSHA256"

    /** UTF-8 문자열을 SHA-256 hex로 인코딩합니다. */
    fun sha256Hex(value: String): String = Digesters.SHA256.digestHexUtf8(value)

    /** UTF-8 문자열을 URL-safe, unpadded SHA-256 base64로 인코딩합니다. */
    fun sha256Base64Url(value: String): String =
        Digesters.SHA256.digestBase64Utf8(value, Base64Format.URL_SAFE_UNPADDED)

    /**
     * `domain`과 `fields`를 NUL로 구분해 SHA-256 hex를 계산합니다.
     *
     * 입력 문자열에는 NUL (`\u0000`)을 포함할 수 없습니다.
     * 기존 NUL framing의 유효한 입력 결과와 golden vector 호환성을 유지하기 위해
     * NUL이 포함된 값은 `IllegalArgumentException`으로 거부합니다.
     * NUL이 필요한 값은 호출자가 충돌 없는 인코딩(예: Base64 또는 length-prefix)으로
     * 변환한 뒤 전달해야 합니다.
     */
    fun domainSeparatedSha256Hex(domain: String, vararg fields: String): String =
        sha256Hex(frame(domain, fields))

    /**
     * `domain`과 `fields`를 NUL로 구분해 URL-safe, unpadded HMAC-SHA256을 계산합니다.
     *
     * 입력 문자열에는 NUL (`\u0000`)을 포함할 수 없습니다.
     * 기존 NUL framing의 유효한 입력 결과와 golden vector 호환성을 유지하기 위해
     * NUL이 포함된 값은 `IllegalArgumentException`으로 거부합니다.
     * NUL이 필요한 값은 호출자가 충돌 없는 인코딩(예: Base64 또는 length-prefix)으로
     * 변환한 뒤 전달해야 합니다.
     */
    fun hmacSha256Base64Url(secret: ByteArray, domain: String, vararg fields: String): String {
        require(secret.isNotEmpty()) { "secret must not be empty" }

        val mac = Mac.getInstance(HMAC_SHA256)
        mac.init(SecretKeySpec(secret.copyOf(), HMAC_SHA256))
        val digest = mac.doFinal(frame(domain, fields).toByteArray(StandardCharsets.UTF_8))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    private fun frame(domain: String, fields: Array<out String>): String {
        require(NUL !in domain && fields.none { NUL in it }) {
            "domain and fields must not contain NUL"
        }

        return (sequenceOf(domain) + fields.asSequence()).joinToString(NUL.toString())
    }
}

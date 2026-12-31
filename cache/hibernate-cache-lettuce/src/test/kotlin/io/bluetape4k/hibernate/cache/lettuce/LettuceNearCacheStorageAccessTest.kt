package io.bluetape4k.hibernate.cache.lettuce

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.cache.nearcache.LettuceNearCache
import io.mockk.mockk
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.ObjectOutputStream

class LettuceNearCacheStorageAccessTest {

    private val storageAccess = LettuceNearCacheStorageAccess(
        regionName = "region",
        nearCache = mockk<LettuceNearCache<Any>>(relaxed = true),
    )

    @Test
    fun `기본형 배열은 기존 hck2 직렬화 바이트를 유지한다`() {
        primitiveArrays().forEach { value ->
            canonicalBytes(value) shouldBeEqualTo legacyCanonicalBytes(value)
        }
    }

    private fun primitiveArrays(): List<Any> = listOf(
        BooleanArray(0),
        booleanArrayOf(false, true),
        ByteArray(0),
        byteArrayOf(Byte.MIN_VALUE, -1, 0, 1, Byte.MAX_VALUE),
        CharArray(0),
        charArrayOf('\u0000', '\uFFFF'),
        DoubleArray(0),
        doubleArrayOf(
            Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY,
            -Double.MAX_VALUE, -0.0, 0.0, Double.MAX_VALUE,
        ),
        FloatArray(0),
        floatArrayOf(
            Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY,
            -Float.MAX_VALUE, -0.0f, 0.0f, Float.MAX_VALUE,
        ),
        IntArray(0),
        intArrayOf(Int.MIN_VALUE, -1, 0, 1, Int.MAX_VALUE),
        LongArray(0),
        longArrayOf(Long.MIN_VALUE, -1, 0, 1, Long.MAX_VALUE),
        ShortArray(0),
        shortArrayOf(Short.MIN_VALUE, -1, 0, 1, Short.MAX_VALUE),
    )

    private fun canonicalBytes(value: Any): ByteArray {
        val method = LettuceNearCacheStorageAccess::class.java.getDeclaredMethod(
            "canonicalBytes",
            String::class.java,
            String::class.java,
            String::class.java,
            Any::class.java,
        ).apply { isAccessible = true }

        return method.invoke(storageAccess, "raw", "Entity", null, value) as ByteArray
    }

    /** 기본형 배열을 직접 기록하기 전의 hck2 직렬화 방식이다. */
    private fun legacyCanonicalBytes(value: Any): ByteArray =
        ByteArrayOutputStream().use { bytes ->
            ObjectOutputStream(bytes).use { out ->
                out.writeUTF("hck2")
                out.writeUTF("raw")
                out.writeUTF("Entity")
                out.writeBoolean(false)
                when (value) {
                    is BooleanArray -> out.writeArray("boolean[]", value.toList()) { out.writeBoolean(it) }
                    is ByteArray -> {
                        out.writeUTF("array")
                        out.writeUTF("byte[]")
                        out.writeInt(value.size)
                        out.write(value)
                    }
                    is CharArray -> out.writeArray("char[]", value.toList()) { out.writeChar(it.code) }
                    is DoubleArray -> out.writeArray("double[]", value.toList()) { out.writeDouble(it) }
                    is FloatArray -> out.writeArray("float[]", value.toList()) { out.writeFloat(it) }
                    is IntArray -> out.writeArray("int[]", value.toList()) { out.writeInt(it) }
                    is LongArray -> out.writeArray("long[]", value.toList()) { out.writeLong(it) }
                    is ShortArray -> out.writeArray("short[]", value.toList()) { out.writeShort(it.toInt()) }
                    else -> error("Unexpected test value ${value::class}")
                }
            }
            bytes.toByteArray()
        }

    private inline fun <T> ObjectOutputStream.writeArray(
        typeName: String,
        values: List<T>,
        writeElement: ObjectOutputStream.(T) -> Unit,
    ) {
        writeUTF("array")
        writeUTF(typeName)
        writeInt(values.size)
        values.forEach { writeElement(it) }
    }
}

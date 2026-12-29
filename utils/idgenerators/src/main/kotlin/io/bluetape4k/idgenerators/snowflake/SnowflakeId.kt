package io.bluetape4k.idgenerators.snowflake

import io.bluetape4k.idgenerators.ALPHA_NUMERIC_BASE
import io.bluetape4k.support.publicLazy
import java.io.Serializable

/**
 * Snowflake id입니다.
 *
 * ```kotlin
 * val snowflake = DefaultSnowflake()
 * val id: Long = snowflake.nextId()
 * val snowflakeId: SnowflakeId = snowflake.parse(id)
 * // snowflakeId.timestamp > 0L
 * // snowflakeId.machineId >= 0
 * // snowflakeId.sequence >= 0
 * ```
 *
 * @property timestamp  발급에 사용한 논리 시각(밀리초). 시계 역행이나 순번 소진 시 실제 시각보다 앞설 수 있습니다.
 * @property machineId  머신 ID
 * @property sequence   시퀀스 값
 */
data class SnowflakeId(
    val timestamp: Long,
    val machineId: Int,
    val sequence: Int,
): Serializable {

    companion object {
        private const val serialVersionUID: Long = -4955654157101446216L
    }

    /**
     * Snowflake Id 값 (Long 형)
     *
     * ```kotlin
     * val sid = SnowflakeId(System.currentTimeMillis(), 1, 0)
     * val v: Long = sid.value
     * // v > 0L
     * ```
     */
    val value: Long by publicLazy { makeId(timestamp, machineId, sequence) }

    /**
     * Snowflake Id 값을 36진수로 표현한 문자열
     *
     * ```kotlin
     * val sid = SnowflakeId(System.currentTimeMillis(), 1, 0)
     * val s: String = sid.valueAsString
     * // s.isNotBlank() == true
     * ```
     */
    val valueAsString: String by publicLazy { value.toString(ALPHA_NUMERIC_BASE) }
}

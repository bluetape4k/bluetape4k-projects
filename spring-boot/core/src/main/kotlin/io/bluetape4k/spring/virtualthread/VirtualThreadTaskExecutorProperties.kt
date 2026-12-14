package io.bluetape4k.spring.virtualthread

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * Virtual Thread 기반 task executor의 선택적 동시 실행 한도 설정이다.
 *
 * ```yaml
 * bluetape4k:
 *   spring:
 *     virtualthread:
 *       concurrency-limit: 32
 *       reject-tasks-when-limit-reached: false
 * ```
 *
 * `concurrency-limit`을 생략하면 기존의 무제한 동작을 유지한다. 한도에
 * 도달했을 때 기본 동작은 제출한 caller를 block하는 것이며,
 * `reject-tasks-when-limit-reached=true`일 때만 [org.springframework.core.task.TaskRejectedException]을
 * 발생시킨다.
 */
@ConfigurationProperties(prefix = "bluetape4k.spring.virtualthread")
data class VirtualThreadTaskExecutorProperties(
    val concurrencyLimit: Int? = null,
    val rejectTasksWhenLimitReached: Boolean = false,
) {
    init {
        require(concurrencyLimit == null || concurrencyLimit > 0) {
            "bluetape4k.spring.virtualthread.concurrencyLimit must be greater than 0 when set"
        }
    }
}

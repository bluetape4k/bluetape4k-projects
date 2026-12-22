package io.bluetape4k.coroutines.flow.extensions

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 구독 등록 후 첫 구독자의 코루틴에서 [action]을 실행합니다. `value` 조회만으로는 실행하지 않습니다.
 * 반환된 인스턴스마다 한 번 성공하면 다시 실행하지 않습니다. 동시 구독자는 초기화가 끝날 때까지
 * 기다린 뒤 최신 상태를 받으며, 초기화 중의 중간값은 생략될 수 있습니다.
 *
 * 실패와 취소는 실행한 구독자에게 전파되고 대기 중이거나 다음에 등록한 구독자가 재시도합니다.
 * [action] 안에서 반환된 인스턴스를 다시 수집하면 초기화 완료를 기다리게 되므로 원본을 사용하세요.
 *
 * ```kotlin
 * val users = repository.users.onFirstSubscription { repository.refresh() }
 * ```
 */
fun <T> StateFlow<T>.onFirstSubscription(action: suspend () -> Unit): StateFlow<T> {
    val mutex = Mutex()
    var pending: (suspend () -> Unit)? = action
    return onSubscription {
        mutex.withLock {
            val initialize = pending ?: return@withLock
            currentCoroutineContext().ensureActive()
            initialize()
            currentCoroutineContext().ensureActive()
            pending = null
        }
    }
}

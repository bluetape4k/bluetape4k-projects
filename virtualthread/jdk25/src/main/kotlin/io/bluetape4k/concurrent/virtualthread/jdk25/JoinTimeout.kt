package io.bluetape4k.concurrent.virtualthread.jdk25

import java.time.Duration
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** joinUntil 호출별로 만료 신호를 관리하고 타이머 스레드만 공유한다. */
internal class JoinTimeout(private val owner: Thread): Runnable {

    companion object {
        private val scheduler = ScheduledThreadPoolExecutor(
            1,
            Thread.ofPlatform().daemon().name("jdk25-join-until").inheritInheritableThreadLocals(false).factory(),
        ).apply {
            removeOnCancelPolicy = true
        }

        internal val pendingCount: Int get() = scheduler.queue.size
    }

    private val lock = ReentrantLock()
    private var armed = true
    private var triggered = false

    fun schedule(remaining: Duration) =
        scheduler.schedule(this, TimeUnit.NANOSECONDS.convert(remaining), TimeUnit.NANOSECONDS)

    // cancel(false)만으로는 이미 실행을 시작한 타이머가 나중에 인터럽트하는 것을 막지 못한다.
    override fun run() = lock.withLock {
        if (armed) {
            triggered = true
            owner.interrupt()
        }
    }

    /** 인터럽트 전송이 끝났거나 앞으로 전송되지 않음을 보장한다. */
    fun disarm(): Boolean = lock.withLock {
        armed = false
        triggered
    }
}

package io.bluetape4k.mockwebflux.jsonplaceholder

import io.bluetape4k.logging.KLogging
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * 메모리 기반 CRUD 저장소.
 *
 * jsonplaceholder 데이터를 메모리에 저장하고 관리한다.
 * 스레드 안전한 [ConcurrentHashMap]과 [AtomicLong] 기반 ID 시퀀스를 사용한다.
 *
 * ```kotlin
 * data class Item(val id: Long = 0, val name: String)
 * val repo = InMemoryRepository<Item>(
 *     idExtractor = { it.id },
 *     withId = { item, id -> item.copy(id = id) }
 * )
 * val saved = repo.add(Item(name = "hello"))
 * // saved.id > 0
 * val found = repo.find(saved.id)
 * val updated = repo.update(saved.id, Item(name = "world"))
 * val removed = repo.delete(saved.id)
 * // removed == true
 * ```
 *
 * @param T 저장할 엔티티 타입
 * @param idExtractor 엔티티에서 ID를 추출하는 함수
 * @param withId 엔티티에 새 ID를 적용하는 함수
 */
class InMemoryRepository<T: Any>(
    private val idExtractor: (T) -> Long,
    private val withId: (T, Long) -> T,
) {
    companion object: KLogging()

    // 일반 변경은 서로 병행하되 재적재 중에는 새 저장소가 준비될 때까지 기다린다.
    private val reloadLock = ReentrantReadWriteLock()

    @Volatile
    private var store = ConcurrentHashMap<Long, T>()
    private val seq = AtomicLong(0L)

    /**
     * 전체 데이터를 새 목록으로 교체한다.
     *
     * @param items 새로 적재할 엔티티 목록
     */
    fun loadAll(items: List<T>) = reloadLock.write {
        val replacement = ConcurrentHashMap<Long, T>()
        items.forEach { replacement[idExtractor(it)] = it }
        seq.set(replacement.keys.maxOrNull() ?: 0L)
        store = replacement
    }

    /**
     * 모든 엔티티를 반환한다.
     *
     * @return 저장된 모든 엔티티 목록
     */
    fun all(): List<T> = store.values.toList()

    internal fun filter(predicate: (T) -> Boolean): List<T> = store.values.filter(predicate)

    /**
     * ID로 단일 엔티티를 조회한다.
     *
     * @param id 조회할 엔티티 ID
     * @return 해당 ID의 엔티티, 없으면 null
     */
    fun find(id: Long): T? = store[id]

    /**
     * 새 엔티티를 추가하고 ID가 할당된 엔티티를 반환한다.
     *
     * @param item 추가할 엔티티
     * @return ID가 할당된 저장된 엔티티
     */
    fun add(item: T): T = reloadLock.read {
        val id = seq.incrementAndGet()
        val saved = withId(item, id)
        store[id] = saved
        saved
    }

    /**
     * 기존 엔티티를 업데이트한다. 존재하지 않으면 null 반환.
     *
     * @param id 업데이트할 엔티티 ID
     * @param item 새 엔티티 데이터
     * @return 업데이트된 엔티티, 해당 ID가 없으면 null
     */
    fun update(id: Long, item: T): T? = reloadLock.read {
        if (!store.containsKey(id)) return null
        val updated = withId(item, id)
        if (store.replace(id, updated) != null) updated else null
    }

    internal fun updateIfPresent(id: Long, transform: (T) -> T): T? = reloadLock.read {
        store.computeIfPresent(id) { key, current -> withId(transform(current), key) }
    }

    /**
     * 엔티티를 삭제한다. 삭제 성공 여부를 반환한다.
     *
     * @param id 삭제할 엔티티 ID
     * @return 삭제 성공이면 true, 해당 ID가 없으면 false
     */
    fun delete(id: Long): Boolean = reloadLock.read { store.remove(id) != null }

    /**
     * 현재 저장된 엔티티 수를 반환한다.
     *
     * @return 저장된 엔티티 수
     */
    fun count(): Int = store.size
}

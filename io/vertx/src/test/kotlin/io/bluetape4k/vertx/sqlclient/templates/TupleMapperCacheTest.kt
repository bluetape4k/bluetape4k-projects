package io.bluetape4k.vertx.sqlclient.templates

import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.junit5.concurrency.MultithreadingTester
import org.junit.jupiter.api.Test
import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference
import java.time.Duration

class LoaderRecord(val id: Int)

class TupleMapperCacheTest {

    private class RecordLoader: ClassLoader(LoaderRecord::class.java.classLoader) {
        fun newRecord(id: Int): Any {
            val name = LoaderRecord::class.java.name
            val path = name.replace('.', '/') + ".class"
            val bytes = checkNotNull(getResourceAsStream(path)).use { it.readBytes() }
            val type = defineClass(name, bytes, 0, bytes.size)
            return type.getConstructor(Int::class.javaPrimitiveType).newInstance(id)
        }
    }

    @Test
    fun `서로 다른 로더의 동명 클래스는 각자 자신의 프로퍼티를 읽는다`() {
        val records = listOf(RecordLoader().newRecord(1), RecordLoader().newRecord(2))
        (records[0].javaClass !== records[1].javaClass).shouldBeTrue()
        repeat(3) {
            records.toParameters() shouldBeEqualTo mapOf("id0" to 1, "id1" to 2)
        }
    }

    @Test
    fun `여러 스레드에서 같은 타입의 레코드를 반복 매핑한다`() {
        val record = RecordLoader().newRecord(42)
        val mapper = tupleMapperOfRecord<Any>()
        MultithreadingTester()
            .workers(4)
            .rounds(100)
            .add {
                listOf(record).toParameters()["id0"] shouldBeEqualTo 42
                mapper.map({ "id" }, 1, record).getInteger(0) shouldBeEqualTo 42
            }
            .run()
    }

    private fun mapAndRelease(queue: ReferenceQueue<ClassLoader>): WeakReference<ClassLoader> {
        val loader = RecordLoader()
        listOf(loader.newRecord(42)).toParameters()["id0"] shouldBeEqualTo 42
        return WeakReference(loader, queue)
    }

    @Test
    fun `매핑 후 강한 참조가 사라진 클래스 로더는 회수할 수 있다`() {
        val queue = ReferenceQueue<ClassLoader>()
        val loaders = List(30) { mapAndRelease(queue) }
        val deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos()
        while (loaders.any { !it.refersTo(null) } && System.nanoTime() < deadline) {
            System.gc()
            queue.remove(100L)
        }
        loaders.count { !it.refersTo(null) } shouldBeEqualTo 0
    }
}

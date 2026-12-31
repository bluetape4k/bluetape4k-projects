package io.bluetape4k.spring.cassandra.schema

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldHaveSize
import io.bluetape4k.assertions.shouldStartWith
import io.bluetape4k.spring.cassandra.AbstractCassandraTest
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.data.cassandra.CassandraInvalidQueryException
import org.springframework.data.cassandra.core.CassandraOperations
import org.springframework.data.cassandra.core.mapping.Column
import org.springframework.data.cassandra.core.mapping.PrimaryKey
import org.springframework.data.cassandra.core.mapping.Table
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@SpringBootTest(classes = [SchemaGeneratorTestConfiguration::class])
class ConcurrentSchemaCreationTest(
    @param:Autowired private val operations: CassandraOperations,
): AbstractCassandraTest() {

    @Table("sg_concurrent")
    data class ConcurrentRow(@field:PrimaryKey val id: String)

    @Table("sg_invalid_static")
    data class InvalidRow(
        @field:PrimaryKey val id: String,
        @field:Column(isStatic = true) val description: String,
    )

    @Test
    fun `두 호출이 모두 테이블 부재를 확인한 뒤 생성해도 성공한다`() {
        val statements = ConcurrentLinkedQueue<String>()
        val barrier = CyclicBarrier(2)
        val racing = operations.beforeDdl {
            statements.add(it)
            barrier.await(20, TimeUnit.SECONDS)
        }

        Executors.newFixedThreadPool(2).use { pool ->
            val calls = List(2) {
                pool.submit { SchemaGenerator.potentiallyCreateTableFor<ConcurrentRow>(racing) }
            }
            calls.forEach { it.get(30, TimeUnit.SECONDS) }
        }
        statements shouldHaveSize 2
        statements.forEach { it shouldStartWith "CREATE TABLE IF NOT EXISTS" }
        SchemaGenerator.potentiallyCreateTableFor<ConcurrentRow>(operations)
        session.metadata.getKeyspace(DEFAULT_KEYSPACE).orElseThrow().getTable("sg_concurrent").isPresent.shouldBeTrue()
    }

    @Test
    fun `클러스터링 키 없이 정적 열을 선언한 오류는 호출자에게 전파한다`() {
        val statements = mutableListOf<String>()
        assertFailsWith<CassandraInvalidQueryException> {
            SchemaGenerator.potentiallyCreateTableFor<InvalidRow>(operations.beforeDdl { statements.add(it) })
        }
        statements shouldHaveSize 1
    }
}

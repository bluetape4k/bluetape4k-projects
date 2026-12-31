package io.bluetape4k.spring.cassandra.schema

import io.bluetape4k.assertions.shouldContentEqual
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.assertions.shouldHaveSize
import io.bluetape4k.spring.cassandra.AbstractCassandraTest
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.data.cassandra.core.CassandraOperations
import org.springframework.data.cassandra.core.cql.CqlOperations
import org.springframework.data.cassandra.core.mapping.Embedded
import org.springframework.data.cassandra.core.mapping.Frozen
import org.springframework.data.cassandra.core.mapping.PrimaryKey
import org.springframework.data.cassandra.core.mapping.Table
import org.springframework.data.cassandra.core.mapping.UserDefinedType

@SpringBootTest(classes = [SchemaGeneratorTestConfiguration::class])
class SchemaCreationTest(
    @param:Autowired private val operations: CassandraOperations,
): AbstractCassandraTest() {

    @Table("sg_simple")
    data class Simple(@field:PrimaryKey val id: String, val count: Int)

    @UserDefinedType("sg_point")
    data class Point(val x: Int)

    @UserDefinedType("sg_location")
    data class Location(@field:Frozen val point: Point)

    data class Details(@field:Frozen val location: Location)

    @Table("sg_places")
    data class Place(
        @field:PrimaryKey val id: String,
        @field:Embedded.Empty val details: Details,
        @field:Frozen val origin: Point,
    )

    @Test
    fun `일반 속성만 있으면 테이블만 생성한다`() {
        val statements = mutableListOf<String>()
        SchemaGenerator.createTableAndTypes<Simple>(operations.beforeDdl { statements.add(it) })

        statements shouldHaveSize 1
        session.metadata.getKeyspace(DEFAULT_KEYSPACE).orElseThrow().getTable("sg_simple").isPresent.shouldBeTrue()
    }

    @Test
    fun `임베디드 속성과 공유하는 중첩 UDT를 의존 순서로 한 번씩 생성한다`() {
        val statements = mutableListOf<String>()
        SchemaGenerator.createTableAndTypes<Place>(operations.beforeDdl { statements.add(it) })

        val names = statements.map { Regex("sg_[a-z]+").find(it.lowercase())?.value }
        names shouldContentEqual listOf("sg_point", "sg_location", "sg_places")
        val schema = session.metadata.getKeyspace(DEFAULT_KEYSPACE).orElseThrow()
        schema.getUserDefinedType("sg_point").isPresent.shouldBeTrue()
        schema.getUserDefinedType("sg_location").isPresent.shouldBeTrue()
        schema.getTable("sg_places").isPresent.shouldBeTrue()
    }
}

internal fun CassandraOperations.beforeDdl(action: (String) -> Unit): CassandraOperations {
    val delegate = cqlOperations
    val recording = object: CqlOperations by delegate {
        override fun execute(cql: String): Boolean {
            action(cql)
            return delegate.execute(cql)
        }
    }
    return object: CassandraOperations by this {
        override fun getCqlOperations(): CqlOperations = recording
    }
}

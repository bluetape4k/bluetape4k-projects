package io.bluetape4k.jdbc.sql

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import org.junit.jupiter.api.Test
import org.springframework.jdbc.datasource.DriverManagerDataSource
import java.sql.Connection
import java.sql.SQLException
import java.sql.Savepoint
import java.util.UUID
import javax.sql.DataSource

class TransactionOwnershipTest {

    private val source = DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID())

    private fun withConnections(block: (Connection, Connection) -> Unit) {
        source.connection.use { owner ->
            owner.executeUpdate("CREATE TABLE records (id INT PRIMARY KEY)")
            source.connection.use { observer -> block(owner, observer) }
        }
    }

    private fun Connection.ids(): List<Int> = createStatement().use { statement ->
        statement.executeQuery("SELECT id FROM records ORDER BY id").use { rows ->
            buildList { while (rows.next()) add(rows.getInt(1)) }
        }
    }

    @Test
    fun `일반 호출은 성공한 작업만 커밋한다`() = withConnections { owner, observer ->
        owner.withTransaction { it.executeUpdate("INSERT INTO records VALUES (1)") }
        assertFailsWith<IllegalStateException> {
            owner.withTransaction {
                it.executeUpdate("INSERT INTO records VALUES (2)")
                error("실패")
            }
        }
        observer.ids() shouldBeEqualTo listOf(1)
    }

    @Test
    fun `중첩 성공 후 외부 롤백은 두 행을 모두 취소한다`() = withConnections { owner, observer ->
        owner.autoCommit = false
        owner.executeUpdate("INSERT INTO records VALUES (1)")
        owner.withTransaction { it.executeUpdate("INSERT INTO records VALUES (2)") } shouldBeEqualTo 1
        owner.ids() shouldBeEqualTo listOf(1, 2)
        owner.autoCommit.shouldBeFalse()
        observer.ids() shouldBeEqualTo emptyList<Int>()
        owner.rollback()
        observer.ids() shouldBeEqualTo emptyList<Int>()
    }

    @Test
    fun `중첩 실패 후 외부 작업만 커밋할 수 있다`() = withConnections { owner, observer ->
        owner.autoCommit = false
        owner.executeUpdate("INSERT INTO records VALUES (1)")
        val failure = IllegalStateException("내부 실패")
        assertFailsWith<IllegalStateException> {
            owner.withTransaction {
                it.executeUpdate("INSERT INTO records VALUES (2)")
                throw failure
            }
        } shouldBeEqualTo failure
        owner.ids() shouldBeEqualTo listOf(1)
        observer.ids() shouldBeEqualTo emptyList<Int>()
        owner.commit()
        observer.ids() shouldBeEqualTo listOf(1)
    }

    @Test
    fun `중첩 격리 수준 변경은 외부 작업을 확정하지 않는다`() = withConnections { owner, observer ->
        owner.autoCommit = false
        owner.executeUpdate("INSERT INTO records VALUES (1)")
        assertFailsWith<SQLException> {
            owner.withTransaction(Connection.TRANSACTION_SERIALIZABLE) { error("실행 금지") }
        }
        owner.transactionIsolation shouldBeEqualTo Connection.TRANSACTION_READ_COMMITTED
        owner.ids() shouldBeEqualTo listOf(1)
        owner.rollback()
        observer.ids() shouldBeEqualTo emptyList<Int>()
    }

    @Test
    fun `DataSource가 빌린 수동 커밋 연결은 직접 커밋한다`() = withConnections { _, observer ->
        val manual = object: DataSource by source {
            override fun getConnection(): Connection = source.connection.apply { autoCommit = false }
        }
        manual.withTransaction { it.executeUpdate("INSERT INTO records VALUES (1)") }
        observer.ids() shouldBeEqualTo listOf(1)
    }

    @Test
    fun `Savepoint 생성 실패 시 블록을 실행하지 않는다`() = withConnections { owner, observer ->
        owner.autoCommit = false
        owner.executeUpdate("INSERT INTO records VALUES (1)")
        val failure = SQLException("Savepoint 미지원")
        val connection = object: Connection by owner {
            override fun setSavepoint(): Savepoint = throw failure
        }
        assertFailsWith<SQLException> {
            connection.withTransaction { error("실행 금지") }
        } shouldBeEqualTo failure
        observer.ids() shouldBeEqualTo emptyList<Int>()
        owner.ids() shouldBeEqualTo listOf(1)
        owner.rollback()
    }

    @Test
    fun `Savepoint 복구 오류는 원래 실패에 보존한다`() = withConnections { owner, _ ->
        owner.autoCommit = false
        val rollbackError = SQLException("롤백 실패")
        val releaseError = SQLException("해제 실패")
        val connection = object: Connection by owner {
            override fun rollback(savepoint: Savepoint) = throw rollbackError
            override fun releaseSavepoint(savepoint: Savepoint) = throw releaseError
        }
        val failure = assertFailsWith<IllegalStateException> {
            connection.withTransaction { error("내부 실패") }
        }
        failure.suppressed.toList() shouldBeEqualTo listOf(rollbackError, releaseError)
        owner.rollback()
    }

    @Test
    fun `외부 쓰기 트랜잭션을 읽기 전용으로 변경하지 않는다`() = withConnections { owner, observer ->
        owner.autoCommit = false
        owner.executeUpdate("INSERT INTO records VALUES (1)")
        assertFailsWith<SQLException> {
            owner.withReadOnlyTransaction { error("실행 금지") }
        }
        observer.ids() shouldBeEqualTo emptyList<Int>()
        owner.rollback()
    }
}

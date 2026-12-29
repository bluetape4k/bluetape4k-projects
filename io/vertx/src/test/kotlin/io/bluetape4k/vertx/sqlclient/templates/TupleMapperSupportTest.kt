package io.bluetape4k.vertx.sqlclient.templates

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEmpty
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldBeFalse
import io.bluetape4k.assertions.shouldBeNull
import io.bluetape4k.assertions.shouldBeSameInstanceAs
import io.bluetape4k.assertions.shouldBeTrue
import io.bluetape4k.support.asBoolean
import org.junit.jupiter.api.Test
import java.util.concurrent.CancellationException

class TupleMapperSupportTest {

    data class UserRecord(
        val id: Long,
        val name: String?,
        val enabled: Boolean,
    )

    data class NumberedRecord(val id: Int, val id1: Int?)

    @Test
    fun `숫자 접미사가 있어도 10행까지 기존 키와 순서를 유지한다`() {
        val params = List(10) { NumberedRecord(it, 100 + it) }.toParameters()

        params.keys.toList() shouldBeEqualTo (0..9).flatMap { listOf("id$it", "id1$it") }
        params["id10"] shouldBeEqualTo 100
        params["id9"] shouldBeEqualTo 9
        params["id19"] shouldBeEqualTo 109
    }

    @Test
    fun `11행에서 다른 속성의 id10을 덮어쓰기 전에 거부한다`() {
        val records = List(11) { NumberedRecord(it, 100 + it) }
        val failure = assertFailsWith<IllegalArgumentException> { records.toParameters() }
        failure.message.orEmpty().contains("id10").shouldBeTrue()
    }

    @Test
    fun `먼저 등록된 값이 null이어도 중복 키를 거부한다`() {
        assertFailsWith<IllegalArgumentException> {
            List(11) { NumberedRecord(it, null) }.toParameters()
        }
    }

    @Test
    fun `toParameters는 각 레코드 인덱스를 키 접미사로 붙여 변환한다`() {
        val users = listOf(
            UserRecord(id = 1L, name = "alice", enabled = true),
            UserRecord(id = 2L, name = null, enabled = false),
        )

        val params = users.toParameters()

        params["id0"] shouldBeEqualTo 1L
        params["name0"] shouldBeEqualTo "alice"
        params["enabled0"].asBoolean().shouldBeTrue()

        params["id1"] shouldBeEqualTo 2L
        params["name1"].shouldBeNull()
        params["enabled1"].asBoolean().shouldBeFalse()
    }

    @Test
    fun `toParameters는 빈 목록에서 빈 맵을 반환한다`() {
        val params = emptyList<UserRecord>().toParameters()
        params.shouldBeEmpty()
    }

    @Test
    fun `tupleMapperOfRecord는 이름 기반 Tuple을 생성한다`() {
        val record = UserRecord(id = 7L, name = "bob", enabled = true)
        val mapper = tupleMapperOfRecord<UserRecord>()
        val tuple = mapper.map({ index -> listOf("id", "name", "enabled")[index] }, 3, record)

        tuple.getLong(0) shouldBeEqualTo 7L
        tuple.getString(1) shouldBeEqualTo "bob"
        tuple.getBoolean(2).shouldBeTrue()
    }

    class FailingRecord(failure: RuntimeException) {
        val amount: Int by lazy { throw failure }
    }

    @Test
    fun `단건과 일괄 매핑에서 실제 null은 유지한다`() {
        val user = UserRecord(1, null, true)
        val tuple = tupleMapperOfRecord<UserRecord>().map({ "name" }, 1, user)
        tuple.getValue(0).shouldBeNull()
        val params = listOf(user).toParameters()
        params.containsKey("name0").shouldBeTrue()
        params["name0"].shouldBeNull()
    }

    @Test
    fun `단건 매핑은 getter 실패와 취소 원본을 전파한다`() {
        val mapper = tupleMapperOfRecord<FailingRecord>()
        for (failure in listOf(IllegalStateException("조회 실패"), CancellationException("취소"))) {
            assertFailsWith<RuntimeException> {
                mapper.map({ "amount" }, 1, FailingRecord(failure))
            } shouldBeSameInstanceAs failure
        }
    }

    @Test
    fun `일괄 매핑은 getter 실패와 취소 원본을 전파한다`() {
        for (failure in listOf(IllegalStateException("조회 실패"), CancellationException("취소"))) {
            assertFailsWith<RuntimeException> {
                listOf(FailingRecord(failure)).toParameters()
            } shouldBeSameInstanceAs failure
        }
    }
}

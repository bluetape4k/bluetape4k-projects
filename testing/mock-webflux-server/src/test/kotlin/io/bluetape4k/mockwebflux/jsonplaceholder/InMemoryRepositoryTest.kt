package io.bluetape4k.mockwebflux.jsonplaceholder

import io.bluetape4k.assertions.shouldBeEmpty
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldContentEqual
import io.bluetape4k.assertions.shouldHaveSize
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** [InMemoryRepository]의 필터링 결과와 순서를 검증한다. */
class InMemoryRepositoryTest {

    data class Item(val id: Long = 0L, val name: String = "")

    private lateinit var repo: InMemoryRepository<Item>

    @BeforeEach
    fun setup() {
        repo = InMemoryRepository(
            idExtractor = { it.id },
            withId = { item, id -> item.copy(id = id) }
        )
    }

    @Test
    fun `filter returns matching items in the same order as all`() {
        repo.loadAll(
            listOf(
                Item(id = 1L, name = "keep-1"),
                Item(id = 2L, name = "skip"),
                Item(id = 3L, name = "keep-3"),
            )
        )

        val expected = repo.all().filter { it.name.startsWith("keep") }

        repo.filter { it.name.startsWith("keep") } shouldContentEqual expected
    }

    @Test
    fun `filter returns an empty list when no item matches`() {
        repo.loadAll(listOf(Item(id = 1L, name = "one")))

        repo.filter { it.name == "missing" }.shouldBeEmpty()
    }

    @Test
    fun `filter leaves stored items unchanged`() {
        repo.loadAll(listOf(Item(id = 7L, name = "seven")))

        repo.filter { true } shouldHaveSize 1
        repo.count() shouldBeEqualTo 1
        repo.find(7L)?.name shouldBeEqualTo "seven"
    }
}

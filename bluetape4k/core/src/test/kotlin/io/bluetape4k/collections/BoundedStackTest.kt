package io.bluetape4k.collections

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEmpty
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldHaveSize
import io.bluetape4k.assertions.shouldNotBeEmpty
import io.bluetape4k.logging.KLogging
import org.junit.jupiter.api.RepeatedTest
import org.junit.jupiter.api.Test
import kotlin.concurrent.thread

class BoundedStackTest {

    companion object: KLogging()

    @Test
    fun `maxSize가 0 이하이면 예외 발생`() {
        assertFailsWith<IllegalArgumentException> {
            BoundedStack<String>(0)
        }
        assertFailsWith<IllegalArgumentException> {
            BoundedStack<String>(-1)
        }
    }

    @Test
    fun `빈 스택 상태 확인`() {
        val stack = BoundedStack<String>(4)

        stack shouldHaveSize 0
        stack.shouldBeEmpty()
    }

    @Test
    fun `빈 스택에서 get 시 IndexOutOfBoundsException 발생`() {
        val stack = BoundedStack<String>(4)
        assertFailsWith<IndexOutOfBoundsException> {
            stack[0]
        }
    }

    @Test
    fun `빈 스택에서 pop 시 NoSuchElementException 발생`() {
        val stack = BoundedStack<String>(4)
        assertFailsWith<NoSuchElementException> {
            stack.pop()
        }
    }

    @Test
    fun `빈 스택에서 peek 시 NoSuchElementException 발생`() {
        val stack = BoundedStack<String>(4)
        assertFailsWith<NoSuchElementException> {
            stack.peek()
        }
    }

    @Test
    fun `단일 요소 push 및 peek, pop`() {
        val stack = BoundedStack<String>(4)

        stack.push("a")
        stack shouldHaveSize 1
        stack.shouldNotBeEmpty()
        stack.peek() shouldBeEqualTo "a"
        stack[0] shouldBeEqualTo "a"
        stack.toList() shouldBeEqualTo listOf("a")

        stack.pop() shouldBeEqualTo "a"
        stack shouldHaveSize 0
        stack.shouldBeEmpty()
    }

    @Test
    fun `여러 요소 push 후 LIFO 순서 확인`() {
        val stack = BoundedStack<String>(4)

        stack.pushAll(listOf("a", "b", "c"))
        stack shouldHaveSize 3
        stack[0] shouldBeEqualTo "c"
        stack[1] shouldBeEqualTo "b"
        stack[2] shouldBeEqualTo "a"
        stack.toList() shouldBeEqualTo listOf("c", "b", "a")

        stack.pop() shouldBeEqualTo "c"
        stack shouldHaveSize 2
        stack.pop() shouldBeEqualTo "b"
        stack shouldHaveSize 1
        stack.pop() shouldBeEqualTo "a"
        stack shouldHaveSize 0
    }

    @Test
    fun `maxSize 초과 시 가장 오래된 요소 제거`() {
        val stack = BoundedStack<String>(4)

        stack.pushAll(listOf("a", "b", "c", "d", "e", "f"))
        stack shouldHaveSize 4
        stack[0] shouldBeEqualTo "f"
        stack.toList() shouldBeEqualTo listOf("f", "e", "d", "c")
    }

    @Test
    fun `update로 특정 인덱스 요소 교체`() {
        val stack = BoundedStack<String>(4)

        stack.pushAll(listOf("a", "b", "c", "d", "e", "f"))
        repeat(stack.size) { i ->
            val old = stack[i]
            val updated = old + "2"
            stack.update(i, updated)
            stack[i] shouldBeEqualTo updated
        }
        stack.toList() shouldBeEqualTo listOf("f2", "e2", "d2", "c2")
    }

    @Test
    fun `insert at index 0 은 push와 동일`() {
        val stack = BoundedStack<String>(3)

        stack.insert(0, "a")
        stack shouldHaveSize 1
        stack[0] shouldBeEqualTo "a"

        stack.insert(0, "b")
        stack shouldHaveSize 2
        stack[0] shouldBeEqualTo "b"
        stack[1] shouldBeEqualTo "a"

        stack.insert(0, "c")
        stack shouldHaveSize 3
        stack[0] shouldBeEqualTo "c"
        stack[1] shouldBeEqualTo "b"
        stack[2] shouldBeEqualTo "a"

        // maxSize 초과 시
        stack.insert(0, "d")
        stack shouldHaveSize 3
        stack[0] shouldBeEqualTo "d"
        stack[1] shouldBeEqualTo "c"
        stack[2] shouldBeEqualTo "b"
    }

    @Test
    fun `insert at count - 끝에 추가`() {
        val stack = BoundedStack<String>(3)

        stack.insert(0, "a")
        stack.insert(1, "b")
        stack.insert(2, "c")

        stack[0] shouldBeEqualTo "a"
        stack[1] shouldBeEqualTo "b"
        stack[2] shouldBeEqualTo "c"
        stack.toList() shouldBeEqualTo listOf("a", "b", "c")
    }

    @Test
    fun `insert at count on non-full stack appends at bottom without dropping`() {
        val stack = BoundedStack<String>(3)

        stack.pushAll("a", "b")
        stack.insert(2, "x") shouldBeEqualTo "x"

        stack shouldHaveSize 3
        stack.toList() shouldBeEqualTo listOf("b", "a", "x")
    }

    @Test
    fun `insert at count on full stack keeps order and drops bottom`() {
        val stack = BoundedStack<String>(3)

        stack.pushAll("a", "b", "c")
        stack.insert(3, "x") shouldBeEqualTo "x"

        stack.toList() shouldBeEqualTo listOf("c", "b", "x")
    }

    @Test
    fun `insert in middle on full stack keeps top order and drops bottom`() {
        val stack = BoundedStack<String>(3)

        stack.pushAll("a", "b", "c")
        stack.insert(1, "x")

        stack.toList() shouldBeEqualTo listOf("c", "x", "b")
    }

    @Test
    fun `insert rejects negative index or index greater than size`() {
        val stack = BoundedStack<String>(3)
        stack.pushAll("a", "b")

        assertFailsWith<IndexOutOfBoundsException> {
            stack.insert(-1, "x")
        }
        assertFailsWith<IndexOutOfBoundsException> {
            stack.insert(3, "x")
        }

        stack.toList() shouldBeEqualTo listOf("b", "a")
    }

    @Test
    fun `clear로 모든 요소 제거`() {
        val stack = BoundedStack<String>(4)

        stack.pushAll(listOf("a", "b", "c"))
        stack shouldHaveSize 3

        stack.clear()
        stack shouldHaveSize 0
        stack.shouldBeEmpty()
    }

    @Test
    fun `iterator를 통한 순회`() {
        val stack = BoundedStack<Int>(5)
        stack.pushAll(1, 2, 3)

        val collected = stack.toList()
        collected shouldBeEqualTo listOf(3, 2, 1)
    }

    @RepeatedTest(3)
    fun `동시 push 및 pop - thread safety 검증`() {
        val stack = BoundedStack<Int>(100)
        val threads = List(10) { threadId ->
            thread {
                repeat(100) { i ->
                    stack.push(threadId * 1000 + i)
                    if (i % 2 == 0) runCatching { stack.pop() }
                }
            }
        }
        threads.forEach { it.join() }
        // 예외 없이 완료되면 성공
    }
}

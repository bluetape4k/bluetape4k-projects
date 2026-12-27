package io.bluetape4k.collections.graph

import io.bluetape4k.assertions.assertFailsWith
import io.bluetape4k.assertions.shouldBeEqualTo
import io.bluetape4k.assertions.shouldHaveSize
import io.bluetape4k.collections.AbstractCollectionTest
import io.bluetape4k.logging.KLogging
import io.bluetape4k.logging.debug
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds

class GraphTest: AbstractCollectionTest() {

    companion object: KLogging()

    data class Node(val name: String): Comparable<Node> {
        val children = mutableListOf<Node>()

        fun addChild(child: Node): Node = apply {
            children.add(child)
        }

        override fun compareTo(other: Node): Int {
            return name.compareTo(other.name)
        }
    }

    private data class Vertex(val id: String, val rank: Int): Comparable<Vertex> {
        override fun compareTo(other: Vertex) = rank.compareTo(other.rank)
    }

    @Test
    fun `순환과 중복 간선이 있어도 동순위 노드와 공유 자식의 방문 순서를 유지한다`() = runTest {
        val start = Vertex("start", 0)
        val a = Vertex("a", 1)
        val b = Vertex("b", 1)
        val c = Vertex("c", 2)
        val shared = Vertex("shared", 3)
        val edges = mapOf(
            start to listOf(start, c, a, b, a),
            a to listOf(shared, start),
            b to listOf(a, shared, shared),
            c to listOf(shared),
            shared to listOf(start),
        )
        val expected = mapOf(
            Graph.TraversalOrder.BFS to listOf(start, c, a, b, shared),
            Graph.TraversalOrder.DFS to listOf(start, b, shared, a, c),
        )

        for ((order, visits) in expected) {
            Graph.searchAsSequence(order, start) { edges[it].orEmpty().asSequence() }.toList() shouldBeEqualTo visits
            Graph.searchAsFlow(order, start) { edges[it].orEmpty().asFlow() }.toList() shouldBeEqualTo visits
        }
        edges[start] shouldBeEqualTo listOf(start, c, a, b, a)
    }

    @Test
    fun `이웃 수집이 실패하면 대기 중인 노드를 방출하지 않고 원인을 전파한다`() = runTest {
        for (order in Graph.TraversalOrder.entries) {
            val visits = mutableListOf<Int>()
            val failure = IllegalStateException("adjacency")
            val thrown = assertFailsWith<IllegalStateException> {
                Graph.traverseGraphAsFlow(order, 0, {
                    flow {
                        emit(1)
                        throw failure
                    }
                }) { visits.add(it) }
            }
            thrown shouldBeEqualTo failure
            visits shouldBeEqualTo listOf(0)
        }
    }

    @Test
    fun `소비자가 중단한 노드의 이웃은 탐색하지 않는다`() = runTest {
        for (order in Graph.TraversalOrder.entries) {
            val expanded = mutableListOf<Int>()
            Graph.searchAsSequence(order, 0) {
                expanded.add(it)
                sequenceOf(it + 1)
            }.take(2).toList() shouldBeEqualTo listOf(0, 1)
            expanded shouldBeEqualTo listOf(0)

            expanded.clear()
            val stop = CancellationException("stop")
            val thrown = assertFailsWith<CancellationException> {
                Graph.traverseGraphAsFlow(order, 0, {
                    expanded.add(it)
                    flowOf(it + 1)
                }) { if (it == 1) throw stop }
            }
            thrown shouldBeEqualTo stop
            expanded shouldBeEqualTo listOf(0)
        }
    }

    @Test
    fun `Flow 소비자를 취소하면 진행 중인 이웃 수집도 종료한다`() = runTest {
        for (order in Graph.TraversalOrder.entries) {
            val collecting = CompletableDeferred<Unit>()
            val expanded = mutableListOf<Int>()
            val visits = mutableListOf<Int>()
            val consumer = launch {
                Graph.searchAsFlow(order, 0) { node ->
                    flow {
                        expanded.add(node)
                        emit(1)
                        collecting.complete(Unit)
                        awaitCancellation()
                    }
                }.toList(visits)
            }
            collecting.await()
            consumer.cancelAndJoin()
            expanded shouldBeEqualTo listOf(0)
            visits shouldBeEqualTo listOf(0)
        }
    }

    private fun buildTree(): Node {
        return Node("root").also { root ->
            root.addChild(
                Node("child1").also { child ->
                    child.addChild(Node("grandChild11"))
                    child.addChild(Node("grandChild12"))
                }
            )
            root.addChild(
                Node("child2").also { child ->
                    child.addChild(Node("grandChild21"))
                    child.addChild(Node("grandChild22"))
                }
            )
        }
    }

    private val expectedDFS =
        listOf("root", "child1", "grandChild11", "grandChild12", "child2", "grandChild21", "grandChild22")
    private val expectedBFS =
        listOf("root", "child1", "child2", "grandChild11", "grandChild12", "grandChild21", "grandChild22")

    private lateinit var root: Node

    @BeforeEach
    fun setup() {
        root = buildTree()
    }

    @Test
    fun `no duplicate visits on converging graph`() {
        val shared = Node("shared")
        val localRoot = Node("root").apply {
            addChild(Node("a").addChild(shared))
            addChild(Node("b").addChild(shared))
        }

        val names = Graph
            .search(Graph.TraversalOrder.BFS, localRoot) { it.children }
            .map { it.name }
            .toList()

        names shouldBeEqualTo listOf("root", "a", "b", "shared")
    }

    @Test
    fun `cycle graph should not loop forever`() {
        val nodeA = Node("A")
        val nodeB = Node("B")
        nodeA.addChild(nodeB)
        nodeB.addChild(nodeA)

        val names = Graph
            .search(Graph.TraversalOrder.BFS, nodeA) { it.children }
            .map { it.name }
            .toList()

        names shouldBeEqualTo listOf("A", "B")
    }

    @Nested
    inner class DepthFirstSearch {

        @Test
        fun `verify depth first with list`() {
            val nodes = Graph
                .search(Graph.TraversalOrder.DFS, root) {
                    it.children.onEach { Thread.sleep(10) }
                }

            val names = nodes
                .onEach { log.debug { "DFS visit node: $it" } }
                .map { it.name }
                .toList()

            names shouldBeEqualTo expectedDFS
        }

        @Test
        fun `verify depth first with sequence`() {
            val nodes = Graph
                .searchAsSequence(Graph.TraversalOrder.DFS, root) {
                    it.children.asSequence().onEach { Thread.sleep(10) }
                }

            val names = nodes
                .onEach { log.debug { "DFS visit node: $it" } }
                .map { it.name }
                .toList()

            names shouldBeEqualTo expectedDFS
        }

        @Test
        fun `verify depth first with flow`() = runTest {
            val nodes = Graph
                .searchAsFlow(Graph.TraversalOrder.DFS, root) {
                    it.children.asFlow().onEach { delay(10.milliseconds) }
                }

            val names = nodes
                .onEach { log.debug { "DFS visit node: $it" } }
                .map { it.name }
                .flowOn(Dispatchers.Default)
                .toList()

            names shouldBeEqualTo expectedDFS
        }

        @Test
        fun `sequence 방식에서 lazy evaluation 이 동작하는지 검증`() {
            var visitCount = 0
            val first3 = Graph
                .searchAsSequence(Graph.TraversalOrder.DFS, root) {
                    it.children.asSequence().onEach { Thread.sleep(10) }
                }
                .onEach { visitCount++ }
                .take(3)
                .toList()

            visitCount shouldBeEqualTo 3
            first3 shouldHaveSize 3
        }
    }

    @Nested
    inner class BreadthFirstSearch {

        @Test
        fun `verify breadth first with list`() {
            val nodes = Graph
                .search(Graph.TraversalOrder.BFS, root) {
                    it.children.onEach { Thread.sleep(10) }
                }

            val names = nodes
                .onEach { log.debug { "DFS visit node: $it" } }
                .map { it.name }
                .toList()

            names shouldBeEqualTo expectedBFS
        }

        @Test
        fun `verify breadth first with sequence`() {
            val nodes = Graph
                .searchAsSequence(Graph.TraversalOrder.BFS, root) {
                    it.children.asSequence().onEach { Thread.sleep(10) }
                }
            val names = nodes
                .onEach { log.debug { "BFS visit node: $it" } }
                .map { it.name }
                .toList()

            names shouldBeEqualTo expectedBFS
        }

        @Test
        fun `verify breadth first with flow`() = runTest {
            val nodes = Graph
                .searchAsFlow(Graph.TraversalOrder.BFS, root) {
                    it.children.asFlow().onEach { delay(10.milliseconds) }
                }

            val names = nodes
                .onEach { log.debug { "BFS visit node: $it" } }
                .map { it.name }
                .flowOn(Dispatchers.Default)
                .toList()

            names shouldBeEqualTo expectedBFS
        }

        @Test
        fun `sequence 방식에서 lazy evaluation 이 동작하는지 검증`() {
            var visitCount = 0
            val first3 = Graph
                .searchAsSequence(Graph.TraversalOrder.BFS, root) {
                    it.children.asSequence().onEach { Thread.sleep(10) }
                }
                .onEach { visitCount++ }
                .take(3)
                .toList()

            visitCount shouldBeEqualTo 3
            first3 shouldHaveSize 3
        }
    }
}

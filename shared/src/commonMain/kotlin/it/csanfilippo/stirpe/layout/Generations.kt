package it.csanfilippo.stirpe.layout

import it.csanfilippo.stirpe.model.Family
import it.csanfilippo.stirpe.model.FamilyTree
import it.csanfilippo.stirpe.model.FamilyXref
import it.csanfilippo.stirpe.model.Individual
import it.csanfilippo.stirpe.model.IndividualXref

/** A family with its members as indexes into [Generations.people]. */
internal class FamilyMembers(val family: Family, val spouses: IntArray, val children: IntArray)

/**
 * Who goes in which row. Spouses are grouped into blocks that share a row, and each block is
 * ranked below the blocks of its members' parents.
 *
 * Sometimes marriages make that impossible: a block would have to be below itself, as when someone
 * marries a child of their own parent-in-law's spouse. Those blocks are split into one per
 * individual, and the spouses in them may end up in different rows.
 */
internal class Generations(tree: FamilyTree) {
    val people: List<Individual> = tree.individuals.toList()
    private val indexes: Map<IndividualXref, Int> = HashMap<IndividualXref, Int>(people.size * 2).also { map ->
        people.forEachIndexed { index, individual -> map[individual.xref] = index }
    }
    val families: List<FamilyMembers> = tree.families.map { family ->
        FamilyMembers(
            family,
            family.spouses.map(indexes::getValue).toIntArray(),
            family.children.map { indexes.getValue(it.individual) }.toIntArray(),
        )
    }

    /** For each individual, the families in which they are a spouse, by date of marriage. */
    val familiesAsSpouse: Array<IntArray>

    /** For each individual, the families in which they are a child. */
    val familiesAsChild: Array<IntArray>

    /** For each individual, their block. */
    val blockOf: IntArray

    /** For each block, its members, in the order they are drawn from left to right. */
    val members: List<IntArray>

    /** For each individual, their place in their block, from 0. */
    val position: IntArray

    /** For each block, its row; 0 is the top. */
    val rank: IntArray

    init {
        val familyIndexes = HashMap<FamilyXref, Int>(families.size * 2)
        families.forEachIndexed { index, members -> familyIndexes[members.family.xref] = index }
        familiesAsSpouse = Array(people.size) { index ->
            tree.familiesAsSpouse(people[index].xref).map { familyIndexes.getValue(it.xref) }.toIntArray()
        }
        familiesAsChild = Array(people.size) { index ->
            tree.familiesAsChild(people[index].xref).map { familyIndexes.getValue(it.xref) }.toIntArray()
        }

        val couples = UnionFind(people.size)
        for (family in families) if (family.spouses.size == 2) couples.union(family.spouses[0], family.spouses[1])
        var blocks = numbered(IntArray(people.size) { couples.find(it) })
        val loops = inLoops(edges(blocks))
        if (loops.any { it }) {
            // Each individual of a looping block becomes a block of their own.
            var next = blocks.max() + 1
            blocks = numbered(IntArray(people.size) { if (loops[blocks[it]]) next++ else blocks[it] })
        }
        blockOf = blocks
        rank = ranks(edges(blocks))
        val byBlock = List(blocks.max() + 1) { mutableListOf<Int>() }.also { list ->
            for (individual in people.indices) list[blocks[individual]] += individual
        }
        members = byBlock.map(::inDrawingOrder)
        position = IntArray(people.size).also { position ->
            for (block in members) block.forEachIndexed { index, individual -> position[individual] = index }
        }
    }

    /** From each block to the blocks of its members' children; one entry per parent and child. */
    private fun edges(blocks: IntArray): List<List<Int>> {
        val count = if (blocks.isEmpty()) 0 else blocks.max() + 1
        val out = List(count) { mutableListOf<Int>() }
        for (family in families) {
            for (spouse in family.spouses) for (child in family.children) out[blocks[spouse]] += blocks[child]
        }
        return out
    }

    /**
     * The order of a block's members: a couple as their family lists them. Otherwise the longest
     * chain of marriages in the block runs from left to right, so that each couple on it sits side
     * by side, and the other members follow it.
     */
    private fun inDrawingOrder(block: List<Int>): IntArray {
        if (block.size == 1) return intArrayOf(block[0])
        val inBlock = block.toHashSet()
        val spouses = block.associateWith { individual ->
            familiesAsSpouse[individual].map { families[it].spouses }
                .filter { it.size == 2 }
                .map { if (it[0] == individual) it[1] else it[0] }
                .filter { it in inBlock }
                .distinct()
        }
        if (block.size == 2) {
            val family = familiesAsSpouse[block[0]].first { families[it].spouses.size == 2 && families[it].spouses.all(inBlock::contains) }
            return families[family].spouses.copyOf()
        }
        // The member farthest from another, the first found in order of marriage, and the way
        // back (breadth-first search).
        fun farthest(from: Int): Pair<Int, Map<Int, Int>> {
            val previous = hashMapOf(from to from)
            val distance = hashMapOf(from to 0)
            val queue = ArrayDeque(listOf(from))
            var farthest = from
            while (queue.isNotEmpty()) {
                val member = queue.removeFirst()
                if (distance.getValue(member) > distance.getValue(farthest)) farthest = member
                for (spouse in spouses.getValue(member)) if (spouse !in previous) {
                    previous[spouse] = member
                    distance[spouse] = distance.getValue(member) + 1
                    queue += spouse
                }
            }
            return farthest to previous
        }
        val (end, _) = farthest(block.first())
        val (otherEnd, previous) = farthest(end)
        val chain = generateSequence(otherEnd) { member -> previous.getValue(member).takeIf { member != end } }.toMutableList()
        if (chain.first() > chain.last()) chain.reverse()
        val order = ArrayList(chain)
        val seen = chain.toHashSet()
        val stack = ArrayList<Int>()
        for (member in chain.asReversed()) stack += member
        while (stack.isNotEmpty()) {
            val member = stack.removeAt(stack.lastIndex)
            if (seen.add(member)) order += member
            for (spouse in spouses.getValue(member).asReversed()) if (spouse !in seen) stack += spouse
        }
        return order.toIntArray()
    }

    private companion object {
        /** [blocks] renumbered from 0, in order of first appearance. */
        fun numbered(blocks: IntArray): IntArray {
            val numbers = HashMap<Int, Int>()
            return IntArray(blocks.size) { numbers.getOrPut(blocks[it]) { numbers.size } }
        }

        /** Which nodes lie on a cycle of [out], a loop on themselves included (Tarjan's algorithm, without recursion). */
        fun inLoops(out: List<List<Int>>): BooleanArray {
            val count = out.size
            val index = IntArray(count) { -1 }
            val low = IntArray(count)
            val onStack = BooleanArray(count)
            val nextEdge = IntArray(count)
            val component = ArrayList<Int>()
            val path = ArrayList<Int>()
            val looping = BooleanArray(count)
            var next = 0
            for (root in 0 until count) {
                if (index[root] >= 0) continue
                index[root] = next; low[root] = next; next++
                component += root; onStack[root] = true; path += root
                while (path.isNotEmpty()) {
                    val node = path.last()
                    if (nextEdge[node] < out[node].size) {
                        val target = out[node][nextEdge[node]++]
                        if (index[target] < 0) {
                            index[target] = next; low[target] = next; next++
                            component += target; onStack[target] = true; path += target
                        } else if (onStack[target]) {
                            low[node] = minOf(low[node], index[target])
                        }
                        continue
                    }
                    path.removeAt(path.lastIndex)
                    if (path.isNotEmpty()) low[path.last()] = minOf(low[path.last()], low[node])
                    if (low[node] != index[node]) continue
                    val members = ArrayList<Int>()
                    do {
                        val member = component.removeAt(component.lastIndex)
                        onStack[member] = false
                        members += member
                    } while (member != node)
                    if (members.size > 1 || node in out[node]) for (member in members) looping[member] = true
                }
            }
            return looping
        }

        /**
         * The row of each node of the acyclic [out]: below all its parents, and then as low as its
         * highest child allows, so that the parents of someone who married into the family sit just
         * above them rather than at the top of the chart.
         */
        fun ranks(out: List<List<Int>>): IntArray {
            val count = out.size
            val inDegree = IntArray(count)
            for (targets in out) for (target in targets) inDegree[target]++
            val order = IntArray(count)
            var head = 0
            var tail = 0
            for (node in 0 until count) if (inDegree[node] == 0) order[tail++] = node
            val rank = IntArray(count)
            while (head < tail) {
                val node = order[head++]
                for (target in out[node]) {
                    rank[target] = maxOf(rank[target], rank[node] + 1)
                    if (--inDegree[target] == 0) order[tail++] = target
                }
            }
            check(tail == count) { "The blocks of the chart form a loop" }
            for (position in count - 1 downTo 0) {
                val node = order[position]
                if (out[node].isNotEmpty()) rank[node] = maxOf(rank[node], out[node].minOf { rank[it] } - 1)
            }
            return rank
        }
    }
}

/** Disjoint sets of 0 until [size], with path halving. */
internal class UnionFind(size: Int) {
    private val parent = IntArray(size) { it }

    fun find(element: Int): Int {
        var current = element
        while (parent[current] != current) {
            parent[current] = parent[parent[current]]
            current = parent[current]
        }
        return current
    }

    fun union(a: Int, b: Int) {
        val rootA = find(a)
        val rootB = find(b)
        if (rootA != rootB) parent[maxOf(rootA, rootB)] = minOf(rootA, rootB)
    }
}

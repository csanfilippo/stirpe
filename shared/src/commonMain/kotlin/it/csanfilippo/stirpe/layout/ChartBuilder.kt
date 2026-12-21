package it.csanfilippo.stirpe.layout

import it.csanfilippo.stirpe.layout.ChartLayout.Companion.CARD_HEIGHT
import it.csanfilippo.stirpe.layout.ChartLayout.Companion.CARD_WIDTH
import it.csanfilippo.stirpe.model.CoupleStatus
import it.csanfilippo.stirpe.model.FamilyTree
import it.csanfilippo.stirpe.model.Pedigree
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Lays out a [FamilyTree] as a layered graph, the way Graphviz's `dot` does, with blocks of spouses
 * as nodes:
 *
 * 1. [Generations] puts each block in a row.
 * 2. A line that skips rows gets a placeholder node in each row it crosses, so that it has a
 *    channel of its own there instead of crossing cards.
 * 3. Each connected part of the tree is laid out on its own: the order of the nodes in each row
 *    comes from a walk through the tree, improved by moving each node towards its relatives
 *    (barycentres), keeping the order with the fewest crossings.
 * 4. Each node is then pulled towards the positions its relatives ask for, by repeated sweeps; the
 *    order is kept and nodes do not overlap (isotonic regression).
 * 5. The parts are placed side by side, in rows of parts when there are many.
 */
internal class ChartBuilder(private val tree: FamilyTree) {

    private class Port(val node: Int, val offset: Float)

    private class Edge(val upper: Int, val upperOffset: Float, val lower: Int, val lowerOffset: Float, val weight: Double)

    private class Part(val nodes: List<Int>, val firstBlock: Int, val firstRank: Int, val layers: List<MutableList<Int>>) {
        var minX = 0f
        var width = 0f
        val height: Float get() = (layers.size - 1) * ROW_PITCH + CARD_HEIGHT + BOTTOM_MARGIN
        var left = 0f
        var top = 0f
    }

    private lateinit var generations: Generations
    private val nodeRank = ArrayList<Int>()
    private val nodeWidth = ArrayList<Float>()
    private var blockCount = 0
    private lateinit var ports: Array<Port?>

    /** For each family and child, the placeholder nodes the line to the child passes through. */
    private lateinit var routes: Array<Array<IntArray>>
    private val up = ArrayList<MutableList<Edge>>()
    private val down = ArrayList<MutableList<Edge>>()

    /** Links between blocks that are not parent and child: spouses in different blocks, siblings without parents. */
    private val sideLinks = ArrayList<MutableList<Int>>()
    private lateinit var packed: FloatArray
    private lateinit var x: FloatArray

    fun build(): ChartLayout {
        if (tree.individuals.isEmpty()) return ChartLayout.EMPTY
        generations = Generations(tree)
        buildGraph()
        val parts = parts()
        packed = FloatArray(nodeRank.size)
        x = FloatArray(nodeRank.size)
        for (part in parts) {
            order(part)
            place(part)
        }
        arrange(parts)
        return draw(parts)
    }

    // The layered graph

    private fun isPlaceholder(node: Int) = node >= blockCount

    private fun cardOffset(individual: Int): Float = generations.position[individual] * (CARD_WIDTH + SPOUSE_GAP)

    /**
     * Where the line from [family] reaches the card of [child], from the card's centre: a child of
     * several families gets a line from each at a different place, so that none hides another.
     */
    private fun childShift(family: Int, child: Int): Float {
        val families = generations.familiesAsChild[child]
        return (families.indexOf(family) - (families.size - 1) / 2f) * CHILD_LINE_SPACING
    }

    private fun addNode(rank: Int, width: Float): Int {
        nodeRank += rank
        nodeWidth += width
        up += mutableListOf<Edge>()
        down += mutableListOf<Edge>()
        sideLinks += mutableListOf<Int>()
        return nodeRank.lastIndex
    }

    private fun addEdge(upper: Int, upperOffset: Float, lower: Int, lowerOffset: Float) {
        val placeholders = (if (isPlaceholder(upper)) 1 else 0) + (if (isPlaceholder(lower)) 1 else 0)
        val weight = when (placeholders) {
            0 -> 1.0
            1 -> 2.0
            else -> 8.0
        }
        val edge = Edge(upper, upperOffset, lower, lowerOffset, weight)
        down[upper] += edge
        up[lower] += edge
    }

    private fun buildGraph() {
        val g = generations
        for (block in g.members) addNode(g.rank[nodeRank.size], block.size * CARD_WIDTH + (block.size - 1) * SPOUSE_GAP)
        blockCount = nodeRank.size
        ports = Array(g.families.size) { index -> port(g.families[index]) }
        routes = Array(g.families.size) { index ->
            val family = g.families[index]
            val port = ports[index]
            Array(family.children.size) { childIndex ->
                if (port == null) return@Array IntArray(0)
                val child = family.children[childIndex]
                val childBlock = g.blockOf[child]
                val placeholders = IntArray(g.rank[childBlock] - nodeRank[port.node] - 1) { addNode(nodeRank[port.node] + 1 + it, 0f) }
                var upper = port.node
                var upperOffset = port.offset
                for (placeholder in placeholders) {
                    addEdge(upper, upperOffset, placeholder, 0f)
                    upper = placeholder
                    upperOffset = 0f
                }
                addEdge(upper, upperOffset, childBlock, cardOffset(child) + CARD_WIDTH / 2 + childShift(index, child))
                placeholders
            }
        }
        for (family in g.families) {
            if (family.spouses.size == 2 && g.blockOf[family.spouses[0]] != g.blockOf[family.spouses[1]]) {
                link(g.blockOf[family.spouses[0]], g.blockOf[family.spouses[1]])
            }
            if (family.spouses.isEmpty()) {
                for (child in family.children.drop(1)) link(g.blockOf[family.children[0]], g.blockOf[child])
            }
        }
    }

    private fun link(a: Int, b: Int) {
        sideLinks[a] += b
        sideLinks[b] += a
    }

    /** Where the line from [family] to its children starts. */
    private fun port(family: FamilyMembers): Port? {
        val g = generations
        val spouses = family.spouses
        return when (spouses.size) {
            0 -> null
            1 -> Port(g.blockOf[spouses[0]], cardOffset(spouses[0]) + CARD_WIDTH / 2)
            else -> {
                val (a, b) = spouses.let { it[0] to it[1] }
                if (g.blockOf[a] == g.blockOf[b]) {
                    val left = if (g.position[a] < g.position[b]) a else b
                    val right = if (left == a) b else a
                    val offset = if (g.position[right] - g.position[left] == 1) {
                        cardOffset(left) + CARD_WIDTH + SPOUSE_GAP / 2
                    } else {
                        (cardOffset(left) + cardOffset(right)) / 2 + CARD_WIDTH / 2
                    }
                    Port(g.blockOf[a], offset)
                } else {
                    val lower = if (g.rank[g.blockOf[b]] > g.rank[g.blockOf[a]]) b else a
                    Port(g.blockOf[lower], cardOffset(lower) + CARD_WIDTH / 2)
                }
            }
        }
    }

    /** The connected parts of the graph, in the order their first individual appears in the tree. */
    private fun parts(): List<Part> {
        val sets = UnionFind(nodeRank.size)
        for (node in nodeRank.indices) {
            for (edge in down[node]) sets.union(node, edge.lower)
            for (other in sideLinks[node]) sets.union(node, other)
        }
        // The first block of each part, in the order of the individuals.
        val firstBlocks = LinkedHashMap<Int, Int>()
        for (individual in generations.people.indices) {
            val block = generations.blockOf[individual]
            firstBlocks.getOrPut(sets.find(block)) { block }
        }
        val nodesByRoot = HashMap<Int, MutableList<Int>>()
        for (node in nodeRank.indices) nodesByRoot.getOrPut(sets.find(node)) { mutableListOf() } += node
        return firstBlocks.map { (root, firstBlock) ->
            val nodes = nodesByRoot.getValue(root)
            val firstRank = nodes.minOf { nodeRank[it] }
            val rows = nodes.maxOf { nodeRank[it] } - firstRank + 1
            Part(nodes, firstBlock, firstRank, List(rows) { mutableListOf() })
        }
    }

    // Order within rows

    private fun order(part: Part) {
        val layers = part.layers
        // A walk through the part, from its first block, gives a first order that keeps families together.
        val seen = HashSet<Int>()
        val stack = ArrayList<Int>()
        stack += part.firstBlock
        while (stack.isNotEmpty()) {
            val node = stack.removeAt(stack.lastIndex)
            if (!seen.add(node)) continue
            layers[nodeRank[node] - part.firstRank] += node
            val next = down[node].map { it.lower } + up[node].map { it.upper } + sideLinks[node]
            for (other in next.asReversed()) if (other !in seen) stack += other
        }
        layers.forEach(::pack)

        var best = layers.map { it.toList() }
        var fewest = crossings(layers)
        repeat(ORDER_ROUNDS) {
            for (index in 1 until layers.size) sortByRelatives(layers[index], fromAbove = true)
            for (index in layers.size - 2 downTo 0) sortByRelatives(layers[index], fromAbove = false)
            val count = crossings(layers)
            if (count < fewest) {
                fewest = count
                best = layers.map { it.toList() }
            }
        }
        for ((index, layer) in layers.withIndex()) {
            layer.clear()
            layer += best[index]
            pack(layer)
        }
    }

    /** Sorts [layer] by where the relatives above (or below) would put each node; a node without any stays where it is. */
    private fun sortByRelatives(layer: MutableList<Int>, fromAbove: Boolean) {
        val keys = HashMap<Int, Float>(layer.size * 2)
        for (node in layer) {
            val edges = if (fromAbove) up[node] else down[node]
            val left = if (edges.isEmpty()) {
                packed[node]
            } else {
                edges.sumOf { edge ->
                    if (fromAbove) {
                        (packed[edge.upper] + edge.upperOffset - edge.lowerOffset).toDouble()
                    } else {
                        (packed[edge.lower] + edge.lowerOffset - edge.upperOffset).toDouble()
                    }
                }.toFloat() / edges.size
            }
            keys[node] = left + nodeWidth[node] / 2
        }
        layer.sortBy { keys.getValue(it) }
        pack(layer)
    }

    private fun gap(left: Int, right: Int): Float = if (isPlaceholder(left) || isPlaceholder(right)) PLACEHOLDER_GAP else BLOCK_GAP

    /** Places the nodes of [layer] side by side from 0, as close as they may be. */
    private fun pack(layer: List<Int>) {
        var next = 0f
        for ((index, node) in layer.withIndex()) {
            if (index > 0) next += gap(layer[index - 1], node)
            packed[node] = next
            next += nodeWidth[node]
        }
    }

    /** How many lines cross between consecutive layers, with the nodes packed. */
    private fun crossings(layers: List<List<Int>>): Long {
        var total = 0L
        for (index in 0 until layers.size - 1) {
            val ends = layers[index].flatMap { node ->
                down[node].map { edge -> (packed[node] + edge.upperOffset) to (packed[edge.lower] + edge.lowerOffset) }
            }.sortedWith(compareBy({ it.first }, { it.second }))
            total += inversions(FloatArray(ends.size) { ends[it].second })
        }
        return total
    }

    // Positions within rows

    private fun place(part: Part) {
        for (node in part.nodes) x[node] = packed[node]
        repeat(PLACEMENT_ROUNDS) {
            for (layer in part.layers) placeLayer(layer)
            for (layer in part.layers.asReversed()) placeLayer(layer)
        }
        part.minX = part.nodes.minOf { x[it] }
        part.width = part.nodes.maxOf { x[it] + nodeWidth[it] } - part.minX
    }

    /**
     * Moves each node of [layer] as close as it can to the average of the positions its relatives
     * ask for, keeping the order and the gaps.
     */
    private fun placeLayer(layer: List<Int>) {
        val size = layer.size
        val targets = DoubleArray(size)
        val weights = DoubleArray(size)
        var offset = 0.0
        for ((index, node) in layer.withIndex()) {
            if (index > 0) offset += nodeWidth[layer[index - 1]] + gap(layer[index - 1], node)
            var sum = 0.0
            var weight = 0.0
            for (edge in up[node]) {
                sum += edge.weight * (x[edge.upper] + edge.upperOffset - edge.lowerOffset)
                weight += edge.weight
            }
            for (edge in down[node]) {
                sum += edge.weight * (x[edge.lower] + edge.lowerOffset - edge.upperOffset)
                weight += edge.weight
            }
            val wanted = if (weight > 0) sum / weight else x[node].toDouble()
            targets[index] = wanted - offset
            weights[index] = if (weight > 0) weight else LONE_WEIGHT
        }
        val placed = isotonic(targets, weights)
        offset = 0.0
        for ((index, node) in layer.withIndex()) {
            if (index > 0) offset += nodeWidth[layer[index - 1]] + gap(layer[index - 1], node)
            x[node] = (placed[index] + offset).toFloat()
        }
    }

    // Parts side by side

    private fun arrange(parts: List<Part>) {
        val widest = parts.maxOf { it.width }
        val area = parts.sumOf { (it.width + PART_GAP).toDouble() * (it.height + PART_GAP) }
        val shelfWidth = maxOf(widest.toDouble(), sqrt(area * SHELF_ASPECT)).toFloat()
        var left = 0f
        var top = 0f
        var shelfHeight = 0f
        for (part in parts) {
            if (left > 0 && left + part.width > shelfWidth) {
                left = 0f
                top += shelfHeight + PART_GAP
                shelfHeight = 0f
            }
            part.left = left
            part.top = top
            left += part.width + PART_GAP
            shelfHeight = maxOf(shelfHeight, part.height)
        }
    }

    // Cards, lines and labels

    private fun draw(parts: List<Part>): ChartLayout {
        val g = generations
        val absoluteX = FloatArray(nodeRank.size)
        val top = FloatArray(nodeRank.size)
        for (part in parts) {
            for (node in part.nodes) {
                absoluteX[node] = part.left + x[node] - part.minX
                top[node] = part.top + (nodeRank[node] - part.firstRank) * ROW_PITCH
            }
        }
        val cards = g.people.mapIndexed { index, individual ->
            val block = g.blockOf[index]
            ChartCard(
                individual = individual.xref,
                x = absoluteX[block] + cardOffset(index),
                y = top[block],
                givenName = individual.name.given ?: if (individual.name.surname == null) NO_NAME else "",
                surname = individual.name.surname.orEmpty(),
                lifeSpan = ChartText.lifeSpan(individual),
                sex = individual.sex,
                deceased = individual.isDeceased,
            )
        }
        val lines = ArrayList<ChartLine>()
        val labels = ArrayList<ChartLabel>()

        // Couples whose spouses are in one row but not side by side are joined under their cards,
        // at a depth of their own where they overlap.
        val bracketLevels = levels(
            g.families.indices.mapNotNull { index ->
                val spouses = g.families[index].spouses
                if (spouses.size != 2) return@mapNotNull null
                val a = cards[spouses[0]]
                val b = cards[spouses[1]]
                if (a.y != b.y || isSideBySide(spouses[0], spouses[1])) return@mapNotNull null
                Interval(index, a.y, minOf(a.centerX, b.centerX), maxOf(a.centerX, b.centerX))
            },
        )
        val descents = arrayOfNulls<ChartPoint>(g.families.size)
        for ((index, members) in g.families.withIndex()) {
            val family = members.family
            if (members.spouses.size == 1) {
                val card = cards[members.spouses[0]]
                descents[index] = ChartPoint(card.centerX, card.bottom)
            }
            if (members.spouses.size != 2) continue
            val a = cards[members.spouses[0]]
            val b = cards[members.spouses[1]]
            val points: List<ChartPoint>
            val labelAt: ChartPoint
            if (a.y == b.y) {
                val left = if (a.x < b.x) a else b
                val right = if (left === a) b else a
                if (isSideBySide(members.spouses[0], members.spouses[1])) {
                    val middle = (left.right + right.x) / 2
                    points = listOf(ChartPoint(left.right, left.centerY), ChartPoint(right.x, right.centerY))
                    descents[index] = ChartPoint(middle, left.centerY)
                    labelAt = ChartPoint(middle, left.bottom + LABEL_OFFSET)
                } else {
                    val depth = left.bottom + BRACKET_OFFSET + BRACKET_STEP * bracketLevels.getValue(index)
                    val from = left.centerX + BRACKET_INSET
                    val to = right.centerX - BRACKET_INSET
                    points = listOf(
                        ChartPoint(from, left.bottom), ChartPoint(from, depth),
                        ChartPoint(to, depth), ChartPoint(to, right.bottom),
                    )
                    val portCard = cards[portIndividual(members)]
                    descents[index] = if (g.blockOf[members.spouses[0]] == g.blockOf[members.spouses[1]]) {
                        ChartPoint((left.centerX + right.centerX) / 2, depth)
                    } else {
                        ChartPoint(portCard.centerX, portCard.bottom)
                    }
                    labelAt = ChartPoint((from + to) / 2, depth + LABEL_OFFSET - 2)
                }
            } else {
                val upper = if (a.y < b.y) a else b
                val lower = if (upper === a) b else a
                points = listOf(
                    ChartPoint(upper.centerX + BRACKET_INSET, upper.bottom),
                    ChartPoint(lower.centerX + BRACKET_INSET, lower.y),
                )
                descents[index] = ChartPoint(lower.centerX, lower.bottom)
                labelAt = ChartPoint((points[0].x + points[1].x) / 2, (points[0].y + points[1].y) / 2)
            }
            val status = family.status
            val style = when (status) {
                CoupleStatus.Partners -> LineStyle.Dashed
                CoupleStatus.Engaged -> LineStyle.Dotted
                else -> LineStyle.Solid
            }
            lines += ChartLine(points, style, family.xref)
            val slashCount = when (status) {
                CoupleStatus.Separated -> 1
                CoupleStatus.Divorced, CoupleStatus.Annulled -> 2
                else -> 0
            }
            lines += slashes(points, slashCount).map { ChartLine(it, LineStyle.Solid, family.xref) }
            ChartText.coupleLabel(family)?.let { labels += ChartLabel(it, labelAt, family.xref) }
        }

        // Lines down to the children. Each family's children hang from a horizontal bus; buses
        // that would overlap in a row are drawn at different depths.
        val firstX = Array(g.families.size) { index ->
            FloatArray(g.families[index].children.size) { childIndex ->
                val route = routes[index][childIndex]
                val child = g.families[index].children[childIndex]
                if (route.isEmpty()) cards[child].centerX + childShift(index, child) else absoluteX[route[0]]
            }
        }
        val busLevels = levels(
            g.families.indices.mapNotNull { index ->
                val descent = descents[index] ?: return@mapNotNull null
                if (firstX[index].isEmpty()) return@mapNotNull null
                val port = ports[index]!!
                Interval(index, top[port.node], minOf(descent.x, firstX[index].min()), maxOf(descent.x, firstX[index].max()))
            },
        )
        for ((index, members) in g.families.withIndex()) {
            val family = members.family
            if (members.children.isEmpty()) continue
            val descent = descents[index]
            if (descent == null) {
                siblingLines(index, members, cards)?.let(lines::addAll)
                continue
            }
            val port = ports[index]!!
            val busY = top[port.node] + CARD_HEIGHT + BUS_OFFSET + BUS_STEP * minOf(busLevels.getValue(index), MAX_BUS_LEVEL)
            lines += ChartLine(listOf(descent, ChartPoint(descent.x, busY)), LineStyle.Solid, family.xref)
            val busFrom = minOf(descent.x, firstX[index].min())
            val busTo = maxOf(descent.x, firstX[index].max())
            if (busTo > busFrom) lines += ChartLine(listOf(ChartPoint(busFrom, busY), ChartPoint(busTo, busY)), LineStyle.Solid, family.xref)
            for ((childIndex, child) in members.children.withIndex()) {
                val card = cards[child]
                val arrival = card.centerX + childShift(index, child)
                val points = mutableListOf(ChartPoint(firstX[index][childIndex], busY))
                val route = routes[index][childIndex]
                var current = points[0].x
                for ((step, placeholder) in route.withIndex()) {
                    val next = if (step + 1 < route.size) absoluteX[route[step + 1]] else arrival
                    if (next != current) {
                        val jogY = top[placeholder] + CARD_HEIGHT + JOG_OFFSET
                        points += ChartPoint(current, jogY)
                        points += ChartPoint(next, jogY)
                        current = next
                    }
                }
                points += ChartPoint(arrival, card.y)
                lines += ChartLine(points, childStyle(family.children[childIndex].pedigree), family.xref, card.individual)
            }
        }

        val width = maxOf(cards.maxOf { it.right }, lines.maxOfOrNull { line -> line.points.maxOf { it.x } } ?: 0f)
        val height = maxOf(cards.maxOf { it.bottom } + BOTTOM_MARGIN, lines.maxOfOrNull { line -> line.points.maxOf { it.y } } ?: 0f)
        return ChartLayout(cards, lines, labels, width, height)
    }

    private fun isSideBySide(a: Int, b: Int): Boolean =
        generations.blockOf[a] == generations.blockOf[b] && abs(generations.position[a] - generations.position[b]) == 1

    /** The spouse whose card the line to the children starts from, when the spouses are in different blocks. */
    private fun portIndividual(members: FamilyMembers): Int {
        val (a, b) = members.spouses.let { it[0] to it[1] }
        return if (generations.rank[generations.blockOf[b]] > generations.rank[generations.blockOf[a]]) b else a
    }

    /** Children of a family without spouses: a bar above them that joins them as siblings. */
    private fun siblingLines(familyIndex: Int, members: FamilyMembers, cards: List<ChartCard>): List<ChartLine>? {
        if (members.children.size < 2) return null
        val arrivals = members.children.map { cards[it].centerX + childShift(familyIndex, it) }
        val barY = members.children.minOf { cards[it].y } - SIBLING_BAR_OFFSET
        val family = members.family
        return listOf(
            ChartLine(listOf(ChartPoint(arrivals.min(), barY), ChartPoint(arrivals.max(), barY)), LineStyle.Solid, family.xref),
        ) + members.children.mapIndexed { index, child ->
            val card = cards[child]
            ChartLine(
                listOf(ChartPoint(arrivals[index], barY), ChartPoint(arrivals[index], card.y)),
                childStyle(family.children[index].pedigree),
                family.xref,
                card.individual,
            )
        }
    }

    private fun childStyle(pedigree: Pedigree) = if (pedigree == Pedigree.Birth) LineStyle.Solid else LineStyle.Dashed

    /** A horizontal stretch from [from] to [to] in the row at [row], for [levels]. */
    private class Interval(val key: Int, val row: Float, val from: Float, val to: Float)

    private companion object {
        const val SPOUSE_GAP = 40f
        const val BLOCK_GAP = 32f
        const val PLACEHOLDER_GAP = 16f
        const val ROW_GAP = 88f
        const val ROW_PITCH = CARD_HEIGHT + ROW_GAP
        const val PART_GAP = 96f
        const val SHELF_ASPECT = 1.6
        const val BOTTOM_MARGIN = 28f

        const val LABEL_OFFSET = 14f
        const val BRACKET_OFFSET = 8f
        const val BRACKET_STEP = 6f
        const val BRACKET_INSET = 24f
        const val BUS_OFFSET = 44f
        const val BUS_STEP = 6f
        const val MAX_BUS_LEVEL = 6
        const val JOG_OFFSET = 30f
        const val SIBLING_BAR_OFFSET = 20f
        const val CHILD_LINE_SPACING = 16f

        const val ORDER_ROUNDS = 8
        const val PLACEMENT_ROUNDS = 24
        const val LONE_WEIGHT = 0.01

        const val NO_NAME = "(no name)"

        /**
         * A level for each interval, the lowest one that keeps it clear of the other intervals of
         * its row on that level.
         */
        fun levels(intervals: List<Interval>): Map<Int, Int> {
            val result = HashMap<Int, Int>()
            for (row in intervals.groupBy { it.row }.values) {
                val ends = ArrayList<Float>()
                for (interval in row.sortedWith(compareBy({ it.from }, { it.to }))) {
                    val level = ends.indexOfFirst { it + LEVEL_CLEARANCE < interval.from }.let { if (it < 0) ends.size else it }
                    if (level == ends.size) ends += interval.to else ends[level] = interval.to
                    result[interval.key] = level
                }
            }
            return result
        }

        const val LEVEL_CLEARANCE = 8f

        /** Short strokes across the longest segment of [points]: one for a separation, two for a divorce. */
        fun slashes(points: List<ChartPoint>, count: Int): List<List<ChartPoint>> {
            if (count == 0) return emptyList()
            val (from, to) = points.zipWithNext().maxBy { (a, b) -> hypot(b.x - a.x, b.y - a.y) }
            val length = hypot(to.x - from.x, to.y - from.y)
            val first = minOf(length * 0.3f, length / 2 - 8f)
            return List(count) { index ->
                val along = (first - index * 5f) / length
                val cx = from.x + (to.x - from.x) * along
                val cy = from.y + (to.y - from.y) * along
                listOf(ChartPoint(cx - 3f, cy + 5f), ChartPoint(cx + 3f, cy - 5f))
            }
        }
    }
}

/**
 * The values closest to [targets] (least squares, by [weights]) that never decrease: the
 * pool-adjacent-violators algorithm.
 */
internal fun isotonic(targets: DoubleArray, weights: DoubleArray): DoubleArray {
    val size = targets.size
    val values = DoubleArray(size)
    val totals = DoubleArray(size)
    val starts = IntArray(size)
    var blocks = 0
    for (index in 0 until size) {
        values[blocks] = targets[index]
        totals[blocks] = weights[index]
        starts[blocks] = index
        blocks++
        while (blocks > 1 && values[blocks - 2] > values[blocks - 1]) {
            val total = totals[blocks - 2] + totals[blocks - 1]
            values[blocks - 2] = (values[blocks - 2] * totals[blocks - 2] + values[blocks - 1] * totals[blocks - 1]) / total
            totals[blocks - 2] = total
            blocks--
        }
    }
    val result = DoubleArray(size)
    for (block in 0 until blocks) {
        val end = if (block + 1 < blocks) starts[block + 1] else size
        for (index in starts[block] until end) result[index] = values[block]
    }
    return result
}

/** How many pairs of [values] are out of order: a later value smaller than an earlier one. Sorts [values]. */
internal fun inversions(values: FloatArray): Long {
    val buffer = FloatArray(values.size)
    fun sort(from: Int, to: Int): Long {
        if (to - from < 2) return 0
        val middle = (from + to) ushr 1
        var count = sort(from, middle) + sort(middle, to)
        var left = from
        var right = middle
        var out = from
        while (left < middle && right < to) {
            if (values[right] < values[left]) {
                count += middle - left
                buffer[out++] = values[right++]
            } else {
                buffer[out++] = values[left++]
            }
        }
        while (left < middle) buffer[out++] = values[left++]
        while (right < to) buffer[out++] = values[right++]
        buffer.copyInto(values, from, from, to)
        return count
    }
    return sort(0, values.size)
}

package it.csanfilippo.stirpe.layout

import it.csanfilippo.stirpe.layout.ChartLayout.Companion.CARD_HEIGHT
import it.csanfilippo.stirpe.layout.ChartLayout.Companion.CARD_WIDTH
import it.csanfilippo.stirpe.model.CoupleStatus
import it.csanfilippo.stirpe.model.FamilyTree
import it.csanfilippo.stirpe.model.Pedigree
import kotlin.math.abs
import kotlin.math.floor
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
 * 6. The horizontal lines below each row get depths of their own where they overlap, the rows are
 *    as far apart as their lines need, and each couple's label goes on its own line where nothing
 *    else is.
 */
internal class ChartBuilder(private val tree: FamilyTree) {

    private class Port(val node: Int, val offset: Float)

    private class Edge(val upper: Int, val upperOffset: Float, val lower: Int, val lowerOffset: Float, val weight: Double)

    private class Part(val nodes: List<Int>, val firstBlock: Int, val firstRank: Int, val layers: List<MutableList<Int>>) {
        var minX = 0f
        var width = 0f
        var left = 0f
        var top = 0f
        var shelf = 0

        /** The number of this part's first gap between rows; see [draw]. */
        var firstGap = 0

        /** The top of each row, from the top of the part. */
        var rowTops = FloatArray(0)
        var height = 0f

        /** The height the part would have if no gap needed more than the least room, to plan the shelves. */
        val estimatedHeight: Float get() = (layers.size - 1) * (CARD_HEIGHT + ROW_GAP) + CARD_HEIGHT + BOTTOM_MARGIN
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

    /**
     * Places the parts side by side, in shelves when there are many. Only their left edges and
     * shelves are known yet: their heights depend on the lines drawn between their rows.
     */
    private fun arrangeAcross(parts: List<Part>) {
        val widest = parts.maxOf { it.width }
        val area = parts.sumOf { (it.width + PART_GAP).toDouble() * (it.estimatedHeight + PART_GAP) }
        val shelfWidth = maxOf(widest.toDouble(), sqrt(area * SHELF_ASPECT)).toFloat()
        var left = 0f
        var shelf = 0
        for (part in parts) {
            if (left > 0 && left + part.width > shelfWidth) {
                left = 0f
                shelf++
            }
            part.left = left
            part.shelf = shelf
            left += part.width + PART_GAP
        }
    }

    /** Puts each shelf of parts below the one before, now that the parts' heights are known. */
    private fun stackShelves(parts: List<Part>) {
        var top = 0f
        for (shelf in parts.groupBy { it.shelf }.values) {
            for (part in shelf) part.top = top
            top += shelf.maxOf { it.height } + PART_GAP
        }
    }

    // Cards, lines and labels

    private fun draw(parts: List<Part>): ChartLayout {
        val g = generations
        val families = g.families
        arrangeAcross(parts)
        val absoluteX = FloatArray(nodeRank.size)
        val partOf = IntArray(nodeRank.size)
        var gapCount = 0
        for ((index, part) in parts.withIndex()) {
            part.firstGap = gapCount
            gapCount += part.layers.size + 1
            for (node in part.nodes) {
                absoluteX[node] = part.left + x[node] - part.minX
                partOf[node] = index
            }
        }
        val gapPart = IntArray(gapCount)
        for ((index, part) in parts.withIndex()) gapPart.fill(index, part.firstGap, part.firstGap + part.layers.size + 1)

        fun rowOf(node: Int) = nodeRank[node] - parts[partOf[node]].firstRank

        // The gaps between rows are numbered across the parts: a part's gap n is just above its row
        // n, and the one after its last row is below it.
        fun gapAbove(node: Int) = parts[partOf[node]].firstGap + rowOf(node)
        fun gapBelow(node: Int) = gapAbove(node) + 1

        val cardX = FloatArray(g.people.size) { absoluteX[g.blockOf[it]] + cardOffset(it) }
        fun centerX(individual: Int) = cardX[individual] + CARD_WIDTH / 2
        fun inOneRow(members: FamilyMembers) = g.rank[g.blockOf[members.spouses[0]]] == g.rank[g.blockOf[members.spouses[1]]]

        // Two spouses with more than one family, such as a divorce and a remarriage to each other,
        // have one line between them, drawn by their last family.
        val couple = IntArray(families.size) { it }
        val lastOfCouple = IntArray(families.size) { it }
        val firstOfCouple = HashMap<Long, Int>()
        for ((index, members) in families.withIndex()) {
            if (members.spouses.size != 2) continue
            val a = minOf(members.spouses[0], members.spouses[1])
            val b = maxOf(members.spouses[0], members.spouses[1])
            val first = firstOfCouple.getOrPut(a.toLong() shl 32 or b.toLong()) { index }
            couple[index] = first
            lastOfCouple[first] = index
        }
        fun drawsCoupleLine(index: Int) = lastOfCouple[couple[index]] == index

        // Couples whose spouses are in one row but not side by side are joined under their cards,
        // at a depth of their own where they overlap.
        val bracketIntervals = families.indices.mapNotNull { index ->
            val spouses = families[index].spouses
            if (spouses.size != 2 || !drawsCoupleLine(index) || !inOneRow(families[index]) || isSideBySide(spouses[0], spouses[1])) {
                return@mapNotNull null
            }
            val a = centerX(spouses[0])
            val b = centerX(spouses[1])
            Interval(index, gapBelow(g.blockOf[spouses[0]]), minOf(a, b), maxOf(a, b))
        }
        val bracketLevels = levels(bracketIntervals)
        val bracketCount = IntArray(gapCount)
        for (interval in bracketIntervals) bracketCount[interval.gap] = maxOf(bracketCount[interval.gap], bracketLevels.getValue(interval.key) + 1)

        // Where the line down to each family's children starts, across.
        val descentX = FloatArray(families.size) { index ->
            val members = families[index]
            val spouses = members.spouses
            when {
                spouses.isEmpty() -> Float.NaN
                spouses.size == 1 -> centerX(spouses[0])
                !inOneRow(members) -> centerX(portIndividual(members))
                isSideBySide(spouses[0], spouses[1]) -> (minOf(cardX[spouses[0]], cardX[spouses[1]]) + CARD_WIDTH + maxOf(cardX[spouses[0]], cardX[spouses[1]])) / 2
                g.blockOf[spouses[0]] == g.blockOf[spouses[1]] -> (centerX(spouses[0]) + centerX(spouses[1])) / 2
                else -> centerX(portIndividual(members))
            }
        }
        val firstX = Array(families.size) { index ->
            FloatArray(families[index].children.size) { childIndex ->
                val route = routes[index][childIndex]
                val child = families[index].children[childIndex]
                if (route.isEmpty()) centerX(child) + childShift(index, child) else absoluteX[route[0]]
            }
        }

        // The horizontal lines in each gap (buses that children hang from, jogs where a long line
        // steps sideways, bars over siblings without parents) get depths of their own where they
        // overlap, so that no two families' lines run on top of each other.
        val horizontals = ArrayList<Interval>()
        fun horizontal(gap: Int, a: Float, b: Float): Int {
            horizontals += Interval(horizontals.size, gap, minOf(a, b), maxOf(a, b))
            return horizontals.lastIndex
        }
        val busOf = IntArray(families.size) { -1 }
        val jogsOf = arrayOfNulls<Array<IntArray>>(families.size)
        for ((index, members) in families.withIndex()) {
            if (members.children.isEmpty()) continue
            if (members.spouses.isEmpty()) {
                if (members.children.size < 2) continue
                val arrivals = members.children.map { centerX(it) + childShift(index, it) }
                val highest = members.children.minBy { g.rank[g.blockOf[it]] }
                busOf[index] = horizontal(gapAbove(g.blockOf[highest]), arrivals.min(), arrivals.max())
                continue
            }
            val port = ports[index]!!
            busOf[index] = horizontal(
                gapBelow(port.node),
                minOf(descentX[index], firstX[index].min()),
                maxOf(descentX[index], firstX[index].max()),
            )
            jogsOf[index] = Array(members.children.size) { childIndex ->
                val route = routes[index][childIndex]
                val child = members.children[childIndex]
                var current = firstX[index][childIndex]
                IntArray(route.size) { step ->
                    val next = if (step + 1 < route.size) absoluteX[route[step + 1]] else centerX(child) + childShift(index, child)
                    if (next == current) {
                        -1
                    } else {
                        horizontal(gapBelow(route[step]), current, next).also { current = next }
                    }
                }
            }
        }
        val lineLevels = levels(horizontals)
        val lineCount = IntArray(gapCount)
        for (interval in horizontals) lineCount[interval.gap] = maxOf(lineCount[interval.gap], lineLevels.getValue(interval.key) + 1)

        // Each gap is as deep as its labels, brackets and lines need, and rows are that far apart.
        fun linesOffset(gap: Int): Float = if (bracketCount[gap] == 0) {
            BUS_OFFSET
        } else {
            maxOf(BUS_OFFSET, BRACKET_OFFSET + BRACKET_STEP * (bracketCount[gap] - 1) + ChartLabel.HEIGHT / 2 + LINE_CLEARANCE)
        }
        for (part in parts) {
            val rows = part.layers.size
            val tops = FloatArray(rows)
            val linesAbove = lineCount[part.firstGap]
            var y = if (linesAbove == 0) 0f else TOP_LINES_OFFSET + LINE_STEP * (linesAbove - 1) + BELOW_LINES
            for (row in 0 until rows) {
                tops[row] = y
                val gap = part.firstGap + row + 1
                val brackets = if (bracketCount[gap] == 0) 0f else BRACKET_OFFSET + BRACKET_STEP * (bracketCount[gap] - 1) + ChartLabel.HEIGHT / 2 + LINE_CLEARANCE
                val lines = if (lineCount[gap] == 0) 0f else linesOffset(gap) + LINE_STEP * (lineCount[gap] - 1) + BELOW_LINES
                y += CARD_HEIGHT + maxOf(if (row == rows - 1) BOTTOM_MARGIN else ROW_GAP, brackets, lines)
            }
            part.rowTops = tops
            part.height = y
        }
        stackShelves(parts)

        fun rowTop(node: Int): Float = parts[partOf[node]].let { it.top + it.rowTops[rowOf(node)] }

        /** The depth of [level] among the horizontal lines of [gap]. */
        fun lineDepth(gap: Int, level: Int): Float {
            val part = parts[gapPart[gap]]
            val row = gap - part.firstGap
            val start = if (row == 0) part.top + TOP_LINES_OFFSET else part.top + part.rowTops[row - 1] + CARD_HEIGHT + linesOffset(gap)
            return start + LINE_STEP * level
        }
        fun depthOf(horizontal: Int): Float = lineDepth(horizontals[horizontal].gap, lineLevels.getValue(horizontal))

        val cards = g.people.mapIndexed { index, individual ->
            ChartCard(
                individual = individual.xref,
                x = cardX[index],
                y = rowTop(g.blockOf[index]),
                givenName = individual.name.given ?: if (individual.name.surname == null) NO_NAME else "",
                surname = individual.name.surname.orEmpty(),
                lifeSpan = ChartText.lifeSpan(individual),
                sex = individual.sex,
                deceased = individual.isDeceased,
            )
        }
        val lines = ArrayList<ChartLine>()
        val lineFamily = ArrayList<Int>()
        fun add(line: ChartLine, family: Int) {
            lines += line
            lineFamily += family
        }

        // Lines between spouses.
        val descents = arrayOfNulls<ChartPoint>(families.size)
        val spots = arrayOfNulls<LabelSpot>(families.size)
        for ((index, members) in families.withIndex()) {
            val family = members.family
            val spouses = members.spouses
            if (spouses.size == 1) descents[index] = ChartPoint(descentX[index], cards[spouses[0]].bottom)
            if (spouses.size != 2) continue
            val a = cards[spouses[0]]
            val b = cards[spouses[1]]
            val points: List<ChartPoint>
            if (inOneRow(members)) {
                val left = if (a.x < b.x) a else b
                val right = if (left === a) b else a
                if (isSideBySide(spouses[0], spouses[1])) {
                    points = listOf(ChartPoint(left.right, left.centerY), ChartPoint(right.x, right.centerY))
                    descents[index] = ChartPoint(descentX[index], left.centerY)
                    spots[index] = LabelSpot.UnderCouple(descentX[index], left.bottom)
                } else {
                    val depth = left.bottom + BRACKET_OFFSET + BRACKET_STEP * bracketLevels.getValue(lastOfCouple[couple[index]])
                    val from = left.centerX + BRACKET_INSET
                    val to = right.centerX - BRACKET_INSET
                    points = listOf(
                        ChartPoint(from, left.bottom), ChartPoint(from, depth),
                        ChartPoint(to, depth), ChartPoint(to, right.bottom),
                    )
                    descents[index] = if (g.blockOf[spouses[0]] == g.blockOf[spouses[1]]) {
                        ChartPoint(descentX[index], depth)
                    } else {
                        ChartPoint(descentX[index], cards[portIndividual(members)].bottom)
                    }
                    spots[index] = LabelSpot.OnBracket(from, to, depth)
                }
            } else {
                val upper = if (a.y < b.y) a else b
                val lower = if (upper === a) b else a
                points = listOf(
                    ChartPoint(upper.centerX + BRACKET_INSET, upper.bottom),
                    ChartPoint(lower.centerX + BRACKET_INSET, lower.y),
                )
                descents[index] = ChartPoint(lower.centerX, lower.bottom)
                spots[index] = LabelSpot.OnSlant(points[0], points[1])
            }
            if (!drawsCoupleLine(index)) continue
            val status = family.status
            val style = when (status) {
                CoupleStatus.Partners -> LineStyle.Dashed
                CoupleStatus.Engaged -> LineStyle.Dotted
                else -> LineStyle.Solid
            }
            add(ChartLine(points, style, family.xref), index)
            val slashCount = when (status) {
                CoupleStatus.Separated -> 1
                CoupleStatus.Divorced, CoupleStatus.Annulled -> 2
                else -> 0
            }
            for (slash in slashes(points, slashCount)) add(ChartLine(slash, LineStyle.Solid, family.xref), index)
        }

        // Lines down to the children.
        val busY = FloatArray(families.size) { Float.NaN }
        for ((index, members) in families.withIndex()) {
            val family = members.family
            if (members.children.isEmpty()) continue
            val descent = descents[index]
            if (descent == null) {
                if (busOf[index] >= 0) {
                    for (line in siblingLines(index, members, cards, depthOf(busOf[index]))) add(line, index)
                }
                continue
            }
            val bus = horizontals[busOf[index]]
            val y = depthOf(bus.key)
            busY[index] = y
            add(ChartLine(listOf(descent, ChartPoint(descent.x, y)), LineStyle.Solid, family.xref), index)
            if (bus.to > bus.from) add(ChartLine(listOf(ChartPoint(bus.from, y), ChartPoint(bus.to, y)), LineStyle.Solid, family.xref), index)
            for ((childIndex, child) in members.children.withIndex()) {
                val card = cards[child]
                val points = mutableListOf(ChartPoint(firstX[index][childIndex], y))
                val route = routes[index][childIndex]
                var current = points[0].x
                for (step in route.indices) {
                    val jog = jogsOf[index]!![childIndex][step]
                    if (jog < 0) continue
                    val next = if (step + 1 < route.size) absoluteX[route[step + 1]] else card.centerX + childShift(index, child)
                    val jogY = depthOf(jog)
                    points += ChartPoint(current, jogY)
                    points += ChartPoint(next, jogY)
                    current = next
                }
                points += ChartPoint(card.centerX + childShift(index, child), card.y)
                add(ChartLine(points, childStyle(family.children[childIndex].pedigree), family.xref, card.individual), index)
            }
        }

        // Labels, each on its own couple's line where nothing else is.
        val obstacles = Obstacles()
        for (card in cards) obstacles.addBox(card.x, card.y, card.right, card.bottom)
        for ((index, line) in lines.withIndex()) {
            // A slanting line between spouses in different rows may run a long way; a label keeps
            // clear of it where it can, but may have to sit on it (as a card may).
            obstacles.addLine(couple[lineFamily[index]], line.points, slanting = line.child == null && spots[lineFamily[index]] is LabelSpot.OnSlant)
        }
        val labels = ArrayList<ChartLabel>()
        for ((index, members) in families.withIndex()) {
            val text = ChartText.coupleLabel(members.family) ?: continue
            val spot = spots[index] ?: continue
            val owner = couple[index]
            val candidates = labelCandidates(spot, ChartLabel(text, ChartPoint(0f, 0f), members.family.xref).width, busY[index])
            fun clear(center: ChartPoint, evenOfSlants: Boolean): Boolean {
                val label = ChartLabel(text, center, members.family.xref)
                return !obstacles.blocks(
                    label.left - LABEL_CLEARANCE, label.top - LABEL_CLEARANCE,
                    label.right + LABEL_CLEARANCE, label.bottom + LABEL_CLEARANCE,
                    owner, evenOfSlants,
                )
            }
            val center = candidates.firstOrNull { clear(it, evenOfSlants = true) }
                ?: candidates.firstOrNull { clear(it, evenOfSlants = false) }
                ?: candidates.first()
            val label = ChartLabel(text, center, members.family.xref)
            labels += label
            obstacles.addBox(label.left, label.top, label.right, label.bottom)
        }

        val width = maxOf(
            cards.maxOf { it.right },
            lines.maxOfOrNull { line -> line.points.maxOf { it.x } } ?: 0f,
            labels.maxOfOrNull { it.right } ?: 0f,
        )
        val height = maxOf(
            parts.maxOf { it.top + it.height },
            lines.maxOfOrNull { line -> line.points.maxOf { it.y } } ?: 0f,
            labels.maxOfOrNull { it.bottom } ?: 0f,
        )
        return ChartLayout(cards, lines, labels, width, height)
    }

    /**
     * Where a label of width [width] may go, best first: below a couple side by side, down the line
     * to their children (which reaches its bus at [busY], if they have children); along a line
     * under a couple apart in one row; along a slanting line between rows.
     */
    private fun labelCandidates(spot: LabelSpot, width: Float, busY: Float): List<ChartPoint> = buildList {
        when (spot) {
            is LabelSpot.UnderCouple -> {
                val first = spot.below + LABEL_OFFSET
                val last = if (busY.isNaN()) first + LABEL_ROOM_BELOW else busY - ChartLabel.HEIGHT / 2 - LABEL_CLEARANCE
                var y = first
                while (y <= last) {
                    add(ChartPoint(spot.x, y))
                    y += LABEL_STEP
                }
                if (isEmpty()) add(ChartPoint(spot.x, first))
            }
            is LabelSpot.OnBracket -> {
                val middle = (spot.from + spot.to) / 2
                add(ChartPoint(middle, spot.y))
                val room = (spot.to - spot.from - width) / 2
                var shift = LABEL_STEP
                while (shift <= room) {
                    add(ChartPoint(middle - shift, spot.y))
                    add(ChartPoint(middle + shift, spot.y))
                    shift += LABEL_STEP
                }
            }
            is LabelSpot.OnSlant -> {
                val length = hypot(spot.to.x - spot.from.x, spot.to.y - spot.from.y)
                val step = LABEL_STEP / length
                var t = 0f
                while (t <= 0.4f) {
                    add(spot.at(0.5f - t))
                    if (t > 0f) add(spot.at(0.5f + t))
                    t += step
                }
            }
        }
    }

    private fun isSideBySide(a: Int, b: Int): Boolean =
        generations.blockOf[a] == generations.blockOf[b] && abs(generations.position[a] - generations.position[b]) == 1

    /** The spouse whose card the line to the children starts from, when the spouses are in different blocks. */
    private fun portIndividual(members: FamilyMembers): Int {
        val (a, b) = members.spouses.let { it[0] to it[1] }
        return if (generations.rank[generations.blockOf[b]] > generations.rank[generations.blockOf[a]]) b else a
    }

    /** Children of a family without spouses: a bar at [barY] above them that joins them as siblings. */
    private fun siblingLines(familyIndex: Int, members: FamilyMembers, cards: List<ChartCard>, barY: Float): List<ChartLine> {
        val arrivals = members.children.map { cards[it].centerX + childShift(familyIndex, it) }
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

    /** A horizontal stretch from [from] to [to] in [gap], for [levels]. */
    private class Interval(val key: Int, val gap: Int, val from: Float, val to: Float)

    /** Where a couple's label goes. */
    private sealed interface LabelSpot {
        /** Below a couple side by side, whose cards end at [below], on the line down from [x]. */
        class UnderCouple(val x: Float, val below: Float) : LabelSpot

        /** On the line at depth [y] from [from] to [to] that joins a couple apart in one row. */
        class OnBracket(val from: Float, val to: Float, val y: Float) : LabelSpot

        /** On the slanting line between spouses in different rows. */
        class OnSlant(val from: ChartPoint, val to: ChartPoint) : LabelSpot {
            fun at(t: Float) = ChartPoint(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t)
        }
    }

    private companion object {
        const val SPOUSE_GAP = 40f
        const val BLOCK_GAP = 32f
        const val PLACEHOLDER_GAP = 16f

        /** The least gap between rows; a gap with many lines is deeper. */
        const val ROW_GAP = 88f
        const val PART_GAP = 96f
        const val SHELF_ASPECT = 1.6
        const val BOTTOM_MARGIN = 28f

        // Depths below a row's cards: couple labels, then the lines under couples apart in one
        // row, then the buses, jogs and sibling bars.
        const val LABEL_OFFSET = 14f
        const val BRACKET_OFFSET = 32f
        const val BRACKET_STEP = 20f
        const val BRACKET_INSET = 24f
        const val BUS_OFFSET = 44f
        const val LINE_STEP = 6f
        const val LINE_CLEARANCE = 12f
        const val BELOW_LINES = 20f
        const val TOP_LINES_OFFSET = 8f
        const val CHILD_LINE_SPACING = 16f

        /** How far apart the places tried for a label are, and how far it stays from anything else. */
        const val LABEL_STEP = 2f
        const val LABEL_CLEARANCE = 2f

        /** How far below a childless couple their label may go to find room. */
        const val LABEL_ROOM_BELOW = 40f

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
            for (row in intervals.groupBy { it.gap }.values) {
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

/**
 * What a label must keep clear of: cards, labels and lines. They are filed by area, so that a check
 * looks only at what is nearby.
 */
private class Obstacles {
    private class Item(val owner: Int, val x0: Float, val y0: Float, val x1: Float, val y1: Float, val isBox: Boolean, val slanting: Boolean = false)

    private val cells = HashMap<Long, MutableList<Item>>()

    fun addBox(left: Float, top: Float, right: Float, bottom: Float) = add(Item(NOBODY, left, top, right, bottom, isBox = true))

    /**
     * Adds the line through [points], which belongs to [owner]: a label of [owner] may sit on it.
     * A [slanting] line between spouses in different rows is avoided only where that can be done.
     */
    fun addLine(owner: Int, points: List<ChartPoint>, slanting: Boolean) {
        for ((a, b) in points.zipWithNext()) add(Item(owner, a.x, a.y, b.x, b.y, isBox = false, slanting))
    }

    /**
     * Whether anything but the lines of [owner] meets the box from [left], [top] to [right],
     * [bottom]; slanting lines count only if [evenOfSlants].
     */
    fun blocks(left: Float, top: Float, right: Float, bottom: Float, owner: Int, evenOfSlants: Boolean): Boolean =
        forEachCell(left, top, right, bottom) { key ->
            val items = cells[key] ?: return@forEachCell false
            items.any { item ->
                if (item.isBox) {
                    item.x0 < right && left < item.x1 && item.y0 < bottom && top < item.y1
                } else {
                    item.owner != owner && (evenOfSlants || !item.slanting) &&
                        segmentMeetsBox(item.x0, item.y0, item.x1, item.y1, left, top, right, bottom)
                }
            }
        }

    private fun add(item: Item) {
        forEachCell(minOf(item.x0, item.x1), minOf(item.y0, item.y1), maxOf(item.x0, item.x1), maxOf(item.y0, item.y1)) { key ->
            cells.getOrPut(key) { ArrayList() } += item
            false
        }
    }

    /** Calls [action] for each cell that the box meets, until it answers true; says whether one did. */
    private inline fun forEachCell(left: Float, top: Float, right: Float, bottom: Float, action: (Long) -> Boolean): Boolean {
        for (column in floor(left / CELL).toInt()..floor(right / CELL).toInt()) {
            for (row in floor(top / CELL).toInt()..floor(bottom / CELL).toInt()) {
                if (action(column.toLong() shl 32 or (row.toLong() and 0xFFFFFFFFL))) return true
            }
        }
        return false
    }

    private companion object {
        const val NOBODY = -1
        const val CELL = 128f
    }
}

/** Whether the segment from ([x0], [y0]) to ([x1], [y1]) meets the box, borders included (Liang–Barsky). */
internal fun segmentMeetsBox(x0: Float, y0: Float, x1: Float, y1: Float, left: Float, top: Float, right: Float, bottom: Float): Boolean {
    var enter = 0f
    var leave = 1f
    fun clip(p: Float, q: Float): Boolean {
        if (p == 0f) return q >= 0f
        val r = q / p
        if (p < 0f) {
            if (r > leave) return false
            if (r > enter) enter = r
        } else {
            if (r < enter) return false
            if (r < leave) leave = r
        }
        return true
    }
    val dx = x1 - x0
    val dy = y1 - y0
    return clip(-dx, x0 - left) && clip(dx, right - x0) && clip(-dy, y0 - top) && clip(dy, bottom - y0)
}

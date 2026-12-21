package it.csanfilippo.stirpe.layout

import it.csanfilippo.stirpe.layout.ChartLayout.Companion.CARD_HEIGHT
import it.csanfilippo.stirpe.model.FamilyTree
import it.csanfilippo.stirpe.model.FamilyXref
import it.csanfilippo.stirpe.model.IndividualXref
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Everything wrong with [layout] as a drawing of [tree], whatever the tree: one card per
 * individual, no overlaps, children below their parents and joined to them, spouses joined, no
 * line through a card, no two families' lines along each other, labels clear of everything but
 * their own couple's lines, and trees that do not touch drawn apart. The one exception allowed is a
 * line between spouses in different rows, which may cross the cards and labels between them.
 */
internal fun invariantProblems(tree: FamilyTree, layout: ChartLayout): List<String> {
    val problems = mutableListOf<String>()
    // One card for each individual.
    if (layout.cards.map { it.individual }.sortedBy { it.value } != tree.individuals.map { it.xref }.sortedBy { it.value }) {
        problems += "The cards are not one per individual"
        return problems
    }
    // No card overlaps another.
    val rows = layout.cards.groupBy { it.y }.entries.sortedBy { it.key }.map { (_, row) -> row.sortedBy { it.x } }
    for (row in rows) {
        row.zipWithNext().filter { (left, right) -> left.right > right.x }.forEach { (left, right) ->
            problems += "${left.individual} overlaps ${right.individual}"
        }
    }
    val rowTops = rows.map { it.first().y }.toFloatArray()
    if (rowTops.toList().zipWithNext().any { (a, b) -> abs(a - b) < CARD_HEIGHT }) problems += "Rows overlap"

    for (family in tree.families) {
        val spouses = family.spouses.map { layout.card(it)!! }
        // Children below their parents.
        for (child in family.children) {
            val card = layout.card(child.individual)!!
            if (spouses.any { it.y >= card.y }) problems += "${child.individual} is not below the parents in ${family.xref}"
            // A line from the family ends on the child's card.
            val line = layout.lines.singleOrNull { it.family == family.xref && it.child == child.individual }
            if (line == null) {
                if (family.spouses.isNotEmpty() || family.children.size > 1) problems += "No line from ${family.xref} to ${child.individual}"
            } else {
                val end = line.points.last()
                if (end.y != card.y || end.x !in card.x..card.right) problems += "The line from ${family.xref} to ${child.individual} does not end on its card"
            }
        }
        // A line joins the spouses: theirs, or that of another family of the same two.
        if (spouses.size == 2) {
            val joined = layout.lines.any { line ->
                tree.coupleOf(line.family) == tree.coupleOf(family.xref) && line.child == null && (
                    onEdge(line.points.first(), spouses[0]) && onEdge(line.points.last(), spouses[1]) ||
                        onEdge(line.points.first(), spouses[1]) && onEdge(line.points.last(), spouses[0])
                    )
            }
            if (!joined) problems += "No line joins the spouses of ${family.xref}"
        }
    }

    // No line runs through a card.
    val rowLefts = rows.map { row -> row.map { it.x }.toFloatArray() }
    fun cardAt(x: Float, y: Float): ChartCard? {
        val row = rowTops.lastIndexAtMost(y) ?: return null
        if (y <= rowTops[row] + 1 || y >= rowTops[row] + CARD_HEIGHT - 1) return null
        val index = rowLefts[row].lastIndexAtMost(x) ?: return null
        return rows[row][index].takeIf { x > it.x + 1 && x < it.right - 1 }
    }
    fun isSlanting(line: ChartLine): Boolean {
        if (line.child != null) return false
        val spouses = tree.family(line.family)!!.spouses.map { layout.card(it)!! }
        return spouses.size == 2 && spouses[0].y != spouses[1].y
    }
    for (line in layout.lines) {
        if (isSlanting(line)) continue
        for ((from, to) in line.points.zipWithNext()) {
            val length = hypot(to.x - from.x, to.y - from.y)
            val steps = maxOf(1, (length / 2).toInt())
            for (step in 0..steps) {
                val inside = cardAt(from.x + (to.x - from.x) * step / steps, from.y + (to.y - from.y) * step / steps)
                if (inside != null) {
                    problems += "A line of ${line.family}${line.child?.let { " to $it" }.orEmpty()} runs through ${inside.individual}"
                    break
                }
            }
        }
    }

    // No two couples' lines run along each other at the same depth.
    val horizontals = layout.lines.flatMap { line ->
        line.points.zipWithNext().filter { (a, b) -> a.y == b.y && a.x != b.x }.map { (a, b) ->
            Stretch(tree.coupleOf(line.family), a.y, minOf(a.x, b.x), maxOf(a.x, b.x))
        }
    }
    for (depth in horizontals.groupBy { it.y }.values) {
        val sorted = depth.sortedBy { it.from }
        for (i in sorted.indices) {
            for (j in i + 1 until sorted.size) {
                if (sorted[j].from >= sorted[i].to - 1) break
                if (sorted[i].couple != sorted[j].couple) {
                    problems += "Lines of ${sorted[i].couple} and ${sorted[j].couple} run along each other at ${sorted[i].y}"
                }
            }
        }
    }

    // Each label is clear of cards, other labels and other couples' lines.
    for ((index, label) in layout.labels.withIndex()) {
        fun meets(left: Float, top: Float, right: Float, bottom: Float) =
            left < label.right && label.left < right && top < label.bottom && label.top < bottom
        layout.cards.filter { meets(it.x, it.y, it.right, it.bottom) }.forEach {
            problems += "The label ${label.text} of ${label.family} is on the card of ${it.individual}"
        }
        layout.labels.drop(index + 1).filter { meets(it.left, it.top, it.right, it.bottom) }.forEach {
            problems += "The labels of ${label.family} and ${it.family} overlap"
        }
        for (line in layout.lines) {
            if (tree.coupleOf(line.family) == tree.coupleOf(label.family) || isSlanting(line)) continue
            if (line.points.maxOf { it.x } < label.left || line.points.minOf { it.x } > label.right) continue
            if (line.points.maxOf { it.y } < label.top || line.points.minOf { it.y } > label.bottom) continue
            val crossed = line.points.zipWithNext().any { (a, b) ->
                when {
                    a.y == b.y -> a.y in label.top..label.bottom && minOf(a.x, b.x) <= label.right && maxOf(a.x, b.x) >= label.left
                    a.x == b.x -> a.x in label.left..label.right && minOf(a.y, b.y) <= label.bottom && maxOf(a.y, b.y) >= label.top
                    else -> {
                        val steps = maxOf(1, hypot(b.x - a.x, b.y - a.y).toInt())
                        (0..steps).any { step ->
                            val x = a.x + (b.x - a.x) * step / steps
                            val y = a.y + (b.y - a.y) * step / steps
                            x in label.left..label.right && y in label.top..label.bottom
                        }
                    }
                }
            }
            if (crossed) problems += "The label ${label.text} of ${label.family} is on a line of ${line.family}"
        }
    }

    // Everything is inside the chart.
    val points = layout.lines.flatMap { it.points } + layout.labels.flatMap { listOf(ChartPoint(it.left, it.top), ChartPoint(it.right, it.bottom)) }
    points.firstOrNull { it.x < 0 || it.y < 0 || it.x > layout.width || it.y > layout.height }?.let {
        problems += "$it is outside the chart, ${layout.width} by ${layout.height}"
    }

    // Trees that do not touch are drawn apart.
    val parts = parts(tree)
    val boxes = parts.map { part ->
        val cards = part.map { layout.card(it)!! }
        floatArrayOf(cards.minOf { it.x }, cards.minOf { it.y }, cards.maxOf { it.right }, cards.maxOf { it.bottom })
    }
    for (a in boxes.indices) for (b in a + 1 until boxes.size) {
        val (ax1, ay1, ax2, ay2) = boxes[a].toList()
        val (bx1, by1, bx2, by2) = boxes[b].toList()
        if (ax1 < bx2 && bx1 < ax2 && ay1 < by2 && by1 < ay2) problems += "Separate trees overlap: ${parts[a].first()} and ${parts[b].first()}"
    }
    return problems
}

private class Stretch(val couple: String, val y: Float, val from: Float, val to: Float)

/** The family [xref] of [this] tree as a couple: its two spouses, so that two families of the same two are one. */
private fun FamilyTree.coupleOf(xref: FamilyXref): String {
    val family = family(xref)!!
    return if (family.spouses.size == 2) family.spouses.map { it.value }.sorted().joinToString("+") else xref.value
}

/** Whether [point] is on the border of [card]. */
internal fun onEdge(point: ChartPoint, card: ChartCard): Boolean =
    point.x in card.x..card.right && point.y in card.y..card.bottom &&
        (point.x == card.x || point.x == card.right || point.y == card.y || point.y == card.bottom)

/** The index of the last value at most [value] in these ascending values, or null if there is none. */
private fun FloatArray.lastIndexAtMost(value: Float): Int? {
    var low = 0
    var high = size
    while (low < high) {
        val middle = (low + high) ushr 1
        if (this[middle] <= value) low = middle + 1 else high = middle
    }
    return (low - 1).takeIf { it >= 0 }
}

/** The individuals of each part of [tree] that no family connects to the others. */
private fun parts(tree: FamilyTree): List<List<IndividualXref>> {
    val part = HashMap<IndividualXref, MutableSet<IndividualXref>>()
    for (individual in tree.individuals) part[individual.xref] = mutableSetOf(individual.xref)
    for (family in tree.families) {
        val members = family.members
        for (member in members.drop(1)) {
            val a = part.getValue(members[0])
            val b = part.getValue(member)
            if (a !== b) {
                val (big, small) = if (a.size >= b.size) a to b else b to a
                big += small
                for (moved in small) part[moved] = big
            }
        }
    }
    return part.values.distinct().map { it.toList() }
}

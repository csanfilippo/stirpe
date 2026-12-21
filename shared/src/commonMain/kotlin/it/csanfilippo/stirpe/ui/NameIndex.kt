package it.csanfilippo.stirpe.ui

import it.csanfilippo.stirpe.layout.ChartLayout
import it.csanfilippo.stirpe.model.FamilyTree
import it.csanfilippo.stirpe.model.IndividualXref

/**
 * Finds individuals by name. Each word typed must start a word of the name, whatever the case and
 * accents: `jos ross` finds José Rossi, `d'ang` finds Maria D'Angelo.
 */
class NameIndex(tree: FamilyTree, layout: ChartLayout) {

    /** Every individual, in the order the chart is read: by row, then from left to right. */
    private val entries: List<Pair<IndividualXref, List<String>>> = layout.cards
        .sortedWith(compareBy({ it.y }, { it.x }))
        .map { card -> card.individual to words(tree.individual(card.individual)?.name?.fullName.orEmpty()) }

    /** The individuals whose name matches [query], in the order the chart is read; none for a blank query. */
    fun find(query: String): List<IndividualXref> {
        val typed = words(query)
        if (typed.isEmpty()) return emptyList()
        return entries.filter { (_, name) -> typed.all { word -> name.any { it.startsWith(word) } } }.map { it.first }
    }

    private fun words(text: String): List<String> =
        text.foldedForSearch().split(' ', '\t', '-', '\'', '’', '.', ',', '/').filter { it.isNotEmpty() }
}

/** This text in lower case without accents, for comparing names: `Łukasz Müller` → `lukasz muller`. */
internal expect fun String.foldedForSearch(): String

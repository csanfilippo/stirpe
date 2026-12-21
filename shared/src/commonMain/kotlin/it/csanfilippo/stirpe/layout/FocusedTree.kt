package it.csanfilippo.stirpe.layout

import it.csanfilippo.stirpe.model.FamilyTree
import it.csanfilippo.stirpe.model.IndividualXref

/**
 * The part of [tree] around [focus], as a tree of its own, for a chart that stays readable however
 * large the file: [focus] and their spouses; their ancestors up to [generations] generations back;
 * and their descendants up to [generations] generations down, each with their spouses.
 *
 * Families keep only the individuals kept, and a family left with a single member is dropped, so
 * the chart shows how the people in it are related and nothing more: no aunts or uncles, and not
 * the parents of those who married in.
 */
fun focusedTree(tree: FamilyTree, focus: IndividualXref, generations: Int): FamilyTree {
    require(generations >= 0) { "Generations can't be negative: $generations" }
    if (tree.individual(focus) == null) return FamilyTree.EMPTY
    val kept = LinkedHashSet<IndividualXref>()
    kept += focus

    var level = listOf(focus)
    repeat(generations) {
        level = level.flatMap { individual -> tree.familiesAsChild(individual).flatMap { it.spouses } }.filter(kept::add)
    }

    for (spouse in tree.spouses(focus)) kept += spouse.xref
    level = listOf(focus)
    repeat(generations) {
        level = level.flatMap { individual -> tree.familiesAsSpouse(individual).flatMap { family -> family.children.map { it.individual } } }
            .filter(kept::add)
        for (child in level) for (spouse in tree.spouses(child)) kept += spouse.xref
    }

    val families = tree.families.mapNotNull { family ->
        val spouses = family.spouses.filter { it in kept }
        val children = family.children.filter { it.individual in kept }
        if (spouses.size + children.size < 2) null else family.copy(spouses = spouses, children = children)
    }
    return FamilyTree.of(kept.map { tree.individual(it)!! }, families)
}

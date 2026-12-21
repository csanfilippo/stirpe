package it.csanfilippo.stirpe.model

/**
 * A family tree: its individuals and the families that link them.
 *
 * A tree is immutable. Every edit returns a new tree and leaves this one unchanged, so earlier
 * versions can be kept for undo.
 *
 * Every edit keeps these invariants, and is refused with an [IllegalArgumentException] if it
 * would break one:
 * - an xref value is used by at most one individual or family;
 * - every spouse and child of a family is an individual of the tree;
 * - no individual is their own ancestor.
 *
 * Individuals and families are kept in the order they were added ("tree order"). Queries about an
 * xref that is not in the tree return nothing rather than failing.
 */
class FamilyTree private constructor(
    private val individualsByXref: Map<IndividualXref, Individual>,
    private val familiesByXref: Map<FamilyXref, Family>,
) {

    /** All individuals, in tree order. */
    val individuals: Collection<Individual>
        get() = individualsByXref.values

    /** All families, in tree order. */
    val families: Collection<Family>
        get() = familiesByXref.values

    fun individual(xref: IndividualXref): Individual? = individualsByXref[xref]

    fun family(xref: FamilyXref): Family? = familiesByXref[xref]

    // Relationships

    /**
     * The families in which [xref] is a spouse, ordered by marriage date. Families without a dated
     * marriage come last, in tree order.
     */
    fun familiesAsSpouse(xref: IndividualXref): List<Family> = familiesAsSpouseIndex[xref].orEmpty()

    /** The families in which [xref] is a child, in tree order. */
    fun familiesAsChild(xref: IndividualXref): List<Family> = familiesAsChildIndex[xref].orEmpty()

    /** The spouses of every family in which [xref] is a child: birth, adoptive and foster parents. */
    fun parents(xref: IndividualXref): List<Individual> =
        familiesAsChild(xref).flatMap { it.spouses }.distinct().map(::get)

    /** The other spouse of every family in which [xref] is a spouse, in [familiesAsSpouse] order. */
    fun spouses(xref: IndividualXref): List<Individual> =
        familiesAsSpouse(xref).flatMap { it.spouses }.filter { it != xref }.distinct().map(::get)

    /** The children of every family in which [xref] is a spouse, in [familiesAsSpouse] order. */
    fun children(xref: IndividualXref): List<Individual> =
        familiesAsSpouse(xref).flatMap { it.childXrefs }.distinct().map(::get)

    /** The other children of the families in which [xref] is a child. */
    fun siblings(xref: IndividualXref): List<Individual> =
        siblingXrefs(xref).map(::get)

    /** Individuals who share a parent with [xref] but are not children of the same family. */
    fun halfSiblings(xref: IndividualXref): List<Individual> {
        val notHalf = siblingXrefs(xref).toSet() + xref
        return parents(xref).flatMap { children(it.xref) }.filter { it.xref !in notHalf }.distinct()
    }

    /** Everyone [xref] descends from, each once, even where lines of descent join. */
    fun ancestors(xref: IndividualXref): Set<IndividualXref> =
        closure(xref) { individual -> familiesAsChild(individual).flatMap { it.spouses } }

    /** Everyone who descends from [xref], each once, even where lines of descent join. */
    fun descendants(xref: IndividualXref): Set<IndividualXref> =
        closure(xref) { individual -> familiesAsSpouse(individual).flatMap { it.childXrefs } }

    /**
     * Whether adding [family], or replacing the family with the same xref by it, would make an
     * individual their own ancestor. That happens when a child of [family] is already an ancestor
     * of one of its spouses.
     */
    fun createsCycle(family: Family): Boolean {
        val others = if (family.xref in familiesByXref) withoutFamily(family.xref) else this
        return family.children.any { child ->
            val descendants = others.descendants(child.individual)
            family.spouses.any { it in descendants }
        }
    }

    // Edits

    /** An individual xref that is not used in this tree: `I1`, `I2`, … */
    fun newIndividualXref(): IndividualXref = IndividualXref(unusedXref("I"))

    /** A family xref that is not used in this tree: `F1`, `F2`, … */
    fun newFamilyXref(): FamilyXref = FamilyXref(unusedXref("F"))

    fun addIndividual(individual: Individual): FamilyTree {
        requireUnused(individual.xref.value)
        return FamilyTree(individualsByXref + (individual.xref to individual), familiesByXref)
    }

    /** Replaces the individual that has the same xref. Relationships are not affected. */
    fun updateIndividual(individual: Individual): FamilyTree {
        require(individual.xref in individualsByXref) { "No individual ${individual.xref} in the tree" }
        return FamilyTree(individualsByXref + (individual.xref to individual), familiesByXref)
    }

    /**
     * Removes the individual and every link to it. A family left with no spouses and no children
     * is removed too.
     */
    fun removeIndividual(xref: IndividualXref): FamilyTree {
        require(xref in individualsByXref) { "No individual $xref in the tree" }
        val families = buildMap<FamilyXref, Family> {
            for (family in familiesByXref.values) {
                if (xref !in family.members) {
                    put(family.xref, family)
                    continue
                }
                val spouses = family.spouses - xref
                val children = family.children.filter { it.individual != xref }
                if (spouses.isNotEmpty() || children.isNotEmpty()) {
                    put(family.xref, family.copy(spouses = spouses, children = children))
                }
            }
        }
        return FamilyTree(individualsByXref - xref, families)
    }

    fun addFamily(family: Family): FamilyTree {
        requireUnused(family.xref.value)
        return withFamily(family)
    }

    /** Replaces the family that has the same xref. */
    fun updateFamily(family: Family): FamilyTree {
        require(family.xref in familiesByXref) { "No family ${family.xref} in the tree" }
        return withFamily(family)
    }

    /** Removes the family. Its members stay in the tree. */
    fun removeFamily(xref: FamilyXref): FamilyTree {
        require(xref in familiesByXref) { "No family $xref in the tree" }
        return withoutFamily(xref)
    }

    // Object

    override fun equals(other: Any?): Boolean =
        other is FamilyTree &&
            individualsByXref == other.individualsByXref &&
            familiesByXref == other.familiesByXref

    override fun hashCode(): Int = 31 * individualsByXref.hashCode() + familiesByXref.hashCode()

    override fun toString(): String =
        "FamilyTree(${individualsByXref.size} individuals, ${familiesByXref.size} families)"

    // Internals

    private val familiesAsSpouseIndex: Map<IndividualXref, List<Family>> by lazy {
        index { it.spouses }.mapValues { (_, families) -> families.sortedWith(byMarriageDate) }
    }

    private val familiesAsChildIndex: Map<IndividualXref, List<Family>> by lazy {
        index { it.childXrefs }
    }

    private val usedXrefValues: Set<String> by lazy {
        individualsByXref.keys.map { it.value }.toSet() + familiesByXref.keys.map { it.value }
    }

    private operator fun get(xref: IndividualXref): Individual = individualsByXref.getValue(xref)

    private fun siblingXrefs(xref: IndividualXref): List<IndividualXref> =
        familiesAsChild(xref).flatMap { it.childXrefs }.filter { it != xref }.distinct()

    private inline fun index(members: (Family) -> List<IndividualXref>): Map<IndividualXref, List<Family>> {
        val index = mutableMapOf<IndividualXref, MutableList<Family>>()
        for (family in familiesByXref.values) {
            for (member in members(family)) index.getOrPut(member) { mutableListOf() } += family
        }
        return index
    }

    private inline fun closure(
        start: IndividualXref,
        next: (IndividualXref) -> List<IndividualXref>,
    ): Set<IndividualXref> {
        val found = linkedSetOf<IndividualXref>()
        val queue = ArrayDeque(next(start))
        while (queue.isNotEmpty()) {
            val individual = queue.removeFirst()
            if (found.add(individual)) queue.addAll(next(individual))
        }
        return found
    }

    private fun withFamily(family: Family): FamilyTree {
        val missing = family.members.filter { it !in individualsByXref }
        require(missing.isEmpty()) { "Family ${family.xref} refers to individuals not in the tree: $missing" }
        require(!createsCycle(family)) { "Family ${family.xref} would make an individual their own ancestor" }
        return FamilyTree(individualsByXref, familiesByXref + (family.xref to family))
    }

    private fun withoutFamily(xref: FamilyXref): FamilyTree = FamilyTree(individualsByXref, familiesByXref - xref)

    private fun requireUnused(value: String) {
        require(value !in usedXrefValues) { "Xref $value is already used in the tree" }
    }

    private fun unusedXref(prefix: String): String =
        generateSequence(1) { it + 1 }.map { "$prefix$it" }.first { it !in usedXrefValues }

    companion object {
        val EMPTY: FamilyTree = FamilyTree(emptyMap(), emptyMap())

        private val byMarriageDate: Comparator<Family> =
            compareBy(nullsLast<PartialDate>()) { family: Family -> family.marriage?.date?.sortDate }
    }
}

private val Family.childXrefs: List<IndividualXref>
    get() = children.map { it.individual }
